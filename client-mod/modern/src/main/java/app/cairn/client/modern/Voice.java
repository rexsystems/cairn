package app.cairn.client.modern;

import static app.cairn.client.CairnClient.Module.VOICE;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.CairnFabric.core;
import static app.cairn.client.modern.Extras.*;
import app.cairn.client.CairnClient.Bind;
import net.minecraft.client.Minecraft;
import java.net.URI;
import java.net.http.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import javax.sound.sampled.*;

final class Voice implements WebSocket.Listener {
    private static final AudioFormat FORMAT = new AudioFormat(16000,16,1,true,false);
    private static Voice current;
    private static volatile long retry;
    private final String token;
    private static Mixer.Info[] inputs, outputs;
    private final int inputDevice=get(VOICE,INPUT_DEVICE),outputDevice=get(VOICE,OUTPUT_DEVICE);
    private volatile Map<String,Float> recipients=Map.of();
    private static Mixer.Info[] devices(Class<?> type, app.cairn.client.CairnClient.Setting setting) {
        List<String> names=new ArrayList<>();
        names.add("System default");
        List<Mixer.Info> devices=new ArrayList<>();
        for (Mixer.Info info:AudioSystem.getMixerInfo()) {
            if (AudioSystem.getMixer(info).isLineSupported(new DataLine.Info(type,FORMAT))) {
                names.add(info.getName());
                devices.add(info);
            }
        }
        core().choices.put(setting,names);
        return devices.toArray(Mixer.Info[]::new);
    }
    static void listDevices() {
        if (inputs!=null) return;
        inputs=devices(TargetDataLine.class,INPUT_DEVICE);
        outputs=devices(SourceDataLine.class,OUTPUT_DEVICE);
    }
    static boolean live() { return current!=null && current.running && current.talking; }
    private volatile boolean running=true, talking, test;
    private volatile Map<String,Float> peers=Map.of();
    private final BlockingQueue<byte[]> queue=new ArrayBlockingQueue<>(8);
    private volatile WebSocket socket;
    private final ByteBuffer packet=ByteBuffer.allocate(1312);

