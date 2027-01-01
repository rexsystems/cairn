package app.cairn.client.modern;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import app.cairn.client.CairnClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.*;

public final class Tooltips {
    private static final int[] DYE_RGB={0xdddedf,0xe37215,0xaa40ac,0x459acf,0xe8c121,0x76ad20,0xdb809e,0x424649,0x888d91,0x177a85,0x783caa,0x3e4797,0x805432,0x556523,0x9b3833,0x19191c};
    private static ItemStack current, previous;
    private static int offset, overflow;
    public static void begin() { previous=current; current=null; overflow=0; }
    public static void drawCurrent(GuiGraphicsExtractor g) { Compat.drawCurrent(g); }
    public static boolean scroll(double amount) {
        if (Minecraft.getInstance().gui.screen()==null || !on(TOOLTIPS,TOOL_SCROLL) || overflow==0) return false;
        offset=Math.clamp(offset+(amount<0?1:-1),0,overflow);
        return true;
    }
    public static List<Component> details(ItemStack stack,List<Component> input) {
        current=stack;
        if (previous!=stack) offset=0;
        if (!active(TOOLTIPS)) return input;
        var lines=new ArrayList<>(input);
        if (on(TOOLTIPS,RARITY)) lines.add(Component.literal(stack.getRarity().toString()).withColor(0x9ca6c8));
        if (on(TOOLTIPS,TOOL_DAMAGE) && stack.isDamageableItem() && !Minecraft.getInstance().options.advancedItemTooltips)
            lines.add(Component.literal("Durability: "+(stack.getMaxDamage()-stack.getDamageValue())+" / "+stack.getMaxDamage()));
        var dye=stack.get(DataComponents.DYED_COLOR);
        if (on(TOOLTIPS,DYE) && dye!=null) lines.add(Component.literal(String.format("#%06X",dye.rgb()&0xffffff)).withColor(dye.rgb()&0xffffff));
        var trim=stack.get(DataComponents.TRIM);
        if (on(TOOLTIPS,TRIMS) && trim!=null) lines.add(trim.pattern().value().description().copy().append(" · ").append(trim.material().value().description()));
        if (on(TOOLTIPS,ENCHANT)) {
            for (var entry:stack.getEnchantments().entrySet()) {
                int level=entry.getIntValue();
                String name=entry.getKey().value().description().getString();
                int rgb=get(TOOLTIPS,CairnClient.Setting.valueOf("ENCHANT_"+Math.clamp(level,1,5)))&0xffffff;
                for (int i=1;i<lines.size();i++) if (lines.get(i).getString().startsWith(name)) lines.set(i,Component.literal(lines.get(i).getString()).withColor(rgb));
            }
        }
        if (on(TOOLTIPS,TOOL_SCROLL)) {
            int cap=Math.max(3,(Minecraft.getInstance().getWindow().getGuiScaledHeight()-26)/10);
            overflow=Math.max(0,lines.size()-cap);
            offset=Math.min(offset,overflow);
            if (overflow>0) return lines.subList(offset,offset+cap);
        }
        return lines;
    }
    public static void draw(GuiGraphicsExtractor g,int x,int y) {
        if (current==null || current.isEmpty()) return;
        if (on(TOOLTIPS,STACK_ICON)) g.item(current,Math.min(g.guiWidth()-17,x+10),Math.max(0,y-33));
        if (on(TOOLTIPS,EQUIPMENT) && Minecraft.getInstance().player!=null) {
            var player=Minecraft.getInstance().player;
            var slot=player.getEquipmentSlotForItem(current);
            var equipped=player.getItemBySlot(slot);
            if (slot.isArmor() && !equipped.isEmpty() && equipped!=current) {
                float scale=get(TOOLTIPS,EQUIP_SCALE)/100f;
                g.pose().pushMatrix(); g.pose().translate(8,g.guiHeight()-30*scale).scale(scale,scale);
                var font=Minecraft.getInstance().font;
                String name=equipped.getHoverName().getString();
                if (equipped.isDamageableItem()) name+=" · "+(equipped.getMaxDamage()-equipped.getDamageValue())+"/"+equipped.getMaxDamage();
                g.fill(0,0,26+font.width(name),22,0xe815181e); g.item(equipped,3,3);
                g.text(font,name,22,7,0xffffffff); g.pose().popMatrix();
            }
        }
        if (!active(SHULKER) || on(SHULKER,HOLD_CONTAINER) && !CairnFabric.key(CairnFabric.core().keyCode(CairnClient.Bind.CONTAINER))) return;
        var box=current.get(DataComponents.CONTAINER);
        if (box==null) return;
        var items=net.minecraft.core.NonNullList.withSize(27,ItemStack.EMPTY);
        box.copyInto(items);
        float scale=Math.min(get(SHULKER,BOX_SCALE)/100f,Math.min((g.guiWidth()-10)/170f,(g.guiHeight()-10)/62f));
        int w=Math.round(scale*170),h=Math.round(scale*62);
        int px=Math.clamp(x-w/2,4,g.guiWidth()-w-4),py=y+h+40<g.guiHeight()?y+34:Math.max(4,y-h-40);
        g.nextStratum(); g.pose().pushMatrix(); g.pose().translate(px,py).scale(scale,scale);
        int color=get(SHULKER,BG_COLOR);
        if (on(SHULKER,BOX_TINT) && current.getItem() instanceof net.minecraft.world.item.BlockItem block && block.getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock shulker && shulker.getColor()!=null)
            color=0xff000000 | DYE_RGB[shulker.getColor().getId()]&0xffffff;
        if (on(SHULKER,BOX_BG)) g.fill(0,0,170,62,color);
        if (on(SHULKER,BORDER)) border(g,0,0,170,62,get(SHULKER,BORDER_SIZE),get(SHULKER,ACCENT_COLOR));
        for (int i=0;i<27;i++) {
            int a=5+i%9*18,b=5+i/9*18;
            if (on(SHULKER,SLOT_BACKGROUND)) g.fill(a,b,a+16,b+16,get(SHULKER,SLOT_COLOR));
            if (on(SHULKER,SLOT_EDGE)) border(g,a,b,16,16,get(SHULKER,SLOT_THICK),get(SHULKER,SLOT_LINE));
            ItemStack item=items.get(i);
            if (!item.isEmpty()) {
                g.item(item,a,b);
                g.itemDecorations(Minecraft.getInstance().font,item,a,b);
            }
        }
        g.pose().popMatrix(); g.nextStratum();
    }
    private static void border(GuiGraphicsExtractor g,int x,int y,int w,int h,int n,int color) {
        g.fill(x,y,x+w,y+n,color); g.fill(x,y+h-n,x+w,y+h,color);
        g.fill(x,y,x+n,y+h,color); g.fill(x+w-n,y,x+w,y+h,color);
    }
}
