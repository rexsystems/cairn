package app.cairn.client;

import app.cairn.client.CairnClient.Canvas;

/** Cairn's look: one neutral slate palette, a player-chosen accent, soft shadows and eased motion. */
final class Ui {
    private Ui() { }
    static final String[] THEMES = { "Ember", "Ocean", "Moss", "Violet", "Gold", "Rose", "Frost", "Mono" };
    private static final int[] ACCENTS = { 0xffff8968, 0xff3fa7ff, 0xff4fd18b, 0xffa47bff, 0xffffbf47, 0xffff6fa8, 0xff7fe3e8, 0xffe8eaed };

    static int accent = ACCENTS[0], accentSoft, accentText, accentDim;
    static final String[] MODES = { "Dark", "Light" }, STYLES = { "Solid", "Glass" };
    /** Surface tokens follow the chosen mode (dark or light) and style (solid, or glass that lets the game show through). */
    static int TEXT = 0xfff3f5f8, MUTED = 0xffb6bbcb, FAINT = 0xff989eb2;
    static int BG = 0xff14151b, SIDEBAR = 0xff0e0f14, CARD = 0xff202129, CARD_HOVER = 0xff2b2c36, RAISED = 0xff292d3d, EDGE = 0xff303443, EDGE_HOVER = 0xff52596d;
    static int INPUT = 0xff10121b, BACKDROP_TOP = 0xd0070a0f, BACKDROP_BOTTOM = 0xb0050608;
    static final int GOOD = 0xff4fd18b, WARN = 0xfff2bc71, BAD = 0xffff7a7a;
    static boolean light, glass;
    private static String lookKey = "";

    static void look(String mode, String style) {
        String key = mode + "/" + style;
        if (key.equals(lookKey)) return;
        lookKey = key;
        light = "Light".equalsIgnoreCase(mode);
        glass = "Glass".equalsIgnoreCase(style);
        if (light) {
            TEXT = 0xff171b22; MUTED = 0xff545d6b; FAINT = 0xff5d6474;
            BG = 0xfff3f5f8; SIDEBAR = 0xffe7ebf0; CARD = 0xffffffff; CARD_HOVER = 0xffeef1f5; RAISED = 0xffe3e8ee; EDGE = 0xffd3d9e1; EDGE_HOVER = 0xffbac3cf; INPUT = 0xffffffff;
            BACKDROP_TOP = 0x90202630; BACKDROP_BOTTOM = 0x70101418;
        } else {
            TEXT = 0xfff3f5f8; MUTED = 0xffb6bbcb; FAINT = 0xff989eb2;
            BG = 0xff14151b; SIDEBAR = 0xff0e0f14; CARD = 0xff202129; CARD_HOVER = 0xff2b2c36; RAISED = 0xff292d3d; EDGE = 0xff303443; EDGE_HOVER = 0xff52596d; INPUT = 0xff10121b;
            BACKDROP_TOP = 0xd0070a0f; BACKDROP_BOTTOM = 0xb0050608;
        }
        if (glass) {
            // Translucent layers instead of a blur: cheap on every version and still readable.
            BG = alpha(BG, light ? .88f : .84f); SIDEBAR = alpha(SIDEBAR, light ? .5f : .45f);
            CARD = alpha(CARD, light ? .84f : .78f); CARD_HOVER = alpha(CARD_HOVER, .86f); RAISED = alpha(RAISED, .82f); INPUT = alpha(INPUT, .8f);
            BACKDROP_TOP = alpha(BACKDROP_TOP, .35f); BACKDROP_BOTTOM = alpha(BACKDROP_BOTTOM, .3f);
        }
    }

