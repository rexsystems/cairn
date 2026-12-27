package app.cairn.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Named spots per world and dimension, kept in config/cairn-waypoints.json so they sync to the cloud with the rest. */
public final class Waypoints {
    public static final int[] COLORS = { 0xffff6b4a, 0xff3fa7ff, 0xff4fd18b, 0xffffbf47, 0xffa47bff, 0xffff6fa8, 0xffe8eaed };
    public static final class Point {
        public final String name, dimension;
        public final int x, y, z, color;
        public final boolean death;
        Point(String name, String dimension, int x, int y, int z, int color, boolean death) { this.name = name; this.dimension = dimension; this.x = x; this.y = y; this.z = z; this.color = color; this.death = death; }
    }
    private final Path file;
    private final Map<String, List<Point>> worlds = new LinkedHashMap<String, List<Point>>();
    private String world, dimension = "overworld", active;
    private double px, py, pz;
    private float yaw;
    private boolean inWorld, dirty;
    private long modified;

    Waypoints(Path gameDir) {
        file = gameDir.resolve("config/cairn-waypoints.json");
        reload();
    }
    public synchronized void reload() {
        worlds.clear();
        if (!Files.exists(file)) return;
        try {
            Map<String, Object> root = Json.object(Json.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)));
            for (Map.Entry<String, Object> entry : Json.object(root.get("worlds")).entrySet()) {
                List<Point> list = new ArrayList<Point>();
                for (Object raw : Json.list(entry.getValue())) {
                    Map<String, Object> p = Json.object(raw);
                    list.add(new Point(Json.string(p.get("name"), "Waypoint"), Json.string(p.get("dimension"), "overworld"), Json.integer(p.get("x"), 0), Json.integer(p.get("y"), 64), Json.integer(p.get("z"), 0),
                        Json.integer(p.get("color"), COLORS[0]) | 0xff000000, Boolean.TRUE.equals(p.get("death"))));
                }
                worlds.put(entry.getKey(), list);
            }
            active = Json.string(root.get("active"), null);
        } catch (IOException | RuntimeException e) { System.err.println("[Cairn Client] Could not read waypoints: " + e); }
    }
    private synchronized void save() {
        StringBuilder out = new StringBuilder("{\"version\":1,\"active\":").append(active == null ? "null" : Json.quote(active)).append(",\"worlds\":{");
        boolean firstWorld = true;
        for (Map.Entry<String, List<Point>> entry : worlds.entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            if (!firstWorld) out.append(',');
            firstWorld = false;
            out.append(Json.quote(entry.getKey())).append(":[");
            for (int i = 0; i < entry.getValue().size(); i++) {
                Point p = entry.getValue().get(i);
                if (i > 0) out.append(',');
                out.append("{\"name\":").append(Json.quote(p.name)).append(",\"dimension\":").append(Json.quote(p.dimension))
                    .append(",\"x\":").append(p.x).append(",\"y\":").append(p.y).append(",\"z\":").append(p.z)
                    .append(",\"color\":").append(p.color & 0xffffff).append(",\"death\":").append(p.death).append('}');
            }
            out.append(']');
        }
        out.append("}}");
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".tmp");
            Files.write(temp, out.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            modified = System.currentTimeMillis();
            dirty = true;
        } catch (IOException e) { System.err.println("[Cairn Client] Could not save waypoints: " + e); }
    }
    boolean consumeDirty() { boolean d = dirty; dirty = false; return d; }

    /** Adapters report where the player is every few ticks; world is the server address or the singleplayer save. */
    public synchronized void context(String world, String dimension, double x, double y, double z, float yaw) {
        this.world = world == null || world.isEmpty() ? "singleplayer" : world;
        this.dimension = shortDimension(dimension);
        px = x; py = y; pz = z; this.yaw = yaw; inWorld = true;
    }
    public synchronized void left() { inWorld = false; }
    static String shortDimension(String id) {
        if (id == null) return "overworld";
        String value = id.toLowerCase(Locale.ROOT);
        if (value.startsWith("minecraft:")) value = value.substring(10);
        if (value.equals("-1") || value.contains("nether")) return "the_nether";
        if (value.equals("1") || value.contains("end")) return "the_end";
        if (value.equals("0") || value.contains("overworld") || value.isEmpty()) return "overworld";
        return value;
    }
    public synchronized boolean inWorld() { return inWorld; }
    public synchronized String worldLabel() { return inWorld ? "Saved for " + world + " · " + niceDimension(dimension) : "Join a world to add waypoints here"; }
    static String niceDimension(String dimension) { return dimension.equals("the_nether") ? "Nether" : dimension.equals("the_end") ? "The End" : dimension.equals("overworld") ? "Overworld" : dimension; }
    public synchronized List<Point> here() {
        List<Point> all = worlds.get(world == null ? "" : world);
        return all == null ? Collections.<Point>emptyList() : new ArrayList<Point>(all);
    }
    public synchronized int count() { int n = 0; for (List<Point> list : worlds.values()) n += list.size(); return n; }
    public synchronized Point addHere(String name) {
        if (!inWorld) return null;
        List<Point> list = worlds.computeIfAbsent(world, k -> new ArrayList<Point>());
        String label = name == null || name.trim().isEmpty() ? "Waypoint " + (list.size() + 1) : name.trim();
        Point point = new Point(label.length() > 32 ? label.substring(0, 32) : label, dimension, (int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz), COLORS[list.size() % COLORS.length], false);
        list.add(point);
        save();
        return point;
    }
    public synchronized void death(int x, int y, int z) {
        if (!inWorld) return;
        List<Point> list = worlds.computeIfAbsent(world, k -> new ArrayList<Point>());
        for (Iterator<Point> it = list.iterator(); it.hasNext(); ) if (it.next().death) it.remove();
        list.add(new Point("Death", dimension, x, y, z, 0xffff7a7a, true));
        save();
    }
    public synchronized void remove(Point point) {
        List<Point> list = worlds.get(world);
        if (list != null && list.remove(point)) { if (key(point).equals(active)) active = null; save(); }
    }
    public synchronized void recolor(Point point) {
        List<Point> list = worlds.get(world);
        if (list == null) return;
        int index = list.indexOf(point);
        if (index < 0) return;
        int next = 0;
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i] == point.color) next = (i + 1) % COLORS.length;
        list.set(index, new Point(point.name, point.dimension, point.x, point.y, point.z, COLORS[next], point.death));
        if (key(point).equals(active)) active = key(list.get(index));
        save();
    }
    private String key(Point p) { return world + "|" + p.dimension + "|" + p.name + "|" + p.x + "|" + p.y + "|" + p.z; }
    public synchronized void track(Point point) { active = point == null || key(point).equals(active) ? null : key(point); save(); }
    public synchronized boolean tracking(Point point) { return point != null && key(point).equals(active); }
    public synchronized Point tracked() {
        if (active == null) return null;
        for (Point p : here()) if (key(p).equals(active)) return p;
        return null;
    }
    public synchronized int distance(Point p) { return (int) Math.round(Math.sqrt(sq(p.x + .5 - px) + sq(p.y - py) + sq(p.z + .5 - pz))); }
    private static double sq(double v) { return v * v; }
    /** Arrow from the player's facing to the point, in plain ASCII so every game version's font has it. */
    public synchronized String arrow(Point p) {
        double bearing = Math.toDegrees(Math.atan2(-(p.x + .5 - px), p.z + .5 - pz));
        double relative = ((bearing - yaw) % 360 + 540) % 360 - 180;
        String[] arrows = { "^", "^>", ">", "v>", "v", "<v", "<", "<^" };
        return arrows[(int) Math.floorMod(Math.round(relative / 45), 8)];
    }
    /** What the Waypoints HUD shows: the tracked point, else the nearest one in this dimension. */
    public synchronized String hud() {
        if (!inWorld) return null;
        Point show = tracked();
        if (show == null || !show.dimension.equals(dimension)) {
            int best = Integer.MAX_VALUE;
            show = null;
            for (Point p : here()) if (p.dimension.equals(dimension) && distance(p) < best) { best = distance(p); show = p; }
        }
        return show == null ? null : show.name + " " + distance(show) + "m " + arrow(show);
    }
    long modified() { return modified; }
    Path file() { return file; }
}
