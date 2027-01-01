package app.cairn.client.modern;

import app.cairn.client.CairnClient.Module;
import app.cairn.client.CairnClient.Setting;
import static app.cairn.client.modern.CairnFabric.core;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import java.util.*;

final class QuickPanel extends Compat.ScreenBase {
    private final boolean drafts;
    private String input = "";
    private int selected, offset;
    private final List<String> rows = new ArrayList<>();
    QuickPanel(boolean drafts) {
        super(Component.literal(drafts ? "Auto text" : "Keybind search"));
        this.drafts = drafts;
    }
    private int limit() { return Math.min((height - 110) / 18, drafts ? 8 : core().setting(Module.SEARCH_KEYS, Setting.ENTRIES)); }
    @Override void draw(GuiGraphicsExtractor g, int mx, int my) {
        Compat.textFocus(this, true);
        rows.clear();
        if (drafts) {
            for (int i = 0; i < 8; i++) rows.add(core().option("draft." + i, ""));
        } else {
            for (var key : minecraft.options.keyMappings) {
                if (core().on(Module.SEARCH_KEYS, Setting.HIDE_BOUND) && !key.isUnbound()) continue;
                String row = I18n.get(key.getName()) + "  ·  " + key.getTranslatedKeyMessage().getString();
                if (row.toLowerCase(Locale.ROOT).contains(input.toLowerCase(Locale.ROOT))) rows.add(row);
            }
        }
        int w = Math.min(350, width - 32), x = (width - w)/2, y = 32;
        int n = limit();
        selected = Math.clamp(selected, 0, Math.max(0, rows.size()-1));
        offset = Math.max(0, Math.min(Math.max(0, rows.size()-n), Math.clamp(offset, selected-n+1, selected)));
        g.fill(x-10,y-12,x+w+10,y+58+18*n,0xf515181f);
        g.text(font, drafts ? "Auto text" : "Keybind search", x,y,0xffffffff);
        g.fill(x,y+15,x+w,y+33,0xff292f3c);
        String prompt = drafts ? "Type a message for the selected slot" : "Search controls or keys";
        g.text(font,font.plainSubstrByWidth(input.isEmpty()?prompt:input+"_",w-10),x+5,y+20,input.isEmpty()?0xffa0a9ba:0xffffffff);
        for (int i=0; i<n && offset+i<rows.size(); i++) {
            int row = offset+i, top = y+38+i*18;
            if (row == selected) g.fill(x,top,x+w,top+17,0xff493633);
            String label = rows.get(row);
            g.text(font,font.plainSubstrByWidth(label.isEmpty()?"Empty slot "+(row+1):label,w-10),x+5,top+5,row==selected?0xffffa484:0xffe6ebf7);
        }
        g.text(font,drafts?"Enter to save or open chat   ·   Del to clear":rows.size()+" results",x,y+43+n*18,0xffa0a9ba);
    }
    @Override public boolean mouseScrolled(double x,double y,double h,double v) { selected += v<0?1:-1; return true; }
    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (Math.abs(e.x()-width/2.0) <= Math.min(350,width-32)/2.0 && e.y()>=70 && e.y()<70+limit()*18) {
            selected=offset+(int)(e.y()-70)/18;
            if (twice && drafts) submit();
            return true;
        }
        return false;
    }
    private void submit() {
        if (selected<0 || selected>=rows.size()) return;
        if (!input.isBlank()) { core().setOption("draft."+selected,input); input=""; }
        else if (!rows.get(selected).isBlank()) minecraft.gui.setScreen(new ChatScreen(rows.get(selected),false));
    }
    @Override public boolean keyPressed(KeyEvent e) {
        int k=e.key();
        if (k==InputConstants.KEY_DOWN) selected++;
        else if (k==InputConstants.KEY_UP) selected--;
        else if (k==InputConstants.KEY_BACKSPACE && !input.isEmpty()) input=input.substring(0,input.offsetByCodePoints(input.length(),-1));
        else if (drafts && k==InputConstants.KEY_DELETE && selected>=0 && selected<8) core().setOption("draft."+selected,null);
        else if (drafts && k==InputConstants.KEY_RETURN) submit();
        else return super.keyPressed(e);
        return true;
    }
    @Override public boolean charTyped(net.minecraft.client.input.CharacterEvent e) {
        if (input.length()<254 && !Character.isISOControl(e.codepoint())) input+=Character.toString(e.codepoint());
        return true;
    }
    @Override public void removed() { Compat.stopText(this); }
    @Override public boolean isPauseScreen() { return false; }
}
