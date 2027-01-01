package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import app.cairn.client.modern.Tooltips;
import net.minecraft.client.gui.GuiGraphicsExtractor;

@Mixin(net.minecraft.client.gui.screens.Screen.class)
public abstract class TooltipMixin {
    @Inject(method="getTooltipFromItem",at=@At("RETURN"),cancellable=true)
    private static void cairn$tooltip(Minecraft mc,net.minecraft.world.item.ItemStack stack,CallbackInfoReturnable<java.util.List<net.minecraft.network.chat.Component>> cir) {
        if (active(TOOLTIPS) || active(SHULKER)) cir.setReturnValue(Tooltips.details(stack,cir.getReturnValue()));
    }
    @Inject(method="extractRenderStateWithTooltipAndSubtitles", at=@At("HEAD"))
    private void cairn$begin(CallbackInfo ci) { Tooltips.begin(); }
    @Inject(method="extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",at=@At("TAIL"),require=0)
    private void cairn$draw(GuiGraphicsExtractor g,int x,int y,float delta,CallbackInfo ci) { Tooltips.draw(g,x,y); }
    @Inject(method="extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",at=@At("TAIL"),require=0)
    private void cairn$drawNew(GuiGraphicsExtractor g,CallbackInfo ci) { Tooltips.drawCurrent(g); }
}
