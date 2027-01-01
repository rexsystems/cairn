package app.cairn.client.modern;

import app.cairn.client.CairnClient;
import app.cairn.client.CairnClient.Module;
import dev.rexsystems.worldmap.client.ClientConfig;
import dev.rexsystems.worldmap.client.RexWorldMapClient;

/** Loaded only when the optional map mod is present. Both menus can change the minimap. */
final class MapBridge {
    private static ClientConfig current;
    private static boolean previous;

    static void tick(CairnClient client) {
        RexWorldMapClient mod = RexWorldMapClient.get();
        if (mod == null || mod.config() == null) return;
        ClientConfig config = mod.config();
        if (current != config) {
            current = config;
            previous = config.minimap;
            client.initializeMinimap(previous);
        }
        boolean requested = client.enabled(Module.MINIMAP);
        if (requested != previous) {
            config.minimap = requested;
            config.save();
        } else if (config.minimap != previous) {
            client.toggle(Module.MINIMAP);
        }
        previous = config.minimap;
    }
}
