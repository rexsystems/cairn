package app.cairn.client.modern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Minecraft 26.4 and 26.4.1: textures come from providers and screens read the mouse from the extractor. */
final class Compat {
    private Compat() { }
    static String filterConfig(String config) { return config; }
    static void drawCurrent(GuiGraphicsExtractor g) { Tooltips.draw(g,g.mouseX(),g.mouseY()); }
    static void portrait(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        net.minecraft.client.gui.screens.social.EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g, x, y, x + w, y + h, h * .43f, .0625f, player);
    }
    static void register(Identifier id, byte[] png) throws java.io.IOException {
        com.mojang.blaze3d.platform.NativeImage.read(png).close(); // reject broken PNGs before the texture manager sees them
        Minecraft.getInstance().getTextureManager().registerProvider(id, new net.minecraft.client.renderer.texture.Base64TextureProvider2d(java.util.Base64.getEncoder().encodeToString(png)));
    }
    static void glyph(GuiGraphicsExtractor graphics, Identifier id, int x, int y, int u, int v, int w, int h, int textureWidth, int textureHeight, int color) {
        graphics.blit(net.minecraft.client.gui.GuiPipeline.TEXTURED, id, x, y, u, v, w, h, textureWidth, textureHeight, color);
    }
    static KeyEvent key(int code) { return new KeyEvent(code, 0, 0, false); }
    static boolean keyDown(int code) { return com.mojang.blaze3d.platform.InputConstants.isKeyDown(code); }
    static void textFocus(Object screen, boolean on) { Minecraft.getInstance().textInputManager().onTextInputFocusChange(screen, on); }
    static void stopText(Object screen) { Minecraft.getInstance().textInputManager().stopTextInput(screen); }
    static void face(com.mojang.blaze3d.vertex.PoseStack pose, org.joml.Quaternionf rotation) { pose.rotate(rotation); }
    abstract static class TitleSwitch extends net.minecraft.client.gui.components.AbstractWidget {
        TitleSwitch(int x, int y, int width) { super(x, y, width, 22, Component.literal("Switch to Cairn menu")); }
        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
            draw(graphics, isHovered() || isFocused());
        }
        abstract void draw(GuiGraphicsExtractor graphics, boolean active);
    }
    abstract static class ScreenBase extends net.minecraft.client.gui.screens.Screen {
        ScreenBase(Component title) { super(title); }
        abstract void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY);
        @Override public void extractRenderState(GuiGraphicsExtractor graphics) { draw(graphics, graphics.mouseX(), graphics.mouseY()); }
    }
    abstract static class TitleBase extends net.minecraft.client.gui.screens.TitleScreen {
        abstract void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY);
        void panorama(GuiGraphicsExtractor graphics) { extractPanorama(graphics); }
        @Override public void extractRenderState(GuiGraphicsExtractor graphics) { draw(graphics, graphics.mouseX(), graphics.mouseY()); }
    }
}
