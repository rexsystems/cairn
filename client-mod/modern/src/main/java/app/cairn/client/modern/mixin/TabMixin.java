package app.cairn.client.modern.mixin;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.network.chat.Component;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.gui.GuiGraphicsExtractor;

@Mixin(net.minecraft.client.gui.components.PlayerTabOverlay.class)
public abstract class TabMixin {
    @Shadow private Component header;
    @Shadow private Component footer;
    @ModifyConstant(method="getPlayerInfos",constant=@Constant(longValue=80L))
    private long cairn$limit(long old) { return on(TAB_LIST,EXTEND)?200:old; }
    @Inject(method="getPlayerInfos",at=@At("RETURN"),cancellable=true)
    private void cairn$order(CallbackInfoReturnable<java.util.List<PlayerInfo>> cir) {
        if (!on(TAB_LIST,SELF_FIRST)) return;
        var list = new java.util.ArrayList<>(cir.getReturnValue());
        var id = Minecraft.getInstance().getUser().getProfileId();
        list.sort(java.util.Comparator.comparing(info -> !info.getProfile().id().equals(id)));
        cir.setReturnValue(list);
    }
    @Inject(method="getNameForDisplay",at=@At("RETURN"),cancellable=true)
    private void cairn$tag(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
        if (on(TIERS,TAB_TAG)) cir.setReturnValue(app.cairn.client.modern.ServerFeatures.tag(info.getProfile().name(),cir.getReturnValue()));
    }
    @Inject(method="extractPingIcon",at=@At("HEAD"),cancellable=true)
    private void cairn$ping(GuiGraphicsExtractor g,int w,int x,int y,PlayerInfo info,CallbackInfo ci) {
        if (!on(TAB_LIST,PING_NUMBER)) return;
        int ms=info.getLatency();
        int rgb=on(TAB_LIST,STATIC_PING)?get(TAB_LIST,PING_COLOR):ms<0?0xff999999:ms<90?0xff70ec98:ms<175?0xffffca65:0xffff7272;
        String s=ms<0?"?":ms>999?"1k+":Integer.toString(ms);
        var font=Minecraft.getInstance().font;
        g.pose().pushMatrix(); g.pose().translate(x+w-font.width(s)*.55f-1,y+2).scale(.55f,.55f);
        g.text(font,s,0,0,rgb); g.pose().popMatrix(); ci.cancel();
    }
    @Redirect(method={"extractContents","extractRenderState"},at=@At(value="FIELD",target="Lnet/minecraft/client/gui/components/PlayerTabOverlay;header:Lnet/minecraft/network/chat/Component;"))
    private Component cairn$header(net.minecraft.client.gui.components.PlayerTabOverlay tab) { return on(TAB_LIST,NO_HEADER)?null:header; }
    @Redirect(method={"extractContents","extractRenderState"},at=@At(value="FIELD",target="Lnet/minecraft/client/gui/components/PlayerTabOverlay;footer:Lnet/minecraft/network/chat/Component;"))
    private Component cairn$footer(net.minecraft.client.gui.components.PlayerTabOverlay tab) { return on(TAB_LIST,NO_FOOTER)?null:footer; }
    @Redirect(method={"extractContents","extractRenderState"},at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/components/PlayerFaceExtractor;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIZZI)V"))
    private void cairn$heads(GuiGraphicsExtractor g, net.minecraft.resources.Identifier texture,int x,int y,int size,boolean hat,boolean flip,int tint) {
        if (!on(TAB_LIST,NO_HEADS)) net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g,texture,x,y,size,hat && (!active(TAB_LIST)||on(TAB_LIST,HAT)),flip,tint);
    }
    @Redirect(method={"extractContents","extractRenderState"},at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
    private void cairn$bg(GuiGraphicsExtractor g,int x,int y,int x1,int y1,int color) {
        if (active(TAB_LIST)) color = (get(TAB_LIST,OPACITY)*255/100)<<24 | (get(TAB_LIST,y1-y==8?ROW_COLOR:BG_COLOR)&0xffffff);
        g.fill(x,y,x1,y1,color);
    }
    @Redirect(method="extractRenderState",at=@At(value="INVOKE",target="Lnet/minecraft/client/KeyMapping;isDown()Z"),require=0)
    private boolean cairn$toggle(net.minecraft.client.KeyMapping key) { return app.cairn.client.modern.ServerFeatures.tab(key); }
}
