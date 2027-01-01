package app.cairn.client.mapped.mixin;
import app.cairn.client.mapped.CairnFabricMapped;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(MouseHandler.class)
public abstract class MouseMixin {
    @org.spongepowered.asm.mixin.injection.Redirect(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/class_746;method_5872(DD)V", remap = false))
    private void cairn$orbit(net.minecraft.client.player.LocalPlayer player, double dx, double dy) { CairnFabricMapped.turn(player, dx, dy); }
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void cairn$click(long window, MouseButtonInfo button, int action, CallbackInfo ci) { if (CairnFabricMapped.mouseButton(button.button(), action)) ci.cancel(); }
    // While zoomed, the wheel changes zoom instead of the hotbar slot.
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void cairn$scroll(long window, double horizontal, double vertical, CallbackInfo ci) { if (CairnFabricMapped.scroll(vertical)) ci.cancel(); }
}
