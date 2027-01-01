package app.cairn.client;

import java.nio.file.*;
import java.util.*;
import app.cairn.client.CairnClient.Module;
import app.cairn.client.CairnClient.Setting;
import app.cairn.client.CairnClient.Bind;

public final class ClientInteractionTest {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static final class Label {
        final String text; final int x, y;
        Label(String text, int x, int y) { this.text = text; this.x = x; this.y = y; }
    }
    private static final class Canvas implements CairnClient.Canvas {
        final int width, height;
        int measures;
        int switchX, switchY, closeX, closeY;
        boolean nativeScale;
        public int guiScale() { return nativeScale ? 2 : 0; }
        final List<Label> labels = new ArrayList<Label>();
        final List<Integer> colors = new ArrayList<Integer>();
        int icons;
        final List<Object> drawnIcons = new ArrayList<Object>();
        Canvas(int width, int height) { this.width = width; this.height = height; }
        public void rect(int x, int y, int w, int h, int color) { check(x >= 0 && y >= 0 && w >= 0 && h >= 0 && x + w <= width && y + h <= height, "Rectangle outside " + width + "x" + height + ": " + x + "," + y + "," + w + "," + h); colors.add(color);
        }
        public void glyphs(String key, int tw, int th, float x, float y, float scale, int[] cells, int n, int color) {
            if (key.equals("font/controls") && cells[2] == 7 * cells[4] && cells[4] * scale == 16) {
                closeX = (int) x + 8;
                closeY = (int) y + 8;
            }
            if (!key.equals("font/coverage")) return;
            check(scale == .5f && n == 4, "Corners use the native 2x framebuffer density");
            for (int i = 0; i < n * 6; i += 6)
                check(cells[i+2]+cells[i+4] <= tw && cells[i+3]+cells[i+5] <= th, "Corner within texture");
            if (switchX == 0 && (cells[6] + cells[4]) * scale == 24 && cells[5] * scale == 6
                    && labels.stream().anyMatch(l -> l.text.equals("FPS"))) {
                switchX = (int) x + 12;
                switchY = (int) y + 6;
            }
        }
        public void icon(Object icon, int x, int y, int size) { icons++; drawnIcons.add(icon); check(x >= 0 && y >= 0 && x + size <= width && y + size <= height, "Icon outside viewport"); }
        public int textWidth(String text) { measures++; return text.length() * 6; }
        public void text(String text, int x, int y, int color) { textScaled(text, x, y, color, 1, false); }
        public void textScaled(String text, int x, int y, int color, float scale, boolean shadow) {
            check(x >= 0 && y >= 0 && x + Math.round(text.length() * 6 * scale) <= width && y + Math.round(9 * scale) <= height, "Text outside viewport: " + text);
            labels.add(new Label(text, x, y));
        }
        void render(CairnClient client) { closeX = 0; labels.clear(); client.renderMenu(this, width, height, 0, 0); }
        void click(CairnClient client, String label) {
            if (!clickIf(client, label)) throw new AssertionError("Control not visible: " + label);
        }
        boolean clickIf(CairnClient client, String label) {
            for (Label item : labels) if (item.text.equals(label)) { client.mouseDown(width, height, item.x + 1, item.y + 1); render(client); return true; }
            return false;
        }
        void clickSwitch(CairnClient client) {
            check(switchX > 0, "FPS switch is visible");
            client.mouseDown(width, height, switchX, switchY);
            render(client);
        }
    }
    private static boolean overlaps(int[] a, int[] b) { return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3]; }
    private static void mouseButtonsAndCards(Path parent) throws Exception {
        for (int[] buttons : new int[][] { { 0, 1 }, { 1, 3 } }) {
            CairnClient client = new CairnClient(Files.createTempDirectory(parent, "mouse-"));
            for (int i = 0; i < 2; i++) client.mouseClick(buttons[0], buttons[0], buttons[1]);
            for (int i = 0; i < 3; i++) client.mouseClick(buttons[1], buttons[0], buttons[1]);
            client.mouseClick(42, buttons[0], buttons[1]);
            client.setting(Module.KEYSTROKES, Setting.KEY_SIZE, 36);
            Canvas hud = new Canvas(960, 540);
            client.renderHud(hud, 960, 540);
            check(client.state(Module.CPS).value.equals("2 / 3 CPS"), "Native mouse codes preserve independent left/right counters");
            Label left = null, right = null;
            for (Label label : hud.labels) {
                if (label.text.equals("2 CPS")) left = label;
                if (label.text.equals("3 CPS")) right = label;
            }
            check(left != null && right != null && left.x < right.x, "CPS labels stay under the matching mouse button");
        }
        for (int[] size : new int[][] { { 320, 240 }, { 427, 240 }, { 640, 360 }, { 960, 540 } }) {
            CairnClient client = new CairnClient(Files.createTempDirectory(parent, "cards-"));
            Canvas canvas = new Canvas(size[0], size[1]);
            canvas.nativeScale = true;
            canvas.render(client);
            canvas.clickSwitch(client);
            check(!client.enabled(Module.FPS), "The first card's switch disables FPS");
            canvas.clickSwitch(client);
            check(client.enabled(Module.FPS), "The switch enables FPS again");
            canvas.click(client, "FPS");
            check(canvas.labels.stream().anyMatch(label -> label.text.startsWith("Scale")), "Clicking the card opens settings instead of silently selecting it");
            check(canvas.closeX > 0, "Close icon visible in module settings");
            client.mouseDown(canvas.width, canvas.height, canvas.closeX, canvas.closeY);
            check(client.consumeMenuClose() && !client.consumeMenuClose(), "Close is a one-shot action for the game adapter");
        }
    }
    private static void layoutAndKeys(Path parent) throws Exception {
        Path directory = Files.createTempDirectory(parent, "layout-");
        Files.createDirectories(directory.resolve("config"));
        // Positions older builds wrote for every module, plus one the player really moved.
        Files.write(directory.resolve("config/cairn-client.properties"), Arrays.asList("FPS.x=12", "FPS.y=12", "COORDINATES.x=12", "COORDINATES.y=40", "CPS.x=110", "CPS.y=112", "PING.x=300", "PING.y=200"));
        CairnClient client = new CairnClient(directory);
        check(!client.state(Module.FPS).placed && !client.state(Module.CPS).placed && client.state(Module.PING).placed, "Legacy default slots count as unplaced");
        for (String preset : new String[] { "Minimal", "Combat", "Explore", "All" }) {
            if (preset.equals("All")) { for (Module module : Module.values()) if (!client.enabled(module)) client.toggle(module); }
            else client.preset(preset.equals("Minimal") ? 0 : preset.equals("Combat") ? 1 : 2);
            for (int[] size : new int[][] { { 427, 240 }, { 640, 360 }, { 960, 540 } }) {
                client.value(Module.FPS, "144 FPS"); client.value(Module.COORDINATES, "XYZ 1234 64 -5678");
                client.renderHud(new Canvas(size[0], size[1]), size[0], size[1]);
                List<int[]> boxes = new ArrayList<int[]>();
                List<Module> shown = new ArrayList<Module>();
                for (Module module : Module.values()) if (client.enabled(module) && module.hud && module != Module.CROSSHAIR) { boxes.add(client.bounds(module)); shown.add(module); }
                // A screen too small for everything may clamp; the common sizes must not overlap.
                if (size[1] >= 360 || !preset.equals("All")) for (int i = 0; i < boxes.size(); i++) for (int j = i + 1; j < boxes.size(); j++) check(!overlaps(boxes.get(i), boxes.get(j)), preset + " preset overlaps at " + size[0] + "x" + size[1] + ": " + shown.get(i) + Arrays.toString(boxes.get(i)) + " / " + shown.get(j) + Arrays.toString(boxes.get(j)));
            }
        }
        int[] fps = client.bounds(Module.FPS);
        client.value(Module.FPS, "9 FPS"); client.renderHud(new Canvas(960, 540), 960, 540);
        int narrow = client.bounds(Module.FPS)[2];
        client.value(Module.FPS, "1440 FPS"); client.renderHud(new Canvas(960, 540), 960, 540);
        check(narrow < fps[2] + 30 && client.bounds(Module.FPS)[2] > narrow, "Panels fit their text");
        client.setting(Module.FPS, Setting.AUTO_WIDTH, 0);
        check(client.bounds(Module.FPS)[2] == 150, "Fixed width still available");
        client.save();
        check(!new String(Files.readAllBytes(directory.resolve("config/cairn-client.properties")), "UTF-8").contains("FPS.x="), "Unplaced widgets do not pin a position");

        check(!client.keysManaged(), "Forge keeps vanilla key bindings");
        client.manageKeys(344, "Right Shift", 67, "C");
        Canvas canvas = new Canvas(800, 600); canvas.render(client);
        canvas.click(client, "Menu key: Right Shift");
        check(client.binding(), "Clicking a key button waits for a key");
        client.bind(82, "R");
        check(!client.binding() && client.keyCode(Bind.MENU) == 82, "Pressed key becomes the menu key");
        client.select(Module.ZOOM); client.enterEditor(); client.editorSettings(); canvas.render(client);
        canvas.click(client, "Zoom key: C");
        check(client.escape() && !client.binding() && client.keyCode(Bind.ZOOM) == 67, "Escape cancels rebinding");
        CairnClient restored = new CairnClient(directory); restored.manageKeys(344, "Right Shift", 67, "C");
        check(restored.keyCode(Bind.MENU) == 82 && restored.keyName(Bind.MENU).equals("R"), "Key bindings persist");
        int[] sdl = {1, 3, 2, 4, 5, 6, 7, 8};
        for (int i = 0; i < sdl.length; i++) {
            int code = CairnClient.mouseCode(i, 0, 1, 2);
            check(code == CairnClient.mouseCode(sdl[i], 1, 3, 2), "SDL and GLFW bindings match");
            restored.listen(Bind.ZOOM);
            check(!restored.mouseInput(code, false, true) && restored.binding(), "Ignore release of the selection click");
            check(restored.mouseInput(code, true, true) && !restored.mouseHeld(code), "Capture without activating");
            check(restored.keyName(Bind.ZOOM).equals("Mouse " + (i + 1)), "Mouse button label");
            restored.mouseInput(code, true, false);
            check(restored.mouseHeld(restored.keyCode(Bind.ZOOM)), "Gameplay press");
            restored.mouseInput(code, false, false);
            check(!restored.mouseHeld(code), "Gameplay release");
        }
        int side = CairnClient.mouseCode(4, 1, 3, 2);
        restored.listen(Bind.MENU);
        check(restored.mouseInput(side, true, true) && !restored.consumeMenuClose(), "Capture keeps menu open");
        check(restored.mouseInput(side, true, true) && restored.consumeMenuClose(), "Side button closes menu");
        CairnClient loaded = new CairnClient(directory); loaded.manageKeys(344, "Right Shift", 67, "C");
        check(loaded.menuKey(side) && loaded.keyName(Bind.MENU).equals("Mouse 4"), "Mouse binding persists");


        if (!client.enabled(Module.ZOOM)) client.toggle(Module.ZOOM);
        client.setting(Module.ZOOM, Setting.SMOOTH_ZOOM, 0);
        check(client.zoomFactor(true) == 4, "Zoom uses its strength");
        check(client.zoomScroll(true, 1) && client.zoomFactor(true) == 5, "Scrolling while zoomed zooms further");
        check(!client.zoomScroll(false, 1), "Scrolling without zoom keeps the hotbar");
        for (int i = 0; i < 40; i++) client.zoomScroll(true, -1);
        check(client.zoomFactor(true) == 1, "Scroll zoom never zooms out past normal");
        client.zoomFactor(false);
        check(client.zoomFactor(true) == 4, "Releasing zoom forgets the scroll level");
        client.setting(Module.ZOOM, Setting.ZOOM_CINEMATIC, 0);
        check(!client.smoothCamera(true, false), "Cinematic zoom can be turned off");
        client.setting(Module.ZOOM, Setting.ZOOM_CINEMATIC, 1);
        check(client.smoothCamera(true, false) && client.smoothCamera(true, true) && !client.smoothCamera(false, true), "Cinematic zoom restores the player's camera");
        check(client.smoothCamera(true, true) && client.smoothCamera(false, true), "Cinematic zoom keeps an enabled camera");
        check(client.menuKey(82) && !client.menuKey(344), "Menu opens on the bound key");
    }
    private static void panelRegression(Path parent) throws Exception {
        Path dir = Files.createTempDirectory(parent, "panels-");
        CairnClient client = new CairnClient(dir);
        Canvas canvas = new Canvas(839, 474);
        client.setOption("ui.mode", "Light");
        client.enterEditor();
        canvas.render(client);
        check(canvas.labels.stream().noneMatch(l -> l.text.contains("Tab: select")), "Editor leaves the lower edge free");
        canvas.click(client, "Cairn Settings");
        canvas.click(client, "Cosmetics");
        canvas.click(client, "Local");
        canvas.click(client, "Cloud");
        check(canvas.labels.stream().noneMatch(l -> Arrays.asList("Online", "Local", "Display").contains(l.text)), "Cloud excludes wardrobe tabs");
        label(canvas, "Sync settings and waypoints");
        canvas.click(client, "Settings");
        canvas.click(client, "Custom color");
        label(canvas, "Appearance");
        label(canvas, "Hue");
        Label field = canvas.labels.stream().filter(l -> l.text.equals("#FF8968")).reduce((a,b) -> b).get();
        client.mouseDown(canvas.width, canvas.height, field.x + 1, field.y + 1);
        for (char c : "03c2bf".toCharArray()) client.type(c);
        canvas.render(client);
        canvas.click(client, "Apply color");
        check(Ui.accent == 0xff03c2bf && new CairnClient(dir).option("ui.theme", "").equals("#03C2BF"), "Custom accent saved");
        canvas.click(client, "Custom color");
        client.mouseDown(canvas.width, canvas.height, 1, 1);
        canvas.render(client);
        check(canvas.labels.stream().noneMatch(l -> l.text.equals("Hue")), "Click away closes only the popover");
        label(canvas, "Appearance");
        client.toggle(Module.WORLD_MAP);
        check(!client.enabled(Module.WORLD_MAP) && client.enabled(Module.MINIMAP), "Map toggles are independent");
        client.toggle(Module.MINIMAP);
        client.preset(2);
        CairnClient restored = new CairnClient(dir);
        check(!restored.enabled(Module.WORLD_MAP) && !restored.enabled(Module.MINIMAP), "Map choices survive reload and presets");
        client.manageKeys(344, "Right Shift", 67, "C");
        int side = CairnClient.mouseCode(5, 1, 3, 2);
        client.listenModule(Module.MINIMAP);
        check(client.mouseInput(side, true, true) && !client.enabled(Module.MINIMAP), "Shortcut binding does not toggle the minimap");
        restored = new CairnClient(dir);
        check(restored.toggleShortcut(side) && restored.enabled(Module.MINIMAP), "Mouse shortcut toggles module after restart");
        restored.listenModule(Module.MINIMAP);
        restored.clearShortcut();
        check(!new CairnClient(dir).toggleShortcut(side), "Cleared shortcut stays unbound");
        client.mapSupport(false);
        check(!client.filteredModules().contains(Module.MINIMAP), "Missing map provider hides its switches");
        client.setting(Module.ARMOR, Setting.PERCENT, 1);
        check(client.equipment("helmet", "Helmet", 25, 100).label.equals("25%"), "Armor formats percent");
        client.setting(Module.COORDINATES, Setting.CHUNK, 1);
        check(client.coordinates(-.1, 32, -16.1, "", "").endsWith("Chunk -1 -2"), "Negative chunk coordinates");
        client.openModules();
        client.enterEditor(); canvas.render(client);
        int[] fps = client.bounds(Module.FPS);
        client.mouseDown(canvas.width, canvas.height, fps[0] + 1, fps[1] + 1);
        client.drag(canvas.width, canvas.height, 2, canvas.height);
        client.mouseUp(); canvas.render(client);
        fps = client.bounds(Module.FPS);
        check(fps[1] + fps[3] == canvas.height, "The old footer reserves no space");
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("cairn-interaction-test-");
        try {
            panelRegression(directory);
            previewsAndOverlay(directory);
            slidersColorsAndCenter(directory);
            hudDimensionsAndBlockTarget(directory);
            inventoryArmorAndTelemetry(directory);
            cameraModesAndLogRetention(directory);
            CairnClient client = new CairnClient(directory);
            client.focusSearch();
            for (char c : "keySTROKES".toCharArray()) client.type(c);
            check(client.filteredModules().equals(Collections.singletonList(Module.KEYSTROKES)), "Search is case insensitive");
            client.backspace(); check(client.query().equals("keySTROKE"), "Backspace edits search");
            check(client.escape() && !client.typing(), "Escape leaves search focus");
            Canvas canvas = new Canvas(800, 600);
            canvas.render(client); canvas.click(client, "Clear");
            check(client.filteredModules().size() == Module.values().length, "Clear restores modules");
            client.select(Module.KEYSTROKES); client.enterEditor(); client.editorSettings();
            canvas.render(client); canvas.click(client, "100%"); client.mouseUp(); client.key(1, false); canvas.render(client);
            check(client.setting(Module.KEYSTROKES, Setting.SCALE) == 60, "Focused scale slider responds to arrow keys");
            canvas.click(client, "Change");
            String field = null;
            for (Label label : canvas.labels) if (label.text.startsWith("#")) field = label.text;
            canvas.click(client, field);
            for (int i = 0; i < 6; i++) client.backspace();
            for (char c : "12ab34".toCharArray()) client.type(c);
            canvas.render(client); canvas.click(client, "Apply color");
            check(client.setting(Module.KEYSTROKES, Setting.TEXT_COLOR) == 0xff12ab34, "Arbitrary hex color applied");
            CairnClient restored = new CairnClient(directory);
            check(restored.setting(Module.KEYSTROKES, Setting.TEXT_COLOR) == 0xff12ab34, "Color persists");
            check(restored.setting(Module.KEYSTROKES, Setting.SCALE) == 60, "Size persists independently");
            check(restored.setting(Module.FPS, Setting.SCALE) == 100, "Other widgets remain unchanged");
            canvas.click(client, "Back to modules"); canvas.click(client, "Minimal");
            check(client.enabled(Module.FPS) && !client.enabled(Module.KEYSTROKES), "Preset changes actual enabled modules");
            client.toggle(Module.COORDINATES);
            client.select(Module.FPS); client.state(Module.FPS).x = 20; client.state(Module.FPS).y = 40; client.state(Module.FPS).placed = true;
            client.enterEditor(); client.mouseDown(800, 600, 30, 50); client.drag(800, 600, 60, 100); client.mouseUp();
            check(client.state(Module.FPS).x == 52 && client.state(Module.FPS).y == 92, "Drag uses grid snapping");
            int[] fps = client.bounds(Module.FPS);
            client.mouseDown(800, 600, fps[0] + fps[2] - 2, fps[1] + fps[3] - 2); client.drag(800, 600, fps[0] + fps[2] * 3 / 2, 140); client.mouseUp();
            check(client.setting(Module.FPS, Setting.SCALE) == 150, "Corner drag resizes widget");
            client.leaveEditor();
            for (int width : new int[] {320, 400, 640, 1280}) for (int height : new int[] {240, 360, 720}) {
                Canvas viewport = new Canvas(width, height);
                for (Module module : Module.values()) {
                    client.select(module); client.enterEditor(); client.editorSettings();
                    for (int page = 0; page < 20; page++) { viewport.render(client); if (!viewport.clickIf(client, "Down")) break; }
                    client.escape();
                }
            }
            client.setting(Module.FPS, Setting.SCALE, 999); check(client.setting(Module.FPS, Setting.SCALE) == 250, "Scale bounded");
            client.setting(Module.FPS, Setting.OPACITY, -200); check(client.setting(Module.FPS, Setting.OPACITY) == 0, "Opacity bounded");
            check(CairnClient.readable(0xff000000) == 0xffffffff && CairnClient.readable(0xffffffff) == 0xff000000, "Pressed labels retain contrast");
            if (!client.enabled(Module.KEYSTROKES)) client.toggle(Module.KEYSTROKES);
            client.setting(Module.KEYSTROKES, Setting.SCALE, 250);
            client.setting(Module.KEYSTROKES, Setting.KEY_SIZE, 36);
            client.setting(Module.KEYSTROKES, Setting.KEY_GAP, 8);
            client.renderHud(new Canvas(320, 240), 320, 240);
            client.toggle(Module.KEYSTROKES);
            client.value(Module.FPS, "60 FPS");
            Canvas hud = new Canvas(800, 600); client.renderHud(hud, 800, 600); int measurements = hud.measures;
            client.renderHud(hud, 800, 600); check(hud.measures == measurements, "Stable HUD text does not repeat layout measurement");
            layoutAndKeys(directory);
            mouseButtonsAndCards(directory);
            check(client.saveError() == null, "No settings errors");
            System.out.println("PASS: search, per-widget colors and sizes, presets, snapping, resize handles, all settings pages at 12 viewport sizes, contrast, stable HUD layout caching, overlap-free presets, legacy position migration, key rebinding and scroll zoom.");
        } finally {
            try (java.util.stream.Stream<Path> paths = Files.walk(directory)) { paths.sorted(Comparator.reverseOrder()).forEach(path -> { try { Files.delete(path); } catch (Exception e) { throw new RuntimeException(e); } }); }
        }
    }
    private static void hudDimensionsAndBlockTarget(Path parent) throws Exception {
        Path dir = Files.createTempDirectory(parent, "hud-dimensions-"); CairnClient client = new CairnClient(dir);
        Canvas canvas = new Canvas(640, 360); client.value(Module.FPS, "Test"); client.renderHud(canvas, 640, 360);
        int[] initial = client.bounds(Module.FPS);
        client.setting(Module.FPS, Setting.PADDING_X, 12); client.setting(Module.FPS, Setting.PADDING_Y, 10); client.renderHud(canvas, 640, 360);
        check(client.bounds(Module.FPS)[2] == initial[2] + 12 && client.bounds(Module.FPS)[3] == 28, "Horizontal and vertical padding change real HUD dimensions");
        client.setting(Module.FPS, Setting.HEIGHT, 40); client.save(); client.renderHud(canvas, 640, 360);
        check(client.bounds(Module.FPS)[3] == 40 && new CairnClient(dir).setting(Module.FPS, Setting.HEIGHT) == 40, "Panel height changes rendering and persists independently");
        client.blockTarget(new Object(), "Stone"); canvas.labels.clear(); client.renderHud(canvas, 640, 360);
        check(canvas.labels.stream().noneMatch(item -> item.text.equals("Stone")), "Block indicator defaults off");
        client.toggle(Module.BLOCK_INDICATOR); canvas.labels.clear(); canvas.icons = 0; client.renderHud(canvas, 640, 360);
        check(canvas.icons == 1 && canvas.labels.stream().anyMatch(item -> item.text.equals("Stone")), "Enabled block indicator renders the real target name and icon");
        client.blockTarget(null, null); canvas.labels.clear(); canvas.icons = 0; client.renderHud(canvas, 640, 360);
        check(canvas.icons == 0 && canvas.labels.stream().anyMatch(item -> item.text.equals("No block")), "Missing targets clear stale block icons and names");
        client.reach(4.25); canvas.labels.clear(); client.renderHud(canvas, 640, 360);
        check(canvas.labels.stream().noneMatch(item -> item.text.equals("4.25 blocks")), "Reach defaults off");
        client.toggle(Module.REACH); canvas.labels.clear(); client.renderHud(canvas, 640, 360);
        check(canvas.labels.stream().anyMatch(item -> item.text.equals("4.25 blocks")), "Enabled reach shows the measured hit distance");
        client.reach(-1); canvas.labels.clear(); client.renderHud(canvas, 640, 360);
        check(canvas.labels.stream().anyMatch(item -> item.text.equals("No target")), "Missing hits clear the reach distance");
        client.toggle(Module.COMBO); client.comboHit(); client.comboHit(); canvas.labels.clear(); client.renderHud(canvas, 640, 360);
        check(canvas.labels.stream().anyMatch(item -> item.text.equals("2 combo")), "Combo counts real hits");
        client.toggle(Module.DEATH_INFO); client.toggle(Module.WAYPOINTS); client.death("Slain", 10, 64, -3);
        canvas.labels.clear(); client.renderHud(canvas, 640, 360);
        check(canvas.labels.stream().anyMatch(item -> item.text.equals("Slain")) && canvas.labels.stream().anyMatch(item -> item.text.contains("Death 10")), "Death info and waypoint store the real death");
        client.toggle(Module.HEARTS); client.hearts(18.5f, 20f, 2f); canvas.labels.clear(); client.renderHud(canvas, 640, 360);
        check(canvas.labels.stream().anyMatch(item -> item.text.contains("18.5") && item.text.contains("abs")), "Hearts show health and absorption");
        check(client.fovFactor() == 1f, "FOV changer defaults off");
        client.toggle(Module.FOV_CHANGER); client.setting(Module.FOV_CHANGER, Setting.FOV_FACTOR, 150);
        check(Math.abs(client.fovFactor() - 1.5f) < 0.001f, "FOV changer multiplies field of view");
        check(client.preventDrop() == false, "Drop prevention defaults off");
        client.toggle(Module.DROP_PREVENTION); check(client.preventDrop(), "Drop prevention arms the drop block");
    }
    private static Label label(Canvas canvas, String text) {
        for (Label label : canvas.labels) if (label.text.equals(text)) return label;
        throw new AssertionError("Missing label: " + text);
    }
    private static void slidersColorsAndCenter(Path parent) throws Exception {
        Path dir = Files.createTempDirectory(parent, "sliders-");
        CairnClient client = new CairnClient(dir);
        client.save(); client.select(Module.FPS); client.editorSettings();
        Canvas canvas = new Canvas(800, 600); canvas.render(client);
        Label value = label(canvas, "100%");
        client.mouseDown(800, 600, value.x + 107, value.y + 4);
        check(client.setting(Module.FPS, Setting.SCALE) == 150, "Clicking a slider track selects its midpoint");
        client.drag(800, 600, 9000, value.y); canvas.render(client);
        check(client.setting(Module.FPS, Setting.SCALE) == 250, "Slider capture clamps beyond its right edge");
        check(new CairnClient(dir).setting(Module.FPS, Setting.SCALE) == 100, "Dragging does not write configuration on every mouse movement");
        client.drag(800, 600, -100, value.y); client.mouseUp();
        check(new CairnClient(dir).setting(Module.FPS, Setting.SCALE) == 50, "Slider release persists the clamped value");
        client.key(1, false); canvas.render(client);
        check(client.setting(Module.FPS, Setting.SCALE) == 60 && client.selected() == Module.FPS, "Slider arrows adjust values without changing modules");
        canvas.click(client, "Change");
        Label hue = label(canvas, "Hue"); int hy = hue.y - 1;
        client.mouseDown(800, 600, hue.x + 113, hy + 4); client.mouseUp();
        client.mouseDown(800, 600, hue.x + 255, hy - 150); client.mouseUp();
        Label alpha = label(canvas, "Alpha 100%");
        client.mouseDown(800, 600, alpha.x + 165, alpha.y + 3); client.mouseUp(); canvas.render(client);
        check(client.setting(Module.FPS, Setting.TEXT_COLOR) == Setting.TEXT_COLOR.initial, "Visual color selection stays a draft before Apply");
        canvas.click(client, "Apply color");
        check((client.setting(Module.FPS, Setting.TEXT_COLOR) & 0xffffff) == 0x00ff00 && client.setting(Module.FPS, Setting.TEXT_ALPHA) == 50, "Visual HSV/alpha selection: " + Integer.toHexString(client.setting(Module.FPS, Setting.TEXT_COLOR)) + " / " + client.setting(Module.FPS, Setting.TEXT_ALPHA));
        canvas.click(client, "Change");
        hue = label(canvas, "Hue"); client.mouseDown(800, 600, hue.x + 42, hue.y + 3); client.mouseUp(); canvas.render(client); canvas.click(client, "Cancel");
        check(client.setting(Module.FPS, Setting.TEXT_ALPHA) == 50 && (client.setting(Module.FPS, Setting.TEXT_COLOR) & 0xffffff) == 0x00ff00, "Cancel discards the unsaved color draft");
        client.setting(Module.FPS, Setting.TEXT_ALPHA, 0); client.value(Module.FPS, "Invisible sample"); canvas.labels.clear();
        client.renderHud(canvas, 800, 600);
        check(canvas.labels.stream().noneMatch(item -> item.text.equals("Invisible sample")), "Zero alpha hides text instead of triggering Minecraft's opaque-color fallback");
        client.manageKeys(344, "Right Shift", 67, "C"); client.focusSearch();
        check(client.menuCloseKey(344, 258, 344), "Right Shift closes even when a text field has focus");
        check(!client.menuCloseKey(258, 258, 344), "Tab remains reserved for field navigation");
        client.escape();
        client.toggle(Module.CROSSHAIR); client.select(Module.CROSSHAIR);
        client.state(Module.CROSSHAIR).placed = true; client.state(Module.CROSSHAIR).x = 1; client.state(Module.CROSSHAIR).y = 1;
        for (int width : new int[] {320, 427, 640, 1280}) for (int height : new int[] {240, 360, 720}) {
            Canvas viewport = new Canvas(width, height); client.renderHud(viewport, width, height);
            int[] b = client.bounds(Module.CROSSHAIR);
            check(b[0] + b[2] / 2 == width / 2 && b[1] + b[3] / 2 == height / 2, "Crosshair ignores old saved positions and stays at the exact screen center");
            client.enterEditor(); client.mouseDown(width, height, width / 2, height / 2); client.drag(width, height, 0, 0); client.mouseUp(); client.editorKey(10, 10, 0);
            check(Arrays.equals(b, client.bounds(Module.CROSSHAIR)), "Dragging or nudging cannot move the crosshair"); client.leaveEditor();
        }
        for (int width : new int[] {320, 400, 640, 1280}) for (int height : new int[] {240, 360, 720}) {
            Canvas viewport = new Canvas(width, height); client.select(Module.FPS); client.editorSettings(); viewport.render(client);
            for (int i = 0; i < 5 && viewport.labels.stream().noneMatch(item -> item.text.equals("Change")); i++) viewport.click(client, "Down");
            viewport.click(client, "Change");
            check(viewport.labels.stream().anyMatch(item -> item.text.equals("Hue")), "Visual RGBA picker stays available at every tested viewport");
            viewport.click(client, "Cancel");
        }
    }
    private static void cameraModesAndLogRetention(Path parent) throws Exception {
        CameraModes<Integer> camera = new CameraModes<Integer>();
        check(camera.update(0, true, false, 1, 2) == 2, "Snaplook temporarily selects the front camera");
        check(camera.update(2, false, false, 1, 2) == 0, "Releasing snaplook restores the first-person camera");
        check(camera.update(0, false, true, 1, 2) == 1, "Elytra flight selects the rear camera");
        check(camera.update(1, true, true, 1, 2) == 2, "Snaplook takes priority over automatic perspective");
        check(camera.update(2, false, true, 1, 2) == 1 && camera.update(1, false, false, 1, 2) == 0, "Overlapping temporary camera modes unwind to the original camera");
        camera.update(0, true, false, 1, 2);
        check(camera.update(1, true, false, 1, 2) == 1 && camera.update(1, false, false, 1, 2) == 1, "A manual camera change is preserved");
        Path logs = Files.createTempDirectory(parent, "logs-"); long now = System.currentTimeMillis();
        for (int i = 0; i < 6; i++) {
            Path file = logs.resolve("2026-10-" + (10 + i) + "-1.log.gz"); Files.write(file, new byte[] {1});
            Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(now - (i + 1) * 86_400_000L));
        }
        Files.write(logs.resolve("latest.log"), new byte[] {1}); Files.write(logs.resolve("other.log.gz"), new byte[] {1});
        check(LogRetention.prune(logs, 3, 3, now) == 3, "Log retention removes only old archives beyond the minimum count");
        check(Files.exists(logs.resolve("latest.log")) && Files.exists(logs.resolve("other.log.gz")) && Files.exists(logs.resolve("2026-10-10-1.log.gz")), "Active, unrelated and newest logs survive cleanup");
        check(LogRetention.prune(logs, 3, 1, now) == 0, "The newest minimum archive count always survives");
    }
    private static void inventoryArmorAndTelemetry(Path parent) throws Exception {
        CairnClient client = new CairnClient(Files.createTempDirectory(parent, "inventory-"));
        for (Module module : Module.values()) if (client.enabled(module)) client.toggle(module);
        client.toggle(Module.INVENTORY);
        List<CairnClient.HudRow> slots = new ArrayList<CairnClient.HudRow>();
        for (int i = 0; i < 36; i++) slots.add(new CairnClient.HudRow("slot" + i, i == 9 ? "64" : "1"));
        client.inventory(slots); slots.clear();
        Canvas canvas = new Canvas(960, 540);
        client.setting(Module.INVENTORY, Setting.OPACITY, 37);
        client.renderHud(canvas, 960, 540);
        check(canvas.drawnIcons.size() == 36 && canvas.drawnIcons.get(0).equals("slot9") && canvas.drawnIcons.get(27).equals("slot0"), "Inventory preserves all slots and places the hotbar last");
        check(canvas.labels.stream().anyMatch(label -> label.text.equals("64")), "Inventory renders stack counts");
        check(canvas.colors.stream().anyMatch(color -> color >>> 24 == 37 * 255 / 100), "Inventory background uses the configured alpha");
        client.setting(Module.INVENTORY, Setting.INVENTORY_HOTBAR, 0); canvas.drawnIcons.clear(); client.renderHud(canvas, 960, 540);
        check(canvas.drawnIcons.size() == 27, "Hiding the hotbar retains all three main inventory rows");
        client.toggle(Module.INVENTORY); client.toggle(Module.ARMOR);
        client.rows(Module.ARMOR, Arrays.asList(new CairnClient.HudRow("helmet", "363"), new CairnClient.HudRow("chest", "528"), new CairnClient.HudRow("legs", "495"), new CairnClient.HudRow("boots", "429")));
        canvas.drawnIcons.clear(); client.renderHud(canvas, 960, 540);
        check(canvas.drawnIcons.equals(Arrays.<Object>asList("helmet", "chest", "legs", "boots")), "Armor renders helmet first by default");
        client.setting(Module.ARMOR, Setting.ARMOR_INVERT, 1); canvas.drawnIcons.clear(); client.renderHud(canvas, 960, 540);
        check(canvas.drawnIcons.equals(Arrays.<Object>asList("boots", "legs", "chest", "helmet")), "Armor inversion changes the rendered order");
        client.rows(Module.ARMOR, Collections.<CairnClient.HudRow>emptyList()); canvas.drawnIcons.clear(); client.renderPreview(canvas, Module.ARMOR, 0, 0, 300, 180);
        check(canvas.drawnIcons.equals(Arrays.asList("sample/boots", "sample/legs", "sample/chest", "sample/helmet")) && client.state(Module.ARMOR).rows.isEmpty(), "Empty armor previews use sample items without mutating live equipment");
        client.leftWorld(); client.enteredWorld(); canvas.drawnIcons.clear();
        client.renderPreview(canvas, Module.INVENTORY, 0, 0, 300, 180);
        client.renderPreview(canvas, Module.ARMOR, 0, 0, 300, 180);
        check(canvas.drawnIcons.isEmpty(), "In-world previews never substitute sample items for empty equipment or inventory");
        client.leftWorld();
        client.toggle(Module.TPS); client.clientTick();
        check(client.state(Module.TPS).value.equals("Waiting for server ticks"), "TPS never invents a server tick rate from client ticks");
        long now = System.nanoTime(); client.serverTime(100, now - 2_000_000_000L); client.serverTime(120, now); client.clientTick();
        check(client.state(Module.TPS).value.equals("10.0 TPS"), "TPS measures server ticks over real elapsed time");
        client.toggle(Module.COMBO); client.attacked(42); client.entityHurt(43, false); client.clientTick();
        check(!client.state(Module.COMBO).value.equals("1 combo"), "Unrelated damage never counts as our hit");
        client.entityHurt(42, false); check(client.state(Module.COMBO).value.equals("1 combo"), "Server-confirmed damage to the attacked entity counts");
        client.entityHurt(42, false); check(client.state(Module.COMBO).value.equals("1 combo"), "Duplicate damage does not count twice");
        client.entityHurt(1, true); check(client.state(Module.COMBO).value.equals("0 combo"), "Taking damage resets the combo");
        for (Module module : Module.values()) check(ModuleIcons.mask(module).matches("[0-9a-f]{16}"), "Every module has a complete icon: " + module);
    }
    private static void previewsAndOverlay(Path parent) throws Exception {
        CairnClient client = new CairnClient(Files.createTempDirectory(parent, "previews-"));
        check(client.setting(Module.FPS, Setting.BORDER) == 0, "New HUDs have no colored edge");
        client.value(Module.FPS, "Preview FPS");
        Canvas preview = new Canvas(400, 300);
        client.setting(Module.FPS, Setting.BG_COLOR, 0x123456);
        client.setting(Module.FPS, Setting.OPACITY, 50);
        client.renderPreview(preview, Module.FPS, 10, 10, 160, 100);
        check(preview.colors.contains(0x7f123456), "Preview uses custom background and opacity");
        client.setting(Module.FPS, Setting.BACKGROUND, 0); preview.colors.clear();
        client.renderPreview(preview, Module.FPS, 10, 10, 160, 100);
        check(preview.colors.isEmpty(), "Preview reacts immediately to background being disabled");
        client.select(Module.FPS); client.editorSettings(); preview.render(client); preview.colors.clear(); preview.click(client, "Change");
        check(preview.labels.stream().anyMatch(label -> label.text.equals("Hue")) && preview.labels.stream().anyMatch(label -> label.text.equals("Alpha 100%")), "Color picker exposes visual hue and alpha controls");
        client.escape();
        client.rows(Module.ARMOR, Arrays.asList(new CairnClient.HudRow(new Object(), "363"), new CairnClient.HudRow(new Object(), "528")));
        client.renderPreview(preview, Module.ARMOR, 10, 10, 160, 100);
        check(preview.icons == 2 && preview.labels.stream().anyMatch(label -> label.text.equals("528")), "Row previews render item icons and durability");
        client.enterEditor(); preview.render(client); preview.click(client, "Cairn Settings");
        check(!client.editing() && preview.labels.stream().anyMatch(label -> label.text.equals("Modules")), "Editor opens the module gallery through Cairn Settings");
        for (int[] size : new int[][] {{320, 240}, {640, 360}, {960, 540}}) {
            Canvas canvas = new Canvas(size[0], size[1]);
            CairnTitle title = new CairnTitle(); final int[] calls = {0};
            for (String name : new String[] {"Singleplayer", "Multiplayer", "Cairn Settings", "Cosmetics", "Friends", "Minecraft settings", "Quit game"}) title.add(name, () -> calls[0]++, true);
            title.render(canvas, size[0], size[1], 0, 0);
            for (Label label : canvas.labels) if (label.text.equals("Singleplayer")) title.click(label.x + 1, label.y + 1);
            title.key(false, false); title.key(true, false);
            check(calls[0] == 2, "Title actions work with mouse and keyboard");
            CairnTitle backwards = new CairnTitle();
            backwards.add("Disabled", () -> calls[0] += 100, false);
            backwards.add("Last", () -> calls[0] += 10, true);
            backwards.key(false, true); backwards.key(true, false);
            check(calls[0] == 12, "Initial backward title navigation selects the last enabled action");
        }
        client.cosmetics.equip("ember", "classic");
        check(client.cosmetics.enabled() && client.cosmetics.status().startsWith("Sign in with a Microsoft account"), "Default backend requires verified sign-in before selecting cosmetics");
        Path legacy = Files.createTempDirectory(parent, "plain-migration-"); Files.createDirectories(legacy.resolve("config"));
        Files.write(legacy.resolve("config/cairn-client.properties"), Arrays.asList("FPS.BORDER=1", "FPS.BG_COLOR=-14933732", "PING.TEXT_COLOR=-5588020"));
        CairnClient migrated = new CairnClient(legacy);
        check(migrated.setting(Module.FPS, Setting.BORDER) == 0, "Legacy default accent edges migrate to plain HUDs");
        check(migrated.setting(Module.PING, Setting.TEXT_COLOR) == -5588020, "Migration preserves a custom text color");
    }
}
