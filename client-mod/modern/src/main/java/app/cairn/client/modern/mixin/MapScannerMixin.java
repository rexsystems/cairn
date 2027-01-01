package app.cairn.client.modern.mixin;

import app.cairn.client.CairnClient;
import app.cairn.client.CairnClient.Module;
import app.cairn.client.modern.CairnFabric;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.rexsystems.worldmap.client.ChunkScanner", remap = false)
public abstract class MapScannerMixin {
    @Inject(method = {"tick", "enqueue"}, at = @At("HEAD"), cancellable = true)
    private void cairn$gate(CallbackInfo ci) {
        CairnClient client = CairnFabric.core();
        if (client != null && !client.enabled(Module.MINIMAP) && !client.enabled(Module.WORLD_MAP)) ci.cancel();
    }
}
