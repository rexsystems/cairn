package app.cairn.client.modern;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import app.cairn.client.CairnClient.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public final class ServerFeatures {
    private static boolean tabDown, tabOpen, wasDead;
    private static long nextGG, nextTip, cooldown;
    private static final Map<String,String[]> tiers=new HashMap<>();
    private static String lastPresence;
    public static boolean tab(net.minecraft.client.KeyMapping key) {
        boolean down=key.isDown();
        if (!on(TAB_LIST,TAB_TOGGLE)) { tabDown=tabOpen=false; return down; }
        if (down && !tabDown) tabOpen=!tabOpen;
        tabDown=down;
        return tabOpen;
    }
    private static boolean hypixel(Minecraft mc) {
        var server=mc.getCurrentServer();
        if (server==null || !active(HYPIXEL)) return false;
        String host=server.ip.toLowerCase(Locale.ROOT).split(":",2)[0];
        return host.equals("hypixel.net") || host.endsWith(".hypixel.net");
    }
    static void reset(Minecraft mc) {
        tabDown=tabOpen=wasDead=false;
        nextGG=cooldown=0;
        nextTip=System.currentTimeMillis()+60000L*get(HYPIXEL,TIP_INTERVAL);
        tiers.clear(); loaded=false;
    }
    private static final List<String> modes=new ArrayList<>();
    private static int modeIndex;
    static void cycle() {
        if (modes.isEmpty()) return;
        int n=get(TIERS,MODE_INDEX)%Math.min(20,modes.size())+1;
        app.cairn.client.modern.CairnFabric.core().setting(TIERS,MODE_INDEX,n);
        app.cairn.client.modern.CairnFabric.core().setting(TIERS,MODE_FILTER,1);
        app.cairn.client.modern.CairnFabric.core().save();
        message(modes.get(n-1));
    }
    private static boolean loaded;
    private static void load(Minecraft mc) {
        Path path=mc.gameDirectory.toPath().resolve("config/cairn-tiers.csv");
        tiers.clear(); loaded=false;
        modes.clear();
        try (var lines=Files.lines(path)) {
            lines.limit(10000).forEach(line -> {
                String[] parts=line.trim().split(",",3);
                if (parts.length!=3 || !parts[2].matches("[HL]T[1-5]") || parts[1].length()>20) return;
                if (modes.size()<20 && !modes.contains(parts[1])) modes.add(parts[1]);
                if (on(TIERS,MODE_FILTER) && modes.indexOf(parts[1])!=get(TIERS,MODE_INDEX)-1) return;
                String name=parts[0].toLowerCase(Locale.ROOT);
                var old=tiers.get(name);
                if (old==null || on(TIERS,HIGHEST) && rank(parts[2])<rank(old[2])) tiers.put(name,parts);
            });
        } catch(NoSuchFileException e) { message("No tiers in config/cairn-tiers.csv"); }
        catch(IOException e) { message("Could not read tiers"); }
    }
    private static int rank(String code) { return code.charAt(2)*2+(code.startsWith("L")?1:0); }
    public static Component tag(String name,Component original) {
        var tier=tiers.get(name.toLowerCase(Locale.ROOT));
        if (tier==null || original==null) return original;
        String label=(on(TIERS,SHOW_TYPE)?tier[1]+" ":"")+tier[2];
        return original.copy().append(Component.literal(" ["+label+"]").withColor(get(TIERS,Setting.valueOf(tier[2]))&0xffffff));
    }
    public static boolean filter(String line) {
        var mc=Minecraft.getInstance();
        if (!hypixel(mc) || !mc.isSameThread()) return false;
        String s=line.strip();
        long now=System.currentTimeMillis();
        if (on(HYPIXEL,AUTO_GG) && now>=cooldown && (s.startsWith("Winner: ") || s.startsWith("Winners: ") || s.startsWith("1st Killer - "))) {
            nextGG=now+1000L*get(HYPIXEL,GG_DELAY); cooldown=now+30000;
        }
        return on(HYPIXEL,NO_JOIN) && s.endsWith(" joined the lobby!")
            || on(HYPIXEL,NO_GG) && s.matches("(?i).{1,80}: gg[! .]*")
            || !on(HYPIXEL,FRIENDS) && s.startsWith("Friend > ");
    }
    static void tick(Minecraft mc) {
        int key=get(TIERS,MODE_INDEX)*4+get(TIERS,MODE_FILTER)*2+get(TIERS,HIGHEST);
        if (active(TIERS) && (!loaded || modeIndex!=key)) { load(mc); modeIndex=key; }
        loaded=active(TIERS);
        if (!hypixel(mc) || mc.getConnection()==null) { nextGG=0; return; }
        long now=System.currentTimeMillis();
        if (nextGG!=0 && now>=nextGG) {
            nextGG=0;
            if (on(HYPIXEL,AUTO_GG)) mc.getConnection().sendChat("gg");
        }
        if (on(HYPIXEL,AUTO_TIP) && now>=nextTip) {
            nextTip=now+60000L*get(HYPIXEL,TIP_INTERVAL);
            mc.getConnection().sendCommand("tip all");
        }
        if (on(HYPIXEL,OOF) && !wasDead && mc.player.isDeadOrDying()) mc.player.playSound(switch(get(HYPIXEL,DEATH_SOUND)) {
            case 2 -> net.minecraft.sounds.SoundEvents.PLAYER_DEATH;
            case 3 -> net.minecraft.sounds.SoundEvents.GENERIC_HURT;
            case 4 -> net.minecraft.sounds.SoundEvents.VILLAGER_NO;
            default -> net.minecraft.sounds.SoundEvents.PLAYER_HURT;
        },get(HYPIXEL,VOLUME)/100f,.7f);
        wasDead=mc.player.isDeadOrDying();
    }
    static void presence(Minecraft mc,String version) {
        List<String> info=new ArrayList<>();
        if (active(DISCORD)) {
            if (on(DISCORD,VERSION)) info.add("Minecraft "+version);
            if (mc.level!=null && mc.player!=null) {
                if (on(DISCORD,DIMENSION)) info.add(mc.level.dimension().identifier().getPath());
                if (on(DISCORD,SERVER_NAME) && mc.getCurrentServer()!=null) info.add(mc.getCurrentServer().ip);
                if (on(DISCORD,WORLD_NAME) && mc.getSingleplayerServer()!=null) info.add(mc.getSingleplayerServer().getWorldData().getLevelName());
                if (on(DISCORD,SHOW_BIOME)) mc.level.getBiome(mc.player.blockPosition()).unwrapKey().ifPresent(k->info.add(k.identifier().getPath().replace('_',' ')));
                if (on(DISCORD,RIDING) && mc.player.getVehicle()!=null) info.add(mc.player.getVehicle().getType().getDescription().getString());
                if (on(DISCORD,GAME_MODE) && mc.getCurrentServer()!=null && mc.getCurrentServer().ip.matches("(?i)(.*\\.)?hypixel\\.net(:[0-9]+)?")) {
                    var objective=mc.level.getScoreboard().getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
                    if (objective!=null) info.add(objective.getDisplayName().getString());
                }
            }
            if (info.isEmpty()) info.add("In game");
        }
        String text=String.join(" · ",info);
        if (text.equals(lastPresence)) return;
        Path file=mc.gameDirectory.toPath().resolve(".cairn/presence.txt");
        try {
            if (text.isEmpty()) Files.deleteIfExists(file);
            else { Files.createDirectories(file.getParent()); Files.writeString(file,text); }
            lastPresence=text;
        } catch(IOException ignored) { }
    }
}
