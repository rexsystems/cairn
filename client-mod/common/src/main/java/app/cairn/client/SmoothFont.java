package app.cairn.client;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Inter (SIL Open Font License) baked into glyph atlases at 1 to 6 window pixels per GUI unit.
 * Text picks the atlas matching its on-screen density, so glyphs land on whole screen pixels
 * and need no texture filtering. Strings with characters the atlas lacks fall back to Minecraft's font.
 */
public final class SmoothFont {
    static final int MAX_SCALE = 6;
    private static final Atlas[] ATLASES = new Atlas[MAX_SCALE + 1];
    private static final Map<String, byte[]> PNGS = new HashMap<String, byte[]>();
    private static final int[] FORMAT = { 0x000000, 0x0000aa, 0x00aa00, 0x00aaaa, 0xaa0000, 0xaa00aa, 0xffaa00, 0xaaaaaa, 0x555555, 0x5555ff, 0x55ff55, 0x55ffff, 0xff5555, 0xff55ff, 0xffff55, 0xffffff };

    private SmoothFont() { }

    static final class Atlas {
        final int scale, width, height, baseline;
        final float[] advance = new float[0x2800];
        final int[] cell = new int[0x2800 * 6];
        final boolean[] has = new boolean[0x2800];
        final String texture;
        Atlas(int scale, int width, int height) { this.scale = scale; this.width = width; this.height = height; this.baseline = 7 * scale; this.texture = "font/inter-" + scale; }
    }

    /** PNG bytes for a "font/inter-N" texture key, read once from the jar. */
    public static synchronized byte[] png(String key) {
        if (PNGS.containsKey(key)) return PNGS.get(key);
        byte[] bytes = null;
        try (InputStream in = SmoothFont.class.getResourceAsStream("/assets/cairn_client/" + key + ".png")) {
            if (in != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                bytes = out.toByteArray();
            }
        } catch (IOException ignored) { }
        PNGS.put(key, bytes);
        return bytes;
    }

