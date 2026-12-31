package app.cairn.client;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.nio.ByteBuffer;

public final class Wardrobe {
    public static final String[] SLOTS = {"capes","wings","hats","face","back","pets","auras","arm","boots","shields"};
    public static final class Piece {
        public final String id, name, slot;
        public volatile float[] mesh;
        private volatile int frames;
        private volatile boolean loading, failed;
        Piece(String id, String name) { this.id=id; this.name=name; slot=id.split("/")[0]; }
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
                items.put(id,new Piece(id,Json.string(item.get("name"),id)));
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
        int frame=client.cosmetics.setting("animate",true)?Cosmetics.frame(System.currentTimeMillis(),item.frames,100):0;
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
                textures.put(prefix+"0",png);
                item.mesh=mesh;
                item.frames=1;
            }
        } catch(IOException | RuntimeException e) { item.failed=true; System.err.println("[Cairn] "+item.id+" "+e); }
    }
}
