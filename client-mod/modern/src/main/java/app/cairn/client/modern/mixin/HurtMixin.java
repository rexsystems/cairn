package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.GameRenderer.class)
public abstract class HurtMixin {
    @ModifyArg(method="bobHurt", at=@At(value="INVOKE", target="Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V",ordinal=2),index=1,require=0)
    private float cairn$tilt(float angle) { return active(ANIMATIONS) ? angle * get(ANIMATIONS,TILT)/100f : angle; }
    @Redirect(method="bobHurt", at=@At(value="FIELD", target="Lnet/minecraft/client/renderer/state/level/CameraEntityRenderState;hurtDir:F"),require=0)
    private float cairn$direction(net.minecraft.client.renderer.state.level.CameraEntityRenderState state) {
        return on(ANIMATIONS,NO_DIRECTION) ? 0 : state.hurtDir;
    }
}
