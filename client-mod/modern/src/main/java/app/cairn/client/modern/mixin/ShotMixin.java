package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.Screenshot.class)
public abstract class ShotMixin {
    @Inject(method="lambda$grab$0",at=@At("HEAD"),cancellable=true,require=0)
    private static void cairn$chat(CallbackInfo ci) {
        if (active(SCREENSHOT) && !on(SCREENSHOT,SHOT_CHAT)) ci.cancel();
    }
    @Inject(method="lambda$grab$3",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/platform/NativeImage;writeToFile(Ljava/io/File;)V",shift=At.Shift.AFTER))
    private static void cairn$saved(com.mojang.blaze3d.platform.NativeImage image,java.io.File file,java.util.function.Consumer<net.minecraft.network.chat.Component> notify,CallbackInfo ci) {
        if (active(SCREENSHOT)) app.cairn.client.modern.Shots.saved(file);
    }
}
