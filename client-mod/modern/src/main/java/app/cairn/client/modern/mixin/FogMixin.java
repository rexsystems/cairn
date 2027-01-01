package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.fog.FogRenderer.class)
public abstract class FogMixin {
    @Inject(method="setupFog", at=@At("RETURN"))
    private void cairn$fog(CallbackInfoReturnable<net.minecraft.client.renderer.fog.FogData> cir) {
        var p = Minecraft.getInstance().player;
        if (!active(CUSTOM_FOG) || p == null) return;
        var f = cir.getReturnValue();
        boolean clear = on(CUSTOM_FOG, NO_FOG) || on(CUSTOM_FOG, CLEAR_EFFECTS)
            && (p.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) || p.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS));
        if (clear) {
            f.environmentalStart = f.renderDistanceStart = 100000;
            f.environmentalEnd = f.renderDistanceEnd = f.skyEnd = f.cloudEnd = 100001;
        } else {
            float density = p.isUnderWater() && on(CUSTOM_FOG, WATER) ? get(CUSTOM_FOG, WATER_DENSITY) / 100f
                : p.isInLava() && on(CUSTOM_FOG, LAVA) ? get(CUSTOM_FOG, LAVA_DENSITY) / 100f : 1;
            float end = get(CUSTOM_FOG, FOG_END) / (100f * density);
            float start = get(CUSTOM_FOG, FOG_START) / (100f * density);
            f.environmentalEnd *= end; f.renderDistanceEnd *= end;
            f.skyEnd *= end; f.cloudEnd *= end;
            f.environmentalStart = Math.min(f.environmentalEnd - .01f, on(CUSTOM_FOG,FOG_FIXED) ? get(CUSTOM_FOG,FOG_BLOCKS) : f.environmentalStart * start);
            f.renderDistanceStart = Math.min(f.renderDistanceEnd - .01f, on(CUSTOM_FOG,FOG_FIXED) ? get(CUSTOM_FOG,FOG_BLOCKS) : f.renderDistanceStart * start);
        }
        if (on(CUSTOM_FOG, OVERRIDE_FOG)) {
            int c = get(CUSTOM_FOG, FOG_COLOR);
            f.color.set((c>>16&255)/255f, (c>>8&255)/255f, (c&255)/255f, f.color.w);
        }
    }
}