    static void theme(String name) {
        accent = accentOf(name);
        if (name.length() == 7 && name.charAt(0) == '#') {
            try { accent = 0xff000000 | Integer.parseInt(name.substring(1), 16); }
            catch (NumberFormatException ignored) { accent = ACCENTS[0]; }
        }
        int base = CARD | 0xff000000;
        accentSoft = mix(base, accent, light ? .16f : .22f);
        accentDim = mix(base, accent, .55f);
        accentText = light ? mix(accent, 0xff000000, lightText(accent) ? .15f : .5f) : mix(accent, 0xffffffff, lightText(accent) ? .65f : .35f);
    }
    static int accentOf(String name) {
        for (int i = 0; i < THEMES.length; i++) if (THEMES[i].equalsIgnoreCase(name)) return ACCENTS[i];
        return ACCENTS[0];
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int aa = a >>> 24, ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
        int ba = b >>> 24, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return Math.round(aa + (ba - aa) * t) << 24 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
    }
    static int alpha(int color, float factor) { return Math.round((color >>> 24) * Math.max(0, Math.min(1, factor))) << 24 | color & 0xffffff; }
    static float ease(float t) { t = Math.max(0, Math.min(1, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }
    /** Moves value toward target at a frame-rate independent pace. */
    static float approach(float value, float target, float perSecond, float seconds) {
        float step = 1 - (float) Math.exp(-perSecond * seconds);
        return Math.abs(target - value) < .01f ? target : value + (target - value) * step;
    }

    static void rounded(Canvas canvas, int x, int y, int w, int h, int radius, int color) { CairnMenu.rounded(canvas, x, y, w, h, radius, color); }
    // The atlas stores transparent circles at native framebuffer density. Each
    // corner uses its own quadrant so translucent surfaces never overdraw a seam.
    private static final int[] U = new int[97], V = new int[97];
    private static final int[] QUADS = new int[24]; // reused on the render thread
    static {
        int u = 0, v = 0;
        for (int r = 1; r < U.length; r++) {
            if (u + r * 2 > 2048) { u = 0; v += (r - 1) * 2; }
            U[r] = u;
            V[r] = v;
            u += r * 2;
        }
    }

    static void coverage(Canvas canvas, float x, float y, int w, int h, int r, int color) {
        int density = canvas.guiScale();
        int px = Math.min(96, r * density);
        float unit = r / (float) px;
        for (int i = 0; i < 4; i++) {
            int o = i * 6, right = i % 2, bottom = i / 2;
            QUADS[o] = right * Math.round((w - r) / unit);
            QUADS[o + 1] = bottom * Math.round((h - r) / unit);
            QUADS[o + 2] = U[px] + right * px;
            QUADS[o + 3] = V[px] + bottom * px;
            QUADS[o + 4] = QUADS[o + 5] = px;
        }
        canvas.glyphs("font/coverage", 2048, 1024, x, y, unit, QUADS, 4, color);
    }

    static void outlined(Canvas canvas, int x, int y, int w, int h, int radius, int fill, int border) {
        if (w <= 2 || h <= 2) return;
        if ((fill >>> 24) < 255) {
            rounded(canvas, x, y, w, h, radius, fill);
            return;
        }
        rounded(canvas, x, y, w, h, radius, border);
        rounded(canvas, x + 1, y + 1, w - 2, h - 2, Math.max(0, radius - 1), fill);
    }
    /** Soft drop shadow built from widening translucent rings. */
    static void shadow(Canvas canvas, int x, int y, int w, int h, int radius, int depth) {
        for (int i = depth; i >= 1; i--) rounded(canvas, x - i, y - i + depth / 2, w + i * 2, h + i * 2, radius + i, (int) (28f / depth * (depth - i + 1) * .45f) << 24);
    }
    /** Vertical gradient in a handful of bands, cheap enough for every frame. */
    static void gradient(Canvas canvas, int x, int y, int w, int h, int top, int bottom) {
        int bands = Math.max(1, Math.min(24, h / 4));
        for (int i = 0; i < bands; i++) {
            int y0 = y + i * h / bands, y1 = y + (i + 1) * h / bands;
            if (y1 > y0) canvas.rect(x, y0, w, y1 - y0, mix(top, bottom, bands == 1 ? 0 : i / (float) (bands - 1)));
        }
    }
    static void horizontal(Canvas canvas, int x, int y, int w, int h, int left, int right) {
        int bands = Math.max(1, Math.min(32, w / 4));
        for (int i = 0; i < bands; i++) {
            int x0 = x + i * w / bands, x1 = x + (i + 1) * w / bands;
            if (x1 > x0) canvas.rect(x0, y, x1 - x0, h, mix(left, right, bands == 1 ? 0 : i / (float) (bands - 1)));
        }
    }
    /** Pill switch; position runs 0 (off) to 1 (on) so callers can animate it. */
    static void toggle(Canvas canvas, int x, int y, float position, boolean hover) {
        int track = mix(hover ? EDGE_HOVER : mix(EDGE, EDGE_HOVER, .5f) | 0xff000000, accent, position);
        rounded(canvas, x, y, 24, 12, 6, track);
        float knob = x + 2 + position * 12;
        if (canvas.guiScale() > 0) coverage(canvas, knob, y + 2, 8, 8, 4, 0xffffffff);
        else rounded(canvas, Math.round(knob), y + 2, 8, 8, 4, 0xffffffff);
    }
    /** Cairn's mark: three stacked stones, the shape of a trail cairn. */
    static void logo(Canvas canvas, int x, int y, int size) {
        int unit = Math.max(1, size / 8);
        rounded(canvas, x + unit, y + unit * 5, unit * 6, unit * 3, unit, accent);
        rounded(canvas, x + unit * 2, y + unit * 2 + unit / 2, unit * 4, unit * 3 - unit / 2, unit, accentText);
        rounded(canvas, x + unit * 3, y, unit * 2, unit * 2 + unit / 2, unit, light ? TEXT : 0xffffffff);
    }
    private static final int[] ICON_SIZES = {12, 14, 16, 19, 22, 24, 28, 32, 36, 38, 42, 44, 48, 57, 64, 66, 72, 76, 88, 96};
    private static final int[][][] SYMBOLS = new int[ICON_SIZES.length][32][];
    private static final int ICON_HEIGHT;
    static {
        int top = 0;
        for (int k = 0; k < ICON_SIZES.length; k++) {
            int size = ICON_SIZES[k];
            for (int i = 0; i < 32; i++)
                SYMBOLS[k][i] = new int[]{0, 0, (i % 8) * size, top + (i / 8) * size, size, size};
            top += size * 4;
        }
        ICON_HEIGHT = top;
    }
    static void symbol(Canvas canvas, int index, int x, int y, int size, int tint) {
        int pixels = size * canvas.guiScale(), k = 0;
        while (k + 1 < ICON_SIZES.length && ICON_SIZES[k] < pixels) k++;
        canvas.glyphs("font/controls", 768, ICON_HEIGHT, x, y, size / (float) ICON_SIZES[k], SYMBOLS[k][index], 1, tint);
    }
    static float typeSize(Canvas canvas, float requested) {
        int density = canvas.guiScale();
        return density < 2 ? requested : Math.round(density * requested) / (float) density;
    }
    static void landscape(Canvas canvas,int w,int h) {
        float aspect=w/(float)h;
        float u=Math.min(1,aspect*9/16),v=Math.min(1,16/(9*aspect));
        float left=(1-u)*.74f, top=(1-v)*.48f;
        canvas.image("font/summit",0,0,w,h,left,top,left+u,top+v);
    }
    static int onAccent() { return lightText(accent) ? 0xffffffff : 0xff10111a; }
    private static boolean lightText(int color) {
        return ((color>>16&255)*299+(color>>8&255)*587+(color&255)*114)<125000;
    }
    static String fit(Canvas canvas, String text, int width) {
        if (text == null) return "";
        if (width <= 0) return "";
        if (canvas.textWidth(text) <= width) return text;
        String dots = "...";
        int end = text.length();
        while (end > 0 && canvas.textWidth(text.substring(0, end) + dots) > width) end--;
        return end <= 0 ? "" : text.substring(0, end) + dots;
    }
}
