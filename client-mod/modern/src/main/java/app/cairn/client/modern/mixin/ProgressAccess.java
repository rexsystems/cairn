package app.cairn.client.modern.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(net.minecraft.client.multiplayer.ClientAdvancements.class)
public interface ProgressAccess {
    @Accessor("progress")
    java.util.Map<net.minecraft.advancements.AdvancementHolder, net.minecraft.advancements.AdvancementProgress> cairn$progress();
}
