package app.cairn.client.modern.mixin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Bare Fabric 26.3 can load a mod without adding its resources to the active pack list. */
@Pseudo
@Mixin(targets={"net.minecraft.client.renderer.GameRenderer$1","net.minecraft.client.renderer.ShaderManager$Configs"})
public abstract class GradeSourceMixin {
    @Inject(method="getShader",at=@At("HEAD"),cancellable=true,require=0)
    private void cairn$source(Identifier id, @Coerce Object type, CallbackInfoReturnable<String> cir) {
        if (!id.toString().equals("cairn:post/grade")) return;
        try (var source = app.cairn.client.modern.Filters.class.getResourceAsStream("/assets/cairn/shaders/post/grade.fsh")) {
            if (source!=null) cir.setReturnValue(new String(source.readAllBytes(),StandardCharsets.UTF_8));
        } catch (IOException ignored) { }
    }
}
