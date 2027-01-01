package app.cairn.client.modern;

import app.cairn.client.CairnClient;
import app.cairn.client.CairnClient.Module;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import app.cairn.client.CairnClient.Setting;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;
import app.cairn.client.Cosmetics;
import app.cairn.client.Wardrobe;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;

public final class CairnFabric implements ClientModInitializer {
    private static CairnClient client;
    public static CairnClient core() { return client; }
    public static boolean orbitActive() { return orbit; }
    private static boolean sprintWasDown, sprint;
    private static int ticks;
    private static final java.util.Map<String, Component> TEXT_CACHE = new java.util.LinkedHashMap<String, Component>(128, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Component> entry) { return size() > 256; }
    };
    private static Component text(String value) {
        Component component = TEXT_CACHE.get(value);
        if (component == null) { component = Component.literal(value); TEXT_CACHE.put(value, component); }
        return component;
    }
    private static final java.util.Map<String, Identifier> TEXTURES = new java.util.HashMap<String, Identifier>();
    private static final java.util.Map<Identifier, ClientAsset.ResourceTexture> CAPE_ASSETS = new java.util.HashMap<Identifier, ClientAsset.ResourceTexture>();
    /** Uploads cosmetics PNGs lazily on the render thread; a broken image is remembered so it isn't decoded every frame. */
    private static Identifier texture(String key) {
        if ("preview/world".equals(key)) return Identifier.withDefaultNamespace("textures/gui/title/background/panorama_0.png");
        if (key != null && key.startsWith("effect/")) { String[] parts = key.split("/", 3); return Identifier.fromNamespaceAndPath(parts[1], "textures/mob_effect/" + parts[2] + ".png"); }
        if (client == null || key == null) return null;
        if (TEXTURES.containsKey(key)) return TEXTURES.get(key);
        byte[] png = client.cosmetics.texture(key);
        if (png == null) return null;
        Identifier id = Identifier.fromNamespaceAndPath("cairn_client", "cosmetics/" + key);
        try {
            Compat.register(id, png);
        } catch (java.io.IOException | RuntimeException e) {
            System.err.println("[Cairn Client] Could not upload " + key + ": " + e);
            id = null;
        }
        TEXTURES.put(key, id);
        return id;
    }
    private static Cosmetics.Look look(Entity entity) { return client == null || entity == null ? null : client.cosmetics.look(entity.getUUID().toString()); }
    public static void dress(Avatar entity, AvatarRenderState state) {
        if (Extras.on(Module.TIERS, Setting.NAME_TAG)) state.nameTag = ServerFeatures.tag(entity.getName().getString(),state.nameTag);
        if (!(entity instanceof AbstractClientPlayer)) return;
        Cosmetics.Look look = look(entity);
        if (client == null || !client.cosmetics.visible() || !client.cosmetics.setting("capes", true)) return;
        Wardrobe wardrobe = client.cosmetics.wardrobe;
        String local = entity == Minecraft.getInstance().player && client.cosmetics.setting("local", true)
            ? wardrobe.texture(wardrobe.selected("capes")) : null;
        Identifier cape = texture(local == null ? client.cosmetics.capeTexture(look) : local);
        if (cape != null && state.skin != null) {
            PlayerSkin skin = state.skin;
            var asset = CAPE_ASSETS.computeIfAbsent(cape, id -> new ClientAsset.ResourceTexture(id, id));
            state.skin = new PlayerSkin(skin.body(), asset, client.cosmetics.setting("elytra", false) ? asset : skin.elytra(), skin.model(), skin.secure());
        }
    }
    private static void localModels(AvatarRenderState state, PoseStack pose, SubmitNodeCollector collector) {
        Minecraft mc = Minecraft.getInstance();
        if (client == null || mc.player == null || mc.player.getId() != state.id || state.isInvisible
                || !client.cosmetics.visible() || !client.cosmetics.setting("local", true)) return;
        Wardrobe wardrobe = client.cosmetics.wardrobe;
        for (Wardrobe.Piece item : wardrobe.worn()) {
            float[] vertices = item.mesh;
            if (vertices == null) continue;
            Identifier skin = texture(wardrobe.texture(item));
            if (skin == null) continue;
            pose.pushPose();
            pose.scale(state.scale / 16f, state.scale / 16f, state.scale / 16f);
            Compat.face(pose, new org.joml.Quaternionf().rotateY((float)Math.toRadians(180 - state.bodyRot)));
            if (state.hasPose(net.minecraft.world.entity.Pose.CROUCHING)) pose.translate(0, -3, 0);
            if (item.slot.equals("hats") || item.slot.equals("face")) {
                pose.translate(0, 24, 0);
                Compat.face(pose, new org.joml.Quaternionf().rotateY((float)Math.toRadians(-state.yRot))
                    .rotateX((float)Math.toRadians(-state.xRot)));
                pose.translate(0, -24, 0);
            }
            if (client.cosmetics.setting("motion", true) && (item.slot.equals("pets") || item.slot.equals("auras")))
                pose.translate(0, (float)Math.sin(state.ageInTicks * .12f) * .65f, 0);
            int light = state.lightCoords;
            collector.submitCustomGeometry(pose, RenderTypes.text(skin), (matrix, buffer) -> {
                for (int i = 0; i < vertices.length; i += 5)
                    buffer.addVertex(matrix, vertices[i], vertices[i+1], vertices[i+2]).setColor(-1)
                        .setUv(vertices[i+3], vertices[i+4]).setLight(light);
            });
            pose.popPose();
        }
    }

    /** Mirrors vanilla's name tag transform so the logo badge sits just left of the name. */
    public static void badge(AvatarRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        Minecraft mc = Minecraft.getInstance();
        localModels(state, pose, collector);
        if (client == null || state.nameTag == null || state.nameTagAttachment == null || mc.level == null) return;
        Identifier icon = texture(client.cosmetics.badgeTexture(look(mc.level.getEntity(state.id))));
        if (icon == null) return;
        float x0 = -mc.font.width(state.nameTag) / 2f - 11, x1 = x0 + 9, y0 = (state.showExtraEars ? -10 : 0) - .5f, y1 = y0 + 9;
        int light = LightCoordsUtil.lightCoordsWithEmission(state.lightCoords, 2);
        Vec3 at = state.nameTagAttachment;
        pose.pushPose();
        if (state.scoreText != null) pose.translate(0, 9 * 1.15f * .025f, 0);
        pose.translate(at.x, at.y + .5, at.z);
        Compat.face(pose, camera.orientation);
        pose.scale(.025f, -.025f, .025f);
        collector.submitCustomGeometry(pose, RenderTypes.text(icon), (matrix, buffer) -> {
            buffer.addVertex(matrix, x0, y0, 0).setColor(-1).setUv(0, 0).setLight(light);
            buffer.addVertex(matrix, x0, y1, 0).setColor(-1).setUv(0, 1).setLight(light);
            buffer.addVertex(matrix, x1, y1, 0).setColor(-1).setUv(1, 1).setLight(light);
            buffer.addVertex(matrix, x1, y0, 0).setColor(-1).setUv(1, 0).setLight(light);
        });
        pose.popPose();
    }
    public static float zoomFactor() {
        if (client == null) return 1;
        return client.zoomFactor(zooming()) / Math.max(0.01f, client.fovFactor());
    }
    private static boolean orbit;
    private static net.minecraft.client.player.LocalPlayer orbitOwner;
    private static net.minecraft.client.CameraType orbitPreviousType;
    private static boolean orbitInterrupted;
    private static float orbitYaw, orbitPitch;
    public static float orbitYaw() { return orbitYaw; }
    public static float orbitPitch() { return orbitPitch; }
    private static final app.cairn.client.CameraModes<net.minecraft.client.CameraType> temporaryCamera = new app.cairn.client.CameraModes<>();
    private static void cameraModes() {
        Minecraft mc = Minecraft.getInstance();
        boolean input = mc.player != null && mc.gui.screen() == null && mc.isWindowActive();
        java.util.function.IntPredicate held = code -> input && key(code);
        boolean free = input && client.enabled(Module.FREELOOK) && held.test(client.keyCode(CairnClient.Bind.FREELOOK));
        if (!orbit && !free && client.perspectivePressed(held.test(client.keyCode(CairnClient.Bind.PERSPECTIVE)))) mc.options.setCameraType(mc.options.getCameraType().cycle());
        boolean snap = !free && client.snaplook(held.test(client.keyCode(CairnClient.Bind.SNAPLOOK)));
        boolean automatic = !free && input && client.autoPerspective(mc.player.isFallFlying());
        if (!orbit) mc.options.setCameraType(temporaryCamera.update(mc.options.getCameraType(), snap, automatic, net.minecraft.client.CameraType.THIRD_PERSON_BACK, net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
    }
    private static void updateOrbit() {
        Minecraft mc = Minecraft.getInstance();
        boolean held = client != null && client.enabled(Module.FREELOOK) && mc.player != null && mc.level != null && mc.gui.screen() == null && mc.isWindowActive() && key(client.keyCode(CairnClient.Bind.FREELOOK));
        if (!held) orbitInterrupted = false;
        if (orbit && (mc.getCameraEntity() != mc.player || mc.player != orbitOwner || mc.options.getCameraType() != net.minecraft.client.CameraType.THIRD_PERSON_BACK)) orbitInterrupted = true;
        if (!held || orbitInterrupted) {
            if (orbit && mc.getCameraEntity() == mc.player && mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(orbitPreviousType);
            orbit = false; orbitOwner = null;
            return;
        }
        if (!orbit) {
            if (mc.getCameraEntity() != mc.player) return;
            orbitYaw = mc.player.getYRot(); orbitPitch = mc.player.getXRot(); orbitOwner = mc.player;
            orbitPreviousType = mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            orbit = true;
        }
    }
    public static void turn(net.minecraft.client.player.LocalPlayer player, double dx, double dy) {
        cameraModes(); updateOrbit();
        if (client != null && client.showing(Module.MOUSE_STROKES)) client.movement(dx, dy);
        if (orbit) { orbitYaw = (orbitYaw + (float) dx * .15f) % 360; orbitPitch = Math.max(-90, Math.min(90, orbitPitch + (float) dy * .15f)); }
        else player.turn(dx, dy);
    }
    public static void layFlat(PoseStack pose) { Compat.face(pose,new org.joml.Quaternionf().rotateX((float)Math.PI/2)); }
    public static boolean hideCrosshair() { return client != null && client.enabled(Module.CROSSHAIR) && client.setting(Module.CROSSHAIR, CairnClient.Setting.CROSS_HIDE_VANILLA) == 1; }
    public void onInitializeClient() {
        if ("false".equals(System.getProperty("cairn.client.enabled"))) return;
        client = new CairnClient(net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir());
        client.manageKeys(InputConstants.KEY_RSHIFT, "Right Shift", InputConstants.KEY_C, "C");
        client.defaultBind(CairnClient.Bind.FREELOOK, InputConstants.KEY_LALT, "Left Alt");
        client.defaultBind(CairnClient.Bind.PERSPECTIVE, InputConstants.KEY_F6, "F6");
        client.defaultBind(CairnClient.Bind.SNAPLOOK, InputConstants.KEY_G, "G");
        client.defaultBind(CairnClient.Bind.RECONNECT, InputConstants.KEY_R, "R");
        boolean maps = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("rexworldmap");
        client.mapSupport(maps);
        if (maps) {
            mapScreen("Open map", "dev.rexsystems.worldmap.client.screen.WorldMapScreen");
            mapScreen("Waypoints", "dev.rexsystems.worldmap.client.screen.WaypointListScreen");
            mapScreen("Map settings", "dev.rexsystems.worldmap.client.screen.SettingsScreen");
        }
    }
    /** RexWorldMap ships inside Cairn Client on the versions it supports; its screens open from the Waypoints page. */
    private static void mapScreen(String label, String type) {
        client.mapActions.put(label, () -> Minecraft.getInstance().execute(() -> {
            try {
                Class<?> mod = Class.forName("dev.rexsystems.worldmap.client.RexWorldMapClient");
                Object instance = mod.getMethod("get").invoke(null);
                Class<?> screen = Class.forName(type);
                for (java.lang.reflect.Constructor<?> constructor : screen.getConstructors()) {
                    if (constructor.getParameterCount() == 2 && constructor.getParameterTypes()[0] == mod) {
                        Minecraft.getInstance().gui.setScreen((Screen) constructor.newInstance(instance, null));
                        return;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException e) { System.err.println("[Cairn Client] Could not open " + label + ": " + e); }
        }));
    }
    /** Key events arrive between ticks, so a quick tap of the menu key is never missed. */
    static boolean key(int code) {
        if (code < 0) return false;
        return CairnClient.mouseCode(code) ? client.mouseHeld(code) : Compat.keyDown(code);
    }
    public static boolean keyPress(int key, int action) {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        if (client != null && action == 1 && key >= 0 && screen == null && mc.player != null && Extras.key(mc, key)) return true;
        if (client != null && action == 1 && key >= 0 && screen == null && client.enabled(Module.STOPWATCH)) {
            if (client.keyCode(CairnClient.Bind.TIMER) == key) { client.timer(false); return true; }
            if (client.keyCode(CairnClient.Bind.TIMER_RESET) == key) { client.timer(true); return true; }
        }
        if (client != null && action == 1 && screen == null && client.toggleShortcut(key)) {
            Module changed = client.lastShortcut();
            if (client.on(changed, Setting.NOTIFY_TOGGLE))
                mc.gui.hud.setOverlayMessage(Component.literal(changed.title + (client.enabled(changed) ? " enabled" : " disabled")), false);
            return true;
        }
        if (client == null || action != 1 || !client.menuKey(key) || !(screen == null || screen instanceof net.minecraft.client.gui.screens.TitleScreen)) return false;
        mc.gui.setScreen(new Menu());
        if (screen != null) client.openModules();
        return true;
    }
    public static boolean scroll(double amount) { return client != null && (Tooltips.scroll(amount) || Extras.scroll(amount) || client.zoomScroll(zooming(), amount)); }
    public static boolean zooming() {
        Minecraft mc = Minecraft.getInstance();
        return client != null && client.enabled(Module.ZOOM) && mc.player != null && mc.gui.screen() == null && key(client.keyCode(CairnClient.Bind.ZOOM));
    }
    private static final String GAME_VERSION = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("minecraft").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    private static final java.util.function.Consumer<String> JOIN = address -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) return;
        net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new net.minecraft.client.gui.screens.TitleScreen(), mc,
            net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address), new net.minecraft.client.multiplayer.ServerData(address, address, net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null);
    };
    public static void tick() {
        if (client != null && (!Minecraft.getInstance().isWindowActive() || Minecraft.getInstance().gui.screen() != null)) client.releaseButtons();
        if (client == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (!client.mapActions.isEmpty()) MapBridge.tick(client);
        if (client.cairnTitle() && mc.gui.screen() != null && mc.gui.screen().getClass() == net.minecraft.client.gui.screens.TitleScreen.class) mc.gui.setScreen(new Title());
        mc.options.smoothCamera = client.smoothCamera(zooming(), mc.options.smoothCamera);
        client.clientTick();
        Extras.tick(mc, GAME_VERSION);
        client.inventoryOpen(mc.gui.screen() != null && !(mc.gui.screen() instanceof Menu) && !(mc.gui.screen() instanceof Title));
        client.cosmetics.account(mc.getUser().getName(), mc.getUser().getProfileId().toString(), mc.getUser().getAccessToken());
        if (mc.level != null && ticks % 20 == 0) for (AbstractClientPlayer player : mc.level.players()) look(player);
        client.cosmetics.tick();
        client.friends.activity(GAME_VERSION, mc.level != null, mc.level == null || mc.getCurrentServer() == null ? null : mc.getCurrentServer().ip);
        // Joining from inside a world would need a disconnect first, so Join is offered from the title screen only.
        client.friends.joinHandler(mc.level == null ? JOIN : null);
        cameraModes();
        updateOrbit();
        if (mc.player == null) { client.leftWorld(); sprint = false; return; }
        client.enteredWorld();
        client.life(mc.player.isDeadOrDying(), (int) Math.floor(mc.player.getX()), (int) Math.floor(mc.player.getY()), (int) Math.floor(mc.player.getZ()));
        boolean down = mc.options.keySprint.isDown();
        if (client.enabled(Module.SPRINT) && mc.gui.screen() == null) {
            if (down && !sprintWasDown) sprint = !sprint;
            if (client.setting(Module.SPRINT, CairnClient.Setting.SPRINT_AUTO) == 1) sprint = true;
            else if (client.setting(Module.SPRINT, CairnClient.Setting.SPRINT_RESET) == 1 && !mc.options.keyUp.isDown()) sprint = false;
            if (sprint && mc.options.keyUp.isDown() && !mc.player.isShiftKeyDown() && !mc.player.isUsingItem() && !mc.player.horizontalCollision && (mc.player.getFoodData().getFoodLevel() > 6 || mc.player.getAbilities().mayfly)) mc.player.setSprinting(true);
        } else sprint = false;
        sprintWasDown = down;
        client.input(mc.options.keyUp.isDown(), mc.options.keyDown.isDown(), mc.options.keyLeft.isDown(), mc.options.keyRight.isDown(), mc.options.keyJump.isDown(), mc.options.keyAttack.isDown(), mc.options.keyUse.isDown());
        if (key(client.keyCode(CairnClient.Bind.RECONNECT))) client.requestReconnect();
        if (client.consumeReconnect() && mc.getCurrentServer() != null) {
            var data = mc.getCurrentServer();
            mc.disconnect(new net.minecraft.client.gui.screens.TitleScreen(), false);
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new net.minecraft.client.gui.screens.TitleScreen(), mc, net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(data.ip), data, false, null);
        }
        if (ticks++ % 5 != 0) return;
        HudTelemetry.update(client, mc);
        if (mc.player != null && mc.level != null) {
            var single = mc.getSingleplayerServer();
            String world = mc.getCurrentServer() != null ? mc.getCurrentServer().ip : single != null ? "singleplayer:" + single.getWorldData().getLevelName() : "singleplayer";
            client.position(world, mc.level.dimension().identifier().toString(), mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot());
        } else client.waypoints.left();
        if (client.showing(Module.BLOCK_INDICATOR)) {
            if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                var block = mc.level.getBlockState(hit.getBlockPos()).getBlock();
                client.blockTarget(new ItemStack(block), block.getName().getString());
            } else client.blockTarget(null, null);
        }
        if (client.showing(Module.REACH)) {
            if (mc.hitResult != null && mc.hitResult.getType() != net.minecraft.world.phys.HitResult.Type.MISS)
                client.reach(mc.player.getEyePosition(1).distanceTo(mc.hitResult.getLocation()));
            else client.reach(-1);
        }
        if (client.showing(Module.FPS)) client.value(Module.FPS, client.fpsLabel(mc.getFps()));
        if (client.showing(Module.COORDINATES)) {
            String biome = client.on(Module.COORDINATES, Setting.SHOW_BIOME)
                ? mc.level.getBiome(mc.player.blockPosition()).unwrapKey().map(k -> k.identifier().getPath().replace('_', ' ')).orElse("Unknown biome") : "";
            client.value(Module.COORDINATES, client.coordinates(mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getDirection().toString(), biome));
        }
        if (client.showing(Module.ITEM_COUNTER)) {
            ItemStack held = mc.player.getMainHandItem();
            int count = 0;
            if (!held.isEmpty()) for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
                ItemStack stack = mc.player.getInventory().getItem(i);
                if (stack.is(held.getItem())) count += stack.getCount();
            }
            client.value(Module.ITEM_COUNTER, held.isEmpty() ? (client.on(Module.ITEM_COUNTER, Setting.HIDE_ZERO) ? "" : "Empty hand")
                    : held.getHoverName().getString() + " x" + count);
        }
        var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        if (client.showing(Module.PING)) client.ping(info == null ? -1 : info.getLatency());
        if (client.showing(Module.SPEED)) client.value(Module.SPEED, Math.round(Math.hypot(mc.player.getX() - mc.player.xo, mc.player.getZ() - mc.player.zo) * 200) / 10.0 + " blocks/s");
        if (client.showing(Module.DIRECTION)) client.value(Module.DIRECTION, mc.player.getDirection().toString().toUpperCase(Locale.ROOT));
        if (client.showing(Module.BIOME)) client.value(Module.BIOME, mc.level.getBiome(mc.player.blockPosition()).unwrapKey().map(key -> key.identifier().getPath().replace('_', ' ')).orElse("Unknown biome"));
        if (client.showing(Module.FOOD)) client.value(Module.FOOD, "Food " + mc.player.getFoodData().getFoodLevel() + " / Sat " + Math.round(mc.player.getFoodData().getSaturationLevel()));
        client.saturation(mc.player.getFoodData().getSaturationLevel());
        client.hearts(mc.player.getHealth(), mc.player.getMaxHealth(), mc.player.getAbsorptionAmount());
        client.armorPoints(mc.player.getArmorValue());
        if (client.showing(Module.INVENTORY)) {
            java.util.List<CairnClient.HudRow> slots = new java.util.ArrayList<CairnClient.HudRow>();
            for (int i = 0; i < 36; i++) { ItemStack item = mc.player.getInventory().getItem(i); slots.add(item.isEmpty() ? null : new CairnClient.HudRow(item.copy(), String.valueOf(item.getCount()))); }
            client.inventory(slots);
        }
        client.attackCooldown(mc.player.getAttackStrengthScale(0));
        if (client.showing(Module.WORLD_TIME)) { long time = (mc.level.getOverworldClockTime() + 6000) % 24000; client.value(Module.WORLD_TIME, time / 1000 + ":" + (time % 1000 * 60 / 1000 < 10 ? "0" : "") + time % 1000 * 60 / 1000); }
        if (client.showing(Module.SERVER)) client.value(Module.SERVER, mc.getCurrentServer() == null ? "Singleplayer" : mc.getCurrentServer().ip);
        if (client.showing(Module.HELD_ITEM)) {
            ItemStack item = mc.player.getMainHandItem();
            String label = item.isEmpty() ? "Empty hand" : item.getHoverName().getString() + (item.isDamageableItem() ? " " + (item.getMaxDamage() - item.getDamageValue()) : " x" + item.getCount());
            client.value(Module.HELD_ITEM, label);
            client.rows(Module.HELD_ITEM, item.isEmpty() ? java.util.List.of() : java.util.List.of(new CairnClient.HudRow(item.copy(), label)));
        }
        ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        client.elytra(chest.isEmpty() || !chest.is(net.minecraft.world.item.Items.ELYTRA) ? -1 : chest.getMaxDamage() - chest.getDamageValue(), mc.player.isFallFlying());
        ItemStack off = mc.player.getOffhandItem(); ItemStack main = mc.player.getMainHandItem();
        int shield = (!off.isEmpty() && off.is(net.minecraft.world.item.Items.SHIELD)) ? off.getMaxDamage() - off.getDamageValue() : ((!main.isEmpty() && main.is(net.minecraft.world.item.Items.SHIELD)) ? main.getMaxDamage() - main.getDamageValue() : -1);
        client.shield(shield);
        int totems = 0; for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) { ItemStack stack = mc.player.getInventory().getItem(i); if (stack.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) totems += stack.getCount(); }
        client.totems(totems);
        if (client.showing(Module.ARMOR)) {
            java.util.List<CairnClient.HudRow> rows = new java.util.ArrayList<>();
            for (int i = 0; i < EQUIPMENT_SLOTS.length; i++) {
                if (!client.on(Module.ARMOR, CairnClient.equipmentSlot(i))) continue;
                ItemStack item = mc.player.getItemBySlot(EQUIPMENT_SLOTS[i]);
                if (item.isEmpty() || (i >= 4 && client.on(Module.ARMOR, Setting.DAMAGEABLE) && !item.isDamageableItem())) continue;
                String name = client.on(Module.ARMOR, Setting.ITEM_NAME) ? item.getHoverName().getString() : "";
                rows.add(client.equipment(item.copy(), name, item.getMaxDamage() - item.getDamageValue(), item.getMaxDamage()));
            }
            client.value(Module.ARMOR, rows.isEmpty() ? "No equipment" : "Armor");
            client.rows(Module.ARMOR, rows);
        }
        if (client.showing(Module.EFFECTS)) {
        java.util.List<CairnClient.HudRow> rows = new java.util.ArrayList<>();
        StringBuilder effects = new StringBuilder();
        for (var effect : mc.player.getActiveEffects()) {
            if (effects.length() > 0) effects.append(" / ");
            effects.append(Component.translatable(effect.getDescriptionId()).getString()).append(" ").append(effect.getDuration() / 20).append("s");
            rows.add(new CairnClient.HudRow(CairnClient.effectIcon(effect.getDescriptionId()), client.effectLabel(Component.translatable(effect.getDescriptionId()).getString(), effect.getAmplifier() + 1, effect.getDuration() < 0 ? -1 : effect.getDuration() / 20)));
        }
        client.value(Module.EFFECTS, effects.isEmpty() ? "No effects" : effects.toString());
        client.rows(Module.EFFECTS, rows);
        }
    }
    public static boolean mouseButton(int button, int action) {
        if (client == null) return false;
        Minecraft mc = Minecraft.getInstance();
        int code = CairnClient.mouseCode(button, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOUSE_BUTTON_RIGHT, InputConstants.MOUSE_BUTTON_MIDDLE);
        if (client.mouseInput(code, action == 1, mc.gui.screen() instanceof Menu)) return true;
        if (action != 1) return false;
        if (CairnClient.mouseCode(code) && (mc.gui.screen() == null || button != InputConstants.MOUSE_BUTTON_LEFT) && keyPress(code, action)) return true;
        click(button);
        return false;
    }
    public static void click(int button) {
        if (client != null && Minecraft.getInstance().gui.screen() == null) client.mouseClick(button, InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOUSE_BUTTON_RIGHT);
    }
    private static final EquipmentSlot[] EQUIPMENT_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    // Before joining a world, item components may not be bound. Use the
    // selected resource pack directly for the menu's examples.
    private static final java.util.Map<String, String> PREVIEW_TEXTURES = java.util.Map.of(
        "sample/helmet", "item/diamond_helmet", "sample/chest", "item/diamond_chestplate",
        "sample/legs", "item/diamond_leggings", "sample/boots", "item/diamond_boots",
        "sample/sword", "item/diamond_sword", "sample/axe", "item/diamond_axe",
        "sample/block", "block/diamond_block");
    private static CairnClient.Canvas canvas(GuiGraphicsExtractor graphics) {
        return new CairnClient.Canvas() {
            public void rect(int x, int y, int width, int height, int color) { graphics.fill(x, y, x + width, y + height, color); }
            public void text(String value, int x, int y, int color) { graphics.text(Minecraft.getInstance().font, CairnFabric.text(value), x, y, color, false); }
            public void textScaled(String value, int x, int y, int color, float scale, boolean shadow) {
                graphics.nextStratum();
                graphics.pose().pushMatrix(); graphics.pose().translate(x, y).scale(scale, scale);
                graphics.text(Minecraft.getInstance().font, CairnFabric.text(value), 0, 0, color, shadow);
                graphics.pose().popMatrix();
                graphics.nextStratum();
            }
            public int textWidth(String value) { return Minecraft.getInstance().font.width(CairnFabric.text(value)); }
            public void portrait(int x, int y, int w, int h) { Compat.portrait(graphics, x, y, w, h); }
            public void icon(Object icon, int x, int y, int size) {
                if (icon instanceof String key && PREVIEW_TEXTURES.containsKey(key)) {
                    Identifier id = Identifier.withDefaultNamespace("textures/" + PREVIEW_TEXTURES.get(key) + ".png");
                    graphics.blit(id, x, y, x + size, y + size, 0f, 1f, 0f, 1f);
                    return;
                }
                if (!(icon instanceof ItemStack item)) { CairnClient.Canvas.super.icon(icon, x, y, size); return; }
                graphics.nextStratum(); graphics.pose().pushMatrix(); graphics.pose().translate(x, y).scale(size / 16f, size / 16f);
                graphics.item(item, 0, 0); graphics.pose().popMatrix(); graphics.nextStratum();
            }
            public void image(String key, int x, int y, int width, int height, float u0, float v0, float u1, float v1) {
                Identifier id = texture(key);
                if (id != null) graphics.blit(id, x, y, x + width, y + height, u0, u1, v0, v1);
            }
            public boolean clip(int x, int y, int w, int h) {
                graphics.enableScissor(x, y, x + w, y + h);
                return true;
            }
            public void endClip() { graphics.disableScissor(); }
            public int guiScale() { return Minecraft.getInstance().getWindow().getGuiScale(); }
            public void glyphs(String key, int textureWidth, int textureHeight, float x, float y, float scale, int[] cells, int count, int color) {
                Identifier id = texture(key);
                if (id == null) return;
                graphics.pose().pushMatrix(); graphics.pose().translate(x, y).scale(scale, scale);
                for (int i = 0, o = 0; i < count; i++, o += 6) Compat.glyph(graphics, id, cells[o], cells[o + 1], cells[o + 2], cells[o + 3], cells[o + 4], cells[o + 5], textureWidth, textureHeight, color);
                graphics.pose().popMatrix();
            }
        };
    }
    public static void hud(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (client != null && mc.player != null && !mc.gui.hud.isHidden()) Extras.overlay(graphics);
        if (client != null && mc.player != null && !mc.gui.hud.isHidden() && !(mc.gui.screen() instanceof Menu)) client.renderHud(canvas(graphics), graphics.guiWidth(), graphics.guiHeight());
    }
    public static net.minecraft.client.gui.components.AbstractWidget titleSwitch(int width, int height) {
        boolean compact = width < 470 && height < 320;
        return new Compat.TitleSwitch(8, height - 40, compact ? 44 : 112) {
            @Override void draw(GuiGraphicsExtractor graphics, boolean active) {
                if (client != null) app.cairn.client.CairnTitle.returnSwitch(client.menuCanvas(canvas(graphics)),
                        getX(), getY(), getWidth(), active);
            }
            private void activate() {
                if (client == null) return;
                if (!client.cairnTitle()) client.toggle(Module.TITLE_TWEAKER);
                Minecraft.getInstance().gui.setScreen(new Title());
            }
            @Override public void onClick(MouseButtonEvent event, boolean twice) { activate(); }
            @Override public boolean keyPressed(KeyEvent event) {
                if (event.key() != InputConstants.KEY_SPACE && event.key() != InputConstants.KEY_RETURN) return false;
                activate();
                return true;
            }
            @Override protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput out) {
                defaultButtonNarrationText(out);
            }
        };
    }
    private static final class Title extends Compat.TitleBase {
        private app.cairn.client.CairnTitle view;
        @Override protected void init() {
            super.init();
            view = new app.cairn.client.CairnTitle();
            view.configure(client, () -> { if (client.cairnTitle()) client.toggle(app.cairn.client.CairnClient.Module.TITLE_TWEAKER); minecraft.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()); });
            nativeAction("menu.singleplayer", "Singleplayer"); nativeAction("menu.multiplayer", "Multiplayer");
            view.add("Cairn Settings", () -> { minecraft.gui.setScreen(new Menu()); client.openModules(); }, true);
            view.add("Cosmetics", () -> { minecraft.gui.setScreen(new Menu()); client.openCosmetics(); }, true);
            view.add("Friends", () -> { minecraft.gui.setScreen(new Menu()); client.openFriends(); }, true);
            nativeAction("menu.options", "Minecraft settings"); nativeAction("menu.quit", "Quit game");
            client.cosmetics.badgeTexture("classic");
        }
        private void nativeAction(String key, String label) {
            for (var child : children()) if (child instanceof net.minecraft.client.gui.components.Button button && button.getMessage().getString().equals(Component.translatable(key).getString()))
                view.add(label, () -> button.onPress(Compat.key(InputConstants.KEY_RETURN)), button.active);
        }
        @Override void draw(GuiGraphicsExtractor graphics, int x, int y) {
            panorama(graphics); view.render(canvas(graphics), width, height, x, y);
        }
        @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) { if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) view.click((int) event.x(), (int) event.y()); return true; }
        @Override public boolean keyPressed(KeyEvent event) {
            if (client.menuKey(event.key())) { minecraft.gui.setScreen(new Menu()); client.openModules(); return true; }
            if (event.key() == InputConstants.KEY_TAB || event.key() == InputConstants.KEY_DOWN || event.key() == InputConstants.KEY_UP) { view.key(false, event.key() == InputConstants.KEY_UP || event.hasShiftDown()); return true; }
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_SPACE) { view.key(true, false); return true; }
            return false;
        }
    }
    private static final class Menu extends Compat.ScreenBase {
        Menu() { super(Component.literal("Cairn Client")); client.enterEditor(); }
        @Override public void tick() { if (client.consumeMenuClose()) onClose(); }
        @Override void draw(GuiGraphicsExtractor graphics, int x, int y) {
            client.renderMenu(canvas(graphics), width, height, x, y);
            Compat.textFocus(this, client.typing());
        }
        @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) { client.mouseDown(width, height, (int) event.x(), (int) event.y()); return true; } return false; }
        @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) { if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) { client.drag(width, height, (int) event.x(), (int) event.y()); return true; } return false; }
        @Override public boolean mouseReleased(MouseButtonEvent event) { client.mouseUp(); return true; }
        @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) { client.wheel(vertical < 0 ? 1 : -1); return true; }
        @Override public boolean keyPressed(KeyEvent event) {
            int key = event.key();
            if (client.bindingModule() && key == InputConstants.KEY_DELETE) { client.clearShortcut(); return true; }
            if (client.binding()) { client.bind(key == InputConstants.KEY_ESCAPE ? -1 : key, InputConstants.getKey(event).getDisplayName().getString()); return true; }
            if (client.menuCloseKey(key, InputConstants.KEY_TAB, InputConstants.KEY_RSHIFT)) { onClose(); return true; }
            if (key == InputConstants.KEY_ESCAPE) { if (!client.escape()) onClose(); return true; }
            if (key == InputConstants.KEY_TAB) { client.tab(); return true; }
            if (client.typing()) {
                if (key == InputConstants.KEY_BACKSPACE) client.backspace();
                else if (key == InputConstants.KEY_RETURN) client.key(0, true);
                return true;
            }
            if (client.editing()) {
                if (key == InputConstants.KEY_G) client.snap();
                else if (key == InputConstants.KEY_H) client.toggleEditorTools();
                else if (key == InputConstants.KEY_RETURN) client.editorSettings();
                else if (key == InputConstants.KEY_EQUALS || key == InputConstants.KEY_ADD) client.editorKey(0, 0, 1);
                else if (key == InputConstants.KEY_MINUS) client.editorKey(0, 0, -1);
                else if (key == InputConstants.KEY_RIGHT) client.editorKey(1, 0, 0);
                else if (key == InputConstants.KEY_LEFT) client.editorKey(-1, 0, 0);
                else if (key == InputConstants.KEY_UP) client.editorKey(0, -1, 0);
                else if (key == InputConstants.KEY_DOWN) client.editorKey(0, 1, 0);
                return true;
            }
            if ((key == InputConstants.KEY_F || key == InputConstants.KEY_K) && event.hasControlDown()) { client.focusSearch(); return true; }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE) { client.key(0, true); return true; }
            if (key == InputConstants.KEY_E) { client.enterEditor(); return true; }
            if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_DOWN) { client.key(1, false); return true; }
            if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_UP) { client.key(-1, false); return true; }
            return super.keyPressed(event);
        }
        @Override public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
            if (client.typing() && event.codepoint() <= Character.MAX_VALUE) { client.type((char) event.codepoint()); return true; }
            return false;
        }
        @Override public void onClose() { minecraft.gui.setScreen(null); }
        @Override public void removed() { Compat.stopText(this); client.leaveEditor(); }
        @Override public boolean isPauseScreen() { return false; }
    }
}
