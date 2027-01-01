package app.cairn.client;

import java.io.*;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;

public final class CairnClient {
    public interface Canvas {
        void rect(int x, int y, int width, int height, int color);
        void text(String text, int x, int y, int color);
        void textScaled(String text, int x, int y, int color, float scale, boolean shadow);
        int textWidth(String text);
        /** Draws part of a cosmetics texture key; adapters without image support skip it. */
        default void image(String texture, int x, int y, int width, int height, float u0, float v0, float u1, float v1) { }
        default void icon(Object icon, int x, int y, int size) { if (icon instanceof String) image((String) icon, x, y, size, size, 0, 0, 1, 1); }
        default void portrait(int x, int y, int w, int h) { }
        /** Return true when the adapter has installed a clipping rectangle. */
        default boolean clip(int x, int y, int w, int h) { return false; }
        default void endClip() { }
        default int guiScale() { return 0; }
        /**
         * Draws glyph cells from a white atlas tinted with color. Each cell is dx, dy, u, v, w, h in atlas
         * pixels; a cell lands at x + dx * scale, y + dy * scale in GUI units.
         */
        default void glyphs(String texture, int textureWidth, int textureHeight, float x, float y, float scale, int[] cells, int count, int color) { }
    }
    public static final class HudRow {
        public final Object icon;
        public final String label;
        final int tint;
        public HudRow(Object icon, String label) { this(icon, label, 0); }
        HudRow(Object icon, String label, int tint) { this.icon = icon; this.label = label; this.tint = tint; }
    }
    public static String effectIcon(String description) {
        String[] parts = description.split("\\.", 3);
        return parts.length == 3 ? "effect/" + parts[1] + "/" + parts[2] : null;
    }
    public enum Module {
        FPS("FPS", "Frame counter", "HUD", true, true),
        COORDINATES("Coordinates", "Your position in the world", "HUD", true, true),
        PING("Ping", "Server latency", "HUD", true, true),
        KEYSTROKES("Keystrokes", "Live movement and mouse keys", "Controls", true, true),
        CPS("Click counter", "Left and right clicks per second", "Controls", true, false),
        ARMOR("Armor", "Equipped armor durability", "HUD", true, false),
        EFFECTS("Effects", "Active potion effects", "HUD", true, false),
        CLOCK("Clock", "Local time", "HUD", true, false),
        SPEED("Speed", "Horizontal blocks per second", "HUD", true, false),
        SPRINT("Toggle sprint", "Sprint without holding the key", "Controls", false, false),
        ZOOM("Zoom", "Hold your zoom key", "Visuals", false, true),
        CROSSHAIR("Crosshair", "Color, gap, size and center dot", "Visuals", true, false),
        DIRECTION("Direction", "Compass heading", "HUD", true, false),
        BIOME("Biome", "Current biome", "HUD", true, false),
        HELD_ITEM("Held item", "Item name and remaining durability", "HUD", true, false),
        FOOD("Food", "Hunger and saturation", "HUD", true, false),
        WORLD_TIME("World time", "Time of day in Minecraft", "HUD", true, false),
        SESSION("Session", "Time in this game session", "HUD", true, false),
        MEMORY("Memory", "Java heap usage", "HUD", true, false),
        SERVER("Server", "Current server or local world", "HUD", true, false),
        BLOCK_INDICATOR("Block indicator", "The block you are looking at", "HUD", true, false),
        REACH("Reach", "Distance to the block or entity under the crosshair", "HUD", true, false),
        TPS("TPS", "Server tick rate estimated from time packets", "HUD", true, false),
        COMBO("Combo", "Hits landed before the combo resets", "HUD", true, false),
        DEATH_INFO("Death info", "Last death message and coordinates", "HUD", true, false),
        HORSES("Horses", "Mount jump strength and health", "HUD", true, false),
        BOSS_BAR("Boss bar", "Active boss bar name and progress", "HUD", true, false),
        HEARTS("Hearts", "Health and absorption", "HUD", true, false),
        ARMOR_POINTS("Armor points", "Armor defense points", "HUD", true, false),
        ATTACK_INDICATOR("Attack indicator", "Attack cooldown progress", "HUD", true, false),
        ELYTRA("Elytra", "Chest elytra durability while flying", "HUD", true, false),
        SHIELD("Shield", "Offhand or main-hand shield durability", "HUD", true, false),
        TOTEM("Totem", "Totems in inventory and last pop", "HUD", true, false),
        LIGHT_LEVEL("Light level", "Block and sky light at your feet", "HUD", true, false),
        SCOREBOARD("Scoreboard", "Sidebar scoreboard lines", "HUD", true, false),
        TNT_TIMER("TNT timer", "Fuse of nearby primed TNT", "HUD", true, false),
        ITEM_INFO("Item info", "Nearest dropped item name and age", "HUD", true, false),
        ITEM_DESPAWN("Item despawn", "Seconds until nearby item entities despawn", "HUD", true, false),
        PACK_DISPLAY("Pack display", "Active resource pack names", "HUD", true, false),
        INVENTORY("Inventory", "Your inventory items in a nine-column grid", "HUD", true, false),
        SYSTEM_RESOURCES("System resources", "Heap plus available processors", "HUD", true, false),
        SATURATION("Saturation", "Food saturation only", "HUD", true, false),
        UHC_OVERLAY("UHC overlay", "Health with absorption called out for UHC", "HUD", true, false),
        TEAM_TRACKER("Team tracker", "Scoreboard teammates nearby", "HUD", true, false),
        BLOCK_OVERLAY("Block overlay", "Colored outline on the targeted block", "Visuals", false, false),
        BRIGHTNESS("Brightness", "Raises gamma while enabled", "Visuals", false, false),
        FOV_CHANGER("FOV changer", "Multiplies field of view", "Visuals", false, false),
        HITBOXES("Hitboxes", "Draw entity collision boxes", "Visuals", false, false),
        HIT_INDICATOR("Hit indicator", "Flash when you deal damage", "Visuals", false, false),
        TIME_CHANGER("Time changer", "Client-only time of day override", "Visuals", false, false),
        WEATHER_CHANGER("Weather changer", "Client-only clear or rain override", "Visuals", false, false),
        NICK_HIDER("Nick hider", "Replace your name in the HUD with a cover", "Visuals", false, false),
        DROP_PREVENTION("Drop prevention", "Block the drop-item key while enabled", "Controls", false, false),
        AUTOHIDE_HUD("Autohide HUD", "Hide Cairn HUD widgets while inventory is open", "HUD", false, false),
        PERSPECTIVE("Perspective", "Cycle first/third person with a Cairn bind", "Visuals", false, false),
        SNAPLOOK("Snaplook", "Hold to look behind, release to restore", "Visuals", false, false),
        AUTO_PERSPECTIVE("Auto perspective", "Third person while flying with elytra", "Visuals", false, false),
        VIEWMODEL("ViewModel", "Scale the held-item viewmodel", "Visuals", false, false),
        PARTICLES("Particles", "Reduce or keep vanilla particle density", "Visuals", false, false),
        NAMETAGS("Nametags", "Show or hide other players' nametags", "Visuals", false, false),
        RECONNECT("Reconnect", "Reconnect to the last multiplayer server", "Controls", false, false),
        TOAST_CONTROL("Toast control", "Mute vanilla recipe and advancement toasts", "Controls", false, false),
        UI_SCALING("UI scaling", "Override GUI scale while in-game menus open", "Controls", false, false),
        CULL_LOGS("Cull logs", "Remove old archived Minecraft logs", "Controls", false, false),
        CUSTOM_F3("Custom F3", "Hide the vanilla debug HUD while Cairn is active", "Controls", false, false),
        CHAT_TIMESTAMPS("Chat timestamps", "Prefix chat lines with the local time", "Controls", false, false),
        WAYPOINTS("Waypoints", "Show last death coordinates as a waypoint", "HUD", true, false),
        MOB_OVERLAY("Mob overlay", "Show mob health above nearby mobs", "Visuals", false, false),
        LOOT_BEAMS("Loot beams", "Beam markers on nearby item entities", "Visuals", false, false),
        TITLE_TWEAKER("Title tweaker", "Use the Cairn title screen instead of vanilla", "Controls", false, true),
        WORLD_MAP("World Map", "Open the full-screen world map", "Visuals", false, true),
        MINIMAP("Minimap", "Show the corner map in game", "Visuals", false, true),
        ITEM_COUNTER("Item counter", "Count all stacks of the held item", "HUD", true, false),
        STOPWATCH("Stopwatch", "Start, pause and reset a timer", "HUD", true, false),
        MOUSE_STROKES("Mouse movement", "Track mouse direction and speed", "HUD", true, false),
        PLAYER_MODEL("Player model", "Live character and equipped armor", "HUD", true, false),
        DAMAGE_INDICATOR("Damage indicator", "Direction of incoming hits", "HUD", true, false),
        JUMP_RESET("Jump reset", "Measure jump timing relative to a hit", "HUD", true, false),
        CAMERA("Camera", "Third-person distance and framing", "Visuals", false, false),
        ANIMATIONS("Animations", "Hurt tilt, swing speed and damage flash", "Visuals", false, false),
        ITEM_PHYSICS("Item physics", "Dropped items settle when they land", "Visuals", false, false),
        CUSTOM_FOG("Fog", "Distance, water, lava and sky color", "Visuals", false, false),
        TAB_LIST("Tab list", "Player list layout and latency", "Visuals", false, false),
        SUBTITLES("Subtitle colors", "Color Minecraft subtitles by sound category", "Visuals", false, false),
        TOOLTIPS("Tooltips", "Item rarity, durability and equipment details", "Visuals", false, false),
        SHULKER("Shulker tooltips", "Preview container contents on hover", "Visuals", false, false),
        ADVANCEMENTS("Advancements", "Progress summary on the advancement screen", "Visuals", false, false),
        SEARCH_KEYS("Keybind search", "Find controls by name or assigned key", "Controls", false, false),
        AUTO_TEXT("Auto text", "Save chat drafts and review before sending", "Controls", false, false),
        BACKUPS("World backups", "Local single-player saves in the backups folder", "Controls", false, false),
        SCREENSHOT("Screenshots", "Screenshot preview and automatic death captures", "Visuals", false, false),
        DISCORD("Discord presence", "Choose what the launcher shares on Discord", "Controls", false, false),
        HYPIXEL("Hypixel", "Lobby, friend and match chat on Hypixel", "Controls", false, false),
        TIERS("Tier tags", "Show local player tiers from config/cairn-tiers.csv", "Visuals", false, false),
        COLOR_FILTER("Color saturation", "Adjust world colors", "Visuals", false, false),
        MOTION_BLUR("Motion blur", "Blend successive world frames", "Visuals", false, false),
        SOUND_FILTERS("Sound filters", "Reverb and sound through walls and liquids", "Controls", false, false),
        VOICE("Voice chat", "Push to talk with nearby Cairn friends", "Controls", false, false),
        FREELOOK("Freelook", "Hold to orbit the camera without turning your player", "Visuals", false, false);
        public final String title, description, category;
        public final boolean hud, defaultEnabled;
        Module(String title, String description, String category, boolean hud, boolean enabled) {
            this.title = title; this.description = description; this.category = category; this.hud = hud; this.defaultEnabled = enabled;
        }
    }
    public enum Setting {
        SCALE("Scale", 100, 50, 250, 10), WIDTH("Panel width", 150, 80, 320, 20),
        HEIGHT("Panel height", 18, 8, 120, 1), PADDING_X("Horizontal padding", 6, 0, 24, 1), PADDING_Y("Vertical padding", 2, 0, 24, 1),
        OPACITY("Background opacity", 80, 0, 100, 1), BACKGROUND("Background", 1, 0, 1, 1),
        TEXT_ALPHA("Text opacity", 100, 0, 100, 1), ACCENT_ALPHA("Accent opacity", 100, 0, 100, 1),
        SHADOW("Text shadow", 0, 0, 1, 1), BORDER("Accent edge", 0, 0, 1, 1),
        ALIGN("Text alignment", 0, 0, 2, 1),
        TEXT_COLOR("Text color", 0xffeeeeee, 0, 0, 0), BG_COLOR("Background color", 0xff15181e, 0, 0, 0),
        ACCENT_COLOR("Accent / pressed color", 0xffc6db82, 0, 0, 0),
        KEY_SIZE("Key size", 22, 16, 36, 2), KEY_GAP("Key spacing", 3, 1, 8, 1),
        MOUSE_KEYS("Mouse buttons", 1, 0, 1, 1), SPACE_KEY("Space bar", 1, 0, 1, 1),
        KEY_CPS("CPS on mouse keys", 1, 0, 1, 1),
        ZOOM_FACTOR("Zoom strength", 4, 2, 30, 1), SMOOTH_ZOOM("Smooth zoom", 1, 0, 1, 1),
        SCROLL_ZOOM("Scroll to adjust", 1, 0, 1, 1), ZOOM_CINEMATIC("Cinematic camera", 1, 0, 1, 1),
        ZOOM_TOGGLE("Press to toggle (not hold)", 0, 0, 1, 1), ZOOM_SPEED("Zoom animation speed", 18, 4, 40, 1),
        ZOOM_STEP("Scroll step %", 25, 5, 60, 5), ZOOM_MAX("Furthest scroll zoom", 50, 5, 100, 5),
        ZOOM_VIGNETTE("Darken screen edges", 1, 0, 1, 1), ZOOM_HIDE_HUD("Hide HUD while zoomed", 0, 0, 1, 1), ZOOM_KEEP_SCROLL("Remember scroll zoom", 0, 0, 1, 1),
        AUTO_WIDTH("Fit width to text", 1, 0, 1, 1),
        CROSS_SIZE("Arm length", 4, 2, 12, 1), CROSS_GAP("Center gap", 2, 0, 8, 1),
        CROSS_THICKNESS("Thickness", 1, 1, 4, 1), CROSS_DOT("Center dot", 1, 0, 1, 1),
        CROSS_HIDE_VANILLA("Replace vanilla crosshair", 1, 0, 1, 1),
        CLOCK_SECONDS("Show seconds", 0, 0, 1, 1), CLOCK_24H("24 hour clock", 1, 0, 1, 1),
        SPRINT_AUTO("Auto sprint", 0, 0, 1, 1), SPRINT_RESET("Reset when stopped", 0, 0, 1, 1),
        FOV_FACTOR("FOV percent", 100, 30, 200, 5), BRIGHTNESS_GAMMA("Gamma percent", 150, 100, 300, 10),
        OVERLAY_COLOR("Overlay color", 0xffffffff, 0, 0, 0), TIME_OF_DAY("Time of day", 6000, 0, 23999, 500),
        WEATHER_MODE("Weather", 0, 0, 2, 1), VIEWMODEL_SCALE("ViewModel scale", 100, 50, 150, 5),
        PARTICLE_RATE("Particle percent", 100, 0, 100, 10), UI_SCALE("GUI scale", 2, 1, 4, 1),
        NICK_COVER("Cover name length", 8, 3, 16, 1), COMBO_TIMEOUT("Combo timeout ms", 2000, 500, 5000, 100),
        AUTOHIDE_INVENTORY("Hide in inventories", 1, 0, 1, 1), SHOW_NAMETAGS("Show nametags", 1, 0, 1, 1),
        SHOW_HELMET("Helmet", 1, 0, 1, 1), SHOW_CHEST("Chestplate", 1, 0, 1, 1),
        SHOW_LEGS("Leggings", 1, 0, 1, 1), SHOW_BOOTS("Boots", 1, 0, 1, 1),
        SHOW_MAIN("Main hand", 0, 0, 1, 1), SHOW_OFF("Off hand", 0, 0, 1, 1),
        DAMAGEABLE("Damageable hands only", 0, 0, 1, 1), ITEM_NAME("Item names", 0, 0, 1, 1),
        DURABILITY("Show durability", 1, 0, 1, 1), MAX_DAMAGE("Max durability", 1, 0, 1, 1),
        PERCENT("Durability percent", 0, 0, 1, 1), DYNAMIC("Dynamic color", 0, 0, 1, 1),
        SHOW_Y("Show Y", 1, 0, 1, 1), COORD_LABEL("Axis labels", 1, 0, 1, 1),
        DECIMALS("Decimal places", 0, 0, 3, 1), CHUNK("Chunk coordinates", 0, 0, 1, 1),
        FACING("Facing direction", 0, 0, 1, 1), SHOW_BIOME("Biome", 0, 0, 1, 1),
        NOTIFY_TOGGLE("Shortcut notification", 1, 0, 1, 1),
        HIDE_ZERO("Hide when empty", 0, 0, 1, 1),
        SHOW_ICON("Show icons", 1, 0, 1, 1), ROW_GAP("Row spacing", 0, 0, 12, 1),
        BORDER_SIZE("Edge thickness", 2, 1, 8, 1), ARROWS("Arrow keys", 0, 0, 1, 1),
        REVERSE("Reverse order", 0, 0, 1, 1), LABEL("Show units", 1, 0, 1, 1),
        RIGHT_CPS("Right clicks", 1, 0, 1, 1), MILLI("Milliseconds", 0, 0, 1, 1),
        HOURS("Show hours", 1, 0, 1, 1), SECONDS("Show seconds", 1, 0, 1, 1),
        EFFECT_NAME("Effect name", 1, 0, 1, 1), AMPLIFIER("Show amplifier", 1, 0, 1, 1),
        ARMOR_INVERT("Boots first", 0, 0, 1, 1), INVENTORY_HOTBAR("Include hotbar", 1, 0, 1, 1),
        SLOT_BACKGROUND("Slot backgrounds", 1, 0, 1, 1),
        MOUSE_WIDTH("Width", 60, 24, 150, 1),
        MOUSE_HEIGHT("Height", 44, 20, 110, 1),
        SENSITIVITY("Sensitivity", 100, 10, 400, 5),
        MODEL_SIZE("Height", 64, 32, 120, 1),
        HIT_RANGE("Range in blocks", 48, 4, 128, 1),
        HIT_TIME("Display ms", 1500, 200, 5000, 100),
        JUMP_WINDOW("Timing window in ticks", 5, 1, 20, 1),
        JUMP_MS("Milliseconds", 0, 0, 1, 1),
        DISTANCE("Distance x10", 40, 5, 160, 1),
        DIST_STEP("Scroll step x10", 5, 1, 30, 1),
        OFFSET_X("Horizontal x10", 0, -20, 20, 1),
        OFFSET_Y("Vertical x10", 0, -20, 20, 1),
        CAMERA_YAW("Yaw", 0, -180, 180, 1),
        CAMERA_PITCH("Pitch", 0, -90, 90, 1),
        EASING("Smooth zoom", 1, 0, 1, 1),
        EASE_RATE("Zoom speed", 25, 1, 100, 1),
        TILT("Hurt tilt percent", 100, 0, 200, 5),
        NO_DIRECTION("Disable hit direction", 0, 0, 1, 1),
        SWING("Swing duration percent", 100, 25, 250, 5),
        FLASH("Damage vignette", 0, 0, 1, 1),
        FLASH_COLOR("Damage color", 0xffff3030, 0, 0, 0),
        FLASH_POWER("Intensity", 45, 1, 100, 1),
        FLASH_HEALTH("Below health", 20, 1, 40, 1),
        FLAT_ITEMS("Flat dropped items", 0, 0, 1, 1),
        ROTATION("Rotation speed", 100, 0, 400, 5),
        NO_FOG("Disable fog", 0, 0, 1, 1),
        FOG_START("Start percent", 100, 0, 300, 1),
        FOG_END("End percent", 100, 1, 300, 1),
        FOG_FIXED("Fixed start", 0, 0, 1, 1),
        FOG_BLOCKS("Start in blocks", 48, 0, 512, 1),
        OVERRIDE_FOG("Custom color", 0, 0, 1, 1),
        FOG_COLOR("Fog color", 0xff9cb9de, 0, 0, 0),
        WATER("Change water", 0, 0, 1, 1),
        WATER_DENSITY("Water density", 100, 1, 300, 1),
        LAVA("Change lava", 0, 0, 1, 1),
        LAVA_DENSITY("Lava density", 100, 1, 300, 1),
        CLEAR_EFFECTS("Ignore blindness and darkness", 0, 0, 1, 1),
        PING_NUMBER("Numeric ping", 1, 0, 1, 1),
        STATIC_PING("Fixed ping color", 0, 0, 1, 1),
        PING_COLOR("Ping color", 0xff75dc93, 0, 0, 0),
        NO_HEADER("Hide header", 0, 0, 1, 1),
        NO_FOOTER("Hide footer", 0, 0, 1, 1),
        EXTEND("More players", 0, 0, 1, 1),
        SELF_FIRST("Self first", 0, 0, 1, 1),
        NO_HEADS("Hide heads", 0, 0, 1, 1),
        HAT("Hat layer", 1, 0, 1, 1),
        TAB_TOGGLE("Toggle on press", 0, 0, 1, 1),
        ROW_COLOR("Row color", 0xff404653, 0, 0, 0),
        CAPTION_COLORS("Category colors", 1, 0, 1, 1),
        CAP_HOSTILE("Hostile", 0xffff6666, 0, 0, 0),
        CAP_NEUTRAL("Neutral", 0xffe4db85, 0, 0, 0),
        CAP_MUSIC("Music", 0xff71efb1, 0, 0, 0),
        CAP_WEATHER("Weather", 0xff78b9ff, 0, 0, 0),
        CAP_PLAYERS("Players", 0xffffffff, 0, 0, 0),
        CAP_AMBIENT("Ambient", 0xff96d8d0, 0, 0, 0),
        CAP_BLOCKS("Blocks", 0xffffa466, 0, 0, 0),
        CAP_VOICE("Voice", 0xffcc94ff, 0, 0, 0),
        CAP_RECORDS("Records", 0xffff91c6, 0, 0, 0),
        RARITY("Show rarity", 1, 0, 1, 1),
        TOOL_DAMAGE("Durability", 1, 0, 1, 1),
        TRIMS("Armor trim", 1, 0, 1, 1),
        DYE("Dye color", 1, 0, 1, 1),
        STACK_ICON("Item icon", 0, 0, 1, 1),
        TOOL_SCROLL("Scrollable tooltips", 1, 0, 1, 1),
        ENCHANT("Color enchantments", 1, 0, 1, 1),
        ENCHANT_1("Level 1", 0xffffffff, 0, 0, 0),
        ENCHANT_2("Level 2", 0xff77ed99, 0, 0, 0),
        ENCHANT_3("Level 3", 0xff85cfff, 0, 0, 0),
        ENCHANT_4("Level 4", 0xffd090ff, 0, 0, 0),
        ENCHANT_5("Level 5", 0xffffcc66, 0, 0, 0),
        HOLD_CONTAINER("Require key", 0, 0, 1, 1),
        BOX_SCALE("Scale percent", 100, 50, 175, 5),
        BOX_TINT("Match box color", 1, 0, 1, 1),
        BOX_BG("Background", 1, 0, 1, 1),
        SLOT_COLOR("Slot color", 0xff393c49, 0, 0, 0),
        SLOT_EDGE("Slot border", 0, 0, 1, 1),
        SLOT_LINE("Slot border color", 0xff858a92, 0, 0, 0),
        SLOT_THICK("Slot border size", 1, 1, 4, 1),
        DONE_COLOR("Complete", 0xff72db95, 0, 0, 0),
        TODO_COLOR("Incomplete", 0xfffd996d, 0, 0, 0),
        INFO_WIDTH("Panel width", 146, 90, 260, 1),
        MARGIN_X("Horizontal margin", 8, 0, 80, 1),
        MARGIN_Y("Vertical margin", 8, 0, 80, 1),
        ENTRIES("Results", 10, 3, 20, 1),
        HIDE_BOUND("Only unassigned", 0, 0, 1, 1),
        ON_LEAVE("Back up on exit", 0, 0, 1, 1),
        SCHEDULE("Scheduled backups", 0, 0, 1, 1),
        INTERVAL("Interval amount", 30, 5, 240, 1),
        CLEAN("Prune Cairn archives", 0, 0, 1, 1),
        KEEP("Minimum to keep", 5, 1, 50, 1),
        CAPTURE_DEATH("Capture on death", 0, 0, 1, 1),
        NO_DEATH_PREVIEW("Hide death preview", 1, 0, 1, 1),
        PREVIEW("Show preview", 1, 0, 1, 1),
        DURATION("Preview ms", 3000, 500, 10000, 100),
        ANIMATION("Slide out ms", 300, 0, 1500, 50),
        SHOT_SCALE("Preview width", 128, 48, 320, 1),
        TOP("Align top", 1, 0, 1, 1),
        LEFT("Align left", 0, 0, 1, 1),
        JPEG("Also save JPEG", 0, 0, 1, 1),
        VERSION("Game version", 1, 0, 1, 1),
        DIMENSION("Dimension", 0, 0, 1, 1),
        SERVER_NAME("Server address", 0, 0, 1, 1),
        WORLD_NAME("World name", 0, 0, 1, 1),
        RIDING("Mount", 0, 0, 1, 1),
        GAME_MODE("Hypixel mode", 0, 0, 1, 1),
        NO_GG("Hide GG", 0, 0, 1, 1),
        NO_JOIN("Hide lobby joins", 0, 0, 1, 1),
        FRIENDS("Show friend messages", 1, 0, 1, 1),
        AUTO_GG("Auto GG", 0, 0, 1, 1),
        GG_DELAY("GG delay seconds", 2, 1, 10, 1),
        AUTO_TIP("Auto tip", 0, 0, 1, 1),
        TIP_INTERVAL("Tip interval minutes", 15, 5, 60, 1),
        OOF("Death sound", 0, 0, 1, 1),
        VOLUME("Volume", 70, 0, 100, 1),
        TAB_TAG("Tab list", 1, 0, 1, 1),
        NAME_TAG("Nametags", 1, 0, 1, 1),
        HIGHEST("Highest tier", 1, 0, 1, 1),
        SHOW_TYPE("Show game mode", 1, 0, 1, 1),
        HT1("HT1", 0xffffcc55, 0, 0, 0),
        LT1("LT1", 0xffffcc55, 0, 0, 0),
        HT2("HT2", 0xffd9e5fa, 0, 0, 0),
        LT2("LT2", 0xffd9e5fa, 0, 0, 0),
        HT3("HT3", 0xfff4a675, 0, 0, 0),
        LT3("LT3", 0xfff4a675, 0, 0, 0),
        HT4("HT4", 0xff8bd4fd, 0, 0, 0),
        LT4("LT4", 0xff8bd4fd, 0, 0, 0),
        HT5("HT5", 0xff91d3aa, 0, 0, 0),
        LT5("LT5", 0xff91d3aa, 0, 0, 0),
        SAT("Color saturation", 100, 0, 200, 1),
        BRIGHT("Brightness", 100, 0, 200, 1),
        CONTRAST("Contrast", 100, 0, 200, 1),
        HUE("Hue degrees", 0, -180, 180, 1),
        LIQUID("Liquid filter", 1, 0, 1, 1),
        WATER_GAIN("Underwater gain", 55, 0, 100, 1),
        LAVA_GAIN("Lava gain", 35, 0, 100, 1),
        OBSTRUCTION("Obstruction filter", 1, 0, 1, 1),
        WALL_GAIN("Behind walls gain", 65, 0, 100, 1),
        MAX_RANGE("Maximum distance", 48, 4, 128, 1),
        FADE("Fade distance", 16, 1, 100, 1),
        MIC_GAIN("Microphone gain", 100, 0, 200, 1),
        OUTPUT_GAIN("Speaker gain", 100, 0, 200, 1),
        THRESHOLD("Activation threshold", 5, 0, 100, 1),
        MIC_TEST("Local mic test", 0, 0, 1, 1),
        DAYS("Retention amount", 30, 1, 365, 1), BLUR("Blur amount", 35, 1, 90, 1),
        NO_BLINK("Disable health flashing", 0, 0, 1, 1),
        NO_EFFECT_PARTICLES("Hide camera potion particles", 0, 0, 1, 1),
        REVERB("Reverb", 0, 0, 1, 1),
        SKY_CHECK("Check sky", 1, 0, 1, 1),
        ROOM_RANGE("Room radius", 12, 2, 32, 1),
        VERB_AMOUNT("Reverb percent", 40, 0, 100, 1),
        BASE_DECAY("Base decay ms", 1200, 100, 10000, 100),
        MIN_DECAY("Min decay ms", 200, 100, 5000, 100),
        DENSITY("Density", 100, 0, 100, 1),
        DIFFUSION("Diffusion", 100, 0, 100, 1),
        GAIN("Gain", 32, 0, 100, 1),
        GAIN_HF("High frequency gain", 89, 0, 100, 1),
        HF_RATIO("Decay HF ratio", 83, 10, 200, 1),
        REFLECT_BASE("Reflections gain", 5, 0, 300, 1),
        REFLECT_MULT("Reflection multiplier", 100, 0, 200, 1),
        REFLECT_DELAY("Reflection delay ms", 15, 0, 300, 1),
        LATE_BASE("Late gain", 126, 0, 1000, 1),
        LATE_MULT("Late multiplier", 100, 0, 200, 1),
        LATE_DELAY("Late delay ms", 22, 0, 100, 1),
        AIR_HF("Air absorption HF", 994, 892, 1000, 1),
        WATER_HF("Water high frequencies", 25, 0, 100, 1),
        LAVA_HF("Lava high frequencies", 12, 0, 100, 1),
        WALL_LIMIT("Max obstruction percent", 85, 0, 100, 1),
        WALL_STEP("Obstruction per block", 8, 0, 50, 1),
        SOFT_HARDNESS("Soft hardness x10", 8, 0, 50, 1),
        HARD_HARDNESS("Dense hardness x10", 30, 1, 100, 1),
        SOFT_BLAST("Soft blast resistance", 1, 0, 10, 1),
        HARD_BLAST("Dense blast resistance", 6, 1, 50, 1),
        CUSTOM_SHOT("Custom JPEG size", 0, 0, 1, 1),
        SHOT_WIDTH("JPEG width", 1920, 320, 3840, 16),
        SHOT_HEIGHT("JPEG height", 1080, 180, 2160, 9),
        SHOT_CHAT("Screenshot chat", 1, 0, 1, 1),
        VOICE_ACTIVATION("Voice activation", 0, 0, 1, 1),
        MAX_VOLUME("Maximum volume", 85, 1, 100, 1),
        RECEIVE("Receive audio", 1, 0, 1, 1),
        HOURS_INTERVAL("Interval in hours", 0, 0, 1, 1),
        HOURS_KEEP("Retention in hours", 0, 0, 1, 1),
        MODE_FILTER("Filter by mode", 0, 0, 1, 1),
        MODE_INDEX("Mode number", 1, 1, 20, 1),
        DEATH_SOUND("Sound number", 1, 1, 4, 1),
        EQUIPMENT("Equipment comparison", 0, 0, 1, 1),
        EQUIP_SCALE("Comparison scale", 100, 50, 150, 5),
        INPUT_DEVICE("Microphone", 0, 0, 128, 1),
        OUTPUT_DEVICE("Speaker", 0, 0, 128, 1),
        FRIEND_AUDIO("Receive friends out of range", 0, 0, 1, 1),
        LOG_DAYS("Keep logs for days", 3, 1, 30, 1), MIN_LOGS("Minimum archives to keep", 3, 1, 50, 1);
        public final String label;
        public final int initial, min, max, step;
        Setting(String label, int initial, int min, int max, int step) { this.label = label; this.initial = initial; this.min = min; this.max = max; this.step = step; }
        public boolean color() { return step == 0; }
        public boolean toggle() { return !color() && max == 1; }
    }
    /** Keys the adapter lets players rebind from the Cairn menu. */
    public enum Bind { MENU("Menu key"), ZOOM("Zoom key"), PERSPECTIVE("Perspective"), SNAPLOOK("Snaplook"), RECONNECT("Reconnect"), FREELOOK("Freelook"), TIMER("Start / pause"), TIMER_RESET("Reset timer"),
        DIST_UP("Further"), DIST_DOWN("Closer"), DIST_SCROLL("Hold to scroll"), CONTAINER("Show contents"), FIND("Open search"), DRAFTS("Open drafts"), BACKUP("Save backup"), PTT("Push to talk"), PARTY("Friends"), SAVE_CAMERA("Save view"), LOAD_CAMERA("Load view"), RESET_CAMERA("Reset view"), POTIONS("Toggle particles"), CYCLE_TIER("Cycle mode");
        public final String label;
        Bind(String label) { this.label = label; }
    }
    static final Module[] MODULES = Module.values();
    static final Setting[] SETTINGS = Setting.values();
    static final int MARGIN = 4, GAP = 2;
    static final int ACCENT = 0xffc6db82, TEXT = 0xfff1f0e8, MUTED = 0xffb4b8aa;
    static final class State {
        boolean enabled;
        int shortcut = -1;
        String shortcutName = "Unbound";
        final int[] settings = new int[SETTINGS.length];
        int x, y, flowX, flowY, contentWidth;
        boolean placed;
        String value = "", clipped = "";
        String clippedSource, measured;
        int clippedWidth = -1;
        int textWidth;
        int pressedTextColor;
        List<HudRow> rows = Collections.emptyList();
    }
    private final State[] states = new State[MODULES.length];
    private final Properties config = new Properties();
    private final Path path;
    private final Deque<Long> leftClicks = new ArrayDeque<Long>(), rightClicks = new ArrayDeque<Long>();
    private final SimpleDateFormat[] clocks = { new SimpleDateFormat("h:mm a"), new SimpleDateFormat("h:mm:ss a"), new SimpleDateFormat("HH:mm"), new SimpleDateFormat("HH:mm:ss") };
    private final Date date = new Date();
    private final CairnMenu menu;
    public final Cosmetics cosmetics;
    public final Friends friends;
    public final Waypoints waypoints;
    /** Buttons an adapter adds to the Waypoints page, such as the bundled world map's screens. */
    public final Map<String, Runnable> mapActions = new LinkedHashMap<String, Runnable>();
    public final CloudSync cloud;
    private final long sessionStart = System.nanoTime();
    private long nextCounters, nextClock;
    private int leftCps, rightCps;
    private String leftCpsLabel = "0 CPS", rightCpsLabel = "0 CPS";
    private boolean forward, back, left, right, space, mouseLeft, mouseRight;
    private Module selected = Module.FPS, dragging;
    private boolean editing, resizing, snap = true, editorTools = true;
    private int dragX, dragY, initialWidth, initialScale;
    private int viewportWidth = 960, viewportHeight = 540;
    private long zoomTime;
    private float zoom = 1, scrollZoom = 1;
    private final int[] keyCodes = new int[Bind.values().length];
    private final String[] keyNames = new String[Bind.values().length];
    private boolean keysManaged, menuCloseRequested;
    private Bind listening;
    private String saveError;

