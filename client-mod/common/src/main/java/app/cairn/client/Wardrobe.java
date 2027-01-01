package app.cairn.client;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.nio.ByteBuffer;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

public final class Wardrobe {
    public static final String[] SLOTS = {"capes","wings","hats","face","back","pets","auras","arm","boots","shields"};
    public static final class Piece {
        public final String id, name, slot;
        public volatile float[] mesh;
        private volatile int frames;
        private volatile boolean loading, failed;
        private final int[] ends;
        Piece(String id, String name, List<Object> durations) {
            this.id=id;
            this.name=name;
            slot=id.split("/")[0];
            ends=new int[durations.size()];
            int sum=0;
            for(int i=0;i<ends.length;i++) {
                sum+=Math.max(10,Math.min(60000,Json.integer(durations.get(i),100)));
                ends[i]=sum;
            }
        }
        int frameAt(long millis) {
            if (ends.length==0) return Cosmetics.frame(millis,frames,100);
            int position=(int)(millis%ends[ends.length-1]);
            for(int i=0;i<ends.length;i++) if(position<ends[i]) return i;
            return 0;
        }
        public boolean failed() { return failed; }
    }
    private final CairnClient client;
    private final Path root;
    private final Consumer<Runnable> worker;
    private final Map<String,byte[]> textures;
    private final Map<String,Piece> items = new LinkedHashMap<>();
    private final Map<String,Piece> equipped = new ConcurrentHashMap<>();
    public final List<Piece> catalog;
    Wardrobe(CairnClient client, Path root, Consumer<Runnable> worker, Map<String,byte[]> textures) {
        this.client=client; this.root=root; this.worker=worker; this.textures=textures;
        if (Files.isRegularFile(root.resolve("catalog.json"))) try {
            for (Object raw: Json.list(read("catalog.json"))) {
                Map<String,Object> item=Json.object(raw);
                String id=Json.string(item.get("id"),"");
                if (!id.matches("[a-z]+/[a-z0-9_-]{1,80}") || !Arrays.asList(SLOTS).contains(id.split("/")[0])) continue;
                List<Object> durations=Json.list(item.get("durations"));
                if (durations.size()<=32) items.put(id,new Piece(id,Json.string(item.get("name"),id),durations));
            }
        } catch (IOException | RuntimeException e) { System.err.println("[Cairn] Local cosmetics: "+e); }
        catalog=Collections.unmodifiableList(new ArrayList<>(items.values()));
        for (String slot:SLOTS) {
            Piece item=items.get(client.option("wardrobe."+slot,""));
            if (item!=null && slot.equals(item.slot)) { equipped.put(slot,item); texture(item); }
        }
    }
    private Object read(String name) throws IOException {
        try (InputStream in=Files.newInputStream(root.resolve(name))) {
            return Json.parse(new String(Cosmetics.readAll(in, 2<<20),StandardCharsets.UTF_8));
        }
    }
    public Piece selected(String slot) { return equipped.get(slot); }
    public Collection<Piece> worn() { return equipped.values(); }
    void toggle(Piece item) {
        if (selected(item.slot)==item) equipped.remove(item.slot);
        else { equipped.put(item.slot,item); texture(item); }
        client.setOption("wardrobe."+item.slot,selected(item.slot)==null?null:item.id);
    }
    public String texture(Piece item) {
        if (item==null || item.failed) return null;
        if (item.frames==0) {
            if (!item.loading) { item.loading=true; worker.accept(()->load(item)); }
            return null;
        }
        int frame=client.cosmetics.setting("animate",true)?item.frameAt(System.currentTimeMillis()):0;
        return "local/"+item.id+"/"+frame;
    }
    private void load(Piece item) {
        try (InputStream in=Files.newInputStream(root.resolve(item.id+".png"))) {
            byte[] png=Cosmetics.readAll(in, 8<<20);
            ByteBuffer header=ByteBuffer.wrap(png);
            if (png.length<24 || header.getLong()!=0x89504e470d0a1a0aL || header.getInt(12)!=0x49484452) throw new IOException("Invalid PNG");
            int width=header.getInt(16),height=header.getInt(20);
            if (width<=0 || height<=0 || width>4096 || height>16384 || (long)width*height>4194304) throw new IOException("Texture too large");
            String prefix="local/"+item.id+"/";
            if ("capes".equals(item.slot)) {
                List<byte[]> frames=Cosmetics.split(png,32);
                if(item.ends.length!=0 && item.ends.length!=frames.size()) throw new IOException("Invalid cape timing");
                for(int i=0;i<frames.size();i++) textures.put(prefix+i,frames.get(i));
                item.frames=frames.size();
            } else {
                List<Object> numbers=Json.list(read(item.id+".json"));
                if (numbers.isEmpty() || numbers.size()%20!=0 || numbers.size()>120000) throw new IOException("Invalid mesh");
                float[] mesh=new float[numbers.size()];
                for(int i=0;i<mesh.length;i++) {
                    mesh[i]=((Number)numbers.get(i)).floatValue();
                    if (!Float.isFinite(mesh[i]) || Math.abs(mesh[i])>1024) throw new IOException("Invalid vertex");
                }
                int count=Math.max(1,item.ends.length);
                if (height%count!=0) throw new IOException("Invalid animation strip");
                if (count==1) textures.put(prefix+"0",png);
                else {
                    BufferedImage strip=ImageIO.read(new ByteArrayInputStream(png));
                    int frameHeight=height/count;
                    for(int i=0;i<count;i++) {
                        ByteArrayOutputStream out=new ByteArrayOutputStream();
                        ImageIO.write(strip.getSubimage(0,i*frameHeight,width,frameHeight),"png",out);
                        textures.put(prefix+i,out.toByteArray());
                    }
                }
                item.frames=count;
                item.mesh=mesh;
            }
        } catch(IOException | RuntimeException e) { item.failed=true; System.err.println("[Cairn] "+item.id+" "+e); }
    }
}