    private Voice(String token) { this.token=token; }
    static void tick(Minecraft mc) {
        if (active(VOICE) || core().showing(VOICE)) listDevices();
        String token=core().cosmetics.token();
        boolean test=on(VOICE,MIC_TEST);
        boolean enabled=active(VOICE) && mc.player!=null && (test || token!=null);
        if (current!=null && (!enabled || !Objects.equals(token,current.token) || current.test!=test || current.inputDevice!=get(VOICE,INPUT_DEVICE) || current.outputDevice!=get(VOICE,OUTPUT_DEVICE) || !current.running)) {
            current.running=false;
            if (current.socket!=null) current.socket.abort();
            current=null;
        }
        if (!enabled) return;
        if (current==null) {
            if (System.nanoTime()<retry) return;
            current=new Voice(token);
            current.test=test;
            Thread.ofVirtual().start(current::connect);
        }
        var peers=new HashMap<String,Float>();
        var recipients=new HashMap<String,Float>();
        boolean party=CairnFabric.key(core().keyCode(Bind.PARTY));
        int range=get(VOICE,MAX_RANGE),fade=get(VOICE,FADE);
        for (var friend:core().friends.friends()) {
            String id=friend.uuid.replace("-","");
            if (id.length()!=32) continue;
            if (party && recipients.size()<6 && friend.online()) recipients.put(id,1f);
            if (on(VOICE,FRIEND_AUDIO)) peers.put(id,1f);
            var player=mc.level.getPlayerByUUID(UUID.fromString(id.substring(0,8)+"-"+id.substring(8,12)+"-"+id.substring(12,16)+"-"+id.substring(16,20)+"-"+id.substring(20)));
            if (player==null) continue;
            float d=player.distanceTo(mc.player);
            if (d<range) {
                peers.put(id,Math.min(1f,(range-d)/fade));
                if (!party && recipients.size()<6) recipients.put(id,1f);
            }
        }
        current.peers=peers;
        current.recipients=recipients;
        boolean pressed=CairnFabric.key(core().keyCode(Bind.PTT));
        current.talking=mc.isWindowActive() && mc.gui.screen()==null && (test ? pressed : (party || pressed || on(VOICE,VOICE_ACTIVATION)) && !recipients.isEmpty());
    }
    private void connect() {
        try {
            if (!test) {
                URI uri=URI.create(core().cosmetics.server().replaceFirst("^http","ws")+"/v1/voice");
                if (!uri.getScheme().equals("wss") && !Set.of("localhost","127.0.0.1","[::1]").contains(uri.getHost())) throw new IllegalStateException();
                try (HttpClient http=HttpClient.newHttpClient()) {
                    socket=http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(6)).header("Authorization","Bearer "+token).buildAsync(uri,this).join();
                    try { if (running) runAudio(); } finally { socket.abort(); }
                }
            } else runAudio();
        } catch(Exception e) {
            if (running) message("Voice unavailable. Check your audio devices and Cairn server.");
            retry=System.nanoTime()+30_000_000_000L;
        } finally {
            running=false;
            if (socket!=null) socket.abort();
        }
    }
    private void runAudio() throws Exception {
        Thread.ofVirtual().start(this::play);
        while (running) {
            if (!talking) { Thread.sleep(25); continue; }
            try (TargetDataLine mic=inputDevice>0 && inputDevice<=inputs.length ? AudioSystem.getTargetDataLine(FORMAT,inputs[inputDevice-1]) : AudioSystem.getTargetDataLine(FORMAT)) {
                mic.open(FORMAT,5120); mic.start();
                byte[] audio=new byte[1280];
                while (running && talking) {
                    if (mic.read(audio,0,audio.length)!=audio.length || !talking || !running) continue;
                    if (gain(audio,get(VOICE,MIC_GAIN)/100f)<get(VOICE,THRESHOLD)*327 && on(VOICE,VOICE_ACTIVATION) && !test) continue;
                    if (test) queue.offer(audio.clone());
                    else for (String id:recipients.keySet()) {
                        if (!running || !talking) break;
                        var frame=ByteBuffer.allocate(1312).put(id.getBytes(StandardCharsets.US_ASCII)).put(audio).flip();
                        socket.sendBinary(frame,true).orTimeout(1,TimeUnit.SECONDS).join();
                    }
                }
            }
        }
    }
    private static int gain(byte[] data,float multiplier) {
        int peak=0;
        var samples=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        for (int i=0;i<samples.limit();i++) {
            int value=Math.clamp(Math.round(samples.get(i)*multiplier),-32768,32767);
            samples.put(i,(short)value); peak=Math.max(peak,Math.abs(value));
        }
        return peak;
    }
    private void play() {
        try (SourceDataLine speaker=outputDevice>0 && outputDevice<=outputs.length ? AudioSystem.getSourceDataLine(FORMAT,outputs[outputDevice-1]) : AudioSystem.getSourceDataLine(FORMAT)) {
            speaker.open(FORMAT,5120); speaker.start();
            while (running) {
                byte[] audio=queue.poll(200,TimeUnit.MILLISECONDS);
                if (audio!=null && (test || on(VOICE,RECEIVE))) {
                    int peak=gain(audio,get(VOICE,OUTPUT_GAIN)/100f);
                    float limit=get(VOICE,MAX_VOLUME)*327f;
                    if (peak>limit) gain(audio,limit/peak);
                    speaker.write(audio,0,audio.length);
                }
            }
        } catch(Exception e) { message("Voice output unavailable"); running=false; }
    }
    @Override public CompletionStage<?> onBinary(WebSocket ws,ByteBuffer data,boolean last) {
        if (data.remaining()>packet.remaining()) { ws.abort(); running=false; return null; }
        packet.put(data);
        if (last) {
            if (packet.position()==1312) {
                String id=new String(packet.array(),0,32,StandardCharsets.US_ASCII);
                Float volume=peers.get(id);
                if (volume!=null) {
                    byte[] audio=Arrays.copyOfRange(packet.array(),32,1312);
                    gain(audio,volume); queue.offer(audio);
                }
            }
            packet.clear();
        }
        ws.request(1); return null;
    }
    @Override public CompletionStage<?> onClose(WebSocket ws,int status,String reason) { running=false; return null; }
    @Override public void onError(WebSocket ws,Throwable e) { running=false; }
}
