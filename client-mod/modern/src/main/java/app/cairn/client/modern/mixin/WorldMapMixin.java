package app.cairn.client.modern.mixin;

import app.cairn.client.CairnClient;
import app.cairn.client.modern.CairnFabric;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class WorldMapMixin {
    @Inject(method = "setScreen(Lnet/minecraft/client/gui/screens/Screen;)V", at = @At("HEAD"), cancellable = true)
    private void cairn$checkMap(Screen screen, CallbackInfo ci) {
        CairnClient client = CairnFabric.core();
        if (screen != null && client != null && !client.enabled(CairnClient.Module.WORLD_MAP)
                && screen.getClass().getName().equals("dev.rexsystems.worldmap.client.screen.WorldMapScreen")) ci.cancel();
    }
}
