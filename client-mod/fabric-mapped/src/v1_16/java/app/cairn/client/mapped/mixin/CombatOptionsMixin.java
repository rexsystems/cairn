package app.cairn.client.mapped.mixin;
import app.cairn.client.mapped.CairnFabricMapped;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(net.minecraft.client.multiplayer.MultiPlayerGameMode.class)
public abstract class CombatOptionsMixin {
    // 1.16.5 returns the clicked stack; 1.17 and later return nothing. Each injector matches one shape only.
    @Inject(method = "handleInventoryMouseClick(IIILnet/minecraft/world/inventory/ClickType;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true, require = 0)
    private void cairn$inventoryDropStack(int container, int slot, int button, net.minecraft.world.inventory.ClickType type, net.minecraft.world.entity.player.Player player, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.world.item.ItemStack> cir) {
        if (blocked(slot, type)) cir.setReturnValue(net.minecraft.world.item.ItemStack.EMPTY);
    }
    @Inject(method = "handleInventoryMouseClick(IIILnet/minecraft/world/inventory/ClickType;Lnet/minecraft/world/entity/player/Player;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void cairn$inventoryDrop(int container, int slot, int button, net.minecraft.world.inventory.ClickType type, net.minecraft.world.entity.player.Player player, CallbackInfo ci) {
        if (blocked(slot, type)) ci.cancel();
    }
    private static boolean blocked(int slot, net.minecraft.world.inventory.ClickType type) {
        return CairnFabricMapped.core() != null && CairnFabricMapped.core().preventDrop() && (type == net.minecraft.world.inventory.ClickType.THROW || slot == -999 && type == net.minecraft.world.inventory.ClickType.PICKUP);
    }
    @Inject(method = "attack", at = @At("TAIL"))
    private void cairn$attack(net.minecraft.world.entity.player.Player player, net.minecraft.world.entity.Entity target, CallbackInfo ci) { if (CairnFabricMapped.core() != null) CairnFabricMapped.core().attacked(target.getId()); }
}
