package app.cairn.client.modern.mixin;
import app.cairn.client.modern.CairnFabric;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(Hud.class)
public abstract class HudMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void cairn$hud(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) { CairnFabric.hud(graphics); }
    @org.spongepowered.asm.mixin.injection.Redirect(method="extractTabList",at=@At(value="INVOKE",target="Lnet/minecraft/client/KeyMapping;isDown()Z"),require=0)
    private boolean cairn$toggle(net.minecraft.client.KeyMapping key) { return app.cairn.client.modern.ServerFeatures.tab(key); }
    @org.spongepowered.asm.mixin.Shadow private long healthBlinkTime;
    @org.spongepowered.asm.mixin.injection.Redirect(method="extractPlayerHealth",at=@At(value="FIELD",target="Lnet/minecraft/client/gui/Hud;healthBlinkTime:J",opcode=180),require=0)
    private long cairn$blink(Hud hud) {
        return app.cairn.client.modern.Extras.on(app.cairn.client.CairnClient.Module.ANIMATIONS,app.cairn.client.CairnClient.Setting.NO_BLINK)?0:healthBlinkTime;
    }
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void cairn$crosshair(CallbackInfo ci) { if (CairnFabric.hideCrosshair()) ci.cancel(); }
}
