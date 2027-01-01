package app.cairn.client.modern;

import static app.cairn.client.CairnClient.Module.SCREENSHOT;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import java.io.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

public final class Shots {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("cairn","screenshot");
    private static long until;
    private static volatile long hideUntil;
    private static float aspect;
    static void death(Minecraft mc) {
        if (on(SCREENSHOT,NO_DEATH_PREVIEW)) hideUntil=System.nanoTime()+2_000_000_000L;
        net.minecraft.client.Screenshot.grab(mc,false);
    }
    public static void saved(File file) {
        boolean preview=on(SCREENSHOT,PREVIEW) && System.nanoTime()>hideUntil;
        if (!preview && !on(SCREENSHOT,JPEG)) return;
        try {
            BufferedImage src=ImageIO.read(file);
            if (src==null) return;
            if (on(SCREENSHOT,JPEG)) {
                BufferedImage jpg=on(SCREENSHOT,CUSTOM_SHOT)?resize(src,get(SCREENSHOT,SHOT_WIDTH),get(SCREENSHOT,SHOT_HEIGHT)):resize(src,src.getWidth(),src.getHeight());
                File out=new File(file.getParentFile(), file.getName().replaceFirst("(?i)\\.png$","")+".jpg");
                if (out.createNewFile()) ImageIO.write(jpg,"jpg",out);
            }
            if (!preview) return;
            float ratio=(float)src.getHeight()/src.getWidth();
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            ImageIO.write(resize(src,480,Math.max(1,Math.round(480*ratio))),"png",data);
            Minecraft.getInstance().execute(()->{
                try {
                    Compat.register(ID,data.toByteArray());
                    until=System.nanoTime()/1_000_000+get(SCREENSHOT,DURATION);
                    aspect=ratio;
                } catch(IOException e) { message("Screenshot preview failed"); }
            });
        } catch(IOException e) { message("Could not process screenshot"); }
    }
    private static BufferedImage resize(BufferedImage src,int w,int h) {
        var dest=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        var g=dest.createGraphics();
        try { g.drawImage(src,0,0,w,h,null); } finally { g.dispose(); }
        return dest;
    }
    static void draw(GuiGraphicsExtractor g) {
        long left=until-System.nanoTime()/1_000_000;
        if (until==0 || left<=0 || !on(SCREENSHOT,PREVIEW)) return;
        int w=Math.min(get(SCREENSHOT,SHOT_SCALE),Math.min(g.guiWidth()-16,(int)((g.guiHeight()-16)/aspect)));
        int h=Math.round(w*aspect), b=get(SCREENSHOT,BORDER_SIZE);
        int x=Math.min(g.guiWidth()-w-b,get(SCREENSHOT,MARGIN_X)), y=Math.min(g.guiHeight()-h-b,get(SCREENSHOT,MARGIN_Y));
        y-=Math.round((h+y+b)*Math.max(0,1-left/(float)Math.max(1,get(SCREENSHOT,ANIMATION))));
        if (!on(SCREENSHOT,TOP)) y=g.guiHeight()-h-y;
        if (!on(SCREENSHOT,LEFT)) x=g.guiWidth()-w-x;
        g.fill(x-b,y-b,x+w+b,y+h+b,get(SCREENSHOT,ACCENT_COLOR));
        g.blit(ID,x,y,x+w,y+h,0f,1f,0f,1f);
    }
}
