package app.cairn.client.modern;

import static app.cairn.client.CairnClient.Module.*;
import static app.cairn.client.CairnClient.Setting.*;
import static app.cairn.client.modern.Extras.*;
import app.cairn.client.modern.mixin.ProjectionAccess;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.Identifier;
import java.util.Locale;

public final class Filters {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("cairn","grade");
    private PostChain chain;
    private long previous=-1;
    private Object world;

    public void apply(RenderTarget target, GraphicsResourceAllocator pool) {
        Minecraft mc=Minecraft.getInstance();
        if (world!=mc.level) { close(); world=mc.level; }
        boolean color=active(COLOR_FILTER);
        int blur=active(MOTION_BLUR)?get(MOTION_BLUR,BLUR):0;
        if (mc.level==null || !color && blur==0) { if (chain!=null) close(); return; }
        int sat=color?get(COLOR_FILTER,SAT):100, bright=color?get(COLOR_FILTER,BRIGHT):100;
        int contrast=color?get(COLOR_FILTER,CONTRAST):100, hue=color?get(COLOR_FILTER,HUE):0;
        long key=(((sat*201L+bright)*201+contrast)*361+hue+180)*100+blur;
        if (key!=previous) {
            close();
            previous=key;
            try {
                String config=String.format(Locale.ROOT,Compat.filterConfig(CONFIG),sat/100f,bright/100f,contrast/100f,(float)hue,blur/100f);
                var parsed=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString(config)).getOrThrow();
                ProjectionAccess matrices=(ProjectionAccess)mc.getShaderManager();
                chain=PostChain.load(parsed,mc.getTextureManager(),LevelTargetBundle.MAIN_TARGETS,ID,matrices.cairn$projection(),matrices.cairn$buffer());
            } catch(Exception error) { failed(error); }
        }
        if (chain!=null) try { chain.process(target,pool); }
        catch(RuntimeException error) { chain.close(); chain=null; failed(error); }
    }
    private void failed(Exception e) {
        System.err.println("Cairn world filters: "+e);
        message("World filters unavailable on this renderer");
    }
    public void close() {
        if (chain!=null) chain.close();
        chain=null; previous=-1;
    }
    private static final String CONFIG="""
        {"targets":{"frame":{},"history":{"persistent":true}},"passes":[
          {"vertex_shader":"minecraft:core/screentriangle","fragment_shader":"cairn:post/grade",
           "inputs":[{"sampler_name":"In","target":"minecraft:main"},{"sampler_name":"History","target":"history"}],
           "output":"frame","uniforms":{"ColorSettings":[{"name":"Curve","type":"vec4","value":[%f,%f,%f,%f]},
             {"name":"Persistence","type":"float","value":%f}]}},
          {"vertex_shader":"minecraft:core/screentriangle","fragment_shader":"minecraft:post/blit",
           "inputs":[{"sampler_name":"In","target":"frame"}],"output":"history",
           "uniforms":{"BlitConfig":[{"name":"ColorModulate","type":"vec4","value":[1,1,1,1]}]}},
          {"vertex_shader":"minecraft:core/screentriangle","fragment_shader":"minecraft:post/blit",
           "inputs":[{"sampler_name":"In","target":"history"}],"output":"minecraft:main",
           "uniforms":{"BlitConfig":[{"name":"ColorModulate","type":"vec4","value":[1,1,1,1]}]}}
        ]}
        """;
}
