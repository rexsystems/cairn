package app.cairn.client.modern;

import static app.cairn.client.CairnClient.Module.SOUND_FILTERS;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import static org.lwjgl.openal.EXTEfx.*;
import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.AL11.alSource3i;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class Acoustics {
    private static volatile float room, high=1;
    private static int slot, effect, filter;
    static void update(Minecraft mc,int ticks) {
        if (!active(SOUND_FILTERS)) { room=0; high=1; return; }
        var p=mc.player;
        high=!on(SOUND_FILTERS,LIQUID)?1:p.isUnderWater()?get(SOUND_FILTERS,WATER_HF)/100f:p.isInLava()?get(SOUND_FILTERS,LAVA_HF)/100f:1;
        if (!on(SOUND_FILTERS,REVERB)) { room=0; return; }
        if (ticks%10!=0) return;
        var origin=BlockPos.containing(p.getEyePosition());
        if (on(SOUND_FILTERS,SKY_CHECK) && mc.level.canSeeSky(origin)) { room=0; return; }
        int radius=get(SOUND_FILTERS,ROOM_RANGE);
        float walls=0;
        for (Direction d:Direction.values()) {
            for (int i=1;i<=radius;i++) {
                var pos=origin.relative(d,i);
                if (mc.level.getBlockState(pos).isSolidRender()) { walls+=1f-.5f*i/radius; break; }
            }
        }
        room=walls/6;
    }
    public static float transmission(Minecraft mc,Vec3 start,Vec3 end) {
        int steps=Math.min(64,(int)Math.ceil(start.distanceTo(end)));
        BlockPos last=null;
        float obstruction=0;
        for (int i=1;i<steps;i++) {
            BlockPos pos=BlockPos.containing(start.lerp(end,(double)i/steps));
            if (pos.equals(last)) continue;
            last=pos;
            var state=mc.level.getBlockState(pos);
            if (!state.isSolidRender()) continue;
            float hardness=state.getDestroySpeed(mc.level,pos)*10,blast=state.getBlock().getExplosionResistance();
            boolean dense=hardness<0 || hardness>=get(SOUND_FILTERS,HARD_HARDNESS) || blast>=get(SOUND_FILTERS,HARD_BLAST);
            boolean soft=hardness<=get(SOUND_FILTERS,SOFT_HARDNESS) && blast<=get(SOUND_FILTERS,SOFT_BLAST);
            float strength=dense?1.5f:soft?.5f:1;
            obstruction+=(obstruction==0?100-get(SOUND_FILTERS,WALL_GAIN):get(SOUND_FILTERS,WALL_STEP))*strength;
            if (obstruction>=get(SOUND_FILTERS,WALL_LIMIT)) break;
        }
        return 1-Math.min(obstruction,get(SOUND_FILTERS,WALL_LIMIT))/100f;
    }
    public static void attach(int source,boolean relative) {
        if (!org.lwjgl.openal.AL.getCapabilities().ALC_EXT_EFX) return;
        if (relative || !active(SOUND_FILTERS)) return;
        if (high<1) {
            if (filter==0) { filter=alGenFilters(); alFilteri(filter,AL_FILTER_TYPE,AL_FILTER_LOWPASS); }
            alFilterf(filter,AL_LOWPASS_GAINHF,high);
            alSourcei(source,AL_DIRECT_FILTER,filter);
        }
        if (room<=0 || !on(SOUND_FILTERS,REVERB)) return;
        if (slot==0) {
            slot=alGenAuxiliaryEffectSlots();
            effect=alGenEffects();
            alEffecti(effect,AL_EFFECT_TYPE,AL_EFFECT_REVERB);
        }
        float decay=Math.max(get(SOUND_FILTERS,MIN_DECAY),get(SOUND_FILTERS,BASE_DECAY)*room)/1000f;
        alEffectf(effect,AL_REVERB_DENSITY,get(SOUND_FILTERS,DENSITY)/100f);
        alEffectf(effect,AL_REVERB_DIFFUSION,get(SOUND_FILTERS,DIFFUSION)/100f);
        alEffectf(effect,AL_REVERB_GAIN,get(SOUND_FILTERS,GAIN)/100f);
        alEffectf(effect,AL_REVERB_GAINHF,get(SOUND_FILTERS,GAIN_HF)/100f);
        alEffectf(effect,AL_REVERB_DECAY_TIME,decay);
        alEffectf(effect,AL_REVERB_DECAY_HFRATIO,get(SOUND_FILTERS,HF_RATIO)/100f);
        alEffectf(effect,AL_REVERB_REFLECTIONS_GAIN,Math.min(3f,get(SOUND_FILTERS,REFLECT_BASE)*get(SOUND_FILTERS,REFLECT_MULT)/10000f));
        alEffectf(effect,AL_REVERB_REFLECTIONS_DELAY,get(SOUND_FILTERS,REFLECT_DELAY)/1000f);
        alEffectf(effect,AL_REVERB_LATE_REVERB_GAIN,Math.min(10f,get(SOUND_FILTERS,LATE_BASE)*get(SOUND_FILTERS,LATE_MULT)/10000f));
        alEffectf(effect,AL_REVERB_LATE_REVERB_DELAY,get(SOUND_FILTERS,LATE_DELAY)/1000f);
        alEffectf(effect,AL_REVERB_AIR_ABSORPTION_GAINHF,get(SOUND_FILTERS,AIR_HF)/1000f);
        alAuxiliaryEffectSloti(slot,AL_EFFECTSLOT_EFFECT,effect);
        alAuxiliaryEffectSlotf(slot,AL_EFFECTSLOT_GAIN,room*get(SOUND_FILTERS,VERB_AMOUNT)/100f);
        alSource3i(source,AL_AUXILIARY_SEND_FILTER,slot,0,AL_FILTER_NULL);
    }
    public static void reset() { slot=effect=filter=0; }
}
