package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.network.chat.Component;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;

@Mixin(net.minecraft.client.gui.components.SubtitleOverlay.class)
public abstract class SubtitleMixin {
    @Redirect(method="extractRenderState",at=@At(value="INVOKE",target="Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"),require=0)
    private Object cairn$subtitles(net.minecraft.client.OptionInstance<?> option) {
        return active(SUBTITLES) && option == Minecraft.getInstance().options.showSubtitles() ? Boolean.TRUE : option.get();
    }
    @Unique private final java.util.Map<Component,net.minecraft.sounds.SoundSource> cairn$categories = new java.util.WeakHashMap<>();
    @Inject(method="onPlaySound(Lnet/minecraft/client/resources/sounds/SoundInstance;Lnet/minecraft/client/sounds/WeighedSoundEvents;F)V",at=@At("HEAD"),require=0)
    private void cairn$sound(SoundInstance s, WeighedSoundEvents e, float range, CallbackInfo ci) { if (active(SUBTITLES)) cairn$categories.put(e.getSubtitle(),s.getSource()); }
    @Inject(method="onPlaySound(Lnet/minecraft/client/resources/sounds/SoundInstance;Lnet/minecraft/client/sounds/WeighedSoundEvents;FZ)V",at=@At("HEAD"),require=0)
    private void cairn$soundNew(SoundInstance s, WeighedSoundEvents e, float range, boolean b, CallbackInfo ci) { if (active(SUBTITLES)) cairn$categories.put(e.getSubtitle(),s.getSource()); }
    @Redirect(method="extractRenderState",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void cairn$caption(net.minecraft.client.gui.GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Component c, int x,int y,int color) {
        var category = cairn$categories.get(c);
        if (category != null && on(SUBTITLES,CAPTION_COLORS)) {
            var key = switch(category) {
                case HOSTILE -> CAP_HOSTILE; case NEUTRAL -> CAP_NEUTRAL; case MUSIC -> CAP_MUSIC;
                case WEATHER -> CAP_WEATHER; case PLAYERS -> CAP_PLAYERS; case BLOCKS -> CAP_BLOCKS;
                case VOICE -> CAP_VOICE; case RECORDS -> CAP_RECORDS; default -> CAP_AMBIENT;
            };
            color = color & 0xff000000 | get(SUBTITLES,key) & 0xffffff;
        }
        g.text(font,c,x,y,color);
    }
}
