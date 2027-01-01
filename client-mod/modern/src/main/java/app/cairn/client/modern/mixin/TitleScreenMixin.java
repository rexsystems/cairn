package app.cairn.client.modern.mixin;

import app.cairn.client.modern.CairnFabric;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void cairn$menuSwitch(CallbackInfo ci) {
        if (((Object) this).getClass() == TitleScreen.class) addRenderableWidget(CairnFabric.titleSwitch(width, height));
    }
}