    static synchronized Atlas atlas(int scale) {
        scale = Math.max(1, Math.min(MAX_SCALE, scale));
        if (ATLASES[scale] != null) return ATLASES[scale];
        Atlas atlas = null;
        try (InputStream in = SmoothFont.class.getResourceAsStream("/assets/cairn_client/font/inter-" + scale + ".txt")) {
            if (in != null) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                String[] head = reader.readLine().trim().split(" ");
                atlas = new Atlas(Integer.parseInt(head[0]), Integer.parseInt(head[1]), Integer.parseInt(head[2]));
                for (String line; (line = reader.readLine()) != null; ) {
                    if (line.isEmpty() || line.charAt(0) == '#') continue;
                    String[] p = line.split(" ");
                    int code = Integer.parseInt(p[0]);
                    if (code >= atlas.has.length) continue;
                    atlas.has[code] = true;
                    atlas.advance[code] = Float.parseFloat(p[1]);
                    for (int i = 0; i < 6; i++) atlas.cell[code * 6 + i] = Integer.parseInt(p[2 + i]);
                }
            }
        } catch (IOException | RuntimeException e) { System.err.println("[Cairn Client] Could not load the smooth font: " + e); atlas = null; }
        ATLASES[scale] = atlas;
        return atlas;
    }

    /** True when every character, ignoring color codes, has a glyph. */
    static boolean covers(Atlas atlas, String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\u00a7' && i + 1 < text.length()) { i++; continue; }
            if (c >= atlas.has.length || !atlas.has[c]) return false;
        }
        return true;
    }

    /** Width in GUI units at text scale 1, measured on the atlas the text is drawn with. */
    static float width(Atlas atlas, String text) {
        float pen = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\u00a7' && i + 1 < text.length()) { i++; continue; }
            if (c < atlas.has.length && atlas.has[c]) pen += atlas.advance[c];
        }
        return pen / atlas.scale;
    }

    /** A canvas whose text calls use the smooth font; everything else goes straight through. */
    public static CairnClient.Canvas wrap(CairnClient.Canvas to) {
        if (to instanceof Wrapped) return to;
        int gui = to.guiScale();
        if (gui <= 0 || atlas(Math.min(gui, MAX_SCALE)) == null) return to;
        return new Wrapped(to, gui);
    }

    static final class Wrapped implements CairnClient.Canvas {
        private final CairnClient.Canvas to;
        private final int gui;
        Wrapped(CairnClient.Canvas to, int gui) { this.to = to; this.gui = gui; }
        private static int[] cells = new int[64 * 6]; // render thread only, reused across frames
        public void rect(int x, int y, int width, int height, int color) { to.rect(x, y, width, height, color); }
        public void image(String texture, int x, int y, int w, int h, float u0, float v0, float u1, float v1) { to.image(texture, x, y, w, h, u0, v0, u1, v1); }
        public void portrait(int x, int y, int w, int h) { to.portrait(x, y, w, h); }
        public void icon(Object icon, int x, int y, int size) { to.icon(icon, x, y, size); }
        public boolean clip(int x, int y, int w, int h) { return to.clip(x, y, w, h); }
        public void endClip() { to.endClip(); }
        public int guiScale() { return gui; }
        public void glyphs(String texture, int tw, int th, float x, float y, float scale, int[] c, int n, int color) { to.glyphs(texture, tw, th, x, y, scale, c, n, color); }
        public void text(String text, int x, int y, int color) { textScaled(text, x, y, color, 1, false); }
        public void textScaled(String text, int x, int y, int color, float scale, boolean shadow) {
            Atlas atlas = atlas(Math.round(gui * scale));
            if (atlas == null || !covers(atlas, text)) { to.textScaled(text, x, y, color, scale, shadow); return; }
            if ((color >>> 24) == 0) color |= 0xff000000; // Minecraft treats alpha 0 as opaque
            float unit = scale / atlas.scale; // GUI units per atlas pixel
            if (shadow) {
                int dark = (color & 0xff000000) | ((color & 0xfcfcfc) >> 2);
                draw(atlas, text, x + Math.max(1f / gui, .5f * scale), y + Math.max(1f / gui, .5f * scale), unit, dark, true);
            }
            draw(atlas, text, x, y, unit, color, false);
        }
        private void draw(Atlas atlas, String text, float x, float y, float unit, int color, boolean shadow) {
            int n = 0, start = 0;
            float pen = 0;
            int current = color;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\u00a7' && i + 1 < text.length()) {
                    int code = Character.digit(text.charAt(++i), 16);
                    int next = color;
                    if (code >= 0) next = (color & 0xff000000) | (shadow ? (FORMAT[code] & 0xfcfcfc) >> 2 : FORMAT[code]);
                    if (next != current) { flush(atlas, x, y, unit, n, current); n = 0; current = next; }
                    continue;
                }
                int[] cell = atlas.cell;
                int base = c * 6;
                if (cell[base + 2] > 0 && cell[base + 3] > 0) {
                    if ((n + 1) * 6 > cells.length) cells = Arrays.copyOf(cells, cells.length * 2);
                    int o = n * 6;
                    cells[o] = Math.round(pen) + cell[base];
                    cells[o + 1] = atlas.baseline + cell[base + 1];
                    cells[o + 2] = cell[base + 4]; cells[o + 3] = cell[base + 5];
                    cells[o + 4] = cell[base + 2]; cells[o + 5] = cell[base + 3];
                    n++;
                }
                pen += atlas.advance[c];
            }
            flush(atlas, x, y, unit, n, current);
        }
        private void flush(Atlas atlas, float x, float y, float unit, int n, int color) {
            if (n > 0) to.glyphs(atlas.texture, atlas.width, atlas.height, x, y, unit, cells, n, color);
        }
        public int textWidth(String text) {
            Atlas atlas = atlas(gui);
            if (atlas == null || !covers(atlas, text)) return to.textWidth(text);
            return (int) Math.ceil(width(atlas, text));
        }
    }
}
