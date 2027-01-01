package app.cairn.client.modern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Game API that moved between 26.x releases. Versions with a different API ship their own copy of this file. */
final class Compat {
    private Compat() { }
    static String filterConfig(String config) { return config.replace("screentriangle","screenquad"); }
    static void drawCurrent(GuiGraphicsExtractor g) {  }
    static void portrait(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        net.minecraft.client.gui.screens.inventory.InventoryScreen.extractEntityInInventoryFollowsMouse(g, x, y, x + w, y + h, Math.max(1, (int) (h * .44)), .0625f, x + w / 2f, y + h / 3f, player);
    }
    static void register(Identifier id, byte[] png) throws java.io.IOException {
        com.mojang.blaze3d.platform.NativeImage image = com.mojang.blaze3d.platform.NativeImage.read(png);
        Minecraft.getInstance().getTextureManager().register(id, new net.minecraft.client.renderer.texture.DynamicTexture(id::toString, image));
    }
    static void glyph(GuiGraphicsExtractor graphics, Identifier id, int x, int y, int u, int v, int w, int h, int textureWidth, int textureHeight, int color) {
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, textureWidth, textureHeight, color);
    }
    static KeyEvent key(int code) { return new KeyEvent(code, 0, 0); }
    static boolean keyDown(int code) { return com.mojang.blaze3d.platform.InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), code); }
    static void textFocus(Object screen, boolean on) { Minecraft.getInstance().textInputManager().onTextInputFocusChange(on); }
    static void stopText(Object screen) { Minecraft.getInstance().textInputManager().stopTextInput(); }
    static void face(com.mojang.blaze3d.vertex.PoseStack pose, org.joml.Quaternionf rotation) { pose.mulPose(rotation); }
    abstract static class TitleSwitch extends net.minecraft.client.gui.components.AbstractWidget {
        TitleSwitch(int x, int y, int width) { super(x, y, width, 22, Component.literal("Switch to Cairn menu")); }
        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mx, int my, float delta) {
            draw(graphics, isHovered() || isFocused());
        }
        abstract void draw(GuiGraphicsExtractor graphics, boolean active);
    }
    abstract static class ScreenBase extends net.minecraft.client.gui.screens.Screen {
        ScreenBase(Component title) { super(title); }
        abstract void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY);
        @Override public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float delta) { draw(graphics, x, y); }
    }
    abstract static class TitleBase extends net.minecraft.client.gui.screens.TitleScreen {
        private float delta;
        abstract void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY);
        void panorama(GuiGraphicsExtractor graphics) { extractPanorama(graphics, delta); }
        @Override public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float delta) { this.delta = delta; draw(graphics, x, y); }
    }
}
