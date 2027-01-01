package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.entity.ItemEntityRenderer.class)
public abstract class DroppedMixin {
    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",at=@At("TAIL"))
    private void cairn$item(net.minecraft.world.entity.item.ItemEntity item, net.minecraft.client.renderer.entity.state.ItemEntityRenderState state, float delta, CallbackInfo ci) {
        if (active(ITEM_PHYSICS) && item.onGround()) state.ageInTicks = -1;
    }
    @Redirect(method="submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/item/ItemEntity;getSpin(FF)F"))
    private float cairn$spin(float age, float offset) {
        return net.minecraft.world.entity.item.ItemEntity.getSpin(active(ITEM_PHYSICS) ? Math.max(0,age)*get(ITEM_PHYSICS,ROTATION)/100f : age,offset);
    }
    @Inject(method="submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/PoseStack;rotate(Lcom/mojang/math/Axis;F)V",shift=At.Shift.AFTER),require=0)
    private void cairn$flat(net.minecraft.client.renderer.entity.state.ItemEntityRenderState state, com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector out, net.minecraft.client.renderer.state.level.CameraRenderState camera, CallbackInfo ci) {
        if (active(ITEM_PHYSICS) && state.ageInTicks == -1) {
            pose.translate(0,-.09f,0); app.cairn.client.modern.CairnFabric.layFlat(pose);
        }
        if (on(ANIMATIONS,FLAT_ITEMS)) pose.scale(1,1,.08f);
    }
}
