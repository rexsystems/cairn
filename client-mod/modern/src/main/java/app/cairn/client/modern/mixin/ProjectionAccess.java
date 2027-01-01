package app.cairn.client.modern.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(net.minecraft.client.renderer.ShaderManager.class)
public interface ProjectionAccess {
    @Accessor("postChainProjection") net.minecraft.client.renderer.Projection cairn$projection();
    @Accessor("postChainProjectionMatrixBuffer") net.minecraft.client.renderer.ProjectionMatrixBuffer cairn$buffer();
}
