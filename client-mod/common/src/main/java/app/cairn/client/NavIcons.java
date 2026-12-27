package app.cairn.client;

/** Eight-row icons for the menu's sidebar, drawn with the same crisp masks as module icons. */
final class NavIcons {
    private NavIcons() { }
    static String mask(String label) {
        String page = label.toLowerCase(java.util.Locale.ROOT);
        if (page.startsWith("modules")) return "ee0aee00ee0aee00";
        if (page.startsWith("cosmetics")) return "66ff7e7e7e7e3c00";
        if (page.startsWith("friends")) return "6c6c00d6fefe0000";
        if (page.startsWith("waypoints")) return "3c7e66667e3c1800";
        if (page.startsWith("cloud")) return "00183c7eff7e0000";
        if (page.startsWith("settings")) return "185a3c66663c5a18";
        if (page.startsWith("map")) return "924992499249ff00";
        return "3c4242424242423c";
    }
    static void draw(CairnClient.Canvas canvas, String label, int x, int y, int color) {
        String mask = mask(label);
        for (int row = 0; row < 8; row++) {
            int bits = Integer.parseInt(mask.substring(row * 2, row * 2 + 2), 16);
            for (int col = 0; col < 8; col++) if ((bits & (128 >> col)) != 0) canvas.rect(x + col * 3 / 2, y + row * 3 / 2, col % 2 == 1 ? 2 : 1, row % 2 == 1 ? 2 : 1, color);
        }
    }
}
