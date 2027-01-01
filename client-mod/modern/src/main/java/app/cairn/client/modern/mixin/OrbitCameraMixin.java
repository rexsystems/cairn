package app.cairn.client.modern.mixin;
import app.cairn.client.modern.CairnFabric;
import static app.cairn.client.CairnClient.Module.CAMERA;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(net.minecraft.client.Camera.class)
public abstract class OrbitCameraMixin {
    @Shadow private float eyeHeight;
    @Shadow private float eyeHeightOld;
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(double x, double y, double z);
    @Shadow protected abstract void move(float x, float y, float z);
    @Shadow private float getMaxZoom(float distance) { throw new AssertionError(); }
    @org.spongepowered.asm.mixin.injection.ModifyArg(method="alignWithEntity",at=@At(value="INVOKE",target="Lnet/minecraft/client/Camera;getMaxZoom(F)F"),index=0)
    private float cairn$distance(float vanilla) { return distance(vanilla); }
    @Inject(method = "alignWithEntity", at = @At("RETURN"))
    private void cairn$orbit(float delta, CallbackInfo ci) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (active(CAMERA) && !mc.options.getCameraType().isFirstPerson() && !CairnFabric.orbitActive()) {
            var camera = (net.minecraft.client.Camera)(Object)this;
            setRotation(camera.yRot()+get(CAMERA,CAMERA_YAW), Math.clamp(camera.xRot()+get(CAMERA,CAMERA_PITCH),-90,90));
            move(0,get(CAMERA,OFFSET_Y)/10f,get(CAMERA,OFFSET_X)/10f);
        }
        if (!CairnFabric.orbitActive() || mc.player == null || mc.getCameraEntity() != mc.player) return;
        setRotation(CairnFabric.orbitYaw(), CairnFabric.orbitPitch());
        setPosition(mc.player.xo + (mc.player.getX() - mc.player.xo) * delta, mc.player.yo + (mc.player.getY() - mc.player.yo) * delta + eyeHeightOld + (eyeHeight - eyeHeightOld) * delta, mc.player.zo + (mc.player.getZ() - mc.player.zo) * delta);
        move(-getMaxZoom(distance(4)), 0, 0);
    }
}
