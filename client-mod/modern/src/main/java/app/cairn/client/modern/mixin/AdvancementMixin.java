package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.gui.screens.advancements.AdvancementsScreen.class)
public abstract class AdvancementMixin {
    @Shadow @Final private net.minecraft.client.multiplayer.ClientAdvancements advancements;
    @Inject(method="extractWindow(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V",at=@At("TAIL"),require=0)
    private void cairn$oldWindow(net.minecraft.client.gui.GuiGraphicsExtractor g, int x,int y,CallbackInfo ci) { cairn$draw(g); }
    @Inject(method="extractWindow(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",at=@At("TAIL"),require=0)
    private void cairn$progress(net.minecraft.client.gui.GuiGraphicsExtractor g, CallbackInfo ci) { cairn$draw(g); }
    @Unique private void cairn$draw(net.minecraft.client.gui.GuiGraphicsExtractor g) {
        if (!active(ADVANCEMENTS)) return;
        int n = 0, done = 0;
        for (var entry : ((ProgressAccess)advancements).cairn$progress().entrySet()) {
            if (entry.getKey().value().display().isEmpty()) continue;
            n++;
            if (entry.getValue().isDone()) done++;
        }
        int w = Math.min(get(ADVANCEMENTS,INFO_WIDTH),g.guiWidth()-8);
        int x = Math.clamp((g.guiWidth()-w)/2 + get(ADVANCEMENTS,MARGIN_X)-8,4,g.guiWidth()-w-4);
        int y = Math.min(g.guiHeight()-23,24 + get(ADVANCEMENTS,MARGIN_Y));
        g.nextStratum();
        g.fill(x,y,x+w,y+21,0xee15181e);
        g.text(Minecraft.getInstance().font, done+" / "+n, x+5,y+5,0xffffffff);
        g.fill(x,y+18,x+w,y+21,get(ADVANCEMENTS,TODO_COLOR));
        g.fill(x,y+18,x+w*done/Math.max(1,n),y+21,get(ADVANCEMENTS,DONE_COLOR));
    }
}
