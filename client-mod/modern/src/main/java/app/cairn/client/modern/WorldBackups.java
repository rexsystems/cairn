package app.cairn.client.modern;

import static app.cairn.client.CairnClient.Module.BACKUPS;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.storage.LevelResource;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.zip.*;

public final class WorldBackups {
    private static long last;
    private static volatile boolean pending;
    static void reset() { last = System.nanoTime(); }
    static void tick(Minecraft mc) {
        if (!on(BACKUPS,SCHEDULE) || mc.getSingleplayerServer()==null) { reset(); return; }
        if (System.nanoTime()-last >= get(BACKUPS,INTERVAL)*60_000_000_000L*(on(BACKUPS,HOURS_INTERVAL)?60:1)) request(mc);
    }
    static void request(Minecraft mc) {
        IntegratedServer server=mc.getSingleplayerServer();
        if (server==null) { message("Backups require a local world"); return; }
        if (pending) return;
        pending=true;
        reset();
        message("Saving world backup…");
        server.execute(() -> {
            try {
                if (server.isStopped()) return;
                server.saveEverything(true,true,true);
                archive(server);
            } finally { pending=false; }
        });
    }
    public static void archive(IntegratedServer server) {
        Path root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        Path folder=root.getParent().getParent().resolve("backups").resolve("cairn").resolve(root.getFileName());
        try {
            Files.createDirectories(folder);
            Path tmp=Files.createTempFile(folder,"saving-", ".tmp");
            try {
                try (ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp))); var files=Files.walk(root)) {
                    zip.setLevel(1);
                    for (Path file:(Iterable<Path>)files::iterator) {
                        if (!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) || file.getFileName().toString().equals("session.lock")) continue;
                        zip.putNextEntry(new ZipEntry(root.getParent().relativize(file).toString().replace(File.separatorChar,'/')));
                        Files.copy(file,zip);
                        zip.closeEntry();
                    }
                }
                Files.move(tmp,folder.resolve("cairn-"+System.currentTimeMillis()+".zip"));
            } finally { Files.deleteIfExists(tmp); }
            message("World backup saved");
            if (on(BACKUPS,CLEAN)) prune(folder,get(BACKUPS,DAYS),get(BACKUPS,KEEP));
        } catch (IOException | UncheckedIOException e) { message("Backup failed: "+e.getMessage()); }
    }
    static void prune(Path folder,int days,int keep) throws IOException {
        Instant cutoff=Instant.now().minus(on(BACKUPS,HOURS_KEEP)?Duration.ofHours(days):Duration.ofDays(days));
        try(var stream=Files.list(folder)) {
            for (Path file:stream.filter(p->p.getFileName().toString().matches("cairn-[0-9]{13}\\.zip") && Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).sorted(Comparator.reverseOrder()).skip(keep).toList())
                if (Files.getLastModifiedTime(file).toInstant().isBefore(cutoff)) Files.delete(file);
        }
    }
}
