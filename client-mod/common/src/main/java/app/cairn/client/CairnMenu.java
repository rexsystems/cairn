package app.cairn.client;

import java.util.*;
import app.cairn.client.CairnClient.Module;
import app.cairn.client.CairnClient.Setting;
import app.cairn.client.CairnClient.Canvas;
import app.cairn.client.CairnClient.Bind;
import static app.cairn.client.CairnClient.*;

final class CairnMenu {
    private static int ACCENT = 0xffff858c, PRIMARY = 0xffbf303d;
    private static int TEXT = Ui.TEXT, MUTED = Ui.MUTED, PANEL = Ui.BG, SURFACE = Ui.RAISED, EDGE = Ui.EDGE;
    private static int SOFT = 0xff3c4835, QUIET = 0xff303a2d;
    private static final String[] CATEGORIES = { "All", "HUD", "Controls", "Visuals", "Enabled" };
    static final String[] PAGES = { "modules", "cosmetics", "friends", "waypoints", "cloud", "prefs" };
    private static final String[] PAGE_LABELS = { "Modules", "Cosmetics", "Friends", "Waypoints", "Cloud", "Settings" };
    private String pageName = "modules";
    private long lastFrame, openedAt, viewChangedAt;
    private String lastView;
    /** Draws through another canvas with faded colours and a sideways offset, for page transitions. */
    private static final class Fade implements Canvas {
        private final Canvas to; private final float alpha; private final int dx;
        Fade(Canvas to, float alpha, int dx) { this.to = to; this.alpha = alpha; this.dx = dx; }
        public boolean clip(int x, int y, int w, int h) { return to.clip(x, y, w, h); }
        public void endClip() { to.endClip(); }
        public int guiScale() { return to.guiScale(); }
        public void glyphs(String key,int w,int h,float x,float y,float scale,int[] cells,int count,int color) {
            to.glyphs(key,w,h,x+dx,y,scale,cells,count,fade(color));
        }
        private int fade(int color) { return Ui.alpha(color, alpha); }
        public void rect(int x, int y, int w, int h, int color) { to.rect(x + dx, y, w, h, fade(color)); }
        // Text never goes below a faint alpha: old versions draw alpha 0 as fully opaque.
        private int fadeText(int color) { return Ui.alpha(color, Math.max(.1f, alpha)); }
        public void text(String text, int x, int y, int color) { to.text(text, x + dx, y, fadeText(color)); }
        public void textScaled(String text, int x, int y, int color, float scale, boolean shadow) { to.textScaled(text, x + dx, y, fadeText(color), scale, shadow); }
        public int textWidth(String text) { return to.textWidth(text); }
        public void image(String texture, int x, int y, int w, int h, float u0, float v0, float u1, float v1) { if (alpha >= .5f) to.image(texture, x + dx, y, w, h, u0, v0, u1, v1); }
        public void icon(Object icon, int x, int y, int size) { if (alpha >= .5f) to.icon(icon, x + dx, y, size); }
    }
    private float scrollRows;
    private boolean animations;
    private float navY = -1, openProgress;
    private final Map<String, Float> motion = new HashMap<String, Float>();
    private int waypointsScroll;
    private final CairnClient client;
    private final List<Control> controls = new ArrayList<Control>();
    private final List<Module> modules = new ArrayList<Module>();
    private String query = "", category = "All", hex = "";
    private boolean searchFocus, hexFocus, hexSelected, details, cosmetics, friends, friendFocus, friendSettings;
    private String friendField = "";
    private int friendsScroll;
    private Setting colorSetting;
    private boolean accentPicker;
    private int pickerLeft, pickerTop, pickerWidth, pickerHeight;
    private Canvas previewCanvas;
    private boolean picking() { return accentPicker || colorSetting != null; }
    private void dismissPicker() {
        colorSetting = null; accentPicker = hexFocus = hexSelected = false;
        colorError = null; focus = -1; colorDrag = 0;
        controls.clear(); colorControls.clear();
    }
    private void pickAccent() {
        accentPicker = true;
        draftAlpha = 100;
        setDraft(Ui.accent);
        brightnessAxis = false;
        focus = 0;
    }
    private String colorError;
    private int listScroll, settingsScroll, cosmeticsScroll, focus = -1, mouseX, listCapacity = 1, listColumns = 1;
    private String cacheKey;
    private Slider activeSlider;
    private boolean sliderChanged;
    private float hue, saturation, brightness;
    private int draftRgb, draftAlpha = 100, colorDrag, colorX, colorY, colorWidth, colorHeight;
    private boolean brightnessAxis;
    private final Map<Integer, Integer> colorControls = new HashMap<Integer, Integer>();
    private static final class Slider {
        final Module module; final Setting setting;
        int x, width;
        Slider(Module module, Setting setting, int x, int width) { this.module = module; this.setting = setting; this.x = x; this.width = width; }
    }
    private static final class Control {
        final int x, y, w, h;
        final Runnable action;
        final Slider slider;
        Control(int x, int y, int w, int h, Runnable action) { this(x, y, w, h, action, null); }
        Control(int x, int y, int w, int h, Runnable action, Slider slider) { this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; this.slider = slider; }
    }
    CairnMenu(CairnClient client) {
        this.client = client;
        // Reopening the menu lands on the page the player last used.
        String page = client.option("menu.page", "modules");
        pageName = Arrays.asList(PAGES).contains(page) ? page : "modules";
        cosmetics = page.equals("cosmetics");
        friends = page.equals("friends");
    }
    private boolean waypointFocus;
    private String waypointField = "";
    boolean typing() { return searchFocus || hexFocus || friendFocus || waypointFocus; }
    String query() { return query; }
    void focusSearch() { if (picking()) return; searchFocus = true; hexFocus = friendFocus = waypointFocus = false; details = false; colorSetting = null; }
    void blur() { mouseUp(); searchFocus = hexFocus = friendFocus = waypointFocus = false; }
    void type(char c) {
        if (waypointFocus) { if (c >= 32 && c != 127 && waypointField.length() < 32) waypointField += c; return; }
        if (friendFocus) {
            if ((Character.isLetterOrDigit(c) && c < 128 || c == '_' || c == '-') && friendField.length() < 36) friendField += c;
            return;
        }
        if (hexFocus && Character.digit(c, 16) >= 0) {
            if (hexSelected) { hex = ""; hexSelected = false; }
            if (hex.length() < (accentPicker ? 6 : 8)) hex += Character.toUpperCase(c);
            readHex();
            colorError = null;
        }
        else if (searchFocus && c >= 32 && c != 127 && query.length() < 64) { query += c; listScroll = 0; }
    }
    void backspace() {
        if (waypointFocus) { if (!waypointField.isEmpty()) waypointField = waypointField.substring(0, waypointField.length() - 1); return; }
        if (friendFocus) { if (!friendField.isEmpty()) friendField = friendField.substring(0, friendField.length() - 1); return; }
        if (hexFocus && hexSelected) { hex = ""; hexSelected = false; }
        else if (hexFocus && !hex.isEmpty()) hex = hex.substring(0, hex.length() - 1);
        else if (searchFocus && !query.isEmpty()) { query = query.substring(0, query.length() - 1); listScroll = 0; }
        if (hexFocus) readHex();
    }
    boolean escape() {
        mouseUp();
        if (picking()) { dismissPicker(); return true; }
        if (typing()) { blur(); return true; }
        if (details) { details = false; settingsScroll = 0; return true; }
        if (!pageName.equals("modules")) { page("modules"); return true; }
        return false;
    }
    private void page(String name) {
        pageName = name;
        cosmetics = name.equals("cosmetics"); friends = name.equals("friends");
        if (!name.equals(client.option("menu.page", "modules"))) client.setOption("menu.page", name);
    }
    void openCosmetics() { page("cosmetics"); details = false; colorSetting = null; cosmeticsScroll = 0; blur(); focus = -1; }
    void openFriends() { page("friends"); details = false; colorSetting = null; friendsScroll = 0; blur(); focus = -1; client.friends.wantList(); }
    boolean previewing(Module module) { return details && pageName.equals("modules") && client.selected() == module; }
    void endPreview() { details = false; previewCanvas = null; }
    void openSettings(Module module) { client.select(module); details = true; page("modules"); colorSetting = null; settingsScroll = 0; blur(); focus = -1; }
    List<Module> filtered() {
        String key = query + "|" + category + client.available(Module.MINIMAP);
        if (category.equals("Enabled")) for (Module module : MODULES) key += client.enabled(module) ? "1" : "0";
        if (!key.equals(cacheKey)) {
            modules.clear();
            String q = query.toLowerCase(Locale.ROOT).trim();
            for (Module module : MODULES) {
                if (!client.available(module)) continue;
                if (!category.equals("All") && !(category.equals("Enabled") ? client.enabled(module) : category.equals(module.category))) continue;
                if ((module.title + " " + module.description + " " + module.category).toLowerCase(Locale.ROOT).contains(q)) modules.add(module);
            }
            cacheKey = key;
        }
        return Collections.unmodifiableList(modules);
    }
    void key(int direction, boolean activate) {
        mouseUp();
        if (picking() && colorControls.containsKey(focus)) {
            int kind = colorControls.get(focus);
            if (activate && kind == 1) brightnessAxis = !brightnessAxis;
            else if (direction != 0) {
                if (kind == 1 && brightnessAxis) brightness = Math.max(0, Math.min(1, brightness + direction / 100f));
                else if (kind == 1) saturation = Math.max(0, Math.min(1, saturation + direction / 100f));
                else if (kind == 2) hue = Math.max(0, Math.min(1, hue + direction / 360f));
                else draftAlpha = clamp(draftAlpha + direction, 0, 100);
                syncHex();
            }
            return;
        }
        if (focus >= 0 && focus < controls.size() && controls.get(focus).slider != null) {
            Slider slider = controls.get(focus).slider;
            if (direction != 0) {
                client.setting(slider.module, slider.setting, client.setting(slider.module, slider.setting) + direction * slider.setting.step);
                client.save();
            }
            return;
        }
        if (activate) {
            if (hexFocus) { applyColor(); return; }
            if (friendFocus) { addFriend(); return; }
            if (waypointFocus) { client.waypoints.addHere(waypointField); waypointField = ""; waypointFocus = false; return; }
            if (picking() && focus < 0) { applyColor(); return; }
            if (searchFocus) { searchFocus = false; return; }
            if (focus >= 0 && focus < controls.size()) controls.get(focus).action.run();
            else if (!filtered().isEmpty()) client.toggle(client.selected());
            return;
        }
        blur(); focus = -1;
        List<Module> list = filtered();
        if (list.isEmpty()) return;
        int index = Math.max(0, list.indexOf(client.selected()));
        index = Math.floorMod(index + direction, list.size());
        client.select(list.get(index));
        int row = index / listColumns;
        if (row < listScroll) listScroll = row;
        if (row >= listScroll + listCapacity) listScroll = row - listCapacity + 1;
        settingsScroll = 0;
    }
    void tab() { blur(); if (!controls.isEmpty()) focus = (focus + 1) % controls.size(); }
    void wheel(int amount) {
        mouseUp();
        if (picking()) return;
        if (cosmetics) { cosmeticsScroll = Math.max(0, cosmeticsScroll + amount); return; }
        if (friends) { friendsScroll = Math.max(0, friendsScroll + amount); return; }
        if (pageName.equals("waypoints")) { waypointsScroll = Math.max(0, waypointsScroll + amount); return; }
        if (details) settingsScroll = Math.max(0, settingsScroll + amount);
        else {
            int before = listScroll;
            listScroll = Math.max(0, listScroll + amount);
            scrollRows = Math.max(-2, Math.min(2, scrollRows + listScroll - before));
            focus = -1;
        }
    }
    void mouseDown(int width, int height, int x, int y) {
        mouseUp();
        mouseX = x; lastMouseY = y;
        blur(); focus = -1;
        if (picking() && !over(pickerLeft, pickerTop, pickerWidth, pickerHeight)) { dismissPicker(); return; }
        for (int i = controls.size() - 1; i >= 0; i--) {
            Control control = controls.get(i);
            if (x >= control.x && x < control.x + control.w && y >= control.y && y < control.y + control.h) {
                if (control.slider != null) { activeSlider = control.slider; focus = i; drag(x, y); }
                else { if (colorControls.containsKey(i)) focus = i; control.action.run(); }
                return;
            }
        }
    }
    void drag(int x, int y) {
        if (colorDrag != 0) {
            float horizontal = clamp(x - colorX, 0, colorWidth) / (float) colorWidth;
            if (colorDrag == 1) { saturation = horizontal; brightness = 1 - clamp(y - colorY, 0, colorHeight) / (float) colorHeight; }
            else if (colorDrag == 2) hue = horizontal;
            else draftAlpha = Math.round(horizontal * 100);
            syncHex(); return;
        }
        if (activeSlider == null) return;
        Setting setting = activeSlider.setting;
        float fraction = clamp(x - activeSlider.x, 0, activeSlider.width) / (float) activeSlider.width;
        int value = clamp(setting.min + Math.round(fraction * (setting.max - setting.min) / setting.step) * setting.step, setting.min, setting.max);
        if (value != client.setting(activeSlider.module, setting)) {
            client.setting(activeSlider.module, setting, value); sliderChanged = true;
        }
    }
    void mouseUp() {
        activeSlider = null; colorDrag = 0;
        if (sliderChanged) { sliderChanged = false; client.save(); }
    }
    private float anim(String key, float target, float speed) {
        if (!animations) return target;
        Float value = motion.get(key);
        float next = value == null ? target : Ui.approach(value, target, speed, frameSeconds);
        motion.put(key, next);
        return next;
    }
    private float frameSeconds = 1 / 60f;
    private boolean over(int x, int y, int w, int h) { return mouseX >= x && mouseX < x + w && lastMouseY >= y && lastMouseY < y + h; }
    private void closeButton(Canvas canvas, int x, int y) {
        boolean active = over(x, y, 24, 24) || focus == controls.size();
        float hover = anim("close", active ? 1 : 0, 22);
        int tint = Ui.light ? 0xffb52b40 : 0xffff939d;
        if (hover > .01f) Ui.rounded(canvas, x + 2, y + 2, 20, 20, 7, Ui.alpha(tint, .14f * hover));
        int ink = Ui.mix(Ui.MUTED, tint, hover);
        if (canvas.guiScale() > 0) Ui.symbol(canvas, 7, x + 4, y + 4, 16, ink);
        else canvas.text("×", x + 12 - canvas.textWidth("×") / 2, y + 8, ink);
        controls.add(new Control(x, y, 24, 24, client::requestMenuClose));
    }
    private void button(Canvas canvas, String label, int x, int y, int w, int h, int bg, int fg, Runnable action) {
        int index = controls.size();
        boolean hover = over(x, y, w, h);
        float glow = anim("b" + x + ":" + y + ":" + label.length(), hover ? 1 : 0, 18);
        int fill, border;
        if (bg == PRIMARY) { fill = Ui.mix(Ui.accent, 0xffffffff, glow * .12f); border = Ui.mix(Ui.accent, 0xffffffff, .25f); }
        else if (bg == SOFT) { fill = Ui.mix(Ui.accentSoft, Ui.accentDim, glow * .5f); border = Ui.accentDim; }
        else if (bg == Ui.INPUT) { fill = Ui.INPUT; border = Ui.mix(Ui.EDGE, Ui.EDGE_HOVER, glow); }
        else { fill = Ui.mix(Ui.CARD, Ui.CARD_HOVER, glow); border = Ui.mix(Ui.EDGE, Ui.EDGE_HOVER, glow); }
        if (bg == Ui.INPUT) Ui.outlined(canvas, x, y, w, h, 8, fill, border);
        else Ui.rounded(canvas, x, y, w, h, Math.min(10, h / 2), fill);
        int color = fg == ACCENT ? Ui.accentText : fg == MUTED && hover ? TEXT : bg == PRIMARY ? Ui.onAccent() : fg;
        String text = fit(canvas, label, w - 12);
        boolean centered = h <= 32 && canvas.textWidth(text) < w - 24 && !label.startsWith("Search") && !label.startsWith(">") && !label.startsWith("#");
        canvas.text(text, centered ? x + (w - canvas.textWidth(text)) / 2 : x + 6, y + Math.max(0, (h - 8) / 2), color);
        controls.add(new Control(x, y, w, h, action));
        if (focus == index) {
            canvas.rect(x + 2, y + h - 2, w - 4, 1, Ui.accent);
        }
    }
    private static int cornerInset(int r, int row) { return r - (int) Math.sqrt(r * r - (r - row - 1) * (r - row - 1)); }
    static void rounded(Canvas canvas, int x, int y, int w, int h, int radius, int color) {
        int r = Math.min(radius, Math.min(w, h) / 2);
        if (w <= 0 || h <= 0) return;
        if (r > 0 && canvas.guiScale() > 0) {
            if (h > 2 * r) canvas.rect(x, y + r, w, h - 2 * r, color);
            if (w > 2 * r) {
                canvas.rect(x + r, y, w - 2 * r, r, color);
                canvas.rect(x + r, y + h - r, w - 2 * r, r, color);
            }
            Ui.coverage(canvas, x, y, w, h, r, color);
            return;
        }
        // No two rectangles overlap, so translucent (glass) fills stay even. Corner rows with the same
        // inset are merged into one rectangle, which keeps the draw count low on every frame.
        canvas.rect(x, y + r, w, h - r * 2, color);
        int row = 0;
        while (row < r) {
            int inset = cornerInset(r, row), end = row + 1;
            while (end < r && cornerInset(r, end) == inset) end++;
            canvas.rect(x + inset, y + row, w - inset * 2, end - row, color);
            canvas.rect(x + inset, y + h - end, w - inset * 2, end - row, color);
            row = end;
        }
    }
    private void navigation(Canvas canvas, String label, int x, int y, int w, boolean selected, Runnable action) {
        int index = controls.size();
        boolean hover = over(x, y, w, 24);
        if (!selected && hover) Ui.rounded(canvas, x, y, w, 24, 5, Ui.mix(Ui.SIDEBAR, Ui.CARD_HOVER, .8f));
        int symbol=label.startsWith("Friends")?2:Arrays.asList(PAGE_LABELS).indexOf(label);
        Ui.symbol(canvas,Math.max(0,symbol),x+8,y+5,14,selected?Ui.accentText:hover?TEXT:Ui.MUTED);
        canvas.text(fit(canvas, label, w - 32), x + 28, y + 8, selected ? TEXT : hover ? TEXT : Ui.MUTED);
        controls.add(new Control(x, y, w, 24, action));
        if (focus == index) canvas.rect(x + 3, y + 22, w - 6, 1, Ui.accent);
    }
    void openModules() { page("modules"); details = false; colorSetting = null; blur(); focus = -1; }
    void prepareEditor(int x, int y) {
        mouseX = x; lastMouseY = y;
        animations = !"false".equals(client.option("ui.animations", "true"));
        palette();
    }
    boolean hoverHud(int x, int y, int w, int h) { return over(x, y, w, h); }
    private void palette() {
        Ui.look(client.option("ui.mode", "Dark"), client.option("ui.style", "Solid"));
        Ui.theme(client.option("ui.theme", "Ember"));
        ACCENT = Ui.accentText; PRIMARY = Ui.accent;
        TEXT = Ui.TEXT; MUTED = Ui.MUTED; PANEL = Ui.BG; SURFACE = Ui.RAISED; EDGE = Ui.EDGE; SOFT = Ui.accentSoft; QUIET = Ui.RAISED;
    }
    void editorControls(Canvas canvas, int width, int height, int mx, int my) {
        controls.clear(); colorControls.clear(); mouseX = mx; lastMouseY = my;
        editorPanel(canvas, width, height);
        for (final Module module : MODULES) {
            if (!module.hud || !client.enabled(module) || module == Module.CROSSHAIR) continue;
            int[] b = client.bounds(module);
            int bx = b[0] + b[2] + 3;
            if (bx + 40 > width) bx = Math.max(0, b[0] - 43);
            int by = clamp(b[1], 0, height - 18);
            if (!over(b[0], b[1], b[2], b[3]) && !over(bx - 3, by, 46, 18)) continue;
            Ui.rounded(canvas, bx, by, 40, 18, 8, Ui.BG | 0xff000000);
            Ui.symbol(canvas, 5, bx + 3, by + 2, 14, over(bx, by, 20, 18) ? ACCENT : TEXT);
            Ui.symbol(canvas, 7, bx + 23, by + 2, 14, over(bx + 20, by, 20, 18) ? Ui.BAD : MUTED);
            controls.add(new Control(bx, by, 20, 18, () -> { client.select(module); client.editorSettings(); }));
            controls.add(new Control(bx + 20, by, 20, 18, () -> client.toggle(module)));
            break;
        }
    }
    private void editorPanel(Canvas canvas, int width, int height) {
        int w = Math.min(208, width - 32), x = (width - w) / 2, y = height / 2 - 54;
        Ui.rounded(canvas, x - 10, y - 8, w + 20, 120, 15, Ui.BG | 0xf0000000);
        Ui.symbol(canvas, 25, x + 5, y + 2, 22, Ui.accent);
        canvas.textScaled("HUD editor", x + 34, y + 7, TEXT, Ui.typeSize(canvas, 1.5f), false);
        closeButton(canvas, x + w - 24, y);
        button(canvas, "Cairn Settings", x, y + 34, w, 31, PRIMARY, TEXT, client::openModules);
        Ui.symbol(canvas, 5, x + 12, y + 42, 16, Ui.onAccent());
        Ui.symbol(canvas, 8, x + w - 26, y + 42, 16, Ui.onAccent());
        int half = (w - 6) / 2;
        button(canvas, "Cosmetics", x, y + 72, half, 28, SURFACE, TEXT, client::openCosmetics);
        button(canvas, "Friends", x + half + 6, y + 72, half, 28, SURFACE, TEXT, client::openFriends);
    }
    boolean editorClick(int x, int y) {
        for (Control control : controls) if (x >= control.x && x < control.x + control.w && y >= control.y && y < control.y + control.h) { control.action.run(); return true; }
        return false;
    }
    void clearControls() { mouseUp(); dismissPicker(); }
    private int lastMouseY;
    void render(Canvas canvas, Canvas hud, int width, int height, int mx, int my) {
        previewCanvas = hud;
        boolean modal = picking();
        int oldFocus = focus;
        if (modal) focus = -1;
        renderPage(canvas, width, height, modal ? -1 : mx, modal ? -1 : my);
        if (!modal) { previewCanvas = null; return; }
        focus = oldFocus;
        controls.clear(); colorControls.clear(); mouseX = mx; lastMouseY = my;
        int w = !accentPicker && width >= 600 ? 504 : 256;
        int h = Math.min(height - 40, accentPicker ? 238 : 258);
        int x = (width - w) / 2, y = (height - h) / 2;
        canvas.rect(0, 0, width, height, 0x90060912);
        Ui.rounded(canvas, x - 13, y - 12, w + 26, h + 24, 14, Ui.BG | 0xff000000);
        colorPicker(canvas, x, y, w, h);
        previewCanvas = null;
        pickerLeft = x - 13; pickerTop = y - 12; pickerWidth = w + 26; pickerHeight = h + 24;
    }
    private void renderPage(Canvas canvas, int width, int height, int mx, int my) {
        controls.clear(); colorControls.clear(); mouseX = mx; lastMouseY = my;
        palette();
        long now = System.nanoTime();
        if (now - lastFrame > 1_000_000_000L) { openedAt = now; navY = -1; motion.clear(); }
        frameSeconds = lastFrame == 0 ? 1 / 60f : Math.min(.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        animations = !"false".equals(client.option("ui.animations", "true"));
        openProgress = animations ? Ui.ease((now - openedAt) / 160e6f) : 1;
        if (openProgress < 1) canvas = new Fade(canvas, .35f + .65f * openProgress, 0);
        int w = Math.min(774, width - (width>=600?44:16)), h = Math.min(458, height - (height>=340?32:16));
        int margin = (height - h) / 2;
        int x = (width - w) / 2, top = margin + Math.min(margin, Math.round((1 - openProgress) * 5)), bottom = top + h;
        Ui.gradient(canvas, 0, 0, width, height, Ui.alpha(Ui.BACKDROP_TOP, openProgress), Ui.alpha(Ui.BACKDROP_BOTTOM, openProgress));
        int depth = Math.min(4, Math.min(x, Math.min(top, height - bottom)) * 2 / 3);
        if (depth > 1) Ui.shadow(canvas, x, top, w, h, 16, depth);
        Ui.rounded(canvas, x, top, w, h, 16, Ui.BG);
        boolean rail = w >= 460 && h >= 254;
        int side = rail ? (w<600?112:134) : 0;
        if (rail) sidebar(canvas, x, top, side, h);
        int cx = x + side + 14, cw = w - side - 28;
        int headerY = top + (rail ? 15 : 12);
        String view = pageName + (details ? ":" + client.selected().name() : "");
        if (!view.equals(lastView)) { if (lastView != null) viewChangedAt = now; lastView = view; }
        float shown = animations ? Ui.ease((now - viewChangedAt) / 145e6f) : 1;
        Canvas full = canvas;
        // New pages fade in, so moving around the menu never snaps.
        if (shown < 1) canvas = new Fade(canvas, shown, 0);
        String title = details && pageName.equals("modules") ? client.selected().title : PAGE_LABELS[Arrays.asList(PAGES).indexOf(pageName)];
        canvas.textScaled(title, cx, headerY, TEXT, 2f, false);
        canvas.text(fit(canvas, subtitle(), cw - 150), cx, headerY + 19, Ui.FAINT);
        closeButton(canvas, x + w - 35, headerY);
        int navRows = 0;
        if (!rail) {
            int perRow = cw >= 420 ? PAGES.length : 3;
            navRows = (PAGES.length + perRow - 1) / perRow;
            int navW = cw / perRow;
            for (int i = 0; i < PAGES.length; i++) {
                final String page = PAGES[i];
                String label = page.equals("friends") ? friendsLabel() : PAGE_LABELS[i];
                button(canvas, label, cx + i % perRow * navW, headerY + 30 + i / perRow * 21, navW - 3, 18, pageName.equals(page) ? SOFT : SURFACE, pageName.equals(page) ? ACCENT : MUTED, () -> go(page));
            }
        }
        int pageTop = headerY + (rail ? 36 : 36 + navRows * 21);
        if (!rail) full.rect(cx, pageTop - 6, cw, 1, Ui.EDGE);
        int pageH = bottom - 12 - pageTop;
        if (pageName.equals("cosmetics")) { cosmeticsPage(canvas, cx, pageTop, cw, pageH); return; }
        if (pageName.equals("friends")) { friendsPage(canvas, cx, pageTop, cw, pageH); return; }
        if (pageName.equals("waypoints")) { waypointsPage(canvas, cx, pageTop, cw, pageH); return; }
        if (pageName.equals("cloud")) { cloudPage(canvas, cx, pageTop, cw, pageH); return; }
        if (pageName.equals("prefs")) { prefsPage(canvas, cx, pageTop, cw, pageH); return; }
        if (details) {
            button(canvas, "Back to modules", cx, pageTop, 116, 20, SURFACE, ACCENT, () -> { details = false; settingsScroll = 0; });
            if (client.keysManaged()) {
                Module target = client.selected();
                boolean capture = client.bindingModule();
                String key = capture ? "Key / click · Del clears" : "Toggle: " + client.state(target).shortcutName;
                int bw = Math.min(196, cw - 122);
                button(canvas, key, cx + cw - bw, pageTop, bw, 20, capture ? SOFT : SURFACE, capture ? ACCENT : TEXT,
                        () -> client.listenModule(target));
            }
            settings(canvas, cx, pageTop + 26, cw, pageH - 26);
            return;
        }
        boolean wide = cw >= 414;
        int searchW=wide?Math.min(210,cw-174):cw;
        int searchX=wide?cx+cw-searchW-32:cx;
        int sy=wide?headerY+1:pageTop;
        int fieldW=searchW-(query.isEmpty()?0:46);
        Ui.rounded(canvas, searchX, sy, fieldW, 22, 11, searchFocus ? SOFT : Ui.CARD);
        Ui.symbol(canvas,6,searchX+7,sy+5,12,searchFocus?ACCENT:Ui.MUTED);
        boolean hint=query.isEmpty()&&!searchFocus;
        String value=hint?"Find a module":query+(searchFocus?"|":"");
        canvas.text(fit(canvas,value,fieldW-(hint?66:30)),searchX+24,sy+7,hint?MUTED:TEXT);
        controls.add(new Control(searchX,sy,fieldW,22,()->focusSearch()));
        if(hint) shortcut(canvas,"Ctrl K",searchX+fieldW-6,sy+5);
        if(!query.isEmpty()) button(canvas,"Clear",searchX+fieldW+4,sy,42,22,SURFACE,TEXT,()->{query="";listScroll=0;});
        int tabsY=wide?pageTop:pageTop+25, tx=cx;
        for (final String name : CATEGORIES) {
            int tw = canvas.textWidth(name) + 16;
            boolean on = name.equals(category);
            boolean hover = over(tx, tabsY, tw, 20);
            if (on) Ui.rounded(canvas,tx+5,tabsY+19,tw-10,2,1,Ui.accent); else if (hover) Ui.rounded(canvas, tx, tabsY, tw, 20, 10, Ui.CARD_HOVER);
            canvas.text(name, tx + 8, tabsY + 6, on ? Ui.accentText : hover ? TEXT : MUTED);
            controls.add(new Control(tx, tabsY, tw, 20, () -> { category = name; listScroll = settingsScroll = 0; details = false; }));
            tx += tw + 2;
        }
        int contentTop = tabsY + 28, contentBottom = bottom - 40;
        moduleList(canvas, cx, contentTop, cw, contentBottom - contentTop);
        int footerY = bottom - 32, px = cx;
        if (cw >= 420) {
            canvas.text("Preset", cx, footerY + 6, Ui.FAINT);
            String[] names = { "Minimal", "Combat", "Explore" };
            px = cx + 40;
            for (int i = 0; i < 3; i++) {
                final int preset = i;
                int pw = canvas.textWidth(names[i]) + 18;
                button(canvas, names[i], px, footerY, pw, 20, SURFACE, TEXT, () -> client.preset(preset));
                px += pw + 4;
            }
        }
        if (client.keysManaged()) { int bw = Math.min(170, cw - (px - cx)); bindButton(canvas, Bind.MENU, cx + cw - bw, footerY, bw, 20); }
        if (client.saveError() != null) canvas.text(fit(canvas, "Could not save settings. Check the log.", cw), cx, contentBottom - 10, Ui.BAD);
    }
    private String subtitle() {
        if (pageName.equals("modules")) {
            if (details) return client.selected().description;
            int enabled = 0, total = 0; for (Module module : MODULES) if (client.available(module)) { total++; if (client.enabled(module)) enabled++; }
            return enabled + " of " + total + " modules on";
        }
        if (pageName.equals("cosmetics")) return "Wardrobe and visibility";
        if (pageName.equals("friends")) return client.friends.incoming().isEmpty() ? "Play together and see who is online" : client.friends.incoming().size() + " friend requests waiting";
        if (pageName.equals("waypoints")) return client.waypoints.worldLabel();
        if (pageName.equals("cloud")) return client.cloud.summary();
        return "Look, keys and how Cairn behaves";
    }
    private void go(String page) {
        if (page.equals("friends")) openFriends();
        else if (page.equals("cosmetics")) openCosmetics();
        else if (page.equals("modules")) openModules();
        else { page(page); details = false; colorSetting = null; blur(); focus = -1; waypointsScroll = 0; }
    }
    /** Sidebar groups, shown with headings when the panel is tall enough. */
    private static final String[][] GROUPS = { { "Play", "modules", "waypoints", "friends" }, { "You", "cosmetics", "cloud", "prefs" } };
    private void sidebar(Canvas canvas, int x, int y, int w, int h) {
        Ui.rounded(canvas, x + 4, y + 4, w - 4, h - 8, 13, Ui.SIDEBAR);
        Ui.symbol(canvas,25,x+13,y+12,22,Ui.accent);
        canvas.textScaled("Cairn",x+41,y+16,TEXT,Ui.typeSize(canvas, 1.6f),false);
        boolean headings = h >= 302, profile = h >= 352;
        int[] rowY = new int[PAGES.length];
        int cursor = y + 48;
        for (String[] group : GROUPS) {
            if (headings) { canvas.text(group[0].toUpperCase(java.util.Locale.ROOT), x + 14, cursor + 2, Ui.FAINT); cursor += 14; }
            for (int i = 1; i < group.length; i++) { rowY[Arrays.asList(PAGES).indexOf(group[i])] = cursor; cursor += 27; }
            if (headings) cursor += 6;
        }
        int target = rowY[Arrays.asList(PAGES).indexOf(pageName)];
        navY = !animations || navY < 0 ? target : Ui.approach(navY, target, 22, frameSeconds);
        int pill = Math.round(navY);
        Ui.rounded(canvas, x + 10, pill, w - 18, 24, 10, Ui.accentSoft);

        for (String[] group : GROUPS) for (int i = 1; i < group.length; i++) {
            final String page = group[i];
            int index = Arrays.asList(PAGES).indexOf(page);
            String label = page.equals("friends") ? friendsLabel() : PAGE_LABELS[index];
            navigation(canvas, label, x + 10, rowY[index], w - 18, pageName.equals(page), () -> go(page));
        }
        int bottom = y + h - 10;
        if (profile) {
            int py = bottom - 58;
            canvas.rect(x + 10, py - 6, w - 20, 1, Ui.EDGE);
            String name = client.cosmetics.playerName();
            String version = client.friends.gameVersion();
            Ui.rounded(canvas, x + 12, py, 22, 22, 6, Ui.accentSoft);
            canvas.text(name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT), x + 20, py + 7, Ui.accentText);
            canvas.text(fit(canvas, name == null ? "Player" : name, w - 52), x + 40, py + 2, TEXT);
            canvas.text(fit(canvas, version == null || version.isEmpty() ? "Cairn Client" : "Minecraft " + version, w - 52), x + 40, py + 13, Ui.FAINT);
        }
        button(canvas, "Edit HUD", x + 12, bottom - 23, w - 22, 20, PRIMARY, TEXT, () -> client.enterEditor());
    }
    /** A small key hint drawn right-aligned at x. */
    private void shortcut(Canvas canvas, String keys, int right, int y) {
        int kw = canvas.textWidth(keys) + 8;
        Ui.outlined(canvas, right - kw, y, kw, 12, 3, Ui.RAISED, Ui.EDGE);
        canvas.text(keys, right - kw + 4, y + 2, Ui.FAINT);
    }
    private String friendsLabel() {
        int pending = client.friends.incoming().size();
        return pending > 0 ? "Friends " + pending : "Friends";
    }
    private void addFriend() {
        client.friends.add(friendField);
        friendField = ""; friendFocus = false;
    }
    private static final String[] SHARE = { "full", "game", "status" }, SHARE_LABELS = { "Share: game + server", "Share: game, hide server", "Share: online only" };
    private void friendsPage(Canvas canvas, int x, int y, int w, int h) {
        final Friends social = client.friends;
        social.wantList();
        boolean dnd = social.dnd();
        button(canvas, dnd ? "DND: ON" : "DND: OFF", x + w - 150, y, 86, 22, dnd ? SOFT : QUIET, dnd ? 0xfff2bc71 : MUTED, () -> social.dnd(!social.dnd()));
        button(canvas, "Refresh", x + w - 58, y, 58, 22, QUIET, MUTED, () -> { social.wantList(); client.cosmetics.refresh(); });
        canvas.text(fit(canvas, social.message(), Math.max(0, w - 160)), x, y + 7, social.available() ? TEXT : MUTED);
        int row = y + 28;
        String hint = friendField.isEmpty() && !friendFocus ? "Add a friend by Minecraft name..." : friendField + (friendFocus ? "_" : "");
        // Short screens fold the privacy and toast rows away so the list keeps room.
        boolean compact = h < 300, settings = !compact || friendSettings;
        int fieldW = w - 66 - (compact ? 70 : 0);
        button(canvas, hint, x, row, fieldW, 24, friendFocus ? SOFT : Ui.INPUT, friendField.isEmpty() && !friendFocus ? MUTED : TEXT, () -> friendFocus = true);
        button(canvas, "Add", x + fieldW + 6, row, 60, 24, SOFT, ACCENT, this::addFriend);
        if (compact) button(canvas, friendSettings ? "List" : "Privacy", x + w - 64, row, 64, 24, QUIET, friendSettings ? ACCENT : TEXT, () -> { friendSettings = !friendSettings; friendsScroll = 0; });
        row += 30;
        if (settings) row = friendSettings(canvas, social, x, row, w, dnd);
        if (compact && friendSettings) return;
        friendRows(canvas, social, x, row, w, y + h - row);
    }
    private int friendSettings(Canvas canvas, final Friends social, int x, int row, int w, boolean dnd) {
        int third = (w - 8) / 3;
        int share = Math.max(0, Arrays.asList(SHARE).indexOf(social.share()));
        button(canvas, SHARE_LABELS[share], x, row, third, 22, QUIET, share == 0 ? TEXT : ACCENT, () -> social.share(SHARE[(share + 1) % SHARE.length]));
        button(canvas, social.appearOffline() ? "Appear offline: ON" : "Appear offline: OFF", x + third + 4, row, third, 22, QUIET, social.appearOffline() ? ACCENT : MUTED, () -> social.appearOffline(!social.appearOffline()));
        boolean open = !"none".equals(social.requests());
        button(canvas, open ? "Requests: everyone" : "Requests: no one", x + 2 * (third + 4), row, w - 2 * (third + 4), 22, QUIET, open ? MUTED : ACCENT, () -> social.requests(open ? "none" : "everyone"));
        row += 28;
        canvas.text("Toasts", x, row + 7, MUTED);
        int toastW = (w - 48) / Friends.TOASTS.length;
        for (int i = 0; i < Friends.TOASTS.length; i++) {
            final String type = Friends.TOASTS[i];
            boolean on = social.toast(type);
            button(canvas, Friends.TOAST_LABELS[i], x + 48 + i * toastW, row, toastW - 4, 22, QUIET, on && !dnd ? ACCENT : MUTED, () -> social.toast(type, !social.toast(type)));
        }
        return row + 30;
    }
    private void friendRows(Canvas canvas, final Friends social, int x, int row, int w, int height) {
        List<Object> rows = new ArrayList<Object>();
        if (!social.incoming().isEmpty()) { rows.add("Friend requests"); rows.addAll(social.incoming()); }
        rows.add(social.friends().isEmpty() ? "No friends yet. Add someone who plays with Cairn Client." : "Friends");
        rows.addAll(social.friends());
        if (!social.outgoing().isEmpty()) { rows.add("Sent requests"); for (Friends.Person p : social.outgoing()) rows.add(new Object[] { "out", p }); }
        if (!social.blocked().isEmpty()) { rows.add("Blocked"); for (Friends.Person p : social.blocked()) rows.add(new Object[] { "blocked", p }); }
        int rowH = 26, capacity = Math.max(1, height / rowH);
        friendsScroll = clamp(friendsScroll, 0, Math.max(0, rows.size() - capacity));
        for (int i = friendsScroll; i < Math.min(rows.size(), friendsScroll + capacity); i++) {
            int cy = row + (i - friendsScroll) * rowH;
            Object item = rows.get(i);
            if (item instanceof String) { canvas.text(fit(canvas, (String) item, w), x, cy + 9, TEXT); continue; }
            canvas.rect(x, cy, w, rowH - 3, Ui.CARD);
            if (item instanceof Friends.Friend) friendRow(canvas, social, (Friends.Friend) item, x, cy, w);
            else if (item instanceof Friends.Person) {
                final Friends.Person p = (Friends.Person) item;
                canvas.text(fit(canvas, p.name + " wants to be friends", w - 190), x + 8, cy + 7, TEXT);
                button(canvas, "Accept", x + w - 178, cy + 2, 60, 19, SOFT, ACCENT, () -> social.accept(p));
                button(canvas, "Decline", x + w - 114, cy + 2, 60, 19, QUIET, MUTED, () -> social.decline(p));
                button(canvas, "Block", x + w - 50, cy + 2, 48, 19, QUIET, MUTED, () -> social.block(p.uuid, p.name));
            } else {
                Object[] pair = (Object[]) item;
                final Friends.Person p = (Friends.Person) pair[1];
                boolean out = pair[0].equals("out");
                canvas.text(fit(canvas, p.name.isEmpty() ? p.uuid : p.name, w - 80), x + 8, cy + 7, MUTED);
                if (out) button(canvas, "Cancel", x + w - 62, cy + 2, 60, 19, QUIET, MUTED, () -> social.cancel(p));
                else button(canvas, "Unblock", x + w - 62, cy + 2, 60, 19, QUIET, MUTED, () -> social.unblock(p));
            }
        }
        if (rows.size() > capacity) {
            int bar = Math.max(6, height * capacity / rows.size()), position = friendsScroll * Math.max(0, height - bar) / Math.max(1, rows.size() - capacity);
            canvas.rect(x + w + 2, row + position, 2, bar, ACCENT);
        }
    }
    private void friendRow(Canvas canvas, Friends social, Friends.Friend f, int x, int cy, int w) {
        int dot = !f.online() ? 0xff6b7067 : "dnd".equals(f.status) ? 0xfff2bc71 : ACCENT;
        canvas.rect(x + 8, cy + 8, 6, 6, dot);
        boolean join = social.canJoin(f);
        int buttons = (join ? 48 : 0) + 112;
        String name = fit(canvas, f.name, Math.max(0, Math.min(110, w - buttons - 30)));
        canvas.text(name, x + 20, cy + 7, f.online() ? TEXT : MUTED);
        int activityX = x + 28 + Math.max(canvas.textWidth(name), 0);
        canvas.text(fit(canvas, f.activity(), Math.max(0, x + w - buttons - activityX - 6)), activityX, cy + 7, MUTED);
        int bx = x + w - buttons;
        if (join) { button(canvas, "Join", bx, cy + 2, 44, 19, SOFT, ACCENT, () -> social.join(f)); bx += 48; }
        button(canvas, "Remove", bx, cy + 2, 58, 19, QUIET, MUTED, () -> social.remove(f));
        button(canvas, "Block", bx + 62, cy + 2, 48, 19, QUIET, MUTED, () -> social.block(f.uuid, f.name));
    }
    private static String capeName(Cosmetics cosmetics, String id) {
        if (id.equals("none")) return "None";
        if (id.equals("custom")) return "Your cape";
        for (Cosmetics.Item item : cosmetics.capes()) if (item.id.equals(id)) return item.name;
        return id;
    }
    private int wardrobePage, wardrobeCategory;
    private static final String[] WARDROBE_TABS={"Online","Local","Display"};
    private static final String[] DISPLAY_KEYS={"show","capes","badges","animate","onlySelf","elytra","local","motion"};
    private static final String[] DISPLAY_NAMES={"Show cosmetics","Capes","Name badges","Animated textures","Only my cosmetics","Cape on elytra","Local models","Pet and aura motion"};
    private void wardrobePage(Canvas canvas,int x,int y,int w,int h) {
        Cosmetics cosmetics=client.cosmetics;
        Wardrobe wardrobe=cosmetics.wardrobe;
        int top=y+30;
        if (wardrobePage==2) {
            int columns=w>=380?2:1, cell=w/columns, rows=Math.max(1,(h-30)/26);
            cosmeticsScroll=clamp(cosmeticsScroll,0,Math.max(0,(DISPLAY_KEYS.length+columns-1)/columns-rows));
            for(int i=cosmeticsScroll*columns;i<Math.min(DISPLAY_KEYS.length,(cosmeticsScroll+rows)*columns);i++) {
                String key=DISPLAY_KEYS[i];
                boolean initial=!key.equals("onlySelf") && !key.equals("elytra");
                int left=x+i%columns*cell, cy=top+(i/columns-cosmeticsScroll)*26;
                boolean on=cosmetics.setting(key,initial);
                canvas.text(fit(canvas,DISPLAY_NAMES[i],cell-58),left,cy+6,TEXT);
                button(canvas,on?"On":"Off",left+cell-49,cy,44,21,on?SOFT:QUIET,on?ACCENT:MUTED,()->cosmetics.toggle(key,initial));
            }
            return;
        }
        String slot=wardrobeCategory==0?"All":Wardrobe.SLOTS[wardrobeCategory-1];
        List<Wardrobe.Piece> items=new ArrayList<>();
        for(Wardrobe.Piece item:wardrobe.catalog) if(wardrobeCategory==0 || slot.equals(item.slot)) items.add(item);
        button(canvas,"<",x,top,24,20,QUIET,TEXT,()->{wardrobeCategory=(wardrobeCategory+Wardrobe.SLOTS.length)%(Wardrobe.SLOTS.length+1);cosmeticsScroll=0;});
        button(canvas,">",x+105,top,24,20,QUIET,TEXT,()->{wardrobeCategory=(wardrobeCategory+1)%(Wardrobe.SLOTS.length+1);cosmeticsScroll=0;});
        canvas.text(fit(canvas,slot+" ("+items.size()+")",72),x+29,top+6,TEXT);
        if(w>245) canvas.text(fit(canvas,"Visible only to you",w-140),x+138,top+6,MUTED);
        top+=26;
        if(items.isEmpty()) {
            canvas.text(fit(canvas,wardrobe.catalog.isEmpty()?"No local pack installed":"No items in this category",w),x,top+5,TEXT);
            if(wardrobe.catalog.isEmpty()) canvas.text(fit(canvas,"Folder  ~/.cairn/cosmetics",w),x,top+20,MUTED);
            return;
        }
        int cols=Math.max(1,w/92), cell=w/cols, rows=Math.max(1,(h-56)/54);
        cosmeticsScroll=clamp(cosmeticsScroll,0,Math.max(0,(items.size()+cols-1)/cols-rows));
        for(int i=cosmeticsScroll*cols;i<Math.min(items.size(),(cosmeticsScroll+rows)*cols);i++) {
            Wardrobe.Piece item=items.get(i);
            int left=x+i%cols*cell, cy=top+(i/cols-cosmeticsScroll)*54;
            boolean selected=wardrobe.selected(item.slot)==item;
            rounded(canvas,left,cy,cell-4,49,3,selected?SOFT:SURFACE);
            String key=wardrobe.texture(item);
            if(key!=null) {
                if(item.slot.equals("capes")) canvas.image(key,left+5,cy+5,15,24,1/64f,1/32f,11/64f,17/32f);
                else canvas.image(key,left+4,cy+4,24,24,0,0,1,1);
            }
            canvas.text(fit(canvas,item.failed()?"Error":selected?"Worn":item.slot,cell-40),left+32,cy+12,selected?ACCENT:MUTED);
            canvas.text(fit(canvas,item.name,cell-14),left+5,cy+34,TEXT);
            controls.add(new Control(left,cy,cell-4,49,()->wardrobe.toggle(item)));
        }
    }
    private void cosmeticsPage(Canvas canvas, int x, int y, int w, int h) {
        final Cosmetics cosmetics = client.cosmetics;
        int tabW=Math.min(64,w/3);
        for(int i=0;i<WARDROBE_TABS.length;i++) {
            final int tab=i;
            button(canvas,WARDROBE_TABS[i],x+tabW*i,y,tabW-3,22,wardrobePage==i?SOFT:QUIET,wardrobePage==i?ACCENT:TEXT,
                ()->{wardrobePage=tab;cosmeticsScroll=0;});
        }
        if(wardrobePage!=0) {wardrobePage(canvas,x,y,w,h);return;}
        cosmetics.wantStats();
        boolean wide = w >= 380;
        if (wide) {
            button(canvas, "Refresh", x + w - 58, y, 58, 22, QUIET, MUTED, () -> cosmetics.refresh());
            button(canvas, cosmetics.visible() ? "Shown" : "Hidden", x + w - 122, y, 60, 22, QUIET, cosmetics.visible() ? ACCENT : MUTED, () -> cosmetics.visible(!cosmetics.visible()));
            String stats = cosmetics.online() >= 0 ? cosmetics.online() + " online / " + cosmetics.peak() + " peak / " + cosmetics.total() + " players" : cosmetics.enabled() ? "Counting players..." : "";
            if(w>445) canvas.text(fit(canvas,stats,w-330),x+196,y+7,MUTED);
        }
        canvas.text(fit(canvas, cosmetics.status(), w), x, y + 30, cosmetics.signedIn() ? TEXT : MUTED);
        List<String> capes = new ArrayList<String>();
        capes.add("none");
        for (Cosmetics.Item item : cosmetics.capes()) if (cosmetics.unlocked(item, true)) capes.add(item.id);
        if (cosmetics.customHash() != null && !"rejected".equals(cosmetics.customStatus())) capes.add("custom");
        String worn = cosmetics.equippedCape() == null ? "none" : cosmetics.equippedCape();
        int cardW = 56, cardH = 84, gap = 6, columns = Math.max(1, (w + gap) / (cardW + gap));
        int gridTop = y + 58, badgeBlock = 62, rowsVisible = Math.max(1, (h - 58 - badgeBlock - 14) / (cardH + gap));
        int rows = (capes.size() + columns - 1) / columns;
        cosmeticsScroll = clamp(cosmeticsScroll, 0, Math.max(0, rows - rowsVisible));
        canvas.text("Capes", x, y + 46, TEXT);
        canvas.text(fit(canvas, capes.size() + (rows > rowsVisible ? " · scroll for more" : ""), w - 50), x + 40, y + 46, Ui.FAINT);
        long now = System.currentTimeMillis();
        for (int i = cosmeticsScroll * columns; i < Math.min(capes.size(), (cosmeticsScroll + rowsVisible) * columns); i++) {
            final String id = capes.get(i);
            int cx = x + i % columns * (cardW + gap), cy = gridTop + (i / columns - cosmeticsScroll) * (cardH + gap);
            boolean selected = id.equals(worn), hover = mouseX >= cx && mouseX < cx + cardW && lastMouseY >= cy && lastMouseY < cy + cardH;
            rounded(canvas, cx, cy, cardW, cardH, 3, selected ? SOFT : hover ? Ui.CARD_HOVER : SURFACE);
            if (selected) { canvas.rect(cx, cy, cardW, 2, ACCENT); canvas.rect(cx, cy + cardH - 2, cardW, 2, ACCENT); }
            canvas.rect(cx + 12, cy + 5, 32, 50, Ui.INPUT);
            String texture = id.equals("none") ? null : cosmetics.previewTexture(id, now);
            // The cape's outer face sits at (1,1) and is 10x16 in the 64x32 layout.
            if (texture != null) canvas.image(texture, cx + 13, cy + 6, 30, 48, 1 / 64f, 1 / 32f, 11 / 64f, 17 / 32f);
            canvas.text(fit(canvas, capeName(cosmetics, id), cardW - 6), cx + 3, cy + 59, selected ? ACCENT : TEXT);
            String note = !cosmetics.signedIn() ? "Preview" : selected ? "Worn" : id.equals("custom") && "pending".equals(cosmetics.customStatus()) ? "In review" : "";
            if (!note.isEmpty()) canvas.text(fit(canvas, note, cardW - 6), cx + 3, cy + 71, MUTED);
            if (cosmetics.signedIn() && !cosmetics.busy()) controls.add(new Control(cx, cy, cardW, cardH, () -> cosmetics.equip(id.equals("none") ? null : id, cosmetics.equippedBadge())));
        }
        int badgeY = gridTop + rowsVisible * (cardH + gap) + 2;
        if (badgeY + 44 > y + h - 12) return;
        canvas.text(fit(canvas, "Logo badge next to your name", w), x, badgeY, TEXT);
        String badge = cosmetics.equippedBadge() == null ? "classic" : cosmetics.equippedBadge();
        List<String> badges = new ArrayList<String>();
        badges.add("none");
        for (Cosmetics.Item item : cosmetics.badges()) if (cosmetics.unlocked(item, false)) badges.add(item.id);
        int cell = 28, perRow = Math.max(1, (w + 4) / (cell + 4));
        for (int i = 0; i < Math.min(badges.size(), perRow); i++) {
            final String id = badges.get(i);
            int bx = x + i * (cell + 4), by = badgeY + 14;
            boolean selected = id.equals(badge);
            rounded(canvas, bx, by, cell, cell, 3, selected ? SOFT : SURFACE);
            if (selected) canvas.rect(bx, by + cell - 2, cell, 2, ACCENT);
            String texture = cosmetics.badgeTexture(id);
            if (texture != null) canvas.image(texture, bx + 4, by + 4, 20, 20, 0, 0, 1, 1);
            else if (id.equals("none")) canvas.text("-", bx + 11, by + 10, MUTED);
            if (cosmetics.signedIn() && !cosmetics.busy()) controls.add(new Control(bx, by, cell, cell, () -> cosmetics.equip(cosmetics.equippedCape(), id)));
        }
        canvas.text(fit(canvas, "Upload your own cape, animated strips too, in the Cairn launcher.", w), x, y + h - 10, MUTED);
    }
    private void moduleList(Canvas canvas, int x, int y, int w, int height) {
        List<Module> list = filtered();
        if (list.isEmpty()) { canvas.text(fit(canvas, "No modules match. Try another search.", w - 12), x + 6, y + 10, MUTED); return; }
        int columns = w >= 620 ? 3 : w >= 265 ? 2 : 1, gap = 6;
        int cellWidth = (w - (columns - 1) * gap) / columns;
        int visibleRows = Math.max(1, (height + gap) / (44 + gap));
        int cardHeight = Math.max(32, Math.min(58, (height + gap) / visibleRows - gap));
        int rowHeight = cardHeight + gap;
        int rows = (list.size() + columns - 1) / columns, capacity = Math.max(1, (height + gap) / rowHeight);
        listCapacity = capacity; listColumns = columns;
        int target = clamp(listScroll, 0, Math.max(0, rows - capacity));
        scrollRows += target - listScroll;
        listScroll = target;
        if (!animations || focus != -1) scrollRows = 0;
        scrollRows = Ui.approach(scrollRows, 0, 20, frameSeconds);
        int offset = Math.round(scrollRows * rowHeight);
        boolean clipped = offset != 0 && canvas.clip(x, y, w, height);
        if (!clipped) { scrollRows = 0; offset = 0; }
        if (list.indexOf(client.selected()) < 0) client.select(list.get(0));
        int selectedRow = list.indexOf(client.selected()) / columns;
        if (focus == -1 && !typing() && selectedRow < listScroll) client.select(list.get(Math.min(list.size() - 1, listScroll * columns)));
        int first = Math.max(0, listScroll - (int) Math.ceil(scrollRows));
        int end = listScroll + capacity - (int) Math.floor(scrollRows);
        for (int i = first * columns; i < Math.min(list.size(), end * columns); i++) {
            final Module module = list.get(i);
            int cx = x + i % columns * (cellWidth + gap), cy = y + (i / columns - listScroll) * rowHeight + offset;
            boolean on = client.enabled(module), hover = over(cx, cy, cellWidth, cardHeight);
            float lift = anim("card" + module.name(), hover ? 1 : 0, 16);
            float state = anim("on" + module.name(), on ? 1 : 0, 14);
            int fill = Ui.mix(Ui.CARD, Ui.CARD_HOVER, lift);
            Ui.rounded(canvas, cx, cy, cellWidth, cardHeight, 11, fill);
            int index = controls.size();
            int hitY = Math.max(cy, y), hitEnd = Math.min(cy + cardHeight, y + height);
            if (hitEnd <= hitY) continue;
            controls.add(new Control(cx, hitY, cellWidth, hitEnd - hitY, () -> openSettings(module)));
            int center = cy + cardHeight / 2;
            boolean roomy = cellWidth >= 172;
            int iconSize = roomy ? 19 : 14;
            int tx = cx + cellWidth - 35;
            int textX = cx + (roomy ? 40 : 28);
            int limit = tx - textX - 6;
            ModuleIcons.draw(canvas, module, cx + (roomy ? 11 : 7), center - iconSize / 2,
                    iconSize, Ui.mix(Ui.FAINT, ACCENT, state));
            float size = roomy ? Ui.typeSize(canvas, 1.36f) : 1f;
            canvas.textScaled(fit(canvas, module.title, (int) (limit / size)), textX,
                    center - (roomy ? 13 : 10), TEXT, size, false);
            canvas.text(fit(canvas, roomy ? module.description : module.category, limit),
                    textX, center + 4, Ui.FAINT);
            if (focus == index) Ui.rounded(canvas, cx + 1, center - 7, 2, 14, 1, Ui.accent);
            Ui.toggle(canvas, tx, center - 6, state, over(tx - 4, center - 12, 32, 24));
            if (focus == controls.size()) canvas.rect(tx, center + 9, 24, 1, Ui.accent);
            int switchY = Math.max(hitY, center - 13), switchEnd = Math.min(hitEnd, center + 13);
            if (switchEnd > switchY) controls.add(new Control(tx - 5, switchY, 34, switchEnd - switchY, () -> client.toggle(module)));
        }
        if (clipped) canvas.endClip();
        if (rows > capacity) {
            int barHeight = Math.max(10, height * capacity / rows), position = Math.round((listScroll - scrollRows) * Math.max(0, height - barHeight) / Math.max(1, rows - capacity));
            Ui.rounded(canvas, x + w + 4, y, 3, height, 1, Ui.RAISED);
            Ui.rounded(canvas, x + w + 4, y + position, 3, barHeight, 1, Ui.accentDim);
        }
    }
    private void ring(Canvas canvas, int cx, int cy, int radius, int color) {
        for (int row = -radius; row <= radius; row++) {
            int outer = (int) Math.sqrt(radius * radius - row * row);
            int inner = Math.abs(row) >= radius - 2 ? 0 : (int) Math.sqrt((radius - 2) * (radius - 2) - row * row);
            if (inner == 0) canvas.rect(cx - outer, cy + row, outer * 2 + 1, 1, color);
            else {
                canvas.rect(cx - outer, cy + row, Math.max(1, outer - inner), 1, color);
                canvas.rect(cx + inner, cy + row, Math.max(1, outer - inner), 1, color);
            }
        }
    }
    private void bindButton(Canvas canvas, Bind bind, int x, int y, int w, int h) {
        boolean waiting = client.listening() == bind;
        button(canvas, waiting ? "Press a key or click..." : bind.label + ": " + client.keyName(bind), x, y, w, h, waiting ? SOFT : QUIET, waiting ? ACCENT : TEXT, () -> client.listen(bind));
    }
    private List<Setting> options(Module module) {
        List<Setting> list = new ArrayList<Setting>();
        if (module == Module.CROSSHAIR) { list.addAll(Arrays.asList(Setting.SCALE, Setting.ACCENT_COLOR, Setting.CROSS_SIZE, Setting.CROSS_GAP, Setting.CROSS_THICKNESS, Setting.CROSS_DOT, Setting.CROSS_HIDE_VANILLA)); return list; }
        if (module == Module.INVENTORY) { list.addAll(Arrays.asList(Setting.SCALE, Setting.INVENTORY_HOTBAR, Setting.SLOT_BACKGROUND, Setting.BG_COLOR, Setting.OPACITY, Setting.BACKGROUND, Setting.TEXT_COLOR, Setting.TEXT_ALPHA, Setting.PADDING_X, Setting.PADDING_Y)); return list; }
        if (module.hud) list.addAll(Arrays.asList(Setting.SCALE, Setting.TEXT_COLOR, Setting.BG_COLOR, Setting.ACCENT_COLOR));
        if (module == Module.ARMOR) {
            list.addAll(Arrays.asList(Setting.ARMOR_INVERT, Setting.DURABILITY, Setting.MAX_DAMAGE, Setting.PERCENT, Setting.DYNAMIC, Setting.ITEM_NAME));
            list.addAll(CairnClient.equipmentSettings());
            list.add(Setting.DAMAGEABLE);
        }
        if (module == Module.ARMOR || module == Module.EFFECTS || module == Module.HELD_ITEM || module == Module.BLOCK_INDICATOR)
            list.addAll(Arrays.asList(Setting.SHOW_ICON, Setting.ROW_GAP));
        if (module == Module.PING) list.addAll(Arrays.asList(Setting.DYNAMIC, Setting.LABEL));
        if (module == Module.ITEM_COUNTER) list.add(Setting.HIDE_ZERO);
        if (module == Module.FPS) list.addAll(Arrays.asList(Setting.LABEL, Setting.REVERSE));
        if (module == Module.CPS) list.addAll(Arrays.asList(Setting.RIGHT_CPS, Setting.LABEL, Setting.REVERSE));
        if (module == Module.COORDINATES) list.addAll(Arrays.asList(Setting.COORD_LABEL, Setting.SHOW_Y, Setting.DECIMALS, Setting.CHUNK, Setting.FACING, Setting.SHOW_BIOME));
        if (module == Module.EFFECTS) list.addAll(Arrays.asList(Setting.EFFECT_NAME, Setting.AMPLIFIER));
        if (module == Module.STOPWATCH) list.add(Setting.MILLI);
        if (module == Module.SESSION) list.addAll(Arrays.asList(Setting.HOURS, Setting.SECONDS));
        if (module == Module.KEYSTROKES) list.addAll(Arrays.asList(Setting.KEY_SIZE, Setting.KEY_GAP, Setting.MOUSE_KEYS, Setting.SPACE_KEY, Setting.KEY_CPS, Setting.ARROWS, Setting.SHADOW, Setting.OPACITY));
        else if (module.hud) list.addAll(Arrays.asList(Setting.AUTO_WIDTH, Setting.WIDTH, Setting.HEIGHT, Setting.PADDING_X, Setting.PADDING_Y, Setting.OPACITY, Setting.TEXT_ALPHA, Setting.ACCENT_ALPHA, Setting.BACKGROUND, Setting.BORDER, Setting.BORDER_SIZE, Setting.SHADOW, Setting.ALIGN));
        if (module == Module.CLOCK) list.addAll(Arrays.asList(Setting.CLOCK_SECONDS, Setting.CLOCK_24H));
        if (module == Module.ZOOM) list.addAll(Arrays.asList(Setting.ZOOM_FACTOR, Setting.ZOOM_TOGGLE, Setting.SMOOTH_ZOOM, Setting.ZOOM_SPEED, Setting.SCROLL_ZOOM, Setting.ZOOM_STEP, Setting.ZOOM_MAX, Setting.ZOOM_KEEP_SCROLL, Setting.ZOOM_CINEMATIC, Setting.ZOOM_VIGNETTE, Setting.ZOOM_HIDE_HUD));
        if (module == Module.SPRINT) list.addAll(Arrays.asList(Setting.SPRINT_AUTO, Setting.SPRINT_RESET));
        if (module == Module.BLOCK_OVERLAY) list.addAll(Arrays.asList(Setting.OVERLAY_COLOR, Setting.OPACITY));
        if (module == Module.BRIGHTNESS) list.add(Setting.BRIGHTNESS_GAMMA);
        if (module == Module.FOV_CHANGER) list.add(Setting.FOV_FACTOR);
        if (module == Module.TIME_CHANGER) list.add(Setting.TIME_OF_DAY);
        if (module == Module.WEATHER_CHANGER) list.add(Setting.WEATHER_MODE);
        if (module == Module.VIEWMODEL) list.add(Setting.VIEWMODEL_SCALE);
        if (module == Module.PARTICLES) list.add(Setting.PARTICLE_RATE);
        if (module == Module.UI_SCALING) list.add(Setting.UI_SCALE);
        if (module == Module.NICK_HIDER) list.add(Setting.NICK_COVER);
        if (module == Module.COMBO) list.add(Setting.COMBO_TIMEOUT);
        if (module == Module.CULL_LOGS) list.addAll(Arrays.asList(Setting.LOG_DAYS, Setting.MIN_LOGS));
        if (module == Module.AUTOHIDE_HUD) list.add(Setting.AUTOHIDE_INVENTORY);
        if (module == Module.NAMETAGS) list.add(Setting.SHOW_NAMETAGS);
        if (module == Module.MOUSE_STROKES) list.addAll(Arrays.asList(Setting.MOUSE_WIDTH, Setting.MOUSE_HEIGHT, Setting.SENSITIVITY));
        if (module == Module.PLAYER_MODEL) list.addAll(Arrays.asList(Setting.MODEL_SIZE));
        if (module == Module.DAMAGE_INDICATOR) list.addAll(Arrays.asList(Setting.HIT_RANGE, Setting.HIT_TIME));
        if (module == Module.JUMP_RESET) list.addAll(Arrays.asList(Setting.JUMP_WINDOW, Setting.HIT_TIME, Setting.JUMP_MS));
        if (module == Module.CAMERA) list.addAll(Arrays.asList(Setting.DISTANCE, Setting.DIST_STEP, Setting.OFFSET_X, Setting.OFFSET_Y, Setting.CAMERA_YAW, Setting.CAMERA_PITCH, Setting.EASING, Setting.EASE_RATE));
        if (module == Module.ANIMATIONS) list.addAll(Arrays.asList(Setting.NO_BLINK, Setting.NO_EFFECT_PARTICLES, Setting.TILT, Setting.NO_DIRECTION, Setting.SWING, Setting.FLASH, Setting.FLASH_COLOR, Setting.FLASH_POWER, Setting.FLASH_HEALTH, Setting.FLAT_ITEMS));
        if (module == Module.ITEM_PHYSICS) list.addAll(Arrays.asList(Setting.ROTATION));
        if (module == Module.CUSTOM_FOG) list.addAll(Arrays.asList(Setting.NO_FOG, Setting.FOG_START, Setting.FOG_END, Setting.FOG_FIXED, Setting.FOG_BLOCKS, Setting.OVERRIDE_FOG, Setting.FOG_COLOR, Setting.WATER, Setting.WATER_DENSITY, Setting.LAVA, Setting.LAVA_DENSITY, Setting.CLEAR_EFFECTS));
        if (module == Module.TAB_LIST) list.addAll(Arrays.asList(Setting.PING_NUMBER, Setting.STATIC_PING, Setting.PING_COLOR, Setting.NO_HEADER, Setting.NO_FOOTER, Setting.EXTEND, Setting.SELF_FIRST, Setting.NO_HEADS, Setting.HAT, Setting.TAB_TOGGLE, Setting.BG_COLOR, Setting.ROW_COLOR, Setting.OPACITY));
        if (module == Module.SUBTITLES) list.addAll(Arrays.asList(Setting.CAPTION_COLORS, Setting.CAP_HOSTILE, Setting.CAP_NEUTRAL, Setting.CAP_MUSIC, Setting.CAP_WEATHER, Setting.CAP_PLAYERS, Setting.CAP_AMBIENT, Setting.CAP_BLOCKS, Setting.CAP_VOICE, Setting.CAP_RECORDS));
        if (module == Module.TOOLTIPS) list.addAll(Arrays.asList(Setting.EQUIPMENT, Setting.EQUIP_SCALE, Setting.RARITY, Setting.TOOL_DAMAGE, Setting.TRIMS, Setting.DYE, Setting.STACK_ICON, Setting.TOOL_SCROLL, Setting.ENCHANT, Setting.ENCHANT_1, Setting.ENCHANT_2, Setting.ENCHANT_3, Setting.ENCHANT_4, Setting.ENCHANT_5));
        if (module == Module.SHULKER) list.addAll(Arrays.asList(Setting.HOLD_CONTAINER, Setting.BOX_SCALE, Setting.BOX_TINT, Setting.BOX_BG, Setting.BG_COLOR, Setting.BORDER, Setting.ACCENT_COLOR, Setting.BORDER_SIZE, Setting.SLOT_BACKGROUND, Setting.SLOT_COLOR, Setting.SLOT_EDGE, Setting.SLOT_LINE, Setting.SLOT_THICK));
        if (module == Module.ADVANCEMENTS) list.addAll(Arrays.asList(Setting.DONE_COLOR, Setting.TODO_COLOR, Setting.INFO_WIDTH, Setting.MARGIN_X, Setting.MARGIN_Y));
        if (module == Module.SEARCH_KEYS) list.addAll(Arrays.asList(Setting.ENTRIES, Setting.HIDE_BOUND));
        if (module == Module.BACKUPS) list.addAll(Arrays.asList(Setting.HOURS_INTERVAL, Setting.HOURS_KEEP, Setting.ON_LEAVE, Setting.SCHEDULE, Setting.INTERVAL, Setting.CLEAN, Setting.DAYS, Setting.KEEP));
        if (module == Module.SCREENSHOT) list.addAll(Arrays.asList(Setting.CUSTOM_SHOT, Setting.SHOT_WIDTH, Setting.SHOT_HEIGHT, Setting.SHOT_CHAT, Setting.CAPTURE_DEATH, Setting.NO_DEATH_PREVIEW, Setting.PREVIEW, Setting.DURATION, Setting.ANIMATION, Setting.SHOT_SCALE, Setting.TOP, Setting.LEFT, Setting.MARGIN_X, Setting.MARGIN_Y, Setting.BORDER_SIZE, Setting.ACCENT_COLOR, Setting.JPEG));
        if (module == Module.DISCORD) list.addAll(Arrays.asList(Setting.VERSION, Setting.DIMENSION, Setting.SERVER_NAME, Setting.WORLD_NAME, Setting.SHOW_BIOME, Setting.RIDING, Setting.GAME_MODE));
        if (module == Module.HYPIXEL) list.addAll(Arrays.asList(Setting.DEATH_SOUND, Setting.NO_GG, Setting.NO_JOIN, Setting.FRIENDS, Setting.AUTO_GG, Setting.GG_DELAY, Setting.AUTO_TIP, Setting.TIP_INTERVAL, Setting.OOF, Setting.VOLUME));
        if (module == Module.TIERS) list.addAll(Arrays.asList(Setting.MODE_FILTER, Setting.MODE_INDEX, Setting.TAB_TAG, Setting.NAME_TAG, Setting.HIGHEST, Setting.SHOW_TYPE, Setting.HT1, Setting.LT1, Setting.HT2, Setting.LT2, Setting.HT3, Setting.LT3, Setting.HT4, Setting.LT4, Setting.HT5, Setting.LT5));
        if (module == Module.COLOR_FILTER) list.addAll(Arrays.asList(Setting.SAT, Setting.BRIGHT, Setting.CONTRAST, Setting.HUE));
        if (module == Module.MOTION_BLUR) list.addAll(Arrays.asList(Setting.BLUR));
        if (module == Module.SOUND_FILTERS) list.addAll(Arrays.asList(Setting.REVERB, Setting.SKY_CHECK, Setting.ROOM_RANGE, Setting.VERB_AMOUNT, Setting.BASE_DECAY, Setting.MIN_DECAY, Setting.DENSITY, Setting.DIFFUSION, Setting.GAIN, Setting.GAIN_HF, Setting.HF_RATIO, Setting.REFLECT_BASE, Setting.REFLECT_MULT, Setting.REFLECT_DELAY, Setting.LATE_BASE, Setting.LATE_MULT, Setting.LATE_DELAY, Setting.AIR_HF, Setting.WATER_HF, Setting.LAVA_HF, Setting.WALL_LIMIT, Setting.WALL_STEP, Setting.SOFT_HARDNESS, Setting.HARD_HARDNESS, Setting.SOFT_BLAST, Setting.HARD_BLAST, Setting.LIQUID, Setting.WATER_GAIN, Setting.LAVA_GAIN, Setting.OBSTRUCTION, Setting.WALL_GAIN));
        if (module == Module.VOICE) list.addAll(Arrays.asList(Setting.INPUT_DEVICE, Setting.OUTPUT_DEVICE, Setting.FRIEND_AUDIO, Setting.VOICE_ACTIVATION, Setting.MAX_VOLUME, Setting.RECEIVE, Setting.MAX_RANGE, Setting.FADE, Setting.MIC_GAIN, Setting.OUTPUT_GAIN, Setting.THRESHOLD, Setting.MIC_TEST));
        if (module == Module.MOUSE_STROKES || module == Module.PLAYER_MODEL) {
            list.retainAll(Arrays.asList(Setting.SCALE, Setting.MODEL_SIZE, Setting.MOUSE_WIDTH, Setting.MOUSE_HEIGHT, Setting.SENSITIVITY, Setting.BACKGROUND, Setting.BG_COLOR, Setting.OPACITY, Setting.BORDER, Setting.BORDER_SIZE, Setting.ACCENT_COLOR, Setting.ACCENT_ALPHA));
        }
        if (client.state(module).shortcut >= 0) list.add(Setting.NOTIFY_TOGGLE);
        return list;
    }
    private void settings(Canvas canvas, int x, int y, int w, int height) {
        Module module = client.selected();
        boolean hasPreview = module.hud || module == Module.ZOOM;
        boolean compact = height < 180 || !hasPreview;
        boolean side = !compact && w >= 400;
        int fullWidth = w;
        if (side) w -= Math.max(140, w / 3) + 16;
        canvas.text(fit(canvas, module.title + " settings", compact ? w - 80 : w), x, y + 2, TEXT);
        button(canvas, client.enabled(module) ? "Enabled" : "Disabled", x, y + 18, w, 22, QUIET, client.enabled(module) ? ACCENT : MUTED, () -> client.toggle(module));
        int previewHeight = compact || side ? 0 : height >= 240 ? 88 : 44;
        int px = side ? x + w + 16 : compact ? x + w - 72 : x + 8, py = side ? y + 20 : compact ? y : y + 64;
        int pw = side ? fullWidth - w - 16 : compact ? 72 : w - 16, ph = side ? height - 44 : compact ? 14 : previewHeight - 24;
        if (side) {
            canvas.text("Mod preview", px, y + 2, TEXT);
            float inset = module == Module.ZOOM ? (1 - 1f / client.setting(module, Setting.ZOOM_FACTOR)) / 2 : 0;
            canvas.image("preview/world", px, py, pw, ph, inset, inset, 1 - inset, 1 - inset);
            canvas.rect(px, py, pw, ph, 0x3306090d);
        }
        if (!compact && !side) {
            rounded(canvas, x, y + 44, w, previewHeight, 3, Ui.INPUT);
            canvas.text("Preview", x + 8, y + 50, MUTED);
        }
        if (module.hud) client.renderPreview(previewCanvas, module, px, py, pw, ph);
        else if (module == Module.ZOOM && !side) {
            float inset = (1 - 1f / client.setting(module, Setting.ZOOM_FACTOR)) / 2;
            canvas.image("preview/world", px, py, pw, ph, inset, inset, 1 - inset, 1 - inset);
        }
        if (module == Module.WORLD_MAP || module == Module.MINIMAP) {
            Runnable settings = client.mapActions.get("Map settings");
            if (settings != null) button(canvas, "Map settings", x, y + 46, w, 22, SURFACE, TEXT, settings);
            return;
        }
        List<Setting> options = options(module);
        int rowHeight = 28, first = y + (compact || side ? 40 : 50 + previewHeight), reserved = compact || side ? 66 : 76 + previewHeight;
        Bind[] extra = null;
        if (module == Module.CAMERA) extra = new Bind[] {Bind.DIST_UP, Bind.DIST_DOWN, Bind.DIST_SCROLL};
        if (module == Module.SHULKER) extra = new Bind[] {Bind.CONTAINER};
        if (module == Module.SEARCH_KEYS) extra = new Bind[] {Bind.FIND};
        if (module == Module.AUTO_TEXT) extra = new Bind[] {Bind.DRAFTS};
        if (module == Module.BACKUPS) extra = new Bind[] {Bind.BACKUP};
        if (module == Module.VOICE) extra = new Bind[] {Bind.PTT, Bind.PARTY};
        if (module == Module.ANIMATIONS) extra = new Bind[] {Bind.POTIONS};
        if (module == Module.TIERS) extra = new Bind[] {Bind.CYCLE_TIER};
        if (extra != null && client.keysManaged()) {
            int span = (w + 4) / extra.length;
            for (int b = 0; b < extra.length; b++) bindButton(canvas, extra[b], x + span * b, first, span - 4, 22);
            first += rowHeight; reserved += rowHeight;
        }
        if (module == Module.CAMERA && client.keysManaged()) {
            int span=(w+4)/3;
            bindButton(canvas,Bind.SAVE_CAMERA,x,first,span-4,22);
            bindButton(canvas,Bind.LOAD_CAMERA,x+span,first,span-4,22);
            bindButton(canvas,Bind.RESET_CAMERA,x+span*2,first,span-4,22);
            first+=rowHeight; reserved+=rowHeight;
        }
        if (module == Module.ZOOM && client.keysManaged()) { bindButton(canvas, Bind.ZOOM, x, first, w, 22); first += rowHeight; reserved += rowHeight; }
        if (module == Module.PERSPECTIVE && client.keysManaged()) { bindButton(canvas, Bind.PERSPECTIVE, x, first, w, 22); first += rowHeight; reserved += rowHeight; }
        if (module == Module.FREELOOK && client.keysManaged()) { bindButton(canvas, Bind.FREELOOK, x, first, w, 22); first += rowHeight; reserved += rowHeight; }
        if (module == Module.SNAPLOOK && client.keysManaged()) { bindButton(canvas, Bind.SNAPLOOK, x, first, w, 22); first += rowHeight; reserved += rowHeight; }
        if (module == Module.RECONNECT && client.keysManaged()) { bindButton(canvas, Bind.RECONNECT, x, first, w, 22); first += rowHeight; reserved += rowHeight; }
        if (module == Module.STOPWATCH && client.keysManaged()) {
            int half = (w - 4) / 2;
            bindButton(canvas, Bind.TIMER, x, first, half, 22);
            bindButton(canvas, Bind.TIMER_RESET, x + half + 4, first, half, 22);
            first += rowHeight; reserved += rowHeight;
        }
        int capacity = Math.max(1, (height - reserved) / rowHeight);
        settingsScroll = clamp(settingsScroll, 0, Math.max(0, options.size() - capacity));
        for (int i = settingsScroll; i < Math.min(options.size(), settingsScroll + capacity); i++) {
            final Setting setting = options.get(i);
            int cy = first + (i - settingsScroll) * rowHeight, value = client.setting(module, setting);
            int sliderWidth = Math.min(180, Math.max(112, w / 2));
            List<String> choices = client.choices.get(setting);
            if (choices != null && !choices.isEmpty()) {
                int index = Math.min(value,choices.size()-1);
                canvas.text(fit(canvas, setting.label, w-sliderWidth-8),x,cy+7,MUTED);
                button(canvas,fit(canvas,choices.get(index),sliderWidth-10),x+w-sliderWidth,cy,sliderWidth,23,QUIET,TEXT,()->{
                    client.setting(module,setting,(index+1)%choices.size()); client.save();
                });
                continue;
            }
            boolean numeric = !setting.color() && !setting.toggle() && setting != Setting.ALIGN && setting != Setting.WEATHER_MODE;
            canvas.text(fit(canvas, setting.label, w - (numeric ? sliderWidth + 8 : 85)), x, cy + 7, MUTED);
            if (setting.color()) {
                canvas.rect(x + w - 76, cy + 6, 12, 12, value);
                button(canvas, "Change", x + w - 59, cy, 59, 23, QUIET, TEXT, () -> { colorSetting = setting; draftAlpha = client.setting(module, CairnClient.alphaSetting(setting)); setDraft(client.setting(module, setting)); hexFocus = false; colorError = null; focus = 0; brightnessAxis = false; });
            } else if (setting.toggle()) {
                settingToggle(canvas, value == 1, x + w - 64, cy, () -> { client.setting(module, setting, value == 1 ? 0 : 1); client.save(); });
            } else if (setting == Setting.ALIGN) button(canvas, new String[] { "Left", "Center", "Right" }[value], x + w - 78, cy, 78, 23, SURFACE, TEXT, () -> { client.setting(module, setting, (value + 1) % 3); client.save(); });
            else if (setting == Setting.WEATHER_MODE) button(canvas, new String[] { "Clear", "Rain", "Thunder" }[value], x + w - 78, cy, 78, 23, SURFACE, TEXT, () -> { client.setting(module, setting, (value + 1) % 3); client.save(); });
            else settingSlider(canvas, module, setting, x + w - sliderWidth, cy, sliderWidth);
        }
        int foot = y + Math.max(48, height - 24);
        if (!options.isEmpty()) {
            button(canvas, "Up", x, foot, 31, 22, QUIET, MUTED, () -> settingsScroll = Math.max(0, settingsScroll - 1));
            button(canvas, "Down", x + 35, foot, 43, 22, QUIET, MUTED, () -> settingsScroll++);
        }
        button(canvas, "Reset", x + w - 57, foot, 57, 22, QUIET, MUTED, () -> client.reset(module));
    }
    private void settingSlider(Canvas canvas, Module module, Setting setting, int x, int y, int width) {
        int index = controls.size(), value = client.setting(module, setting);
        String label = String.valueOf(value) + (setting == Setting.SCALE || setting == Setting.OPACITY || setting == Setting.TEXT_ALPHA || setting == Setting.ACCENT_ALPHA ? "%" : "");
        canvas.text(label, x, y + 7, TEXT);
        int trackX = x + 42, trackWidth = width - 50;
        Slider slider = new Slider(module, setting, trackX, trackWidth);
        if (activeSlider != null && activeSlider.module == module && activeSlider.setting == setting) { activeSlider.x = trackX; activeSlider.width = trackWidth; }
        int progress = Math.round((value - setting.min) / (float) (setting.max - setting.min) * trackWidth);
        rounded(canvas, trackX, y + 10, trackWidth, 4, 2, Ui.EDGE_HOVER);
        if (progress > 0) rounded(canvas, trackX, y + 10, progress, 4, 2, PRIMARY);
        rounded(canvas, trackX + progress - 4, y + 7, 8, 10, 4, ACCENT);
        if (focus == index) canvas.rect(x, y + 22, width, 1, ACCENT);
        controls.add(new Control(x, y, width, 23, null, slider));
    }
    private void settingToggle(Canvas canvas, boolean enabled, int x, int y, Runnable action) {
        int index = controls.size();
        boolean hover = over(x, y, 64, 23);
        float position = anim("t" + x + ":" + y, enabled ? 1 : 0, 14);
        if (hover) Ui.rounded(canvas, x, y, 64, 23, 5, Ui.CARD_HOVER);
        canvas.text(enabled ? "On" : "Off", x + 6, y + 8, enabled ? Ui.accentText : Ui.FAINT);
        Ui.toggle(canvas, x + 34, y + 6, position, hover);
        if (focus == index) canvas.rect(x + 34, y + 20, 24, 1, Ui.accent);
        controls.add(new Control(x, y, 64, 23, action));
    }
    private void applyColor() {
        if (!readHex()) { colorError = accentPicker ? "Use six hex digits" : "Use RRGGBB or RRGGBBAA."; return; }
        if (accentPicker) {
            client.setOption("ui.theme", String.format(Locale.ROOT, "#%06X", draftRgb));
            dismissPicker();
            return;
        }
        client.setting(client.selected(), colorSetting, draftRgb);
        client.setting(client.selected(), CairnClient.alphaSetting(colorSetting), draftAlpha);
        client.save(); dismissPicker();
    }
    private void setDraft(int rgb) {
        draftRgb = rgb & 0xffffff;
        float[] hsv = java.awt.Color.RGBtoHSB(draftRgb >> 16 & 255, draftRgb >> 8 & 255, draftRgb & 255, null);
        hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2]; syncHex();
    }
    private void syncHex() {
        draftRgb = java.awt.Color.HSBtoRGB(hue, saturation, brightness) & 0xffffff;
        hex = String.format(Locale.ROOT, accentPicker ? "%06X" : "%06X%02X", draftRgb, Math.round(draftAlpha * 255 / 100f));
        hexSelected = false;
    }
    private boolean readHex() {
        if (hex.length() != 6 && hex.length() != 8) return false;
        try {
            int rgb = (int) Long.parseLong(hex.substring(0, 6), 16);
            float[] hsv = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
            draftRgb = rgb; hue = hsv[0]; saturation = hsv[1]; brightness = hsv[2];
            if (hex.length() == 8) draftAlpha = Math.round(Integer.parseInt(hex.substring(6), 16) * 100 / 255f);
            return true;
        } catch (NumberFormatException e) { return false; }
    }
    private void checker(Canvas canvas, int x, int y, int w, int h) {
        for (int row = 0; row < h; row += 8) for (int col = 0; col < w; col += 8)
            canvas.rect(x + col, y + row, Math.min(8, w - col), Math.min(8, h - row), ((row / 8 + col / 8) & 1) == 0 ? 0xff757b84 : 0xffaeb5bf);
    }
    private void colorControl(int kind, int x, int y, int w, int h) {
        colorControls.put(controls.size(), kind);
        if (colorDrag == kind) { colorX = x; colorY = y; colorWidth = w - 1; colorHeight = h - 1; }
        controls.add(new Control(x, y, w, h, () -> { colorDrag = kind; colorX = x; colorY = y; colorWidth = w - 1; colorHeight = h - 1; drag(mouseX, lastMouseY); }));
    }
    private void colorPicker(Canvas canvas, int x, int y, int w, int h) {
        canvas.text(fit(canvas, colorError != null ? colorError : accentPicker ? "Custom accent" : client.selected().title + " / " + colorSetting.label, w), x, y + 2, TEXT);
        int pw = Math.min(256, w), ph = Math.max(20, Math.min(144, h - (accentPicker ? 92 : 108))), py = y + 18;
        canvas.rect(x, py, pw, ph, java.awt.Color.HSBtoRGB(hue, 1, 1));
        for (int i = 0; i < 64; i++) {
            int left = i * pw / 64, right = (i + 1) * pw / 64;
            canvas.rect(x + left, py, right - left, ph, ((255 - i * 255 / 63) << 24) | 0xffffff);
        }
        for (int i = 0; i < 64; i++) {
            int top = i * ph / 64, bottom = (i + 1) * ph / 64;
            if (bottom > top) canvas.rect(x, py + top, pw, bottom - top, i * 255 / 63 << 24);
        }
        int sx = x + Math.round(saturation * (pw - 1)), sy = py + Math.round((1 - brightness) * (ph - 1));
        canvas.rect(clamp(sx - 3, x, x + pw - 7), clamp(sy - 3, py, py + ph - 7), 7, 7, 0xff000000);
        canvas.rect(clamp(sx - 2, x + 1, x + pw - 6), clamp(sy - 2, py + 1, py + ph - 6), 5, 5, TEXT);
        colorControl(1, x, py, pw, ph);
        int hy = py + ph + 6, ay = hy + 16, hx = x + 42, hw = pw - 42, ax = x + 74, aw = pw - 74;
        canvas.text("Hue", x, hy + 1, MUTED);
        if (!accentPicker) {
            canvas.text("Alpha " + draftAlpha + "%", x, ay + 1, MUTED);
            checker(canvas, ax, ay, aw, 10);
        }
        for (int i = 0; i < 64; i++) {
            int left = i * hw / 64, right = (i + 1) * hw / 64;
            canvas.rect(hx + left, hy, right - left, 10, java.awt.Color.HSBtoRGB(i / 63f, 1, 1));
            left = i * aw / 64; right = (i + 1) * aw / 64;
            if (!accentPicker) canvas.rect(ax + left, ay, right - left, 10, (i * 255 / 63 << 24) | draftRgb);
        }
        int hueMarker = hx + Math.round(hue * (hw - 4)), alphaMarker = ax + Math.round(draftAlpha / 100f * (aw - 4));
        canvas.rect(hueMarker, hy - 1, 4, 12, 0xff000000); canvas.rect(hueMarker + 1, hy, 2, 10, TEXT);
        if (!accentPicker) { canvas.rect(alphaMarker, ay - 1, 4, 12, 0xff000000); canvas.rect(alphaMarker + 1, ay, 2, 10, TEXT); }
        colorControl(2, hx, hy, hw, 10); if (!accentPicker) colorControl(3, ax, ay, aw, 10);
        for (Map.Entry<Integer, Integer> field : colorControls.entrySet()) if (field.getKey() == focus) {
            Control c = controls.get(focus); canvas.rect(c.x, c.y + c.h - 1, c.w, 1, ACCENT);
        }
        int hexY = accentPicker ? ay : ay + 16, actionY = hexY + 26;
        button(canvas, "#" + hex + (hexFocus ? "_" : ""), x, hexY, Math.min(pw, 150), 20, SURFACE, TEXT, () -> { hexFocus = true; hexSelected = true; });
        checker(canvas, x + 158, hexY, pw - 158, 20);
        canvas.rect(x + 158, hexY, pw - 158, 20, (draftAlpha * 255 / 100 << 24) | draftRgb);
        button(canvas, "Apply color", x, actionY, 90, 22, PRIMARY, TEXT, () -> applyColor());
        button(canvas, "Cancel", x + 98, actionY, 65, 22, SURFACE, TEXT, this::dismissPicker);
        if (w >= 500) {
            int px = x + pw + 20, previewWidth = w - pw - 20;
            canvas.text("Live preview", px, py, TEXT);
            checker(canvas, px, py + 18, previewWidth, Math.min(120, ph));
            client.renderColorPreview(previewCanvas, client.selected(), colorSetting, draftRgb, draftAlpha, px + 8, py + 26, previewWidth - 16, Math.min(104, ph - 16));
        }

    }

    private void section(Canvas canvas, String title, String note, int x, int y, int w) {
        canvas.text(title, x, y, TEXT);
        if (note != null) canvas.text(fit(canvas, note, w - canvas.textWidth(title) - 10), x + canvas.textWidth(title) + 8, y, Ui.FAINT);
    }
    private void waypointsPage(Canvas canvas, int x, int y, int w, int h) {
        final Waypoints points = client.waypoints;
        boolean here = points.inWorld();
        String hint = waypointField.isEmpty() && !waypointFocus ? (here ? "Name a waypoint where you stand..." : "Join a world first") : waypointField + (waypointFocus ? "_" : "");
        int fieldW = w - 96;
        button(canvas, hint, x, y, fieldW, 22, Ui.INPUT, waypointField.isEmpty() && !waypointFocus ? Ui.FAINT : TEXT, () -> { if (points.inWorld()) waypointFocus = true; });
        button(canvas, "Add here", x + fieldW + 6, y, 90, 22, here ? PRIMARY : SURFACE, here ? TEXT : MUTED, () -> { points.addHere(waypointField); waypointField = ""; waypointFocus = false; });
        boolean deaths = !"false".equals(client.option("waypoints.death", "true"));
        int row = y + 32;
        if (!client.mapActions.isEmpty() && (client.enabled(Module.WORLD_MAP) || client.enabled(Module.MINIMAP))) {
            Ui.outlined(canvas, x, row, w, 30, 7, Ui.accentSoft, Ui.accentDim);
            NavIcons.draw(canvas, "Map", x + 10, row + 9, Ui.accentText);
            if (w >= 410) canvas.text("World map", x + 28, row + 11, TEXT);
            int bx = x + w - 6;
            List<Map.Entry<String, Runnable>> actions = new ArrayList<Map.Entry<String, Runnable>>(client.mapActions.entrySet());
            for (int i = actions.size() - 1; i >= 0; i--) {
                if (!client.enabled(Module.WORLD_MAP) && actions.get(i).getKey().equals("Open map")) continue;
                final Runnable action = actions.get(i).getValue();
                int bw = canvas.textWidth(actions.get(i).getKey()) + 18;
                bx -= bw;
                button(canvas, actions.get(i).getKey(), bx, row + 5, bw, 20, i == 0 ? PRIMARY : SURFACE, TEXT, () -> { client.requestMenuClose(); action.run(); });
                bx -= 4;
            }
            row += 38;
        }
        List<Waypoints.Point> list = points.here();
        if (list.isEmpty()) {
            Ui.outlined(canvas, x, row, w, 74, 8, Ui.CARD, Ui.EDGE);
            NavIcons.draw(canvas, "Waypoints", x + 14, row + 14, Ui.accentText);
            canvas.text(here ? "No waypoints in this world yet" : "Waypoints live per world and dimension", x + 34, row + 16, TEXT);
            canvas.text(fit(canvas, here ? "Type a name above and press Add here. Deaths are saved for you." : "Open this page in a world to add the spot you stand on.", w - 48), x + 34, row + 30, Ui.MUTED);
            canvas.text(fit(canvas, "Turn on the Waypoints HUD module to see distance and direction.", w - 48), x + 34, row + 46, Ui.FAINT);
        } else {
            int rowH = 30, capacity = Math.max(1, (y + h - 34 - row) / rowH);
            waypointsScroll = clamp(waypointsScroll, 0, Math.max(0, list.size() - capacity));
            for (int i = waypointsScroll; i < Math.min(list.size(), waypointsScroll + capacity); i++) {
                final Waypoints.Point p = list.get(i);
                int cy = row + (i - waypointsScroll) * rowH;
                boolean tracking = points.tracking(p);
                Ui.outlined(canvas, x, cy, w, rowH - 4, 6, tracking ? Ui.accentSoft : Ui.CARD, tracking ? Ui.accentDim : Ui.EDGE);
                Ui.rounded(canvas, x + 8, cy + 8, 10, 10, 5, p.color);
                controls.add(new Control(x + 6, cy + 4, 14, 18, () -> points.recolor(p)));
                canvas.text(fit(canvas, p.name, 120), x + 26, cy + 5, TEXT);
                canvas.text(fit(canvas, p.x + " " + p.y + " " + p.z + " · " + Waypoints.niceDimension(p.dimension), 170), x + 26, cy + 15, Ui.FAINT);
                if (here) canvas.text(points.distance(p) + "m " + points.arrow(p), x + 200, cy + 9, Ui.MUTED);
                button(canvas, tracking ? "Tracking" : "Track", x + w - 128, cy + 3, 62, 19, tracking ? SOFT : SURFACE, tracking ? ACCENT : TEXT, () -> points.track(p));
                button(canvas, "Delete", x + w - 62, cy + 3, 58, 19, SURFACE, MUTED, () -> points.remove(p));
            }
        }
        int foot = y + h - 22;
        settingToggle(canvas, deaths, x, foot, () -> client.setOption("waypoints.death", String.valueOf(!deaths)));
        canvas.text("Save a waypoint where I die", x + 70, foot + 7, Ui.MUTED);
        String where = client.cloud.enabled() && client.cloud.lastSync() > 0 ? ", synced with Cloud" : ", on this computer";
        String saved = points.count() + " saved in all worlds" + where;
        canvas.text(fit(canvas, saved, w - 260), x + w - Math.min(w - 260, canvas.textWidth(saved)), foot + 7, Ui.FAINT);
    }
    private void cloudPage(Canvas canvas, int x, int y, int w, int h) {
        final CloudSync cloud = client.cloud;
        final Cosmetics cosmetics = client.cosmetics;
        cosmetics.wantStats();
        int cardW = (w - 16) / 3;
        String[][] stats = {
            { cosmetics.online() >= 0 ? String.valueOf(cosmetics.online()) : "-", "online now" },
            { cosmetics.total() >= 0 ? String.valueOf(cosmetics.total()) : "-", "Cairn players" },
            { cosmetics.peak() >= 0 ? String.valueOf(cosmetics.peak()) : "-", "most online" } };
        for (int i = 0; i < 3; i++) {
            int cx = x + i * (cardW + 8);
            Ui.outlined(canvas, cx, y, cardW, 50, 8, Ui.CARD, Ui.EDGE);
            canvas.textScaled(stats[i][0], cx + 12, y + 10, i == 0 ? Ui.accentText : TEXT, 2f, false);
            canvas.text(fit(canvas, stats[i][1], cardW - 16), cx + 8, y + 32, Ui.FAINT);
        }
        if (h < 207 || w < 410) {
            int row = y + 57;
            canvas.text(fit(canvas, "Sync settings and waypoints", w), x, row, TEXT);
            canvas.text(fit(canvas, cosmetics.signedIn() ? cloud.status() : cosmetics.status(), w), x, row + 14, MUTED);
            int by = row + 30;
            settingToggle(canvas, cloud.enabled(), x, by, () -> cloud.enabled(!cloud.enabled()));
            canvas.text("Auto", x + 65, by + 7, MUTED);
            int bw = (w - 100) / 2;
            button(canvas, "Sync now", x + 96, by, bw, 22, SURFACE, TEXT, cloud::syncNow);
            button(canvas, "Download", x + 100 + bw, by, bw, 22, SURFACE, TEXT, cloud::downloadNow);
            return;
        }
        int row = y + 64;
        Ui.outlined(canvas, x, row, w, 118, 8, Ui.CARD, Ui.EDGE);
        NavIcons.draw(canvas, "Cloud", x + 14, row + 14, Ui.accentText);
        canvas.text("Sync settings and waypoints", x + 34, row + 14, TEXT);
        boolean signed = cosmetics.signedIn();
        canvas.text(fit(canvas, signed ? cloud.status() : cosmetics.status(), w - 48), x + 34, row + 28, signed ? Ui.MUTED : Ui.WARN);
        String detail = cloud.lastSync() > 0 ? "Last sync " + CloudSync.ago(cloud.lastSync()) + (cloud.files() > 0 ? " · " + cloud.files() + " files" : "") : "Not synced on this computer yet";
        canvas.text(fit(canvas, detail, w - 48), x + 34, row + 42, Ui.FAINT);
        canvas.text(fit(canvas, "Every module setting, HUD layout, theme and waypoint, plus RexWorldMap waypoints.", w - 48), x + 34, row + 58, Ui.FAINT);
        int by = row + 84;
        settingToggle(canvas, cloud.enabled(), x + 34, by, () -> cloud.enabled(!cloud.enabled()));
        canvas.text("Auto sync", x + 104, by + 7, Ui.MUTED);
        button(canvas, cloud.busy() ? "Syncing..." : "Sync now", x + w - 222, by, 100, 22, signed ? PRIMARY : SURFACE, TEXT, () -> cloud.syncNow());
        button(canvas, "Download", x + w - 114, by, 100, 22, SURFACE, signed ? TEXT : MUTED, () -> cloud.downloadNow());
        String server = cosmetics.server() == null ? "No cloud server set" : cosmetics.server().replaceFirst("^https?://", "");
        canvas.text(fit(canvas, "Cloud: " + server + " · Only Microsoft accounts can sign in.", w), x, row + 128, Ui.FAINT);
    }
    /** A choice card with a miniature of the menu in that look. */
    private void lookCard(Canvas canvas, String name, int x, int y, int w, boolean on, int bg, int side, int card, Runnable action) {
        boolean hover = over(x, y, w, 42);
        Ui.outlined(canvas, x, y, w, 42, 7, hover ? Ui.CARD_HOVER : Ui.CARD, on ? Ui.accent : Ui.EDGE);
        int pw = Math.min(46, w / 2 - 4);
        if (pw >= 24) {
            canvas.rect(x + 6, y + 6, pw, 30, Ui.EDGE);
            canvas.rect(x + 7, y + 7, pw - 2, 28, bg);
            canvas.rect(x + 7, y + 7, pw / 4, 28, side);
            canvas.rect(x + 8, y + 10, pw / 4 - 2, 3, Ui.accent);
            canvas.rect(x + 9 + pw / 4, y + 10, pw - pw / 4 - 5, 8, card);
            canvas.rect(x + 9 + pw / 4, y + 21, pw - pw / 4 - 5, 8, card);
        }
        int tx = pw >= 24 ? x + pw + 12 : x + 8;
        canvas.text(fit(canvas, name, x + w - tx - 6), tx, y + 12, on ? TEXT : Ui.MUTED);
        if (on) canvas.text(fit(canvas, "In use", x + w - tx - 6), tx, y + 24, Ui.accentText);
        controls.add(new Control(x, y, w, 42, action));
    }
    private int preferenceTab;
    private void prefsPage(Canvas canvas, int x, int y, int w, int h) {
        String[] tabs={"Appearance","Interface","Keybinds"};
        int width=Math.min(98,w/3);
        for(int i=0;i<tabs.length;i++) {
            final int t=i;
            button(canvas,tabs[i],x+i*width,y,width-4,21,t==preferenceTab?SOFT:QUIET,t==preferenceTab?ACCENT:TEXT,()->preferenceTab=t);
        }
        y+=29;
        if(preferenceTab==2) {
            if(!client.keysManaged()) { canvas.text("Use Minecraft Controls",x,y,TEXT); return; }
            canvas.text(fit(canvas,client.binding()?"Press a key or mouse button. Esc cancels.":"Choose a binding to change it.",w),x,y+1,MUTED);
            int half=(w-6)/2, step=Math.min(46,Math.max(17,(h-43)/4));
            Bind[] binds={Bind.MENU,Bind.ZOOM,Bind.FREELOOK,Bind.PERSPECTIVE,Bind.SNAPLOOK,Bind.RECONNECT,Bind.TIMER,Bind.TIMER_RESET};
            for (int i = 0; i < binds.length; i++) {
                Bind bind = binds[i];
                int left = x + i % 2 * (half + 6), top = y + 14 + i / 2 * step;
                if (half < 160 || step < 32) {
                    bindButton(canvas, bind, left, top, half, step - 3);
                    continue;
                }
                boolean waiting = client.listening() == bind;
                boolean hover = over(left, top, half, step - 5);
                int mid = top + (step - 5) / 2;
                Ui.rounded(canvas, left, top, half, step - 5, 7, waiting ? SOFT : hover ? Ui.CARD_HOVER : Ui.CARD);
                Ui.symbol(canvas, CairnClient.mouseCode(client.keyCode(bind)) ? 16 : 15, left + 10, mid - 8, 16, waiting ? ACCENT : MUTED);
                String key = waiting ? "Listening..." : fit(canvas, client.keyName(bind), half / 2 - 18);
                int keyWidth = canvas.textWidth(key) + 14, keyX = left + half - keyWidth - 9;
                canvas.text(fit(canvas, bind.label, keyX - left - 36), left + 32, mid - 4, TEXT);
                Ui.outlined(canvas, keyX, mid - 9, keyWidth, 18, 5, Ui.RAISED, waiting ? ACCENT : Ui.EDGE);
                canvas.text(key, keyX + 7, mid - 4, Ui.accentText);
                controls.add(new Control(left, top, half, step - 5, () -> client.listen(bind)));
            }
            return;
        }
        if(preferenceTab==1) {
            interfacePage(canvas,x,y,w,h-29);
            return;
        }
        if(h<215 || w<365) {
            String[] options={"ui.mode","ui.style","ui.theme"};
            String[][] choices={Ui.MODES,Ui.STYLES,Ui.THEMES};
            for(int i=0;i<3;i++) {
                String key=options[i]; String[] names=choices[i];
                String current=client.option(key,names[0]);
                button(canvas,current,x,y+i*21,w,18,QUIET,TEXT,()->client.setOption(key,names[(Arrays.asList(names).indexOf(current)+1)%names.length]));
            }
            button(canvas, "Custom color", x, y + 63, w, 18, SOFT, ACCENT, this::pickAccent);
            return;
        }
        section(canvas, "Look", "Dark or light, solid or see-through glass", x, y, w);
        String mode = client.option("ui.mode", "Dark"), style = client.option("ui.style", "Solid");
        int lookHalf = (w - 10) / 2, cardW = (lookHalf - 6) / 2;
        for (int i = 0; i < 2; i++) {
            final String m = Ui.MODES[i], st = Ui.STYLES[i];
            boolean lightCard = i == 1;
            int dark = lightCard ? 0xffeef1f5 : 0xff10141b, side = lightCard ? 0xffdfe4ea : 0xff0a0d12, card = lightCard ? 0xffffffff : 0xff1a2029;
            lookCard(canvas, m, x + i * (cardW + 6), y + 14, cardW, m.equalsIgnoreCase(mode), dark, side, card, () -> client.setOption("ui.mode", m));
            int glassBg = Ui.light ? 0xfff3f5f8 : 0xff0d1016;
            lookCard(canvas, st, x + lookHalf + 10 + i * (cardW + 6), y + 14, cardW, st.equalsIgnoreCase(style), i == 1 ? Ui.alpha(glassBg, .45f) : glassBg, i == 1 ? Ui.alpha(glassBg, .3f) : Ui.mix(glassBg, 0xff000000, Ui.light ? .06f : .3f), i == 1 ? Ui.alpha(Ui.CARD | 0xff000000, .55f) : Ui.CARD | 0xff000000, () -> client.setOption("ui.style", st));
        }
        y += 70;
        section(canvas, "Accent", "Color for highlights and switches", x, y, w);
        String current = client.option("ui.theme", "Ember");
        int sw = Math.min(82,(w - (Ui.THEMES.length - 1) * 6) / Ui.THEMES.length);
        for (int i = 0; i < Ui.THEMES.length; i++) {
            final String name = Ui.THEMES[i];
            int sx = x + i * (sw + 6), sy = y + 14;
            boolean on = name.equalsIgnoreCase(current), hover = over(sx, sy, sw, 42);
            Ui.outlined(canvas, sx, sy, sw, 42, 7, hover ? Ui.CARD_HOVER : Ui.CARD, on ? Ui.accentOf(name) : Ui.EDGE);
            // A tiny menu drawn in that accent: sidebar line, a header bar and a switch.
            Ui.rounded(canvas, sx + 6, sy + 6, 4, 18, 2, Ui.accentOf(name));
            Ui.rounded(canvas, sx + 13, sy + 6, sw - 19, 5, 2, Ui.mix(Ui.RAISED | 0xff000000, Ui.accentOf(name), .35f));
            Ui.rounded(canvas, sx + 13, sy + 14, sw - 34, 3, 1, Ui.EDGE_HOVER);
            Ui.rounded(canvas, sx + sw - 18, sy + 14, 12, 6, 3, Ui.accentOf(name));
            canvas.text(fit(canvas, name, sw - 12), sx + 6, sy + 29, on ? TEXT : Ui.MUTED);
            controls.add(new Control(sx, sy, sw, 42, () -> client.setOption("ui.theme", name)));
        }
        Ui.rounded(canvas, x, y + 66, 147, 26, 9, Ui.CARD);
        Ui.rounded(canvas, x + 7, y + 71, 16, 16, 8, Ui.accent);
        canvas.text("Custom color", x + 30, y + 75, TEXT);
        canvas.text(String.format(Locale.ROOT, "#%06X", Ui.accent & 0xffffff), x + 98, y + 75, ACCENT);
        controls.add(new Control(x, y + 66, 147, 26, this::pickAccent));
    }
    private void interfacePage(Canvas canvas,int x,int y,int w,int h) {
        String[] names={"Menu animations","Cairn title screen","Show cosmetics","Death waypoints","Smooth menu font","Smooth HUD font"};
        String[] keys={"ui.animations","","cosmetics.show","waypoints.death","ui.font","hud.font"};
        int half=(w-6)/2,step=Math.min(30,Math.max(20,(h-4)/3));
        for(int i=0;i<names.length;i++) {
            final int k=i;
            boolean on=i==1?client.cairnTitle():i==4?client.smoothMenus():i==5?client.smoothHud():!"false".equals(client.option(keys[i],"true"));
            int left=x+i%2*(half+6),top=y+i/2*step;
            Ui.rounded(canvas,left,top,half,step-3,5,Ui.CARD);
            canvas.text(fit(canvas,names[i],half-44),left+6,top+(step-11)/2,TEXT);
            Ui.toggle(canvas,left+half-30,top+(step-15)/2,on?1:0,over(left,top,half,step-3));
            controls.add(new Control(left,top,half,step-3,()->{
                if(k==1) client.toggle(Module.TITLE_TWEAKER);
                else client.setOption(keys[k],k>=4?(on?"minecraft":"smooth"):String.valueOf(!on));
            }));
        }
        if(h<step*3+42) return;
        int row=y+step*3+6;
        section(canvas,"Presets",null,x,row,w);
        String[] namesPreset={"Minimal","Combat","Explore"};
        for(int i=0;i<3;i++) {
            final int preset=i;
            button(canvas,namesPreset[i],x+i*(w/3),row+13,w/3-4,20,SURFACE,TEXT,()->client.preset(preset));
        }
    }
}
