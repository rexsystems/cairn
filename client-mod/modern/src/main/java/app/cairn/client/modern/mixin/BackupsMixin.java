package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.server.MinecraftServer.class)
public abstract class BackupsMixin {
    @Inject(method="stopServer",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;close()V"),require=0)
    private void cairn$closing(CallbackInfo ci) {
        if ((Object)this instanceof net.minecraft.client.server.IntegratedServer server && on(BACKUPS,ON_LEAVE))
            app.cairn.client.modern.WorldBackups.archive(server);
    }
}
