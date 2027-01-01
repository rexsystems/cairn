package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(com.mojang.blaze3d.audio.Channel.class)
public abstract class ReverbMixin {
    @Shadow @Final private int source;
    @Unique private boolean cairn$relative;
    @Inject(method="setRelative",at=@At("HEAD"))
    private void cairn$relative(boolean value,CallbackInfo ci) { cairn$relative=value; }
    @Inject(method="play",at=@At("HEAD"))
    private void cairn$room(CallbackInfo ci) {
        if (active(SOUND_FILTERS)) app.cairn.client.modern.Acoustics.attach(source,cairn$relative);
    }
}
