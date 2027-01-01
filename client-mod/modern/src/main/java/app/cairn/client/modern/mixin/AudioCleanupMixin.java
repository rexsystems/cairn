package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(com.mojang.blaze3d.audio.Library.class)
public abstract class AudioCleanupMixin {
    @Inject(method="cleanup",at=@At("TAIL"))
    private void cairn$reset(CallbackInfo ci) { app.cairn.client.modern.Acoustics.reset(); }
}
