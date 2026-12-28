package app.cairn.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cairn's main menu over the game's own panorama; vanilla supplies the world, multiplayer, settings and quit actions.
 * Items slide in one after another, hover states ease in and out, and a switch at the bottom left hands the
 * screen back to Minecraft's own main menu (saved, so it stays that way until turned back on in Settings).
 */
public final class CairnTitle {
    private static final class Action {
        final String label; final Runnable run; final boolean enabled;
        int x, y, w, h;
        Action(String label, Runnable run, boolean enabled) { this.label = label; this.run = run; this.enabled = enabled; }
    }
    private final List<Action> actions = new ArrayList<Action>();
    private final Map<String, Float> motion = new HashMap<String, Float>();
    private int focus = -1;
    private long openedAt, lastFrame;
    private float seconds = 1 / 60f;
    private CairnClient client;
    private Runnable classic;
    private int switchX, switchY, switchW, switchH;

    public void add(String label, Runnable run, boolean enabled) { actions.add(new Action(label, run, enabled)); }

    /** Gives the menu the player's look settings and the action that swaps to Minecraft's own main menu. */
    public void configure(CairnClient client, Runnable classicMenu) { this.client = client; this.classic = classicMenu; }

    private float anim(String key, float target, float speed) {
        Float value = motion.get(key);
        float next = value == null ? target : Ui.approach(value, target, speed, seconds);
        motion.put(key, next);
        return next;
    }

    /** Text with a faded colour that never drops below a faint alpha, since old versions show alpha 0 as opaque. */
    private static void text(CairnClient.Canvas canvas, String text, int x, int y, int color, float alpha) {
        canvas.text(text, x, y, Ui.alpha(color, Math.max(.1f, alpha)));
    }

    public void render(CairnClient.Canvas canvas, int width, int height, int mx, int my) {
        if (client != null) canvas = client.menuCanvas(canvas);
        long now = System.nanoTime();
        if (openedAt == 0 || now - lastFrame > 500_000_000L) { openedAt = now; motion.clear(); }
        seconds = lastFrame == 0 ? 1 / 60f : Math.min(.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        boolean animate = client == null || !"false".equals(client.option("ui.animations", "true"));
        float age = animate ? (now - openedAt) / 1e9f : 10;
        if (client != null) { Ui.look(client.option("ui.mode", "Dark"), client.option("ui.style", "Solid")); Ui.theme(client.option("ui.theme", "Ember")); }

        boolean column = width >= 420;
        int w = column ? Math.min(240, width / 3 + 40) : Math.min(230, width - 32);
        int x = column ? Math.max(24, width / 14) : (width - w) / 2;
        // Darken where the menu sits and let the panorama show on the other side.
        if (column) Ui.horizontal(canvas, 0, 0, width, height, 0xe8080a0e, 0x30080a0e);
        else canvas.rect(0, 0, width, height, 0xc0080a0e);
        Ui.gradient(canvas, 0, height - 60, width, 60, 0x00000000, 0x90000000);

        int rows = actions.size();
        int h = Math.max(18, Math.min(26, (height - 150) / Math.max(1, rows) - 4));
        int listH = rows * (h + 4);
        int titleY = column ? Math.max(14, (height - listH) / 2 - 58) : Math.max(10, (height - listH) / 2 - 52);
        int y = titleY + (column ? 58 : 50);

        float intro = Ui.ease(age / .45f);
        int slide = Math.round((1 - intro) * 18);
        Ui.logo(canvas, x - slide, titleY, 24);
        {
            intro = Math.max(.1f, intro);
            canvas.textScaled("Cairn", x + 32 - slide, titleY + 1, Ui.alpha(0xffffffff, intro), 2f, false);
            canvas.text("CLIENT", x + 33 - slide, titleY + 19, Ui.alpha(Ui.accentText | 0xff000000, intro));
        }
        Ui.rounded(canvas, x, titleY + 34, Math.round(36 * intro), 2, 1, Ui.accent);

        for (int i = 0; i < rows; i++) {
            Action action = actions.get(i);
            float t = Ui.ease((age - .08f - i * .05f) / .35f);
            int ax = x - Math.round((1 - t) * 26);
            action.x = ax; action.y = y; action.w = w; action.h = h;
            boolean hover = action.enabled && mx >= ax && mx < ax + w && my >= y && my < y + h;
            float lit = anim("h" + i, hover || focus == i ? 1 : 0, 16);
            boolean quit = action.label.equals("Quit game");
            int base = Ui.alpha(0xff10141b, .55f * t);
            int fill = Ui.mix(base, quit ? 0xd03a1f26 : Ui.alpha(Ui.accentSoft | 0xff000000, .92f), lit);
            CairnMenu.rounded(canvas, ax, y, w, h, 6, fill);
            int bar = Math.round(lit * (h - 10));
            if (bar > 0) Ui.rounded(canvas, ax + 4, y + (h - bar) / 2, 2, bar, 1, quit ? 0xffff7a7a : Ui.accent);
            int tx = ax + 14 + Math.round(lit * 4);
            text(canvas, action.label, tx, y + (h - 8) / 2, !action.enabled ? 0xff7b8494 : lit > .5f ? 0xffffffff : 0xffd7dce4, t);
            if (lit > .1f) text(canvas, ">", ax + w - 16 + Math.round((1 - lit) * -6), y + (h - 8) / 2, Ui.accentText | 0xff000000, lit * t);
            y += h + 4;
        }

        // Switch back to Minecraft's own main menu.
        float foot = Ui.ease((age - .3f) / .4f);
        int sy = height - 24;
        switchX = x; switchY = sy - 4; switchW = 150; switchH = 20;
        boolean overSwitch = classic != null && mx >= switchX && mx < switchX + switchW && my >= switchY && my < switchY + switchH;
        if (classic != null) {
            float knob = anim("classic", 0, 14);
            Ui.toggle(canvas, x, sy, knob, overSwitch);
            text(canvas, "Minecraft menu", x + 30, sy + 2, overSwitch ? 0xffffffff : 0xffaeb5bf, foot);
        }
        String footer = "Right Shift: modules and HUD";
        if (width >= 360) text(canvas, footer, width - canvas.textWidth(footer) - 12, height - 20, 0xff8a93a2, foot);
    }
    public void click(int x, int y) {
        if (classic != null && x >= switchX && x < switchX + switchW && y >= switchY && y < switchY + switchH) { classic.run(); return; }
        for (Action action : actions) if (action.enabled && x >= action.x && x < action.x + action.w && y >= action.y && y < action.y + action.h) { action.run.run(); return; }
    }
    public void key(boolean activate, boolean backwards) {
        if (activate) { if (focus >= 0 && actions.get(focus).enabled) actions.get(focus).run.run(); return; }
        for (int i = 0; i < actions.size(); i++) {
            focus = focus < 0 ? backwards ? actions.size() - 1 : 0 : Math.floorMod(focus + (backwards ? -1 : 1), actions.size());
            if (actions.get(focus).enabled) return;
        }
    }
}
