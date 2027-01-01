package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.GameRenderer.class)
public abstract class FiltersMixin {
    @Shadow @Final private com.mojang.blaze3d.resource.CrossFrameResourcePool resourcePool;
    @Unique private final app.cairn.client.modern.Filters cairn$filters = new app.cairn.client.modern.Filters();
    @Inject(method="applyPostEffects",at=@At("TAIL"),require=0)
    private void cairn$process(CallbackInfo ci) {
        cairn$filters.apply(((net.minecraft.client.renderer.GameRenderer)(Object)this).mainRenderTarget(),resourcePool);
    }
    @Inject(method={"close","onResourceManagerReload"},at=@At("HEAD"))
    private void cairn$release(CallbackInfo ci) { cairn$filters.close(); }
}
