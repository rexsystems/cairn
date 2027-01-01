package app.cairn.client.mapped;

import app.cairn.client.CairnClient;
import app.cairn.client.CairnClient.Module;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;

public final class CairnFabricMapped implements ClientModInitializer {
    private static CairnClient client;
    public static CairnClient core() { return client; }
    public static boolean orbitActive() { return orbit; }
    private static boolean sprintWasDown, sprint;
    private static int ticks;
    private static final java.util.Map<String, net.minecraft.resources.ResourceLocation> TEXTURES = new java.util.HashMap<String, net.minecraft.resources.ResourceLocation>();
    /** Uploads cosmetics PNGs lazily on the render thread; a broken image is remembered so it isn't decoded every frame. */
    private static net.minecraft.resources.ResourceLocation texture(String key) {
        if ("preview/world".equals(key)) return net.minecraft.resources.ResourceLocation.tryParse("minecraft:textures/gui/title/background/panorama_0.png");
        if (key != null && key.startsWith("effect/")) { String[] parts = key.split("/", 3); return net.minecraft.resources.ResourceLocation.tryParse(parts[1] + ":textures/mob_effect/" + parts[2] + ".png"); }
        if (client == null || key == null) return null;
        if (TEXTURES.containsKey(key)) return TEXTURES.get(key);
        byte[] png = client.cosmetics.texture(key);
        if (png == null) return null;
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse("cairn_client:cosmetics/" + key);
        try {
            com.mojang.blaze3d.platform.NativeImage image = com.mojang.blaze3d.platform.NativeImage.read(new java.io.ByteArrayInputStream(png));
            Minecraft.getInstance().getTextureManager().register(id, new net.minecraft.client.renderer.texture.DynamicTexture(image));
        } catch (java.io.IOException | RuntimeException e) {
            System.err.println("[Cairn Client] Could not upload " + key + ": " + e);
            id = null;
        }
        TEXTURES.put(key, id);
        return id;
    }
    private static app.cairn.client.Cosmetics.Look look(net.minecraft.world.entity.Entity entity) {
        return client == null || !(entity instanceof net.minecraft.client.player.AbstractClientPlayer) ? null : client.cosmetics.look(entity.getUUID().toString());
    }
    public static net.minecraft.resources.ResourceLocation cape(net.minecraft.world.entity.Entity entity) {
        app.cairn.client.Cosmetics.Look look = look(entity);
        return look == null ? null : texture(client.cosmetics.capeTexture(look));
    }
    public static net.minecraft.resources.ResourceLocation badge(net.minecraft.world.entity.Entity entity) {
        app.cairn.client.Cosmetics.Look look = look(entity);
        return look == null ? null : texture(client.cosmetics.badgeTexture(look));
    }
    private static final java.util.Map<String, Component> TEXT_CACHE = new java.util.LinkedHashMap<String, Component>(128, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Component> entry) { return size() > 256; }
    };
    private static Component text(String value) {
        Component component = TEXT_CACHE.get(value);
        if (component == null) { component = new TextComponent(value); TEXT_CACHE.put(value, component); }
        return component;
    }
    public void onInitializeClient() {
        if ("false".equals(System.getProperty("cairn.client.enabled"))) return;
        client = new CairnClient(net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir());
        client.manageKeys(GLFW.GLFW_KEY_RIGHT_SHIFT, "Right Shift", GLFW.GLFW_KEY_C, "C");
    }
    private static boolean key(int code) { return CairnClient.mouseCode(code) ? client.mouseHeld(code) : InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), code); }
    private static boolean zooming() {
        Minecraft mc = Minecraft.getInstance();
        return client != null && mc.player != null && mc.screen == null && key(client.keyCode(CairnClient.Bind.ZOOM));
    }
    public static double zoomFactor() { return client == null ? 1 : client.zoomFactor(zooming()) / Math.max(0.01f, client.fovFactor()); }
    /** Key events arrive between ticks, so a quick tap of the menu key is never missed. */
    public static boolean keyPress(int key, int action) {
        Minecraft mc = Minecraft.getInstance();
        if (client == null || action != 1 || !client.menuKey(key) || !(mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen)) return false;
        mc.setScreen(new Menu());
        return true;
    }
    public static boolean scroll(double amount) { return client != null && client.zoomScroll(zooming(), amount); }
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
        boolean input = mc.player != null && mc.screen == null && mc.isWindowActive();
        java.util.function.IntPredicate held = code -> input && key(code);
        boolean free = input && client.enabled(Module.FREELOOK) && held.test(client.keyCode(CairnClient.Bind.FREELOOK));
        if (!orbit && !free && client.perspectivePressed(held.test(client.keyCode(CairnClient.Bind.PERSPECTIVE)))) mc.options.setCameraType(mc.options.getCameraType().cycle());
        boolean snap = !free && client.snaplook(held.test(client.keyCode(CairnClient.Bind.SNAPLOOK)));
        boolean automatic = !free && input && client.autoPerspective(mc.player.isFallFlying());
        if (!orbit) mc.options.setCameraType(temporaryCamera.update(mc.options.getCameraType(), snap, automatic, net.minecraft.client.CameraType.THIRD_PERSON_BACK, net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
    }
    private static void updateOrbit() {
        Minecraft mc = Minecraft.getInstance();
        boolean held = client != null && client.enabled(Module.FREELOOK) && mc.player != null && mc.level != null && mc.screen == null && mc.isWindowActive() && key(client.keyCode(CairnClient.Bind.FREELOOK));
        if (!held) orbitInterrupted = false;
        if (orbit && (mc.getCameraEntity() != mc.player || mc.player != orbitOwner || mc.options.getCameraType() != net.minecraft.client.CameraType.THIRD_PERSON_BACK)) orbitInterrupted = true;
        if (!held || orbitInterrupted) {
            if (orbit && mc.getCameraEntity() == mc.player && mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(orbitPreviousType);
            orbit = false; orbitOwner = null;
            return;
        }
        if (!orbit) {
            if (mc.getCameraEntity() != mc.player) return;
            orbitYaw = mc.player.yRot; orbitPitch = mc.player.xRot; orbitOwner = mc.player;
            orbitPreviousType = mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            orbit = true;
        }
    }
    public static void turn(net.minecraft.client.player.LocalPlayer player, double dx, double dy) {
        cameraModes(); updateOrbit();
        if (orbit) { orbitYaw = (orbitYaw + (float) dx * .15f) % 360; orbitPitch = Math.max(-90, Math.min(90, orbitPitch + (float) dy * .15f)); }
        else player.turn(dx, dy);
    }
    public static boolean hideCrosshair() { return client != null && client.enabled(Module.CROSSHAIR) && client.setting(Module.CROSSHAIR, CairnClient.Setting.CROSS_HIDE_VANILLA) == 1; }
    private static void input() {
        Minecraft mc = Minecraft.getInstance();
        client.input(mc.options.keyUp.isDown(), mc.options.keyDown.isDown(), mc.options.keyLeft.isDown(), mc.options.keyRight.isDown(), mc.options.keyJump.isDown(), mc.mouseHandler.isLeftPressed(), mc.mouseHandler.isRightPressed());
    }
    private static final String GAME_VERSION = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("minecraft").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    public static void tick() {
        if (client != null && (!Minecraft.getInstance().isWindowActive() || Minecraft.getInstance().screen != null)) client.releaseButtons();
        if (client == null) return;
        Minecraft mc = Minecraft.getInstance();
        mc.options.smoothCamera = client.smoothCamera(zooming(), mc.options.smoothCamera);
        if (client.cairnTitle() && mc.screen != null && mc.screen.getClass() == net.minecraft.client.gui.screens.TitleScreen.class) mc.setScreen(new Title());
        client.clientTick();
        client.inventoryOpen(mc.screen != null && !(mc.screen instanceof Menu) && !(mc.screen instanceof Title));
        client.cosmetics.account(mc.getUser().getName(), mc.getUser().getUuid(), mc.getUser().getAccessToken());
        if (mc.level != null && ticks % 20 == 0) for (net.minecraft.client.player.AbstractClientPlayer player : mc.level.players()) look(player);
        client.cosmetics.tick();
        client.friends.activity(GAME_VERSION, mc.level != null, mc.level == null || mc.getCurrentServer() == null ? null : mc.getCurrentServer().ip);
        if (mc.player != null && mc.level != null) {
            if (ticks % 5 == 0) {
                String world = mc.getCurrentServer() != null ? mc.getCurrentServer().ip : mc.getSingleplayerServer() != null ? "singleplayer:" + mc.getSingleplayerServer().getWorldData().getLevelName() : "singleplayer";
                client.position(world, String.valueOf(mc.level.dimension()), mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.yRot);
            }
        } else client.waypoints.left();
        client.friends.joinHandler(mc.level == null ? address -> {
            if (mc.level == null) mc.setScreen(new net.minecraft.client.gui.screens.ConnectScreen(new net.minecraft.client.gui.screens.TitleScreen(), mc,
                new net.minecraft.client.multiplayer.ServerData(address, address, false)));
        } : null);
        cameraModes();
        updateOrbit();
        if (mc.player == null) { client.leftWorld(); sprint = false; return; }
        client.life(mc.player.isDeadOrDying(), (int) Math.floor(mc.player.getX()), (int) Math.floor(mc.player.getY()), (int) Math.floor(mc.player.getZ()));
        boolean down = mc.options.keySprint.isDown();
        if (client.enabled(Module.SPRINT) && mc.screen == null) {
            if (down && !sprintWasDown) sprint = !sprint;
            if (client.setting(Module.SPRINT, CairnClient.Setting.SPRINT_AUTO) == 1) sprint = true;
            else if (client.setting(Module.SPRINT, CairnClient.Setting.SPRINT_RESET) == 1 && !mc.options.keyUp.isDown()) sprint = false;
            if (sprint && mc.options.keyUp.isDown() && !mc.player.isShiftKeyDown() && !mc.player.isUsingItem() && !mc.player.horizontalCollision && (mc.player.getFoodData().getFoodLevel() > 6 || mc.player.abilities.mayfly)) mc.player.setSprinting(true);
        } else sprint = false;
        sprintWasDown = down;
        input();
        if (ticks++ % 5 != 0) return;
        HudTelemetry.update(client, mc);
        if (client.enabled(Module.BLOCK_INDICATOR)) {
            if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                net.minecraft.world.level.block.Block block = mc.level.getBlockState(((net.minecraft.world.phys.BlockHitResult) mc.hitResult).getBlockPos()).getBlock();
                client.blockTarget(new ItemStack(block), block.getName().getString());
            } else client.blockTarget(null, null);
        }
        if (client.enabled(Module.REACH)) {
            if (mc.hitResult != null && mc.hitResult.getType() != net.minecraft.world.phys.HitResult.Type.MISS)
                client.reach(mc.player.getEyePosition(1).distanceTo(mc.hitResult.getLocation()));
            else client.reach(-1);
        }
        // 1.16 keeps the frame counter private; its debug string starts with the same number.
        if (client.enabled(Module.FPS)) client.value(Module.FPS, mc.fpsString.split(" ", 2)[0] + " FPS");
        if (client.enabled(Module.COORDINATES)) client.value(Module.COORDINATES, "XYZ " + (int) Math.floor(mc.player.getX()) + " " + (int) Math.floor(mc.player.getY()) + " " + (int) Math.floor(mc.player.getZ()));
        net.minecraft.client.multiplayer.PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        if (client.enabled(Module.PING)) client.value(Module.PING, info == null ? "Local world" : info.getLatency() + " ms");
        if (client.enabled(Module.SPEED)) client.value(Module.SPEED, Math.round(Math.hypot(mc.player.getX() - mc.player.xo, mc.player.getZ() - mc.player.zo) * 200) / 10.0 + " blocks/s");
        if (client.enabled(Module.DIRECTION)) client.value(Module.DIRECTION, mc.player.getDirection().toString().toUpperCase(Locale.ROOT));
        if (client.enabled(Module.BIOME)) client.value(Module.BIOME, biome(mc));
        if (client.enabled(Module.FOOD)) client.value(Module.FOOD, "Food " + mc.player.getFoodData().getFoodLevel() + " / Sat " + Math.round(mc.player.getFoodData().getSaturationLevel()));
        client.saturation(mc.player.getFoodData().getSaturationLevel());
        client.hearts(mc.player.getHealth(), mc.player.getMaxHealth(), mc.player.getAbsorptionAmount());
        client.armorPoints(mc.player.getArmorValue());
        if (client.enabled(Module.INVENTORY)) {
            java.util.List<CairnClient.HudRow> slots = new java.util.ArrayList<CairnClient.HudRow>();
            for (int i = 0; i < 36; i++) { ItemStack item = mc.player.inventory.getItem(i); slots.add(item.isEmpty() ? null : new CairnClient.HudRow(item.copy(), String.valueOf(item.getCount()))); }
            client.inventory(slots);
        }
        if (client.enabled(Module.WORLD_TIME)) { long time = (mc.level.getDayTime() + 6000) % 24000; client.value(Module.WORLD_TIME, time / 1000 + ":" + (time % 1000 * 60 / 1000 < 10 ? "0" : "") + time % 1000 * 60 / 1000); }
        if (client.enabled(Module.SERVER)) client.value(Module.SERVER, mc.getCurrentServer() == null ? "Singleplayer" : mc.getCurrentServer().ip);
        if (client.enabled(Module.HELD_ITEM)) {
            ItemStack item = mc.player.getMainHandItem();
            client.value(Module.HELD_ITEM, item.isEmpty() ? "Empty hand" : item.getHoverName().getString() + (item.isDamageableItem() ? " " + (item.getMaxDamage() - item.getDamageValue()) : " x" + item.getCount()));
        }
        if (client.enabled(Module.ARMOR)) {
            java.util.List<CairnClient.HudRow> rows = new java.util.ArrayList<CairnClient.HudRow>();
            StringBuilder armor = new StringBuilder("Armor");
            for (EquipmentSlot slot : new EquipmentSlot[] { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET }) {
                ItemStack item = mc.player.getItemBySlot(slot);
                if (!item.isEmpty()) { armor.append(" ").append(item.getMaxDamage() - item.getDamageValue()); rows.add(new CairnClient.HudRow(item.copy(), String.valueOf(item.getMaxDamage() - item.getDamageValue()))); }
            }
            client.value(Module.ARMOR, armor.toString());
            client.rows(Module.ARMOR, rows);
        }
        if (client.enabled(Module.EFFECTS)) {
            java.util.List<CairnClient.HudRow> rows = new java.util.ArrayList<CairnClient.HudRow>();
            StringBuilder effects = new StringBuilder();
            for (net.minecraft.world.effect.MobEffectInstance effect : mc.player.getActiveEffects()) {
                if (effects.length() > 0) effects.append(" / ");
                effects.append(I18n.get(effect.getDescriptionId())).append(" ").append(effect.getDuration() / 20).append("s");
                rows.add(new CairnClient.HudRow(CairnClient.effectIcon(effect.getDescriptionId()), I18n.get(effect.getDescriptionId()) + " " + (effect.getAmplifier() + 1) + " / " + effect.getDuration() / 20 + "s"));
            }
            client.value(Module.EFFECTS, effects.length() == 0 ? "No effects" : effects.toString());
            client.rows(Module.EFFECTS, rows);
        }
    }
    private static String biome(Minecraft mc) {
        ResourceLocation key = mc.level.registryAccess().registryOrThrow(Registry.BIOME_REGISTRY).getKey(mc.level.getBiome(mc.player.blockPosition()));
        return key == null ? "Unknown biome" : key.getPath().replace('_', ' ');
    }
    public static boolean mouseButton(int button, int action) {
        if (client == null) return false;
        Minecraft mc = Minecraft.getInstance();
        int code = CairnClient.mouseCode(button, 0, 1, 2);
        if (client.mouseInput(code, action == 1, mc.screen instanceof Menu)) return true;
        if (action != 1) return false;
        if (CairnClient.mouseCode(code) && (mc.screen == null || button != 0) && keyPress(code, action)) return true;
        click(button);
        return false;
    }
    public static void click(int button) {
        if (client != null && Minecraft.getInstance().screen == null && (button == 0 || button == 1)) client.click(button == 1);
    }
    private static CairnClient.Canvas canvas(PoseStack pose) {
        return new CairnClient.Canvas() {
            public void rect(int x, int y, int width, int height, int color) { GuiComponent.fill(pose, x, y, x + width, y + height, color); }
            public void text(String value, int x, int y, int color) { Minecraft.getInstance().font.draw(pose, CairnFabricMapped.text(value), x, y, color); }
            public void textScaled(String value, int x, int y, int color, float scale, boolean shadow) {
                pose.pushPose(); pose.translate(x, y, 0); pose.scale(scale, scale, 1);
                if (shadow) Minecraft.getInstance().font.drawShadow(pose, CairnFabricMapped.text(value), 0, 0, color);
                else Minecraft.getInstance().font.draw(pose, CairnFabricMapped.text(value), 0, 0, color);
                pose.popPose();
            }
            public int textWidth(String value) { return Minecraft.getInstance().font.width(CairnFabricMapped.text(value)); }
            public void icon(Object icon, int x, int y, int size) {
                if (!(icon instanceof ItemStack)) { CairnClient.Canvas.super.icon(icon, x, y, size); return; }
                com.mojang.blaze3d.systems.RenderSystem.pushMatrix(); com.mojang.blaze3d.systems.RenderSystem.translatef(x, y, 0); com.mojang.blaze3d.systems.RenderSystem.scalef(size / 16f, size / 16f, 1);
                Minecraft.getInstance().getItemRenderer().renderAndDecorateItem((ItemStack) icon, 0, 0);
                com.mojang.blaze3d.systems.RenderSystem.popMatrix();
            }
            public void image(String key, int x, int y, int width, int height, float u0, float v0, float u1, float v1) {
                net.minecraft.resources.ResourceLocation id = texture(key);
                // This blit takes whole texels, so normalized UVs become a virtual texture size.
                int textureWidth = Math.round(width / (u1 - u0)), textureHeight = Math.round(height / (v1 - v0));
                if (id == null) return;
                Minecraft.getInstance().getTextureManager().bind(id);
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                GuiComponent.blit(pose, x, y, width, height, u0 * textureWidth, v0 * textureHeight, width, height, textureWidth, textureHeight);
            }
            public int guiScale() { return (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale()); }
            public void glyphs(String key, int textureWidth, int textureHeight, float x, float y, float scale, int[] cells, int count, int color) {
                net.minecraft.resources.ResourceLocation id = texture(key);
                if (id == null) return;
                Minecraft.getInstance().getTextureManager().bind(id);
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
                com.mojang.blaze3d.systems.RenderSystem.color4f((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f);
                pose.pushPose(); pose.translate(x, y, 0); pose.scale(scale, scale, 1);
                for (int i = 0, o = 0; i < count; i++, o += 6) GuiComponent.blit(pose, cells[o], cells[o + 1], cells[o + 2], cells[o + 3], cells[o + 4], cells[o + 5], textureWidth, textureHeight);
                pose.popPose();
                com.mojang.blaze3d.systems.RenderSystem.color4f(1, 1, 1, 1);
            }
        };
    }
    public static void hud(PoseStack graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (client != null && mc.player != null && !mc.options.hideGui && !(mc.screen instanceof Menu)) {
            if (client.enabled(Module.KEYSTROKES)) input();
            client.renderHud(canvas(graphics), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        }
    }
    private static final class Title extends net.minecraft.client.gui.screens.TitleScreen {
        private app.cairn.client.CairnTitle view;
        private final net.minecraft.client.renderer.PanoramaRenderer panorama = new net.minecraft.client.renderer.PanoramaRenderer(CUBE_MAP);
        @Override protected void init() {
            super.init(); view = new app.cairn.client.CairnTitle(); view.configure(client, () -> { if (client.cairnTitle()) client.toggle(app.cairn.client.CairnClient.Module.TITLE_TWEAKER); minecraft.setScreen(new net.minecraft.client.gui.screens.TitleScreen()); });
            nativeAction("menu.singleplayer", "Singleplayer"); nativeAction("menu.multiplayer", "Multiplayer");
            view.add("Cairn Settings", () -> { minecraft.setScreen(new Menu()); client.openModules(); }, true);
            view.add("Cosmetics", () -> { minecraft.setScreen(new Menu()); client.openCosmetics(); }, true);
            view.add("Friends", () -> { minecraft.setScreen(new Menu()); client.openFriends(); }, true);
            nativeAction("menu.options", "Minecraft settings"); nativeAction("menu.quit", "Quit game");
            client.cosmetics.badgeTexture("classic");
        }
        private void nativeAction(String key, String label) {
            for (net.minecraft.client.gui.components.events.GuiEventListener child : children()) if (child instanceof net.minecraft.client.gui.components.Button) {
                net.minecraft.client.gui.components.Button button = (net.minecraft.client.gui.components.Button) child;
                if (button.getMessage().getString().equals(I18n.get(key))) view.add(label, button::onPress, button.active);
            }
        }
        @Override public void render(PoseStack graphics, int x, int y, float delta) { panorama.render(delta, 1); view.render(canvas(graphics), width, height, x, y); }
        @Override public boolean mouseClicked(double x, double y, int button) { if (button == 0) view.click((int) x, (int) y); return true; }
        @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
            if (client.menuKey(key)) { minecraft.setScreen(new Menu()); return true; }
            if (key == GLFW.GLFW_KEY_TAB || key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_UP) { view.key(false, key == GLFW.GLFW_KEY_UP || (modifiers & 1) != 0); return true; }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE) { view.key(true, false); return true; }
            return false;
        }
    }
    private static final class Menu extends Screen {
        @Override public void tick() { if (client.consumeMenuClose()) onClose(); }
        Menu() { super(new TextComponent("Cairn Client")); client.enterEditor(); }
        @Override public void render(PoseStack graphics, int x, int y, float delta) { client.renderMenu(canvas(graphics), width, height, x, y); }
        @Override public boolean mouseClicked(double x, double y, int button) { if (button == 0) { client.mouseDown(width, height, (int) x, (int) y); return true; } return false; }
        @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) { if (button == 0) { client.drag(width, height, (int) x, (int) y); return true; } return false; }
        @Override public boolean mouseReleased(double x, double y, int button) { client.mouseUp(); return true; }
        @Override public boolean mouseScrolled(double x, double y, double amount) { client.wheel(amount < 0 ? 1 : -1); return true; }
        @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
            if (client.binding()) { client.bind(key == GLFW.GLFW_KEY_ESCAPE ? -1 : key, InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString()); return true; }
            if (client.menuCloseKey(key, GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_RIGHT_SHIFT)) { onClose(); return true; }
            if (key == GLFW.GLFW_KEY_ESCAPE) { if (!client.escape()) onClose(); return true; }
            if (key == GLFW.GLFW_KEY_TAB) { client.tab(); return true; }
            if (client.typing()) {
                if (key == GLFW.GLFW_KEY_BACKSPACE) client.backspace(); else if (key == GLFW.GLFW_KEY_ENTER) client.key(0, true);
                return true;
            }
            if (client.editing()) {
                if (key == GLFW.GLFW_KEY_G) client.snap();
                else if (key == GLFW.GLFW_KEY_H) client.toggleEditorTools();
                else if (key == GLFW.GLFW_KEY_ENTER) client.editorSettings();
                else if (key == GLFW.GLFW_KEY_EQUAL || key == GLFW.GLFW_KEY_KP_ADD) client.editorKey(0, 0, 1);
                else if (key == GLFW.GLFW_KEY_MINUS) client.editorKey(0, 0, -1);
                else if (key == GLFW.GLFW_KEY_RIGHT) client.editorKey(1, 0, 0);
                else if (key == GLFW.GLFW_KEY_LEFT) client.editorKey(-1, 0, 0);
                else if (key == GLFW.GLFW_KEY_UP) client.editorKey(0, -1, 0);
                else if (key == GLFW.GLFW_KEY_DOWN) client.editorKey(0, 1, 0);
                return true;
            }
            if ((key == GLFW.GLFW_KEY_F || key == GLFW.GLFW_KEY_K) && hasControlDown()) { client.focusSearch(); return true; }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE) { client.key(0, true); return true; }
            if (key == GLFW.GLFW_KEY_E) { client.enterEditor(); return true; }
            if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_DOWN) { client.key(1, false); return true; }
            if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_UP) { client.key(-1, false); return true; }
            return super.keyPressed(key, scanCode, modifiers);
        }
        @Override public boolean charTyped(char character, int modifiers) { if (client.typing()) { client.type(character); return true; } return false; }
        @Override public void onClose() { minecraft.setScreen(null); }
        @Override public void removed() { client.leaveEditor(); }
        @Override public boolean isPauseScreen() { return false; }
    }
}
