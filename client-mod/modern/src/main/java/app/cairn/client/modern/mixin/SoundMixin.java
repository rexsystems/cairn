package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.sounds.SoundEngine.class)
public abstract class SoundMixin {
    @Redirect(method={"play","calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F"},at=@At(value="INVOKE",target="Lnet/minecraft/client/resources/sounds/SoundInstance;getVolume()F"))
    private float cairn$volume(net.minecraft.client.resources.sounds.SoundInstance sound) {
        float gain = sound.getVolume();
        if (!active(SOUND_FILTERS) || sound.isRelative()) return gain;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.isSameThread()) return gain;
        if (on(SOUND_FILTERS,LIQUID)) {
            if (mc.player.isUnderWater()) gain *= get(SOUND_FILTERS,WATER_GAIN)/100f;
            else if (mc.player.isInLava()) gain *= get(SOUND_FILTERS,LAVA_GAIN)/100f;
        }
        if (on(SOUND_FILTERS,OBSTRUCTION)) {
            var start = mc.player.getEyePosition();
            var end = new net.minecraft.world.phys.Vec3(sound.getX(),sound.getY(),sound.getZ());
            if (start.distanceToSqr(end)<4096) gain*=app.cairn.client.modern.Acoustics.transmission(mc,start,end);
        }
        return gain;
    }
}
