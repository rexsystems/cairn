package app.cairn.client.modern;

import app.cairn.client.CairnClient;
import app.cairn.client.CairnClient.Bind;
import app.cairn.client.CairnClient.Module;
import app.cairn.client.CairnClient.Setting;
import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.CairnFabric.core;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.phys.Vec3;

public final class Extras {
    private static Vec3 source;
    private static int clock, hit = -100, jump = -100, timing = -100, distance = -1;
    private static boolean jumping, dead;
    private static Object level;
    private static float currentDistance = 4;
    private static final String[] directions = {"Front", "Front right", "Right", "Behind right", "Behind", "Behind left", "Left", "Front left"};

    public static boolean active(Module m) { return core() != null && core().enabled(m); }
    public static boolean on(Module m, Setting s) { return active(m) && core().on(m, s); }
    public static int get(Module m, Setting s) { return core().setting(m, s); }
    public static void message(String text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.gui.hud.setOverlayMessage(Component.literal(text), false));
    }
    public static void hit(ClientboundDamageEventPacket packet) {
        var mc = Minecraft.getInstance();
        if (core() == null || mc.player == null || mc.player.getId() != packet.entityId()) return;
        hit = clock;
        source = packet.getSource(mc.level).getSourcePosition();
        if (clock - jump <= get(JUMP_RESET, JUMP_WINDOW)) recordJump();
    }
    private static void recordJump() {
        int diff = jump - hit;
        timing = clock;
        core().value(JUMP_RESET, (diff > 0 ? "+" : "") + (on(JUMP_RESET, JUMP_MS) ? diff * 50 + " ms" : diff + (Math.abs(diff) == 1 ? " tick" : " ticks")));
    }
    static void tick(Minecraft mc, String version) {
        clock++;
        if (level != mc.level) {
            level = mc.level;
            source = null; hit = jump = timing = -100; dead = jumping = false;
            WorldBackups.reset();
            ServerFeatures.reset(mc);
        }
        if (clock % 40 == 0) ServerFeatures.presence(mc, version);
        if (mc.player == null) { Voice.tick(mc); return; }
        var player = mc.player;
        if (active(CAMERA)) {
            int target = get(CAMERA, DISTANCE);
            if (distance != target) distance = target;
            currentDistance += (distance / 10f - currentDistance) * (on(CAMERA, EASING) ? get(CAMERA, EASE_RATE) / 100f : 1);
        } else currentDistance = 4;
        boolean down = mc.options.keyJump.isDown();
        if (down && !jumping) {
            jump = clock;
            if (clock - hit <= get(JUMP_RESET, JUMP_WINDOW)) recordJump();
        }
        jumping = down;
        if ((clock - timing) * 50 >= get(JUMP_RESET, HIT_TIME)) core().value(JUMP_RESET, "");
        if (core().showing(DAMAGE_INDICATOR)) {
            String label = "";
            if (source != null && (clock - hit) * 50 < get(DAMAGE_INDICATOR, HIT_TIME)) {
                Vec3 d = source.subtract(player.position());
                if (d.length() <= get(DAMAGE_INDICATOR, HIT_RANGE)) {
                    double yaw = Math.toDegrees(Math.atan2(-d.x, d.z)) - player.getYRot();
                    label = directions[(int)Math.round(yaw / 45) & 7] + " · " + Math.round(d.length()) + " m";
                }
            }
            core().value(DAMAGE_INDICATOR, label);
        }
        if (on(SCREENSHOT, CAPTURE_DEATH) && player.isDeadOrDying() && !dead) Shots.death(mc);
        dead = player.isDeadOrDying();
        WorldBackups.tick(mc);
        ServerFeatures.tick(mc);
        Acoustics.update(mc,clock);
        Voice.tick(mc);
    }
    public static float distance(float vanilla) { return active(CAMERA) ? currentDistance : vanilla; }
    private static void changeDistance(int sign) {
        int before = get(CAMERA, DISTANCE);
        core().setting(CAMERA, DISTANCE, before + sign * get(CAMERA, DIST_STEP));
        if (before != get(CAMERA, DISTANCE)) core().save();
    }
    static boolean scroll(double amount) {
        if (!active(CAMERA) || Minecraft.getInstance().gui.screen() != null || !CairnFabric.key(core().keyCode(Bind.DIST_SCROLL))) return false;
        changeDistance(amount < 0 ? 1 : -1);
        return true;
    }
    private static final Setting[] CAMERA_VALUES={DISTANCE, OFFSET_X, OFFSET_Y, CAMERA_YAW, CAMERA_PITCH};
    private static void preset(Bind action) {
        for (Setting s:CAMERA_VALUES) {
            String name="camera.saved."+s.name();
            if (action==Bind.SAVE_CAMERA) core().setOption(name,Integer.toString(get(CAMERA,s)));
            else {
                int value=s.initial;
                if (action==Bind.LOAD_CAMERA) try { value=Integer.parseInt(core().option(name,"")); } catch(NumberFormatException ignored) {}
                core().setting(CAMERA,s,value);
            }
        }
        if (action!=Bind.SAVE_CAMERA) core().save();
        message(action==Bind.SAVE_CAMERA?"Camera saved":action==Bind.LOAD_CAMERA?"Camera loaded":"Camera reset");
    }
    static boolean key(Minecraft mc, int key) {
        if (active(CAMERA)) for (Bind b:new Bind[]{Bind.SAVE_CAMERA,Bind.LOAD_CAMERA,Bind.RESET_CAMERA})
            if (key==core().keyCode(b)) { preset(b); return true; }
        if (active(ANIMATIONS) && key==core().keyCode(Bind.POTIONS)) {
            core().setting(ANIMATIONS,NO_EFFECT_PARTICLES,on(ANIMATIONS,NO_EFFECT_PARTICLES)?0:1);
            core().save(); return true;
        }
        if (active(TIERS) && key==core().keyCode(Bind.CYCLE_TIER)) { ServerFeatures.cycle(); return true; }
        if (active(CAMERA) && key == core().keyCode(Bind.DIST_UP)) changeDistance(1);
        else if (active(CAMERA) && key == core().keyCode(Bind.DIST_DOWN)) changeDistance(-1);
        else if (active(BACKUPS) && key == core().keyCode(Bind.BACKUP)) WorldBackups.request(mc);
        else if (active(SEARCH_KEYS) && key == core().keyCode(Bind.FIND)) mc.gui.setScreen(new QuickPanel(false));
        else if (active(AUTO_TEXT) && key == core().keyCode(Bind.DRAFTS)) mc.gui.setScreen(new QuickPanel(true));
        else return false;
        return true;
    }
    static void overlay(GuiGraphicsExtractor g) {
        if (on(ANIMATIONS, FLASH) && clock - hit < 12 && Minecraft.getInstance().player.getHealth() <= get(ANIMATIONS, FLASH_HEALTH)) {
            int w = g.guiWidth(), h = g.guiHeight();
            for (int i = 0; i < 12; i++) {
                int alpha = (12 - i) * (12 - (clock - hit)) * get(ANIMATIONS, FLASH_POWER) * 255 / 14400;
                int color = alpha << 24 | get(ANIMATIONS, FLASH_COLOR) & 0xffffff;
                int a = i * 2, b = a + 2;
                g.fill(a, a, w-a, b, color); g.fill(a, h-b, w-a, h-a, color);
                g.fill(a, b, b, h-b, color); g.fill(w-b, b, w-a, h-b, color);
            }
        }
        if (Voice.live()) g.text(Minecraft.getInstance().font,on(VOICE,MIC_TEST)?"Mic test":"Mic active",g.guiWidth()/2-24,8,0xff75e4bd);
        Shots.draw(g);
    }
}
