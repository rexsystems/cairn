package app.cairn.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * Keeps settings and waypoints in the player's Cairn cloud account, signed in the same way as cosmetics.
 * The newest copy wins: a fresh game pulls first, then every local change is pushed a few seconds later.
 */
public final class CloudSync {
    static final long PUSH_DELAY = 8_000, LIMIT = 900_000;
    /** Keys that describe this computer or this sync itself, so they never travel. Key codes differ between game versions. */
    static boolean localKey(String key) { return key.startsWith("draft.") || key.startsWith("VOICE.") || key.startsWith("DISCORD.") || key.startsWith("BACKUPS.") || key.startsWith("HYPIXEL.") || key.startsWith("cloud.") || key.startsWith("key.") || key.equals("cosmetics.url") || key.equals("menu.page") || key.equals("hud.style.version"); }
    private final CairnClient client;
    private final Path game;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile String status = "Sign in with a Microsoft account to sync";
    private volatile boolean pulled, dirty;
    private volatile long dirtySince, lastSync, retryAt;
    private volatile int files;

    CloudSync(CairnClient client, Path gameDir) {
        this.client = client; this.game = gameDir;
        try { lastSync = Long.parseLong(client.option("cloud.synced", "0")); } catch (NumberFormatException e) { lastSync = 0; }
    }
    public boolean enabled() { return !"false".equals(client.option("cloud.enabled", "true")); }
    public void enabled(boolean on) { client.setOption("cloud.enabled", String.valueOf(on)); if (on) { pulled = false; retryAt = 0; } }
    public String status() { return status; }
    public long lastSync() { return lastSync; }
    public int files() { return files; }
    public boolean busy() { return running.get(); }
    public String summary() {
        if (!client.cosmetics.signedIn()) return "Settings and waypoints follow your account";
        return lastSync > 0 ? "Synced " + ago(lastSync) : status;
    }
    static String ago(long when) {
        long seconds = Math.max(0, (System.currentTimeMillis() - when) / 1000);
        if (seconds < 10) return "just now";
        if (seconds < 90) return seconds + "s ago";
        if (seconds < 5400) return seconds / 60 + " min ago";
        if (seconds < 129600) return seconds / 3600 + " h ago";
        return seconds / 86400 + " days ago";
    }
    void changed() { if (!dirty) { dirty = true; dirtySince = System.currentTimeMillis(); } }

    void tick() {
        if (!enabled() || client.cosmetics.token() == null || running.get()) return;
        long now = System.currentTimeMillis();
        if (now < retryAt) return;
        if (client.waypoints.consumeDirty()) changed();
        if (!pulled) run(this::pull);
        else if (dirty && now - dirtySince > PUSH_DELAY) run(this::push);
    }
    public void syncNow() { if (client.cosmetics.token() != null && !running.get()) { retryAt = 0; run(pulled ? this::push : this::pull); } }
    public void downloadNow() { if (client.cosmetics.token() != null && !running.get()) { retryAt = 0; run(() -> { lastSync = 0; pull(); }); } }

    private void run(Runnable task) {
        if (!running.compareAndSet(false, true)) return;
        Thread thread = new Thread(() -> { try { task.run(); } finally { running.set(false); } }, "Cairn cloud sync");
        thread.setDaemon(true);
        thread.start();
    }
    private void pull() {
        status = "Checking the cloud...";
        try {
            Cosmetics.Reply reply = Cosmetics.http("GET", client.cosmetics.server() + "/v1/sync", client.cosmetics.token(), null, null, 4 << 20, 15000);
            if (reply.code == 401) { client.cosmetics.expired(); status = "Signing in again..."; return; }
            if (reply.code == 404) { pulled = true; status = "Nothing in the cloud yet. Uploading..."; push(); return; }
            if (reply.code != 200) { fail(reply.error()); return; }
            Map<String, Object> body = reply.json();
            long updated = Json.whole(body.get("updated"), 0);
            Map<String, Object> remote = Json.object(body.get("files"));
            pulled = true;
            if (updated > lastSync && !remote.isEmpty()) {
                apply(remote);
                synced(updated);
                files = remote.size();
                status = "Downloaded your settings and waypoints";
            } else if (dirty || updated < lastSync || lastSync == 0) push();
            else status = "Up to date";
        } catch (IOException e) { fail("Cloud unreachable. Trying again soon."); }
    }
    private void push() {
        status = "Uploading...";
        try {
            Map<String, String> local = collect();
            StringBuilder json = new StringBuilder("{\"files\":{");
            boolean first = true;
            for (Map.Entry<String, String> entry : local.entrySet()) {
                if (!first) json.append(',');
                first = false;
                json.append(Json.quote(entry.getKey())).append(':').append(Json.quote(entry.getValue()));
            }
            json.append("}}");
            byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > LIMIT) { fail("Too much to sync (over 900 KB)."); dirty = false; return; }
            dirty = false;
            Cosmetics.Reply reply = Cosmetics.http("PUT", client.cosmetics.server() + "/v1/sync", client.cosmetics.token(), "application/json", bytes, 1 << 16, 15000);
            if (reply.code == 401) { dirty = true; client.cosmetics.expired(); return; }
            if (reply.code != 200) { dirty = true; fail(reply.error()); return; }
            synced(Json.whole(reply.json().get("updated"), System.currentTimeMillis()));
            files = local.size();
            status = "Saved to the cloud";
        } catch (IOException e) { dirty = true; fail("Cloud unreachable. Trying again soon."); }
    }
    private void fail(String reason) { status = reason; retryAt = System.currentTimeMillis() + 60_000; }
    private void synced(long when) { lastSync = when; client.setOptionQuietly("cloud.synced", String.valueOf(when)); }

    /** Everything that travels, by a name that is the same on every computer. */
    Map<String, String> collect() throws IOException {
        Map<String, String> out = new TreeMap<String, String>();
        out.put("cairn-client.properties", client.exportSettings());
        add(out, "cairn-waypoints.json", game.resolve("config/cairn-waypoints.json"));
        add(out, "rexworldmap.json", game.resolve("config/rexworldmap.json"));
        Path worlds = game.resolve("rexworldmap/worlds");
        if (Files.isDirectory(worlds)) try (Stream<Path> list = Files.list(worlds)) {
            for (Path world : (Iterable<Path>) list::iterator) add(out, "rexworldmap/worlds/" + world.getFileName() + "/waypoints.json", world.resolve("waypoints.json"));
        }
        return out;
    }
    private static void add(Map<String, String> out, String name, Path file) throws IOException {
        if (Files.isRegularFile(file) && Files.size(file) < 256 << 10) out.put(name, new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    }
    void apply(Map<String, Object> remote) throws IOException {
        for (Map.Entry<String, Object> entry : remote.entrySet()) {
            String name = entry.getKey(), text = Json.string(entry.getValue(), null);
            if (text == null) continue;
            if (name.equals("cairn-client.properties")) client.importSettings(text);
            else if (name.equals("cairn-waypoints.json")) { write(game.resolve("config/cairn-waypoints.json"), text); client.waypoints.reload(); }
            else if (name.equals("rexworldmap.json")) write(game.resolve("config/rexworldmap.json"), text);
            else if (name.matches("rexworldmap/worlds/[A-Za-z0-9._ -]{1,120}/waypoints\\.json") && !name.contains("..")) write(game.resolve(name), text);
        }
    }
    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".tmp");
        Files.write(temp, text.getBytes(StandardCharsets.UTF_8));
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
