package net.github.claraworlddom.serilis.client.lod;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

/**
 * Render pipelines for distant terrain: packed vertices (four uints, see
 * {@link net.github.claraworlddom.serilis.common.world.lod.LodMesh}) plus a per-tile instance (origin and scale), drawn
 * as quads with indirect multi-draws; one opaque pipeline, one blended for water.
 */
public final class LodPipelines {
    /** Per vertex: the packed vertex. */
    public static final VertexFormat VERTEX = VertexFormat.builder(0).addAttribute("Packed", GpuFormat.RGBA32_UINT).build();
    /**
     * Per tile (instance): the tile's border corner in blocks (y unused); block size per mesh unit, and its cross-fade:
     * 0 none, +d fading out by distance d (the last blocky level), -d fading in by d (the smooth tile over it).
     */
    public static final VertexFormat INSTANCE = VertexFormat.builder(1)
            .addAttribute("TileOrigin", GpuFormat.RGB32_SINT)
            .addAttribute("TileScale", GpuFormat.RG32_FLOAT)
            .build();
    public static final int INSTANCE_BYTES = 20;

    private static final BindGroupLayout LOD = BindGroupLayout.builder()
            .withUniform("LodUniform", UniformType.UNIFORM_BUFFER)
            .withUniform("LodMask", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("NativeDepth", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("LodMaterials", UniformType.TEXEL_BUFFER, GpuFormat.RGBA32_UINT)
            .build();

    private static final RenderPipeline.Snippet SNIPPET = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.FOG)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER2)
            .withBindGroupLayout(LOD)
            .withVertexBinding(0, VERTEX)
            .withVertexBinding(1, INSTANCE)
            .withVertexShader(id("core/lod"))
            .withFragmentShader(id("core/lod"))
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .buildSnippet();

    public static final RenderPipeline OPAQUE = RenderPipeline.builder(SNIPPET)
            .withLocation(id("pipeline/lod_opaque"))
            .withDepthStencilState(DepthStencilState.DEFAULT)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    public static final RenderPipeline WATER = RenderPipeline.builder(SNIPPET)
            .withLocation(id("pipeline/lod_water"))
            .withShaderDefine("WATER")
            .withShaderDefine("WATER_SURFACE_OFFSET",(float)(8.0 / 9.0 - 0.75))
            .withCull(false)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .build();

    private LodPipelines() {
    }

    public static void register(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(OPAQUE);
        event.registerPipeline(WATER);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Serilis.MODID, path);
    }
}