    public CairnClient(Path gameDir) {
        path = gameDir.resolve("config/cairn-client.properties");
        if (Files.exists(path)) try (InputStream stream = Files.newInputStream(path)) { config.load(stream); }
        catch (IOException e) { saveError = e.getMessage(); }
        loadStates();
        savedMinimap = config.containsKey("MINIMAP.enabled");
        cosmetics = new Cosmetics(this);
        config.setProperty("hud.style.version", "2");
        friends = new Friends(this, cosmetics);
        waypoints = new Waypoints(gameDir);
        cloud = new CloudSync(this, gameDir);
        menu = new CairnMenu(this);
    }
    private void loadStates() {
        for (Module module : MODULES) {
            State state = new State(); states[module.ordinal()] = state;
            state.shortcut = number(module.name() + ".shortcut", -1);
            state.shortcutName = option(module.name() + ".shortcutName", "Unbound");
            state.enabled = Boolean.parseBoolean(config.getProperty(module.name() + ".enabled", String.valueOf(module.defaultEnabled)));
            for (Setting setting : SETTINGS) {
                int value = number(module.name() + "." + setting.name(), setting.initial);
                state.settings[setting.ordinal()] = setting.color() ? value | 0xff000000 : clamp(value, setting.min, setting.max);
            }
            if (!config.containsKey("hud.style.version")) {
                if (state.settings[Setting.ACCENT_COLOR.ordinal()] == 0xffc6db82) state.settings[Setting.BORDER.ordinal()] = 0;
                if (state.settings[Setting.BG_COLOR.ordinal()] == 0xff1c211c) state.settings[Setting.BG_COLOR.ordinal()] = Setting.BG_COLOR.initial;
                if (state.settings[Setting.TEXT_COLOR.ordinal()] == 0xfff1f0e8) state.settings[Setting.TEXT_COLOR.ordinal()] = Setting.TEXT_COLOR.initial;
            }
            state.pressedTextColor = readable(state.settings[Setting.ACCENT_COLOR.ordinal()]);
            state.x = number(module.name() + ".x", -1);
            state.y = number(module.name() + ".y", -1);
            state.placed = state.x >= 0 && state.y >= 0 && !legacyDefault(module, state.x, state.y);
            if (module == Module.CROSSHAIR) state.placed = Boolean.parseBoolean(config.getProperty("CROSSHAIR.placed", "false"));
        }
    }
    public final Map<Setting,List<String>> choices = new EnumMap<Setting,List<String>>(Setting.class);
    public String option(String key, String fallback) { return config.getProperty(key, fallback); }
    /** Stores a bookkeeping value without counting it as a settings change to sync. */
    void setOptionQuietly(String key, String value) { quiet = true; try { setOption(key, value); } finally { quiet = false; } }
    private boolean quiet;
    /** Settings as properties text, without the keys that only make sense on this computer. */
    synchronized String exportSettings() {
        save(false);
        StringBuilder out = new StringBuilder();
        for (String key : new TreeSet<String>(config.stringPropertyNames())) if (!CloudSync.localKey(key)) out.append(escape(key)).append('=').append(escape(config.getProperty(key))).append('\n');
        return out.toString();
    }
    private static String escape(String value) {
        StringBuilder out = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (c == '\\' || c == '=' || c == ':' || c == '#' || c == '!') out.append('\\').append(c);
            else if (c == '\n') out.append("\\n"); else if (c == '\r') out.append("\\r");
            else if (c < 32 || c > 126) out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            else out.append(c);
        }
        return out.toString();
    }
    /** Replaces every synced setting with the cloud's copy and reloads modules in place. */
    synchronized void importSettings(String text) throws IOException {
        Properties remote = new Properties();
        remote.load(new StringReader(text));
        for (String key : new ArrayList<String>(config.stringPropertyNames())) if (!CloudSync.localKey(key)) config.remove(key);
        for (String key : remote.stringPropertyNames()) if (!CloudSync.localKey(key)) config.setProperty(key, remote.getProperty(key));
        loadStates();
        savedMinimap = config.containsKey("MINIMAP.enabled");
        for (Bind bind : Bind.values()) {
            String code = config.getProperty("key." + bind.name());
            if (code != null) try { keyCodes[bind.ordinal()] = Integer.parseInt(code); keyNames[bind.ordinal()] = config.getProperty("key." + bind.name() + ".name", keyNames[bind.ordinal()]); } catch (NumberFormatException ignored) { }
        }
        quiet = true; try { save(); } finally { quiet = false; }
    }
    public void setOption(String key, String value) {
        if (value == null) config.remove(key); else config.setProperty(key, value);
        if ("hud.font".equals(key)) for (Module module : MODULES) { state(module).clippedSource = null; state(module).measured = null; } // widths change with the font
        save();
    }
    // Builds before the flow layout saved these fixed slots for every module, so they mean "never moved".
    private static boolean legacyDefault(Module module, int x, int y) {
        return module == Module.CPS ? x == 110 && y == 112 : x == 12 && y == module.ordinal() * 28 + 12;
    }
    static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
    static int readable(int color) {
        double red = (color >> 16 & 255) / 255.0, green = (color >> 8 & 255) / 255.0, blue = (color & 255) / 255.0;
        red = red <= .04045 ? red / 12.92 : Math.pow((red + .055) / 1.055, 2.4);
        green = green <= .04045 ? green / 12.92 : Math.pow((green + .055) / 1.055, 2.4);
        blue = blue <= .04045 ? blue / 12.92 : Math.pow((blue + .055) / 1.055, 2.4);
        return .2126 * red + .7152 * green + .0722 * blue > .179 ? 0xff000000 : 0xffffffff;
    }
    private int number(String key, int fallback) { try { return Integer.parseInt(config.getProperty(key)); } catch (RuntimeException e) { return fallback; } }
    State state(Module module) { return states[module.ordinal()]; }
    private boolean mapSupport = true;
    private boolean savedMinimap;
    public void initializeMinimap(boolean nativeValue) {
        if (!savedMinimap) state(Module.MINIMAP).enabled = nativeValue;
        savedMinimap = true;
    }
    public void mapSupport(boolean supported) { mapSupport = supported; }
    private boolean modernFeatures = true;
    public void modernFeatures(boolean supported) { modernFeatures = supported; }
    boolean available(Module module) { if (!modernFeatures && module.ordinal() >= Module.MOUSE_STROKES.ordinal() && module.ordinal() < Module.FREELOOK.ordinal()) return false; return mapSupport || module != Module.MINIMAP && module != Module.WORLD_MAP; }
    public boolean on(Module module, Setting key) { return setting(module, key) == 1; }
    private long watchStarted, watchElapsed;
    public void timer(boolean reset) {
        long now = System.nanoTime();
        if (reset) { watchStarted = watchElapsed = 0; }
        else if (watchStarted == 0) watchStarted = now;
        else { watchElapsed += now - watchStarted; watchStarted = 0; }
    }
    private String duration(Module module, long seconds) {
        boolean hours = on(module, Setting.HOURS);
        return (hours ? seconds / 3600 + "h " : "") + (hours ? seconds / 60 % 60 : seconds / 60) + "m"
            + (on(module, Setting.SECONDS) ? " " + seconds % 60 + "s" : "");
    }
    private int latency = -1;
    public void ping(int ms) {
        latency = ms;
        value(Module.PING, ms < 0 ? "Local world" : ms + (on(Module.PING, Setting.LABEL) ? " ms" : ""));
    }
    public String fpsLabel(int frames) {
        return !on(Module.FPS, Setting.LABEL) ? String.valueOf(frames) : on(Module.FPS, Setting.REVERSE) ? "FPS " + frames : frames + " FPS";
    }
    private String cpsLabel(int l, int r) {
        String clicks = !on(Module.CPS, Setting.RIGHT_CPS) ? String.valueOf(l)
                : on(Module.CPS, Setting.REVERSE) ? r + " / " + l : l + " / " + r;
        return clicks + (on(Module.CPS, Setting.LABEL) ? " CPS" : "");
    }
    public String coordinates(double x, double y, double z, String facing, String biome) {
        Module m = Module.COORDINATES;
        int decimals = setting(m, Setting.DECIMALS);
        boolean showY = on(m, Setting.SHOW_Y);
        String label = on(m, Setting.COORD_LABEL) ? (showY ? "XYZ " : "XZ ") : "";
        String pos = coordinate(x, decimals) + " " + (showY ? coordinate(y, decimals) + " " : "") + coordinate(z, decimals);
        if (on(m, Setting.CHUNK)) pos += " · Chunk " + ((int)Math.floor(x) >> 4) + " " + ((int)Math.floor(z) >> 4);
        if (on(m, Setting.FACING)) pos += " · " + facing;
        if (on(m, Setting.SHOW_BIOME)) pos += " · " + biome;
        return label + pos;
    }
    private static String coordinate(double v, int digits) {
        return digits == 0 ? Integer.toString((int)Math.floor(v)) : String.format(Locale.ROOT, "%." + digits + "f", v);
    }
    public HudRow equipment(Object icon, String name, int left, int max) {
        String label = on(Module.ARMOR, Setting.ITEM_NAME) ? name : "";
        if (max > 0 && on(Module.ARMOR, Setting.DURABILITY)) {
            if (!label.isEmpty()) label += " ";
            label += on(Module.ARMOR, Setting.PERCENT) ? Math.round(left * 100f / max) + "%"
                : left + (on(Module.ARMOR, Setting.MAX_DAMAGE) ? " / " + max : "");
        }
        int tint = max > 0 && on(Module.ARMOR, Setting.DYNAMIC) ? Ui.mix(0xffff6363, 0xff62e790, left / (float)max) : 0;
        return new HudRow(icon, label, tint);
    }
    public String effectLabel(String name, int level, int seconds) {
        String prefix = on(Module.EFFECTS, Setting.EFFECT_NAME) ? name : "";
        if (on(Module.EFFECTS, Setting.AMPLIFIER) && level > 1) prefix += (prefix.isEmpty() ? "" : " ") + level;
        return (prefix.isEmpty() ? "" : prefix + " · ") + (seconds < 0 ? "Infinite" : seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60);
    }
    public boolean showing(Module module) { return enabled(module) || menu.previewing(module); }
    public boolean enabled(Module module) { return state(module).enabled; }
    public int setting(Module module, Setting setting) { return state(module).settings[setting.ordinal()]; }
    public void setting(Module module, Setting setting, int value) {
        state(module).settings[setting.ordinal()] = setting.color() ? value | 0xff000000 : clamp(value, setting.min, setting.max);
        state(module).clippedWidth = -1;
        if (setting == Setting.ACCENT_COLOR) state(module).pressedTextColor = readable(state(module).settings[setting.ordinal()]);
        if (module == Module.CLOCK) nextClock = 0;
    }
    public void toggle(Module module) { state(module).enabled = !enabled(module); save(); }
    public void value(Module module, String value) { state(module).value = value == null ? "" : value; }
    public void rows(Module module, List<HudRow> rows) {
        state(module).rows = Collections.unmodifiableList(new ArrayList<HudRow>(rows.subList(0, Math.min(module == Module.SCOREBOARD ? 16 : 8, rows.size()))));
        state(module).measured = null;
    }
    private List<HudRow> inventory = Collections.emptyList();
    /** Slots 0–8 are the hotbar; slots 9–35 are the three inventory rows. */
    public void inventory(List<HudRow> slots) {
        if (slots.size() != 36) throw new IllegalArgumentException("Expected 36 inventory slots");
        inventory = Collections.unmodifiableList(new ArrayList<HudRow>(slots));
    }
    public void blockTarget(Object icon, String name) {
        boolean present = name != null && !name.isEmpty();
        rows(Module.BLOCK_INDICATOR, present ? Collections.singletonList(new HudRow(icon, name)) : Collections.<HudRow>emptyList());
        value(Module.BLOCK_INDICATOR, present ? name : "No block");
    }
    /** Distance in blocks to the current hit; negative clears to "No target". */
    public void reach(double blocks) {
        value(Module.REACH, blocks < 0 ? "No target" : String.format(Locale.ROOT, "%.2f blocks", blocks));
    }
    private long lastServerTime, lastServerPacket; private double estimatedTps = -1;
    public void serverTime(long gameTime) { serverTime(gameTime, System.nanoTime()); }
    void serverTime(long gameTime, long now) {
        if (lastServerPacket != 0 && gameTime > lastServerTime && now > lastServerPacket) {
            double sample = Math.min(20, (gameTime - lastServerTime) * 1_000_000_000.0 / (now - lastServerPacket));
            estimatedTps = estimatedTps < 0 ? sample : estimatedTps * .75 + sample * .25;
        }
        lastServerTime = gameTime; lastServerPacket = now;
    }
    private int combo; private long lastComboHit; private int totemPops; private long hitFlashUntil;
    private String lastDeath = "No death yet", deathWaypoint = "";
    private boolean snaplookHeld, reconnectRequested, perspectivePressed, inventoryOpen;
    private Double brightnessPrevious;
    private long nextMaintenance;
    private static final java.util.concurrent.ExecutorService MAINTENANCE = java.util.concurrent.Executors.newSingleThreadExecutor(task -> { Thread thread = new Thread(task, "Cairn log cleanup"); thread.setDaemon(true); return thread; });
    public void inventoryOpen(boolean open) { inventoryOpen = open; }
    /** Updates timed HUD values; TPS comes only from server time packets. */
    public void clientTick() {
        long now = System.nanoTime();
        if (enabled(Module.CULL_LOGS) && now >= nextMaintenance) {
            nextMaintenance = now + 3_600_000_000_000L;
            final int keep = setting(Module.CULL_LOGS, Setting.MIN_LOGS), days = setting(Module.CULL_LOGS, Setting.LOG_DAYS);
            MAINTENANCE.execute(() -> {
                try { LogRetention.prune(path.getParent().getParent().resolve("logs"), keep, days, System.currentTimeMillis()); }
                catch (IOException failure) { System.err.println("[Cairn Client] Could not clean archived logs: " + failure.getMessage()); }
            });
        }
        if (showing(Module.TPS)) value(Module.TPS, estimatedTps < 0 || now - lastServerPacket > 15_000_000_000L ? "Waiting for server ticks" : String.format(Locale.ROOT, "%.1f TPS", estimatedTps));
        if (showing(Module.DEATH_INFO)) value(Module.DEATH_INFO, lastDeath);
        if (showing(Module.SYSTEM_RESOURCES)) {
            Runtime runtime = Runtime.getRuntime();
            value(Module.SYSTEM_RESOURCES, (runtime.totalMemory() - runtime.freeMemory()) / 1048576 + " MB / " + Runtime.getRuntime().availableProcessors() + " threads");
        }
        if (enabled(Module.COMBO) && combo > 0 && now - lastComboHit > setting(Module.COMBO, Setting.COMBO_TIMEOUT) * 1_000_000L) {
            combo = 0; value(Module.COMBO, "0 combo");
        }
        if (enabled(Module.COMBO) && combo == 0) value(Module.COMBO, "0 combo");
        if (showing(Module.WAYPOINTS)) { String point = waypoints.hud(); value(Module.WAYPOINTS, point != null ? point : deathWaypoint.isEmpty() ? "No waypoint" : deathWaypoint); }
        cloud.tick();
    }
    /** Adapters call this every few ticks with where the player is; world is the server address or the save name. */
    public void position(String world, String dimension, double x, double y, double z, float yaw) { waypoints.context(world, dimensionId(dimension), x, y, z, yaw); }
    /** Older games print a dimension key as "ResourceKey[minecraft:dimension / minecraft:overworld]"; keep only the id so waypoints match across versions. */
    static String dimensionId(String raw) {
        if (raw == null) return "minecraft:overworld";
        int slash = raw.lastIndexOf(" / ");
        String id = slash >= 0 ? raw.substring(slash + 3) : raw;
        return id.endsWith("]") ? id.substring(0, id.length() - 1) : id;
    }
    public void comboHit() {
        long now = System.nanoTime();
        if (now - lastComboHit > setting(Module.COMBO, Setting.COMBO_TIMEOUT) * 1_000_000L) combo = 0;
        combo++; lastComboHit = now; hitFlashUntil = now + 250_000_000L;
        if (enabled(Module.COMBO)) value(Module.COMBO, combo + " combo");
    }
    public void comboReset() { combo = 0; lastComboHit = 0; if (enabled(Module.COMBO)) value(Module.COMBO, "0 combo"); }
    private int attackedEntity = -1;
    private long attackedAt;
    private boolean wasDead;
    public void attacked(int entity) { attackedEntity = entity; attackedAt = System.nanoTime(); }
    public void entityHurt(int entity, boolean self) {
        if (self) { comboReset(); attackedEntity = -1; }
        else if (entity == attackedEntity && System.nanoTime() - attackedAt < 2_000_000_000L) { comboHit(); attackedEntity = -1; }
    }
    public void life(boolean dead, int x, int y, int z) {
        if (dead && !wasDead) death(null, x, y, z);
        wasDead = dead;
    }
    public void leftWorld() {
        lastServerPacket = 0; estimatedTps = -1; attackedEntity = -1; wasDead = false;
        waypoints.left();
        inventory = Collections.emptyList();
        if (inWorld) {
            for (Module module : MODULES) {
                state(module).value = "";
                state(module).rows = Collections.emptyList();
                state(module).measured = null;
            }
            inWorld = false;
        }
    }
    private boolean inWorld;
    public void enteredWorld() { inWorld = true; }
    public boolean hitFlash() { return enabled(Module.HIT_INDICATOR) && System.nanoTime() < hitFlashUntil; }
    public void death(String message, int x, int y, int z) {
        lastDeath = message == null || message.isEmpty() ? "Died at " + x + " " + y + " " + z : message;
        deathWaypoint = "Death " + x + " " + y + " " + z;
        if (!"false".equals(option("waypoints.death", "true"))) waypoints.death(x, y, z);
        if (showing(Module.DEATH_INFO)) value(Module.DEATH_INFO, lastDeath);
        if (showing(Module.WAYPOINTS)) value(Module.WAYPOINTS, deathWaypoint);
    }
    public void totemPop() { totemPops++; if (enabled(Module.TOTEM)) value(Module.TOTEM, state(Module.TOTEM).value.replaceAll(" · \\d+ pops$", "") + " · " + totemPops + " pops"); }
    public void hearts(float health, float max, float absorption) {
        if (showing(Module.HEARTS)) value(Module.HEARTS, String.format(Locale.ROOT, "%.1f / %.1f HP%s", health, max, absorption > 0 ? String.format(Locale.ROOT, " +%.1f abs", absorption) : ""));
        if (showing(Module.UHC_OVERLAY)) value(Module.UHC_OVERLAY, String.format(Locale.ROOT, "%.1f HP%s", health, absorption > 0 ? String.format(Locale.ROOT, " | %.1f abs", absorption) : ""));
    }
    public void armorPoints(int points) { if (showing(Module.ARMOR_POINTS)) value(Module.ARMOR_POINTS, points + " armor"); }
    public void attackCooldown(float progress) { if (showing(Module.ATTACK_INDICATOR)) value(Module.ATTACK_INDICATOR, progress >= 1 ? "Ready" : String.format(Locale.ROOT, "%d%%", Math.round(progress * 100))); }
    public void horse(float health, float max, double jump) {
        if (showing(Module.HORSES)) value(Module.HORSES, String.format(Locale.ROOT, "Mount %.1f/%.1f%s", health, max, jump > 0 ? String.format(Locale.ROOT, " · jump %.2f", jump) : ""));
    }
    public void clearHorse() { if (showing(Module.HORSES)) value(Module.HORSES, "Not mounted"); }
    public void bossBar(String name, float progress) {
        if (!showing(Module.BOSS_BAR)) return;
        value(Module.BOSS_BAR, name == null || name.isEmpty() ? "No boss bar" : String.format(Locale.ROOT, "%s · %d%%", name, Math.round(Math.max(0, Math.min(1, progress)) * 100)));
    }
    public void lightLevel(int block, int sky) { if (showing(Module.LIGHT_LEVEL)) value(Module.LIGHT_LEVEL, "Block " + block + " / Sky " + sky); }
    public void scoreboardLines(List<String> lines) {
        if (!showing(Module.SCOREBOARD)) return;
        if (lines == null || lines.isEmpty()) { value(Module.SCOREBOARD, "No sidebar"); rows(Module.SCOREBOARD, Collections.<HudRow>emptyList()); return; }
        List<HudRow> out = new ArrayList<HudRow>();
        for (int i = 0; i < Math.min(16, lines.size()); i++) out.add(new HudRow(null, lines.get(i)));
        rows(Module.SCOREBOARD, out); value(Module.SCOREBOARD, lines.get(0));
    }
    public void tntFuse(int ticksLeft) { if (showing(Module.TNT_TIMER)) value(Module.TNT_TIMER, ticksLeft < 0 ? "No TNT" : String.format(Locale.ROOT, "%.2fs", ticksLeft / 20.0)); }
    public void itemEntity(String name, int ageTicks) {
        if (showing(Module.ITEM_INFO)) value(Module.ITEM_INFO, name == null ? "No item" : name + " · " + ageTicks / 20 + "s");
        if (showing(Module.ITEM_DESPAWN)) value(Module.ITEM_DESPAWN, name == null ? "No item" : Math.max(0, (6000 - ageTicks) / 20) + "s left");
    }
    public void packNames(String names) { if (showing(Module.PACK_DISPLAY)) value(Module.PACK_DISPLAY, names == null || names.isEmpty() ? "Default pack" : names); }
    public void inventorySlots(int emptyHotbar, int emptyInv) { if (showing(Module.INVENTORY)) value(Module.INVENTORY, "Hotbar " + emptyHotbar + " free · Inv " + emptyInv + " free"); }
    public void saturation(float saturation) { if (showing(Module.SATURATION)) value(Module.SATURATION, String.format(Locale.ROOT, "%.1f sat", saturation)); }
    public void elytra(int remaining, boolean flying) { if (showing(Module.ELYTRA)) value(Module.ELYTRA, remaining < 0 ? "No elytra" : (flying ? "Flying · " : "") + remaining + " dur"); }
    public void shield(int remaining) { if (showing(Module.SHIELD)) value(Module.SHIELD, remaining < 0 ? "No shield" : remaining + " dur"); }
    public void totems(int count) { if (showing(Module.TOTEM)) value(Module.TOTEM, count + " totem" + (count == 1 ? "" : "s") + (totemPops > 0 ? " · " + totemPops + " pops" : "")); }
    public void teamTracker(List<String> teammates) {
        if (!showing(Module.TEAM_TRACKER)) return;
        if (teammates == null || teammates.isEmpty()) { value(Module.TEAM_TRACKER, "No teammates"); rows(Module.TEAM_TRACKER, Collections.<HudRow>emptyList()); return; }
        List<HudRow> out = new ArrayList<HudRow>();
        for (int i = 0; i < Math.min(8, teammates.size()); i++) out.add(new HudRow(null, teammates.get(i)));
        rows(Module.TEAM_TRACKER, out); value(Module.TEAM_TRACKER, teammates.size() + " nearby");
    }
    public float fovFactor() { return enabled(Module.FOV_CHANGER) ? setting(Module.FOV_CHANGER, Setting.FOV_FACTOR) / 100f : 1f; }
    public float brightnessGamma(float current) {
        if (!enabled(Module.BRIGHTNESS)) {
            if (brightnessPrevious != null) { float restore = brightnessPrevious.floatValue(); brightnessPrevious = null; return restore; }
            return current;
        }
        if (brightnessPrevious == null) brightnessPrevious = Double.valueOf(current);
        return setting(Module.BRIGHTNESS, Setting.BRIGHTNESS_GAMMA) / 100f;
    }
    public int overlayColor() { return color(Module.BLOCK_OVERLAY, Setting.OVERLAY_COLOR); }
    public boolean drawBlockOverlay() { return enabled(Module.BLOCK_OVERLAY); }
    public boolean drawHitboxes() { return enabled(Module.HITBOXES); }
    public boolean drawMobOverlay() { return enabled(Module.MOB_OVERLAY); }
    public boolean drawLootBeams() { return enabled(Module.LOOT_BEAMS); }
    public boolean hideNametags() { return enabled(Module.NAMETAGS) && setting(Module.NAMETAGS, Setting.SHOW_NAMETAGS) == 0; }
    public boolean preventDrop() { return enabled(Module.DROP_PREVENTION); }
    public boolean muteToasts() { return enabled(Module.TOAST_CONTROL); }
    public boolean cullLogs() { return enabled(Module.CULL_LOGS); }
    public boolean hideVanillaF3() { return enabled(Module.CUSTOM_F3); }
    public boolean chatTimestamps() { return enabled(Module.CHAT_TIMESTAMPS); }
    public boolean cairnTitle() { return enabled(Module.TITLE_TWEAKER); }
    public boolean autohideHud(boolean inventoryOpen) { return enabled(Module.AUTOHIDE_HUD) && inventoryOpen && setting(Module.AUTOHIDE_HUD, Setting.AUTOHIDE_INVENTORY) == 1; }
    public int timeOverride() { return enabled(Module.TIME_CHANGER) ? setting(Module.TIME_CHANGER, Setting.TIME_OF_DAY) : -1; }
    /** 0 clear, 1 rain, 2 thunder; -1 means leave vanilla alone. */
    public int weatherOverride() { return enabled(Module.WEATHER_CHANGER) ? setting(Module.WEATHER_CHANGER, Setting.WEATHER_MODE) : -1; }
    public float viewmodelScale() { return enabled(Module.VIEWMODEL) ? setting(Module.VIEWMODEL, Setting.VIEWMODEL_SCALE) / 100f : 1f; }
    public float particleRate() { return enabled(Module.PARTICLES) ? setting(Module.PARTICLES, Setting.PARTICLE_RATE) / 100f : 1f; }
    public int uiScaleOverride() { return enabled(Module.UI_SCALING) ? setting(Module.UI_SCALING, Setting.UI_SCALE) : -1; }
    public String coverName(String real) {
        if (!enabled(Module.NICK_HIDER) || real == null) return real;
        int n = setting(Module.NICK_HIDER, Setting.NICK_COVER); StringBuilder b = new StringBuilder(n); for (int i = 0; i < n; i++) b.append('*'); return b.toString();
    }
    public boolean consumeReconnect() { boolean v = reconnectRequested; reconnectRequested = false; return v; }
    public void requestReconnect() { if (enabled(Module.RECONNECT)) reconnectRequested = true; }
    public boolean snaplook(boolean keyDown) {
        if (!enabled(Module.SNAPLOOK)) { snaplookHeld = false; return false; }
        snaplookHeld = keyDown; return snaplookHeld;
    }
    public boolean perspectivePressed(boolean keyDown) {
        if (!enabled(Module.PERSPECTIVE)) { perspectivePressed = false; return false; }
        boolean edge = keyDown && !perspectivePressed; perspectivePressed = keyDown; return edge;
    }
    public boolean autoPerspective(boolean elytraFlying) { return enabled(Module.AUTO_PERSPECTIVE) && elytraFlying; }
    public void input(boolean forward, boolean back, boolean left, boolean right, boolean space, boolean mouseLeft, boolean mouseRight) {
        this.forward = forward; this.back = back; this.left = left; this.right = right; this.space = space; this.mouseLeft = mouseLeft; this.mouseRight = mouseRight;
    }
    public void click(boolean right) {
        Deque<Long> queue = right ? rightClicks : leftClicks;
        clicks(queue);
        if (queue.size() < 4096) queue.addLast(System.nanoTime());
    }
    public void mouseClick(int button, int leftButton, int rightButton) {
        if (button == leftButton || button == rightButton) click(button == rightButton);
    }
    private int clicks(Deque<Long> queue) {
        long oldest = System.nanoTime() - 1_000_000_000L;
        while (!queue.isEmpty() && queue.peekFirst() < oldest) queue.removeFirst();
        return queue.size();
    }
    private long lastWatchMs = -1;
    private boolean lastWatchMilli;
    private void counters() {
        long now = System.nanoTime();
        if (showing(Module.STOPWATCH)) {
            long ms = (watchElapsed + (watchStarted == 0 ? 0 : now - watchStarted)) / 1_000_000;
            if (!on(Module.STOPWATCH, Setting.MILLI)) ms -= ms % 1000;
            if (ms != lastWatchMs || on(Module.STOPWATCH, Setting.MILLI) != lastWatchMilli) {
                lastWatchMs = ms; lastWatchMilli = on(Module.STOPWATCH, Setting.MILLI);
                value(Module.STOPWATCH, (ms / 60000) + ":" + (ms / 1000 % 60 < 10 ? "0" : "") + ms / 1000 % 60
                    + (lastWatchMilli ? "." + Long.toString(1000 + ms % 1000).substring(1) : ""));
            }
        }
        if (now >= nextCounters) {
            leftCps = clicks(leftClicks); rightCps = clicks(rightClicks);
            leftCpsLabel = leftCps + " CPS"; rightCpsLabel = rightCps + " CPS";
            value(Module.CPS, cpsLabel(leftCps, rightCps));
            nextCounters = now + 100_000_000L;
        }
        if (now >= nextClock) {
            date.setTime(System.currentTimeMillis());
            if (showing(Module.CLOCK)) value(Module.CLOCK, clocks[setting(Module.CLOCK, Setting.CLOCK_24H) * 2 + setting(Module.CLOCK, Setting.CLOCK_SECONDS)].format(date));
            long seconds = (now - sessionStart) / 1_000_000_000L;
            if (showing(Module.SESSION)) value(Module.SESSION, duration(Module.SESSION, seconds));
            Runtime runtime = Runtime.getRuntime();
            if (showing(Module.MEMORY)) value(Module.MEMORY, (runtime.totalMemory() - runtime.freeMemory()) / 1048576 + " / " + runtime.maxMemory() / 1048576 + " MB");
            nextClock = now + 1_000_000_000L;
        }
    }
    private boolean zoomKeyWas, zoomToggled, zoomOn;
    /** Hold or toggle, from the raw key state the adapter sees each frame. */
    private boolean zoomActive(boolean keyDown) {
        if (!enabled(Module.ZOOM)) { zoomToggled = false; zoomKeyWas = keyDown; return false; }
        if (setting(Module.ZOOM, Setting.ZOOM_TOGGLE) == 1) {
            if (keyDown && !zoomKeyWas) zoomToggled = !zoomToggled;
            zoomKeyWas = keyDown;
            return zoomToggled;
        }
        zoomKeyWas = keyDown; zoomToggled = false;
        return keyDown;
    }
    public float zoomFactor(boolean held) {
        long now = System.nanoTime();
        held = zoomOn = zoomActive(held);
        if (!held && setting(Module.ZOOM, Setting.ZOOM_KEEP_SCROLL) == 0) scrollZoom = 1;
        float target = held ? setting(Module.ZOOM, Setting.ZOOM_FACTOR) * scrollZoom : 1;
        if (setting(Module.ZOOM, Setting.SMOOTH_ZOOM) == 0 || zoomTime == 0) zoom = target;
        else {
            double delta = Math.min(.1, (now - zoomTime) / 1_000_000_000.0);
            zoom += (target - zoom) * (float) (1 - Math.exp(-setting(Module.ZOOM, Setting.ZOOM_SPEED) * delta));
            if (Math.abs(target - zoom) < .001f) zoom = target;
        }
        zoomTime = now;
        return zoom;
    }
    /** How far the current zoom is from none, 0 to 1, for overlays that fade with it. */
    public float zoomAmount() { return enabled(Module.ZOOM) ? Math.max(0, Math.min(1, (zoom - 1) / Math.max(.5f, setting(Module.ZOOM, Setting.ZOOM_FACTOR) - 1))) : 0; }
    /** Returns true when the wheel adjusted an active zoom, so the adapter can keep it off the hotbar. */
    public boolean zoomScroll(boolean held, double amount) {
        held = held || zoomOn && setting(Module.ZOOM, Setting.ZOOM_TOGGLE) == 1;
        if (!held || amount == 0 || !enabled(Module.ZOOM) || setting(Module.ZOOM, Setting.SCROLL_ZOOM) == 0) return false;
        float base = setting(Module.ZOOM, Setting.ZOOM_FACTOR), step = 1 + setting(Module.ZOOM, Setting.ZOOM_STEP) / 100f;
        scrollZoom = Math.max(1 / base, Math.min(setting(Module.ZOOM, Setting.ZOOM_MAX) / base, amount > 0 ? scrollZoom * step : scrollZoom / step));
        return true;
    }
    public boolean cinematicZoom() { return enabled(Module.ZOOM) && setting(Module.ZOOM, Setting.ZOOM_CINEMATIC) == 1; }
    /** Smooth-camera value for this tick; the player's own choice comes back once zoom ends. */
    public boolean smoothCamera(boolean zooming, boolean current) {
        zooming = zooming || zoomOn && setting(Module.ZOOM, Setting.ZOOM_TOGGLE) == 1;
        boolean wanted = zooming && cinematicZoom();
        if (wanted && !cinematicActive) { cinematicPrevious = current; cinematicActive = true; }
        else if (!wanted && cinematicActive) { cinematicActive = false; return cinematicPrevious; }
        return cinematicActive || current;
    }
    public boolean menuKey(int code) { return keysManaged && !binding() && code == keyCode(Bind.MENU); }
    public boolean menuCloseKey(int code, int tabCode) { return !typing() && code != tabCode && menuKey(code); }
    public boolean menuCloseKey(int code, int tabCode, int shiftCode) { return code != tabCode && menuKey(code) && (!typing() || code == shiftCode); }
    /** Adapters that read raw key codes call this once; Forge keeps vanilla's own Controls screen instead. */
    public void manageKeys(int menuCode, String menuName, int zoomCode, String zoomName) {
        keysManaged = true;
        for (Bind b : Bind.values()) defaultBind(b, -1, "Unbound");
        defaultBind(Bind.TIMER, -1, "Unbound"); defaultBind(Bind.TIMER_RESET, -1, "Unbound");
        keyCodes[Bind.MENU.ordinal()] = number("key.MENU", menuCode); keyNames[Bind.MENU.ordinal()] = config.getProperty("key.MENU.name", menuName);
        keyCodes[Bind.ZOOM.ordinal()] = number("key.ZOOM", zoomCode); keyNames[Bind.ZOOM.ordinal()] = config.getProperty("key.ZOOM.name", zoomName);
        keyCodes[Bind.FREELOOK.ordinal()] = number("key.FREELOOK", 342); keyNames[Bind.FREELOOK.ordinal()] = config.getProperty("key.FREELOOK.name", "Left Alt");
        keyCodes[Bind.PERSPECTIVE.ordinal()] = number("key.PERSPECTIVE", 295); keyNames[Bind.PERSPECTIVE.ordinal()] = config.getProperty("key.PERSPECTIVE.name", "F6");
        keyCodes[Bind.SNAPLOOK.ordinal()] = number("key.SNAPLOOK", 71); keyNames[Bind.SNAPLOOK.ordinal()] = config.getProperty("key.SNAPLOOK.name", "G");
        keyCodes[Bind.RECONNECT.ordinal()] = number("key.RECONNECT", 82); keyNames[Bind.RECONNECT.ordinal()] = config.getProperty("key.RECONNECT.name", "R");
    }
    public void defaultBind(Bind bind, int code, String name) {
        keyCodes[bind.ordinal()] = number("key." + bind.name(), code);
        keyNames[bind.ordinal()] = config.getProperty("key." + bind.name() + ".name", name);
    }
    private boolean cinematicActive, cinematicPrevious;
    public boolean keysManaged() { return keysManaged; }
    public int keyCode(Bind bind) { return keyCodes[bind.ordinal()]; }
    public String keyName(Bind bind) { return keyNames[bind.ordinal()]; }
    // SDL and GLFW disagree on both the first button and the order of right and middle.
    private static final int MOUSE_BASE = 0x61000000;
    private int heldMouse;
    public static int mouseCode(int raw, int left, int right, int middle) {
        int button = raw == left ? 1 : raw == right ? 2 : raw == middle ? 3 : raw - left + 1;
        return button >= 1 && button <= 8 ? MOUSE_BASE + button : -1;
    }
    public static boolean mouseCode(int code) { return code > MOUSE_BASE && code <= MOUSE_BASE + 8; }
    public boolean mouseHeld(int code) { return mouseCode(code) && (heldMouse & (1 << (code - MOUSE_BASE))) != 0; }
    public void releaseButtons() { heldMouse = 0; }
    public boolean mouseInput(int code, boolean pressed, boolean menuOpen) {
        if (!mouseCode(code)) return false;
        int button = code - MOUSE_BASE;
        heldMouse &= ~(1 << button);
        if (!pressed) return false;
        if (menuOpen && binding()) {
            bind(code, "Mouse " + button);
            return true;
        }
        if (menuOpen && button != 1 && menuKey(code)) {
            requestMenuClose();
            return true;
        }
        if (!menuOpen) heldMouse |= 1 << button;
        return false;
    }
    private Module waitingModule;
    public boolean binding() { return listening != null || waitingModule != null; }
    public boolean bindingModule() { return waitingModule != null; }
    void listenModule(Module module) { waitingModule = module; listening = null; menu.blur(); }
    public void clearShortcut() {
        if (waitingModule != null) {
            State state = state(waitingModule);
            state.shortcut = -1;
            state.shortcutName = "Unbound";
            waitingModule = null;
            save();
        }
    }
    private Module lastShortcut;
    public Module lastShortcut() { return lastShortcut; }
    public boolean toggleShortcut(int code) {
        if (code < 0 || binding() || menuKey(code)) return false;
        for (Module module : MODULES) {
            if (available(module) && state(module).shortcut == code) {
                lastShortcut = module;
                toggle(module);
                return true;
            }
        }
        return false;
    }
    Bind listening() { return listening; }
    void listen(Bind bind) { waitingModule = null; listening = bind; menu.blur(); }
    /** Assigns the pressed key to the bind waiting for input; a negative code cancels. */
    public void bind(int code, String name) {
        if (waitingModule != null) {
            if (code >= 0 && code != keyCode(Bind.MENU)) {
                for (Module other : MODULES) if (state(other).shortcut == code) {
                    state(other).shortcut = -1;
                    state(other).shortcutName = "Unbound";
                }
                state(waitingModule).shortcut = code;
                state(waitingModule).shortcutName = name;
                save();
            }
            waitingModule = null;
            return;
        }
        if (listening == null) return;
        if (code >= 0) {
            keyCodes[listening.ordinal()] = code; keyNames[listening.ordinal()] = name == null || name.isEmpty() ? "Key " + code : name;
            config.setProperty("key." + listening.name(), String.valueOf(code)); config.setProperty("key." + listening.name() + ".name", keyNames[listening.ordinal()]);
            save();
        }
        listening = null;
    }
    public boolean editing() { return editing; }
    public void requestMenuClose() { menuCloseRequested = true; }
    public boolean consumeMenuClose() { boolean close = menuCloseRequested; menuCloseRequested = false; return close; }
    public void enterEditor() { editing = true; editorTools = true; menu.blur(); menu.clearControls(); }
    public void openModules() { editing = false; dragging = null; menu.openModules(); }
    public void openCosmetics() { editing = false; dragging = null; menu.openCosmetics(); }
    public void openFriends() { editing = false; dragging = null; menu.openFriends(); }
    public void leaveEditor() { menu.endPreview(); waitingModule = null; listening = null; menu.clearControls(); dragging = null; editing = false; menuCloseRequested = false; save(); }
    public boolean escape() {
        if (binding()) { listening = null; waitingModule = null; return true; }
        if (editing) { leaveEditor(); return false; }
        return menu.escape();
    }
    public void key(int direction, boolean activate) { menu.key(direction, activate); }
    public void tab() {
        if (!editing) { menu.tab(); return; }
        for (int i = 1; i <= MODULES.length; i++) {
            Module candidate = MODULES[(selected.ordinal() + i) % MODULES.length];
            if (candidate.hud && enabled(candidate)) { selected = candidate; return; }
        }
    }
    public void toggleEditorTools() { editorTools = !editorTools; }
    public boolean typing() { return menu.typing(); }
    public void type(char character) { menu.type(character); }
    public void backspace() { menu.backspace(); }
    public void focusSearch() { menu.focusSearch(); }
    public String query() { return menu.query(); }
    public List<Module> filteredModules() { return menu.filtered(); }
    Module selected() { return selected; }
    void select(Module module) { selected = module; }
    void preset(int preset) {
        for (Module module : MODULES) {
            State state = state(module);
            if (module == Module.WORLD_MAP || module == Module.MINIMAP) continue;
            state.enabled = preset == 0 ? module == Module.FPS || module == Module.COORDINATES : preset == 1 ? module.defaultEnabled || module == Module.CPS || module == Module.ARMOR || module == Module.DIRECTION : module.defaultEnabled || module == Module.BIOME || module == Module.WORLD_TIME || module == Module.SESSION || module == Module.FOOD;
        }
        save();
    }
    void reset(Module module) {
        State state = state(module);
        for (Setting setting : SETTINGS) state.settings[setting.ordinal()] = setting.initial;
        state.pressedTextColor = readable(state.settings[Setting.ACCENT_COLOR.ordinal()]);
        state.x = state.y = -1; state.placed = false;
        if (module == Module.CROSSHAIR) config.setProperty("CROSSHAIR.placed", "false");
        state.clippedWidth = -1;
        save();
    }
    static String fit(Canvas canvas, String text, int width) {
        if (canvas.textWidth(text) <= width) return text;
        while (!text.isEmpty() && canvas.textWidth(text + "...") > width) text = text.substring(0, text.length() - 1);
        return text.isEmpty() ? "" : text + "...";
    }
    private float scale(Module module) { return setting(module, Setting.SCALE) / 100f; }
    private int widgetWidth(Module module) {
        if (module == Module.PLAYER_MODEL) return Math.round(setting(module, Setting.MODEL_SIZE) * .68f * scale(module));
        if (module == Module.MOUSE_STROKES) return Math.round(setting(module, Setting.MOUSE_WIDTH) * scale(module));
        if (module == Module.INVENTORY) return Math.round((9 * 18 + 2 * setting(module, Setting.PADDING_X)) * scale(module));
        if (module == Module.CROSSHAIR) return 2 * (Math.round(setting(module, Setting.CROSS_SIZE) * scale(module)) + Math.round(setting(module, Setting.CROSS_GAP) * scale(module))) + Math.max(1, Math.round(setting(module, Setting.CROSS_THICKNESS) * scale(module)));
        if (module == Module.KEYSTROKES) return 3 * Math.round(setting(module, Setting.KEY_SIZE) * scale(module)) + 2 * Math.max(1, Math.round(setting(module, Setting.KEY_GAP) * scale(module)));
        if (setting(module, Setting.AUTO_WIDTH) == 1) return Math.round(autoWidth(state(module).contentWidth, setting(module, Setting.PADDING_X)) * scale(module));
        return Math.round(setting(module, Setting.WIDTH) * scale(module));
    }
    // Rounded up to whole steps so a ticking counter does not make the panel wobble every frame.
    static int autoWidth(int textWidth) { return autoWidth(textWidth, 6); }
    private static int autoWidth(int textWidth, int padding) { return Math.min(Setting.WIDTH.max, (Math.max(24, textWidth) + 2 * padding + 5) / 6 * 6); }
    private int rowHeight(Module module) {
        return Math.max(setting(module, Setting.HEIGHT), 16 + 2 * setting(module, Setting.PADDING_Y)) + setting(module, Setting.ROW_GAP);
    }
    private int iconWidth(Module module, HudRow row) { return row.icon != null && on(module, Setting.SHOW_ICON) ? 20 : 0; }
    private int widgetHeight(Module module) {
        if (module == Module.PLAYER_MODEL) return Math.round(setting(module, Setting.MODEL_SIZE) * scale(module));
        if (module == Module.MOUSE_STROKES) return Math.round(setting(module, Setting.MOUSE_HEIGHT) * scale(module));
        if (module == Module.INVENTORY) return Math.round(((setting(module, Setting.INVENTORY_HOTBAR) == 1 ? 4 : 3) * 18 + 2 * setting(module, Setting.PADDING_Y)) * scale(module));
        if (module == Module.CROSSHAIR) return widgetWidth(module);
        if (!state(module).rows.isEmpty()) return state(module).rows.size() * Math.round(rowHeight(module) * scale(module));
        if (module != Module.KEYSTROKES) return Math.round(Math.max(setting(module, Setting.HEIGHT), 8 + 2 * setting(module, Setting.PADDING_Y)) * scale(module));
        int size = Math.round(setting(module, Setting.KEY_SIZE) * scale(module)), gap = Math.max(1, Math.round(setting(module, Setting.KEY_GAP) * scale(module)));
        int height = size * 2 + gap;
        if (setting(module, Setting.MOUSE_KEYS) == 1) height += Math.round((setting(module, Setting.KEY_SIZE) - 4) * scale(module)) + gap;
        if (setting(module, Setting.SPACE_KEY) == 1) height += Math.round(12 * scale(module)) + gap;
        return height;
    }
    private int x(Module module, int width) {
        State state = state(module);
        int x = module == Module.CROSSHAIR ? width / 2 - widgetWidth(module) / 2 : state.placed ? state.x : state.flowX;
        return clamp(x, 0, Math.max(0, width - widgetWidth(module)));
    }
    private int y(Module module, int height) {
        State state = state(module);
        int y = module == Module.CROSSHAIR ? height / 2 - widgetHeight(module) / 2 : state.placed ? state.y : state.flowY;
        return clamp(y, 0, Math.max(0, height - widgetHeight(module)));
    }
    int[] bounds(Module module) { return new int[] { x(module, viewportWidth), y(module, viewportHeight), widgetWidth(module), widgetHeight(module) }; }
    private void place(Module module, int x, int y) {
        State state = state(module); state.x = x; state.y = y; state.placed = true;
        if (module == Module.CROSSHAIR) config.setProperty("CROSSHAIR.placed", "true");
    }
    /** Widgets the player never moved stack top-left in module order and wrap into columns, so presets never overlap. */
    private long packedSignature;
    private final int[] packedX = new int[MODULES.length], packedY = new int[MODULES.length];
    private void measureWidget(Canvas canvas, Module module) {
        State state = state(module);
        if (!state.rows.isEmpty()) {
            state.measured = null;
            state.contentWidth = 0;
            for (HudRow row : state.rows) state.contentWidth = Math.max(state.contentWidth, canvas.textWidth(row.label) + iconWidth(module, row));
        } else {
            String source = state.value.isEmpty() ? module.title : state.value;
            if (!source.equals(state.measured)) {
                state.contentWidth = canvas.textWidth(source);
                state.measured = source;
            }
        }
    }
    private void layout(Canvas canvas, int width, int height) {
        int columnX = MARGIN, cursor = MARGIN, columnWidth = 0;
        List<Module> flowing = new ArrayList<Module>();
        boolean overflow = false;
        for (Module module : MODULES) {
            if (!enabled(module) || !module.hud || module == Module.CROSSHAIR) continue;
            State state = state(module);
            if (module != Module.KEYSTROKES) measureWidget(canvas, module);
            if (state.placed) continue;
            flowing.add(module);
            int w = widgetWidth(module), h = widgetHeight(module);
            if (cursor > MARGIN && cursor + h > height - MARGIN) { columnX += columnWidth + GAP; cursor = MARGIN; columnWidth = 0; }
            state.flowX = columnX; state.flowY = cursor;
            overflow |= columnX + w > width - MARGIN;
            cursor += h + GAP; columnWidth = Math.max(columnWidth, w);
        }
        for (Module module : flowing) for (Module pinned : MODULES) {
            if (!enabled(pinned) || !pinned.hud || pinned == Module.CROSSHAIR || !state(pinned).placed) continue;
            int px = x(pinned, width), py = y(pinned, height);
            State s = state(module);
            overflow |= s.flowX < px + widgetWidth(pinned) && px < s.flowX + widgetWidth(module) && s.flowY < py + widgetHeight(pinned) && py < s.flowY + widgetHeight(module);
        }
        if (overflow) {
            long signature = width * 31L + height;
            for (Module module : MODULES) if (enabled(module) && module.hud && module != Module.CROSSHAIR) {
                signature = signature * 31 + module.ordinal(); signature = signature * 31 + widgetWidth(module); signature = signature * 31 + widgetHeight(module);
                signature = signature * 31 + (state(module).placed ? x(module, width) + 1 : 0); signature = signature * 31 + (state(module).placed ? y(module, height) + 1 : 0);
            }
            if (packedSignature == signature) {
                for (Module module : flowing) { state(module).flowX = packedX[module.ordinal()]; state(module).flowY = packedY[module.ordinal()]; }
                return;
            }
            Collections.sort(flowing, (a, b) -> Integer.compare(widgetWidth(b), widgetWidth(a)));
            List<int[]> occupied = new ArrayList<int[]>();
            for (Module pinned : MODULES) if (enabled(pinned) && pinned.hud && pinned != Module.CROSSHAIR && state(pinned).placed) occupied.add(new int[] {x(pinned, width), y(pinned, height), widgetWidth(pinned), widgetHeight(pinned)});
            for (Module module : flowing) {
                int w = widgetWidth(module), h = widgetHeight(module);
                TreeSet<Integer> xs = new TreeSet<Integer>(), ys = new TreeSet<Integer>();
                xs.add(MARGIN); ys.add(MARGIN);
                for (int[] box : occupied) { xs.add(box[0] + box[2] + GAP); ys.add(box[1] + box[3] + GAP); }
                boolean placed = false;
                for (int px : xs) {
                    if (px + w > width - MARGIN) continue;
                    for (int py : ys) {
                        if (py + h > height - MARGIN) continue;
                        boolean free = true;
                        for (int[] box : occupied) if (px < box[0] + box[2] + GAP && box[0] < px + w + GAP && py < box[1] + box[3] + GAP && box[1] < py + h + GAP) { free = false; break; }
                        if (free) { state(module).flowX = px; state(module).flowY = py; occupied.add(new int[] {px, py, w, h}); placed = true; break; }
                    }
                    if (placed) break;
                }
            }
            packedSignature = signature;
            for (Module module : flowing) { packedX[module.ordinal()] = state(module).flowX; packedY[module.ordinal()] = state(module).flowY; }
        }
    }
    private Module previewModule;
    private Setting previewColor;
    private int previewRgb, previewAlpha;
    static Setting alphaSetting(Setting color) { return color == Setting.BG_COLOR || color == Setting.OVERLAY_COLOR ? Setting.OPACITY : color == Setting.TEXT_COLOR ? Setting.TEXT_ALPHA : Setting.ACCENT_ALPHA; }
    private int color(Module module, Setting setting) {
        int rgb = setting(module, setting), alpha = setting(module, alphaSetting(setting));
        if (module == Module.PING && setting == Setting.TEXT_COLOR && on(module, Setting.DYNAMIC) && latency >= 0)
            rgb = latency < 80 ? Ui.GOOD : latency < 160 ? Ui.WARN : Ui.BAD;
        if (module == previewModule && setting == previewColor) { rgb = previewRgb; alpha = previewAlpha; }
        return (alpha * 255 / 100 << 24) | (rgb & 0xffffff);
    }
    private int background(Module module) { return color(module, Setting.BG_COLOR); }
    private void widgetText(Canvas canvas, String value, int x, int y, int color, float scale, boolean shadow) {
        if ((color >>> 24) != 0) canvas.textScaled(value, x, y, color, scale, shadow);
    }
    void renderColorPreview(Canvas canvas, Module module, Setting color, int rgb, int alpha, int x, int y, int w, int h) {
        previewModule = module; previewColor = color; previewRgb = rgb; previewAlpha = alpha;
        try { renderPreview(canvas, module, x, y, w, h); }
        finally { previewModule = null; previewColor = null; }
    }
    private void keyBox(Canvas canvas, int x, int y, int w, int h, boolean pressed, String label, Module module, float scale) {
        w = Math.min(w, viewportWidth - x); h = Math.min(h, viewportHeight - y);
        if (w <= 0 || h <= 0) return;
        int bg = pressed ? color(module, Setting.ACCENT_COLOR) : background(module);
        canvas.rect(x, y, w, h, bg);
        if (h < Math.round(9 * scale)) return;
        int pressedText = previewModule == module && previewColor == Setting.ACCENT_COLOR ? readable(bg) : state(module).pressedTextColor;
        int textColor = pressed ? (color(module, Setting.TEXT_COLOR) & 0xff000000) | (pressedText & 0xffffff) : color(module, Setting.TEXT_COLOR);
        if (label.endsWith(" CPS") && canvas.textWidth(label) * scale > w - 4) label = label.substring(0, label.length() - 4);
        label = fit(canvas, label, (int) ((w - 4) / scale));
        widgetText(canvas, label, x + Math.max(1, (w - Math.round(canvas.textWidth(label) * scale)) / 2), y + Math.max(0, (h - Math.round(9 * scale)) / 2), textColor, scale, on(module, Setting.SHADOW));
    }
    private void keystrokes(Canvas canvas, int x, int y, Module module, float scale) {
        int size = Math.round(setting(module, Setting.KEY_SIZE) * scale), gap = Math.max(1, Math.round(setting(module, Setting.KEY_GAP) * scale));
        int total = size * 3 + gap * 2;
        boolean arrows = on(module, Setting.ARROWS);
        keyBox(canvas, x + size + gap, y, size, size, forward, arrows ? "↑" : "W", module, scale);
        int row = y + size + gap;
        keyBox(canvas, x, row, size, size, left, arrows ? "←" : "A", module, scale);
        keyBox(canvas, x + size + gap, row, size, size, back, arrows ? "↓" : "S", module, scale);
        keyBox(canvas, x + (size + gap) * 2, row, size, size, right, arrows ? "→" : "D", module, scale);
        row += size + gap;
        if (setting(module, Setting.MOUSE_KEYS) == 1) {
            int h = Math.round((setting(module, Setting.KEY_SIZE) - 4) * scale), half = (total - gap) / 2;
            keyBox(canvas, x, row, half, h, mouseLeft, setting(module, Setting.KEY_CPS) == 1 ? leftCpsLabel : "LMB", module, scale);
            keyBox(canvas, x + half + gap, row, total - half - gap, h, mouseRight, setting(module, Setting.KEY_CPS) == 1 ? rightCpsLabel : "RMB", module, scale);
            row += h + gap;
        }
        if (setting(module, Setting.SPACE_KEY) == 1) keyBox(canvas, x, row, total, Math.round(12 * scale), space, "SPACE", module, scale);
    }
    private void crosshair(Canvas canvas, int x, int y, float scale) {
        Module module = Module.CROSSHAIR;
        int size = Math.round(setting(module, Setting.CROSS_SIZE) * scale), gap = Math.round(setting(module, Setting.CROSS_GAP) * scale), t = Math.max(1, Math.round(setting(module, Setting.CROSS_THICKNESS) * scale)), c = color(module, Setting.ACCENT_COLOR);
        int cx = x + size + gap + t / 2, cy = y + size + gap + t / 2;
        canvas.rect(cx - gap - t / 2 - size, cy - t / 2, size, t, c); canvas.rect(cx + gap + (t + 1) / 2, cy - t / 2, size, t, c);
        canvas.rect(cx - t / 2, cy - gap - t / 2 - size, t, size, c); canvas.rect(cx - t / 2, cy + gap + (t + 1) / 2, t, size, c);
        if (setting(module, Setting.CROSS_DOT) == 1) canvas.rect(cx - t / 2, cy - t / 2, t, t, c);
    }
    void renderPreview(Canvas canvas, Module module, int x, int y, int width, int height) {
        List<HudRow> original = state(module).rows;
        String originalValue = state(module).value;
        if (original.isEmpty() && originalValue.isEmpty() && !inWorld) state(module).rows = previewRows(module);
        if (!inWorld && originalValue.isEmpty()) state(module).value = previewValue(module);
        try { renderPreviewContent(canvas, module, x, y, width, height); }
        finally { state(module).rows = original; state(module).value = originalValue; }
    }
    private static final Setting[] EQUIPMENT = {Setting.SHOW_HELMET, Setting.SHOW_CHEST, Setting.SHOW_LEGS, Setting.SHOW_BOOTS, Setting.SHOW_MAIN, Setting.SHOW_OFF};
    public static Setting equipmentSlot(int index) { return EQUIPMENT[index]; }
    static List<Setting> equipmentSettings() { return Collections.unmodifiableList(Arrays.asList(EQUIPMENT)); }
    private List<HudRow> previewRows(Module module) {
        if (module == Module.ARMOR) {
            List<HudRow> items = new ArrayList<HudRow>();
            String[] ids = {"helmet", "chest", "legs", "boots", "sword", "axe"};
            String[] names = {"Diamond Helmet", "Diamond Chestplate", "Diamond Leggings", "Diamond Boots", "Diamond Sword", "Diamond Axe"};
            int[] max = {363, 528, 495, 429, 1561, 1561};
            for (int i = 0; i < ids.length; i++) if (on(module, EQUIPMENT[i])) items.add(equipment("sample/" + ids[i], names[i], max[i], max[i]));
            return items;
        }
        if (module == Module.EFFECTS) return Arrays.asList(new HudRow("effect/minecraft/speed", effectLabel("Speed", 2, 90)), new HudRow("effect/minecraft/strength", effectLabel("Strength", 1, 45)));
        if (module == Module.BLOCK_INDICATOR || module == Module.HELD_ITEM) return Collections.singletonList(new HudRow("sample/block", "Diamond Block"));
        if (module == Module.SCOREBOARD) return Arrays.asList(new HudRow(null, "Cairn"), new HudRow(null, "Score: 120"), new HudRow(null, "Players: 8"));
        if (module == Module.TEAM_TRACKER) return Arrays.asList(new HudRow(null, "Alex · 12m"), new HudRow(null, "Steve · 24m"));
        return Collections.emptyList();
    }
    private String previewValue(Module module) {
        switch (module) {
            case FPS: return fpsLabel(144);
            case COORDINATES: return coordinates(128, 64, -256, "North", "Plains");
            case PING: return "42 ms";
            case CPS: return cpsLabel(6, 4);
            case SPEED: return "4.3 blocks/s";
            case HEARTS: return "20 / 20 HP";
            case FOOD: return "Food 20 / Sat 5";
            case REACH: return "2.8 blocks";
            case TPS: return "20.0 TPS";
            case COMBO: return "3 combo";
            case DEATH_INFO: return "Died at 128 64 -256";
            case HORSES: return "Mount 26/30 · jump 0.70";
            case BOSS_BAR: return "Wither · 65%";
            case ARMOR_POINTS: return "20 armor";
            case ATTACK_INDICATOR: return "75%";
            case ELYTRA: return "Flying · 432 dur";
            case SHIELD: return "336 dur";
            case TOTEM: return "2 totems";
            case LIGHT_LEVEL: return "Block 7 / Sky 15";
            case TNT_TIMER: return "2.50s";
            case ITEM_INFO: return "Diamond · 12s";
            case ITEM_DESPAWN: return "288s left";
            case PACK_DISPLAY: return "Example resource pack";
            case JUMP_RESET: return "+1 tick";
            case DAMAGE_INDICATOR: return "Left · 6 m";
            case SYSTEM_RESOURCES: return "2048 MB / 8 threads";
            case SATURATION: return "5.0 sat";
            case UHC_OVERLAY: return "20 HP | 4 abs";
            case WAYPOINTS: return "Death 128 64 -256";
            case CLOCK: case WORLD_TIME: return "12:30";
            case SESSION: return duration(module, 5025);
            case STOPWATCH: return on(module, Setting.MILLI) ? "0:00.000" : "0:00";
            case ITEM_COUNTER: return "Diamond Block x64";
            case BIOME: return "Plains";
            case SERVER: return "play.example.com";
            case DIRECTION: return "North";
            default: return module.title;
        }
    }
    private void renderPreviewContent(Canvas canvas, Module module, int x, int y, int width, int height) {
        float scale = scale(module);
        measureWidget(canvas, module);
        int w = widgetWidth(module);
        int h = widgetHeight(module);
        float fit = Math.min(1, Math.min(width / (float) Math.max(1, w), height / (float) Math.max(1, h)));
        scale *= fit; w = Math.round(w * fit); h = Math.round(h * fit);
        x += (width - w) / 2; y += (height - h) / 2;
        renderWidget(canvas, module, x, y, w, h, scale, true);
    }
    private double mouseX, mouseY;
    public void movement(double dx, double dy) {
        double sensitivity = setting(Module.MOUSE_STROKES, Setting.SENSITIVITY) / 1000.0;
        mouseX = Math.tanh(dx * sensitivity);
        mouseY = Math.tanh(dy * sensitivity);
    }
    private void renderWidget(Canvas canvas, Module module, int x, int y, int w, int h, float scale, boolean preview) {
        if (module == Module.MOUSE_STROKES || module == Module.PLAYER_MODEL) {
            if (on(module, Setting.BACKGROUND)) canvas.rect(x, y, w, h, background(module));
            if (on(module, Setting.BORDER)) canvas.rect(x, y, Math.min(w, setting(module, Setting.BORDER_SIZE)), h, color(module, Setting.ACCENT_COLOR));
            if (module == Module.PLAYER_MODEL) canvas.portrait(x, y, w, h);
            else {
                int r = Math.max(1, Math.round(2 * scale));
                int cx = x + w / 2, cy = y + h / 2;
                int dx = (int) (mouseX * (w / 2 - r)), dy = (int) (mouseY * (h / 2 - r));
                int ink = color(module, Setting.ACCENT_COLOR);
                for (int i = 0; i < 10; i++) canvas.rect(cx + dx * i / 10, cy + dy * i / 10, 1, 1, ink);
                Ui.rounded(canvas, cx + dx - r, cy + dy - r, 2 * r, 2 * r, r, ink);
            }
        }
        else if (module == Module.INVENTORY) renderInventory(canvas, x, y, w, h, scale, preview);
        else if (module == Module.CROSSHAIR) crosshair(canvas, x, y, scale);
        else if (module == Module.KEYSTROKES) keystrokes(canvas, x, y, module, scale);
        else if (!state(module).rows.isEmpty()) renderRows(canvas, module, x, y, w, h, scale);
        else {
            if (setting(module, Setting.BACKGROUND) == 1) canvas.rect(x, y, w, h, background(module));
            if (setting(module, Setting.BORDER) == 1) canvas.rect(x, y, Math.min(setting(module, Setting.BORDER_SIZE), w), h, color(module, Setting.ACCENT_COLOR));
            State state = state(module);
            String source = state.value.isEmpty() ? module.title : state.value;
            int padding = setting(module, Setting.PADDING_X);
            int available = (int) (w / scale) - 2 * padding;
            if (state.clippedWidth != available || !source.equals(state.clippedSource)) {
                state.clipped = fit(canvas, source, available); state.clippedSource = source; state.clippedWidth = available; state.textWidth = canvas.textWidth(state.clipped);
            }
            int textX = setting(module, Setting.ALIGN) == 0 ? x + Math.round(padding * scale) : setting(module, Setting.ALIGN) == 1 ? x + Math.max(0, (w - Math.round(state.textWidth * scale)) / 2) : x + Math.max(0, w - Math.round((state.textWidth + padding) * scale));
            widgetText(canvas, state.clipped, textX, y + Math.max(0, (h - Math.round(8 * scale)) / 2), color(module, Setting.TEXT_COLOR), scale, setting(module, Setting.SHADOW) == 1);
        }
    }
    private void renderRows(Canvas canvas, Module module, int x, int y, int width, int height, float scale) {
        if (setting(module, Setting.BACKGROUND) == 1) canvas.rect(x, y, width, height, background(module));
        if (setting(module, Setting.BORDER) == 1) canvas.rect(x, y, Math.min(setting(module, Setting.BORDER_SIZE), width), height, color(module, Setting.ACCENT_COLOR));
        int rowHeight = Math.max(1, height / state(module).rows.size()), iconSize = Math.min(rowHeight, Math.max(1, Math.round(16 * scale)));
        int padding = setting(module, Setting.PADDING_X);
        List<HudRow> rows = state(module).rows;
        for (int i = 0; i < rows.size(); i++) {
            HudRow row = rows.get(module == Module.ARMOR && setting(module, Setting.ARMOR_INVERT) == 1 ? rows.size() - 1 - i : i);
            if (y + rowHeight > viewportHeight || height < rowHeight) break;
            int gutter = iconWidth(module, row);
            if (gutter > 0) drawIcon(canvas, row.icon, x + Math.round(padding * scale), y + Math.max(0, (rowHeight - iconSize) / 2), iconSize);
            String label = fit(canvas, row.label, Math.max(0, (int) (width / scale) - gutter - 2 * padding));
            int ink = color(module, Setting.TEXT_COLOR);
            if (row.tint != 0) ink = (ink & 0xff000000) | (row.tint & 0xffffff);
            int tx = Math.round((padding + gutter) * scale);
            int align = setting(module, Setting.ALIGN);
            if (align != 0) {
                int gap = Math.max(0, width - tx - Math.round((padding + canvas.textWidth(label)) * scale));
                tx += align == 1 ? gap / 2 : gap;
            }
            widgetText(canvas, label, x + tx, y + Math.max(0, (rowHeight - Math.round(8 * scale)) / 2), ink, scale, setting(module, Setting.SHADOW) == 1);
            y += rowHeight; height -= rowHeight;
        }
    }
    private void drawIcon(Canvas canvas, Object icon, int x, int y, int size) {
        if (icon != null) canvas.icon(icon, x, y, size);
    }
    private void renderInventory(Canvas canvas, int x, int y, int w, int h, float scale, boolean preview) {
        Module module = Module.INVENTORY;
        if (setting(module, Setting.BACKGROUND) == 1) canvas.rect(x, y, w, h, background(module));
        int rows = setting(module, Setting.INVENTORY_HOTBAR) == 1 ? 4 : 3;
        for (int i = 0; i < rows * 9; i++) {
            int sx = x + Math.round((setting(module, Setting.PADDING_X) + i % 9 * 18) * scale);
            int sy = y + Math.round((setting(module, Setting.PADDING_Y) + i / 9 * 18) * scale);
            int size = Math.max(1, Math.round(16 * scale));
            if (sx + size > viewportWidth || sy + size > viewportHeight || sx + size > x + w || sy + size > y + h) continue;
            if (setting(module, Setting.SLOT_BACKGROUND) == 1) canvas.rect(sx, sy, size, size, (color(module, Setting.BG_COLOR) & 0xff000000) | 0x30343b);
            int slot = i < 27 ? i + 9 : i - 27;
            HudRow item = inventory.isEmpty() ? null : inventory.get(slot);
            if (item == null && preview && !inWorld && inventory.isEmpty() && i % 4 == 0) item = new HudRow("sample/block", "64");
            if (item == null || item.icon == null) continue;
            drawIcon(canvas, item.icon, sx, sy, size);
            if (!item.label.isEmpty() && !item.label.equals("1")) {
                float textScale = scale * .75f;
                widgetText(canvas, item.label, sx + Math.max(0, size - Math.round(canvas.textWidth(item.label) * textScale)), sy + Math.max(0, size - Math.round(9 * textScale)), color(module, Setting.TEXT_COLOR), textScale, true);
            }
        }
    }
    /** Soft dark edges while zoomed, drawn as stepped bands so every game version can render it. */
    private static void vignette(Canvas canvas, int width, int height, float amount) {
        int bands = 10, depthX = width / 5, depthY = height / 5;
        for (int i = 0; i < bands; i++) {
            int alpha = Math.round(amount * 26 * (bands - i) / bands);
            int dx = depthX * i / bands, dy = depthY * i / bands, nx = depthX * (i + 1) / bands - dx, ny = depthY * (i + 1) / bands - dy;
            int color = alpha << 24;
            if (ny > 0) { canvas.rect(0, dy, width, ny, color); canvas.rect(0, height - dy - ny, width, ny, color); }
            if (nx > 0) { canvas.rect(dx, depthY, nx, height - depthY * 2, color); canvas.rect(width - dx - nx, depthY, nx, height - depthY * 2, color); }
        }
    }
    /** Smooth font for Cairn's menus and title screen (on unless turned off in Settings). */
    public boolean smoothMenus() { return !"minecraft".equals(option("ui.font", "smooth")); }
    /** Smooth font for HUD widgets (off unless turned on in Settings). */
    public boolean smoothHud() { return "smooth".equals(option("hud.font", "minecraft")); }
    public Canvas menuCanvas(Canvas canvas) { return smoothMenus() ? SmoothFont.wrap(canvas) : canvas; }
    public void renderHud(Canvas canvas, int width, int height) {
        if (smoothHud()) canvas = SmoothFont.wrap(canvas);
        viewportWidth = width; viewportHeight = height;
        counters();
        float zoomed = editing ? 0 : zoomAmount();
        if (zoomed > .01f && setting(Module.ZOOM, Setting.ZOOM_VIGNETTE) == 1) vignette(canvas, width, height, zoomed);
        if (zoomed > .5f && setting(Module.ZOOM, Setting.ZOOM_HIDE_HUD) == 1) return;
        if (!editing && autohideHud(inventoryOpen)) return;
        layout(canvas, width, height);
        for (Module module : MODULES) {
            if (!enabled(module) || !module.hud) continue;
            if (!editing && (module == Module.JUMP_RESET || module == Module.DAMAGE_INDICATOR) && state(module).value.isEmpty()) continue;
            if (!editing && module == Module.ITEM_COUNTER && on(module, Setting.HIDE_ZERO) && state(module).value.isEmpty()) continue;
            int x = x(module, width), y = y(module, height);
            float scale = Math.min(scale(module), Math.min(width / (float) Math.max(1, widgetWidth(module)) * scale(module), height / (float) Math.max(1, widgetHeight(module)) * scale(module)));
            int w = Math.min(width - x, widgetWidth(module)), h = Math.min(height - y, widgetHeight(module));
            renderWidget(canvas, module, x, y, w, h, scale, false);
            if (editing && editorTools && module != Module.CROSSHAIR && (module == dragging || (dragging == null && menu.hoverHud(x, y, w, h)))) {
                int ACCENT = Ui.accent;
                canvas.rect(x, y, w, 1, ACCENT); canvas.rect(x, y + h - 1, w, 1, ACCENT);
                canvas.rect(x, y, 1, h, ACCENT); canvas.rect(x + w - 1, y, 1, h, ACCENT);
                Ui.rounded(canvas, x + w - 6, y + h - 6, 6, 6, 3, ACCENT);
            }
        }
        friends.render(canvas, width, height);
    }
    public void renderMenu(Canvas canvas, int width, int height, int mouseX, int mouseY) {
        viewportWidth = width; viewportHeight = height;
        Canvas hudCanvas = canvas;
        canvas = menuCanvas(canvas);
        if (!editing && menu.previewing(selected)) counters();
        if (editing) {
            menu.prepareEditor(mouseX, mouseY);
            renderHud(hudCanvas, width, height);
            if (!editorTools) return;
            if (dragging != null) {
                int x = x(dragging, width), y = y(dragging, height);
                canvas.rect(x, 0, 1, height, Ui.alpha(Ui.accent, .55f));
                canvas.rect(0, y, width, 1, Ui.alpha(Ui.accent, .55f));
                menu.clearControls();
                return;
            }
            menu.editorControls(canvas, width, height, mouseX, mouseY);
        } else { menu.render(canvas, smoothHud() ? SmoothFont.wrap(hudCanvas) : hudCanvas, width, height, mouseX, mouseY); friends.render(canvas, width, height); }
    }
    public void editorKey(int dx, int dy, int scale) {
        if (scale != 0) setting(selected, Setting.SCALE, setting(selected, Setting.SCALE) + scale * 10);
        else {
            if (selected == Module.CROSSHAIR) return;
            place(selected, x(selected, viewportWidth) + dx * (snap ? 4 : 1), y(selected, viewportHeight) + dy * (snap ? 4 : 1));
        }
        save();
    }
    public void snap() { snap = !snap; }
    public void editorSettings() { editing = false; menu.openSettings(selected); }
    public void mouseDown(int width, int height, int mouseX, int mouseY) {
        if (!editing) { menu.mouseDown(width, height, mouseX, mouseY); return; }
        if (editorTools && menu.editorClick(mouseX, mouseY)) return;
        for (int i = MODULES.length - 1; i >= 0; i--) {
            Module module = MODULES[i];
            if (!enabled(module) || !module.hud || module == Module.CROSSHAIR) continue;
            int x = x(module, width), y = y(module, height), w = widgetWidth(module), h = widgetHeight(module);
            if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h) {
                selected = dragging = module; dragX = mouseX - x; dragY = mouseY - y;
                resizing = mouseX >= x + w - 8 && mouseY >= y + h - 8;
                initialWidth = w; initialScale = setting(module, Setting.SCALE);
                return;
            }
        }
    }
    public void drag(int width, int height, int mouseX, int mouseY) {
        if (!editing) { menu.drag(mouseX, mouseY); return; }
        if (dragging == null) return;
        if (resizing) {
            int newWidth = mouseX - x(dragging, width);
            setting(dragging, Setting.SCALE, Math.round(newWidth * initialScale / (float) Math.max(1, initialWidth) / 5) * 5);
        } else {
            int x = mouseX - dragX, y = mouseY - dragY;
            if (snap) { x = Math.round(x / 4f) * 4; y = Math.round(y / 4f) * 4; }
            place(dragging, clamp(x, 0, Math.max(0, width - widgetWidth(dragging))), clamp(y, 0, Math.max(0, height - widgetHeight(dragging))));
        }
    }
    public void mouseUp() { menu.mouseUp(); if (dragging != null) { dragging = null; save(); } }
    public void wheel(int amount) { menu.wheel(amount); }
    public String saveError() { return saveError; }
    public void save() { save(true); }
    private void save(boolean write) {
        for (Module module : MODULES) {
            State state = state(module);
            config.setProperty(module.name() + ".enabled", String.valueOf(state.enabled));
            if (state.placed) { config.setProperty(module.name() + ".x", String.valueOf(state.x)); config.setProperty(module.name() + ".y", String.valueOf(state.y)); }
            else { config.remove(module.name() + ".x"); config.remove(module.name() + ".y"); }
            if (state.shortcut >= 0) {
                config.setProperty(module.name() + ".shortcut", Integer.toString(state.shortcut));
                config.setProperty(module.name() + ".shortcutName", state.shortcutName);
            } else {
                config.remove(module.name() + ".shortcut");
                config.remove(module.name() + ".shortcutName");
            }
            for (Setting setting : SETTINGS) {
                String key = module.name() + "." + setting.name();
                int value = state.settings[setting.ordinal()];
                if (value == setting.initial) config.remove(key);
                else config.setProperty(key, Integer.toString(value));
            }
        }
        if (!write) return;
        if (!quiet && cloud != null) cloud.changed();
        try {
            Files.createDirectories(path.getParent());
            Path temporary = Files.createTempFile(path.getParent(), "cairn-client-", ".tmp");
            try {
                try (OutputStream stream = Files.newOutputStream(temporary)) { config.store(stream, "Cairn Client"); }
                try { Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException e) { Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(temporary); }
            saveError = null;
        } catch (IOException e) { saveError = e.getMessage(); System.err.println("[Cairn Client] Could not save settings: " + e); }
    }
}
