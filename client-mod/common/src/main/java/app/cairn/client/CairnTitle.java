package app.cairn.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class CairnTitle {
    private static final class Action {
        final String label; final Runnable run; final boolean enabled;
        int x, y, w, h;
        Action(String label, Runnable run, boolean enabled) { this.label = label; this.run = run; this.enabled = enabled; }
    }
    private final List<Action> actions = new ArrayList<Action>();
    private final Map<String, Float> motion = new HashMap<String, Float>();
    private int focus = -1;
    private long openedAt, lastFrame;
    private float seconds = 1 / 60f;
    private CairnClient client;
    private Runnable classic;
    private int switchX, switchY, switchW, switchH;

    public void add(String label, Runnable run, boolean enabled) { actions.add(new Action(label, run, enabled)); }

    /** Gives the menu the player's look settings and the action that swaps to Minecraft's own main menu. */
    public void configure(CairnClient client, Runnable classicMenu) { this.client = client; this.classic = classicMenu; }

    private float anim(String key, float target, float speed) {
        Float value = motion.get(key);
        float next = value == null ? target : Ui.approach(value, target, speed, seconds);
        motion.put(key, next);
        return next;
    }

    public static void returnSwitch(CairnClient.Canvas canvas, int x, int y, int width, boolean active) {
        Ui.rounded(canvas, x, y, width, 22, 11, active ? 0xf12a2c39 : 0xe011121a);
        Ui.symbol(canvas, 25, x + 5, y + 4, 14, Ui.accent);
        if (width > 44) {
            canvas.text("Cairn menu", x + 23, y + 7, 0xfff8f6fa);
            Ui.toggle(canvas, x + width - 30, y + 5, 0, active);
        } else {
            Ui.symbol(canvas, 8, x + 23, y + 4, 14, 0xfff8f6fa);
        }
    }

    public void render(CairnClient.Canvas canvas, int width, int height, int mx, int my) {
        if (client != null) canvas = client.menuCanvas(canvas);
        long now = System.nanoTime();
        if (openedAt == 0 || now - lastFrame > 1_000_000_000L) { openedAt = now; motion.clear(); }
        seconds = lastFrame == 0 ? 1 / 60f : Math.min(.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        boolean animate = client == null || !"false".equals(client.option("ui.animations", "true"));
        float age = animate ? (now - openedAt) / 1e9f : 10;
        if (client != null) { Ui.look(client.option("ui.mode", "Dark"), client.option("ui.style", "Solid")); Ui.theme(client.option("ui.theme", "Ember")); }

        Ui.landscape(canvas,width,height);
        boolean compact=height<300 || width<420;
        int w=Math.min(246,Math.min(width-36,Math.max(212,width*37/100)));
        int x=compact ? (width-w)/2 : Math.max(26,width/12);
        if(compact) canvas.rect(0,0,width,height,0x74090913);
        int h=Math.max(21,Math.min(36,(height-102)/6));
        int gap=compact?4:7;
        int brand=compact?38:64;
        int first=Math.max(brand+6,(height-(4*h+3*gap)+brand-16)/2);
        int logoY=first-brand;
        float intro=Ui.ease(age/.32f);
        int mark=x+Math.round(10*(1-intro));
        Ui.symbol(canvas,25,mark,logoY,compact?24:36,Ui.accent);
        canvas.textScaled("Cairn",mark+(compact?30:44),logoY+1,0xffffffff,compact?2f:3f,false);
        if(!compact) canvas.text("CLIENT",mark+46,logoY+34,0xffe6bca9);
        int utility=0, play=0;
        for(int i=0;i<actions.size();i++) {
            Action action=actions.get(i);
            String label=action.label;
            boolean primary=label.equals("Singleplayer") || label.equals("Multiplayer");
            boolean exit=label.equals("Quit game");
            boolean settings=label.equals("Minecraft settings");
            int ax=x, ay, aw=w, ah=h;
            if(primary) ay=first+play++*(h+gap);
            else if(settings || exit) {
                ay=first+3*(h+gap);
                aw=exit ? w/3 : w-w/3-gap;
                if(exit) ax=x+w-aw;
            } else {
                aw=(w-2*gap)/3;
                ax=x+utility++*(aw+gap);
                ay=first+2*(h+gap);
            }
            float t=Ui.ease((age-i*.032f)/.28f);
            ax-=Math.round((1-t)*10);
            action.x=ax; action.y=ay; action.w=aw; action.h=ah;
            boolean hover=action.enabled && mx>=ax && mx<ax+aw && my>=ay && my<ay+ah;
            float lit=anim("h"+i,hover || focus==i?1:0,18);
            boolean highlight=label.equals("Singleplayer");
            int bg=highlight?Ui.mix(Ui.accent,0xffffffff,.16f*lit):Ui.mix(0xe41b1d2b,exit?0xff542938:0xff36394a,lit);
            int fg=!action.enabled?0xffa4a8ba:highlight?Ui.onAccent():0xfff8f6fa;
            if (primary) Ui.rounded(canvas, ax, ay, aw, ah, h / 2, bg);
            else if (lit > .01f) Ui.rounded(canvas, ax, ay, aw, ah, 12, Ui.alpha(bg, lit));
            int icon=highlight?9:primary?10:settings?5:exit?11:label.equals("Friends")?2:label.equals("Cosmetics")?1:0;
            if(primary) {
                Ui.symbol(canvas,icon,ax+15,ay+(ah-16)/2,16,fg);
                canvas.textScaled(label,ax+39,ay+(ah-12)/2,fg,Ui.typeSize(canvas, 1.45f),false);
                Ui.symbol(canvas,8,ax+aw-27+Math.round(lit*3),ay+(ah-14)/2,14,fg);
            } else {
                String caption=label.equals("Cairn Settings")?"Modules":settings?"Game settings":exit?"Quit":label;
                int tw=canvas.textWidth(caption);
                boolean stacked=ah>=30 && !settings && !exit;
                boolean inline=!stacked && aw>=tw+28;
                int tx=ax+(aw-tw+(inline?16:0))/2;
                if(stacked) Ui.symbol(canvas,icon,ax+(aw-16)/2,ay+2,16,0xfff6b49c);
                if(inline) Ui.symbol(canvas,icon,tx-17,ay+(ah-12)/2,12,exit?0xffffa492:0xffcbcdd9);
                canvas.text(caption,tx,ay+(stacked?ah-13:(ah-8)/2),fg);
            }
        }
        int sy=height-22;
        switchX=x;switchY=sy-4;switchW=125;switchH=20;
        if(classic!=null) {
            Ui.toggle(canvas,x,sy,0,mx>=x && mx<x+switchW && my>=switchY && my<switchY+switchH);
            canvas.text("Minecraft menu",x+30,sy+2,0xffe1e2ec);
        }
        if(!compact && client!=null && client.keysManaged()) {
            String hint=client.keyName(CairnClient.Bind.MENU)+"   /   Modules";
            canvas.text(hint,width-canvas.textWidth(hint)-18,sy+2,0xffe1e2ec);
        }
    }
    public void click(int x, int y) {
        if (classic != null && x >= switchX && x < switchX + switchW && y >= switchY && y < switchY + switchH) { classic.run(); return; }
        for (Action action : actions) if (action.enabled && x >= action.x && x < action.x + action.w && y >= action.y && y < action.y + action.h) { action.run.run(); return; }
    }
    public void key(boolean activate, boolean backwards) {
        if (activate) { if (focus >= 0 && actions.get(focus).enabled) actions.get(focus).run.run(); return; }
        for (int i = 0; i < actions.size(); i++) {
            focus = focus < 0 ? backwards ? actions.size() - 1 : 0 : Math.floorMod(focus + (backwards ? -1 : 1), actions.size());
            if (actions.get(focus).enabled) return;
        }
    }
}
