package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.world.entity.LivingEntity.class)
public abstract class SwingMixin {
    @Redirect(method="tickEffects",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"),require=0)
    private void cairn$effects(net.minecraft.world.level.Level level, net.minecraft.core.particles.ParticleOptions type, double x,double y,double z,double dx,double dy,double dz) {
        if (!on(ANIMATIONS,NO_EFFECT_PARTICLES) || Minecraft.getInstance().getCameraEntity()!=(Object)this)
            level.addParticle(type,x,y,z,dx,dy,dz);
    }
    @Inject(method={"getModifiedSwingDuration","getCurrentSwingDuration"}, at=@At("RETURN"), cancellable=true)
    private void cairn$swing(CallbackInfoReturnable<Integer> cir) {
        if (active(ANIMATIONS) && (Object)this == Minecraft.getInstance().player)
            cir.setReturnValue(Math.max(1, Math.round(cir.getReturnValueI()*get(ANIMATIONS,SWING)/100f)));
    }
}
