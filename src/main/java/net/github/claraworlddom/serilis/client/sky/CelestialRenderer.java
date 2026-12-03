package net.github.claraworlddom.serilis.client.sky;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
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
import net.github.claraworlddom.serilis.common.sky.Sky;
import net.github.claraworlddom.serilis.common.sky.StarCatalog;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * Draws the real sky in place of vanilla's sun, moon and stars, inside vanilla's sky pass (after the sky colour and
 * the sunrise glow, which follow the real sun through {@code SkyClock}):
 * <ul>
 *     <li><b>The galaxy</b>: a dome whose fragment shader works out, for each direction, the Milky Way (a band along the
 *     galactic plane, brightest towards the centre in Sagittarius, cut by the Great Rift's dust and the Coalsack, mottled
 *     by star clouds), the Magellanic Clouds, Andromeda and the brightest nebulae (Orion, Carina, the Lagoon), faint and
 *     nearly colourless as the eye sees them. Washed out by moonlight and the horizon's haze.</li>
 *     <li><b>The stars</b>: one instanced draw of point sprites, sized and bright by magnitude, coloured by temperature,
 *     dimmed and twinkling near the horizon.</li>
 *     <li><b>The sun</b>: a limb-darkened disc with a glow, reddened near the horizon.</li>
 *     <li><b>The moon</b>: a sphere lit by the sun's real direction (its phase and terminator), with a surface drawn
 *     from the world's seed (maria, craters), earthshine on its dark side, reddened in the planet's umbra during a lunar
 *     eclipse; it covers the sun during a solar eclipse.</li>
 * </ul>
 * Everything turns with one matrix (equatorial to the camera's world), so the cost is a few draws a frame.
 */
public final class CelestialRenderer {
    static final VertexFormat CORNER = VertexFormat.builder(0).addAttribute("Corner", GpuFormat.RG32_FLOAT).build();
    static final VertexFormat DOME = VertexFormat.builder(0).addAttribute("Position", GpuFormat.RGB32_FLOAT).build();
    static final VertexFormat STAR = VertexFormat.builder(1).addAttribute("StarDir", GpuFormat.RGB32_FLOAT).addAttribute("StarSize", GpuFormat.R32_FLOAT)
            .addAttribute("StarColour", GpuFormat.RGBA8_UNORM).build();
    static final int STAR_BYTES = 20, UNIFORM_BYTES = 208;
    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder().withUniform("SerilisSky", UniformType.UNIFORM_BUFFER).build();
    private static final DepthStencilState NO_DEPTH = new DepthStencilState(CompareOp.ALWAYS_PASS, false);

    /** Debug: flat colours instead of the sky's shading (-Dserilis.skyDebug), to check what is drawn where. */
    private static final boolean DEBUG = System.getProperty("serilis.skyDebug") != null;

    private static RenderPipeline.Builder base(String name) {
        RenderPipeline.Builder b = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET);
        if (DEBUG) b = b.withShaderDefine("SKY_DEBUG");
        return b
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(LAYOUT)
                .withLocation(Identifier.fromNamespaceAndPath(Serilis.MODID, "pipeline/" + name))
                .withDepthStencilState(NO_DEPTH)
                // (seen from inside the dome, and billboards wound either way: no face culling)
                .withCull(false)
                .withPrimitiveTopology(PrimitiveTopology.QUADS);
    }

    public static final RenderPipeline GALAXY = base("sky_galaxy").withVertexBinding(0, DOME)
            .withVertexShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/sky_galaxy"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/sky_galaxy"))
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();
    public static final RenderPipeline STARS = base("sky_stars").withVertexBinding(0, CORNER).withVertexBinding(1, STAR)
            .withVertexShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/sky_stars"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/sky_stars"))
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();
    public static final RenderPipeline SUN = base("sky_sun").withVertexBinding(0, CORNER).withShaderDefine("SUN")
            .withVertexShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/sky_body"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/sky_body"))
            .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE)).build();
    public static final RenderPipeline MOON = base("sky_moon").withVertexBinding(0, CORNER).withShaderDefine("MOON")
            .withVertexShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/sky_body"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/sky_body"))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).build();

    private static @Nullable GpuBuffer corners, dome, stars, uniforms;
    private static int starCount;
    private static boolean starsStale = true;
    private static boolean prepared;

    private CelestialRenderer() {
    }

    public static void register(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(GALAXY);
        event.registerPipeline(STARS);
        event.registerPipeline(SUN);
        event.registerPipeline(MOON);
    }

    /** The stars are rebuilt (another world, another epoch). */
    static void invalidateStars() {
        starsStale = true;
    }

    /** Before the sky pass: uploads this frame's uniforms and bodies (and the stars, when they change). */
    public static void prepare() {
        prepared = false;
        Sky.State s = ClientSky.state();
        if (s == null) return;
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        if (corners == null) corners = upload(encoder, "Serilis sky corners", new float[]{-1, -1, 1, -1, 1, 1, -1, 1});
        if (dome == null) dome = upload(encoder, "Serilis sky dome", domeVertices());
        if (starsStale || stars == null) uploadStars(encoder);
        Sky.Params p = ClientSky.params();
        // equatorial (catalogue, J2000) to the camera's world: precession to the epoch, then the observer's frame
        double[] eqToLocal = Sky.multiply(s.equatorialToLocal(), Sky.precession(p.epochYears(), p.axialTilt()));
        double[] worldToGalactic = Sky.multiply(StarCatalog.Galaxy.equatorialToGalactic(), Sky.transpose(eqToLocal));
        ByteBuffer u = MemoryUtil.memAlloc(UNIFORM_BYTES);
        try {
            putMat3(u, eqToLocal);
            putMat3(u, worldToGalactic);
            double[] sun = s.sun(), moon = s.moon();
            u.putFloat((float) sun[0]).putFloat((float) sun[1]).putFloat((float) sun[2]).putFloat((float) s.sunRadius());
            u.putFloat((float) moon[0]).putFloat((float) moon[1]).putFloat((float) moon[2]).putFloat((float) s.moonRadius());
            // the moon drawn with its celestial north up (it turns with latitude and through the night, as the real one)
            double[] north = {eqToLocal[2], eqToLocal[5], eqToLocal[8]};
            double d = north[0] * moon[0] + north[1] * moon[1] + north[2] * moon[2];
            double[] up = {north[0] - d * moon[0], north[1] - d * moon[1], north[2] - d * moon[2]};
            double len = Math.max(1e-9, Math.sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2]));
            u.putFloat((float) (up[0] / len)).putFloat((float) (up[1] / len)).putFloat((float) (up[2] / len))
                    .putFloat((float) ((p.seed() >>> 40) % 1000 / 1000.0));
            float daylight = (float) Math.clamp((sun[1] + 0.1) / 0.25, 0, 1) * (float) s.sunVisible();
            u.putFloat(0).putFloat(1).putFloat((float) s.umbra()).putFloat((float) s.penumbra()); // star visibility and rain: per draw
            float moonUp = (float) Math.clamp(moon[1] * 5 + 0.2, 0, 1);
            u.putFloat((float) s.moonIllumination() * moonUp).putFloat(p.epochYears() < StarCatalog.CONSTELLATION_YEARS ? 1 : 0).putFloat(daylight)
                    .putFloat((float) s.moonIllumination());
            u.flip();
            uniforms = ensure(uniforms, "Serilis sky uniforms", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UNIFORM_BYTES);
            encoder.writeToBuffer(uniforms.slice(0, UNIFORM_BYTES), u);
        } finally {
            MemoryUtil.memFree(u);
        }
        prepared = true;
    }

    /** What the last frame drew with (for checks). */
    private static float lastStarBrightness, lastRainBrightness;

    public static String lastFrame() {
        return String.format(java.util.Locale.ROOT, "prepared %s, stars %d, star brightness %.3f, rain brightness %.3f; pipelines %s %s %s %s", prepared, starCount,
                lastStarBrightness, lastRainBrightness, state(GALAXY), state(STARS), state(SUN), state(MOON));
    }

    /** In vanilla's sky pass, in place of its sun, moon and stars. */
    public static void render(RenderPass pass, float starBrightness, float rainBrightness) {
        lastStarBrightness = starBrightness;
        lastRainBrightness = rainBrightness;
        if (!prepared || uniforms == null || stars == null) return;
        // vanilla's star brightness (0 by day .. 0.5 at night) as visibility 0..1, and the rain
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy(),
                new Vector4f(Math.clamp(starBrightness * 2, 0, 1), rainBrightness, 0, 0));
        var quadIndices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        GpuBuffer six = quadIndices.getBuffer(6);
        if (starBrightness > 0.001f) {
            pass.pushDebugGroup(() -> "Serilis galaxy");
            bind(pass, GALAXY, transforms);
            pass.setVertexBuffer(0, dome.slice());
            GpuBuffer domeIndices = quadIndices.getBuffer(36);
            pass.setIndexBuffer(domeIndices, quadIndices.type());
            pass.drawIndexed(36, 1, 0, 0, 0);
            pass.popDebugGroup();
            pass.pushDebugGroup(() -> "Serilis stars");
            bind(pass, STARS, transforms);
            pass.setVertexBuffer(0, corners.slice());
            pass.setVertexBuffer(1, stars.slice());
            pass.setIndexBuffer(six, quadIndices.type());
            pass.drawIndexed(6, starCount, 0, 0, 0);
            pass.popDebugGroup();
        }
        pass.pushDebugGroup(() -> "Serilis sun");
        bind(pass, SUN, transforms);
        pass.setVertexBuffer(0, corners.slice());
        pass.setIndexBuffer(six, quadIndices.type());
        pass.drawIndexed(6, 1, 0, 0, 0);
        pass.popDebugGroup();
        pass.pushDebugGroup(() -> "Serilis moon");
        bind(pass, MOON, transforms);
        pass.setVertexBuffer(0, corners.slice());
        pass.setIndexBuffer(six, quadIndices.type());
        pass.drawIndexed(6, 1, 0, 0, 0);
        pass.popDebugGroup();
    }

    private static String state(RenderPipeline pipeline) {
        var compiled = RenderSystem.getCompiledPipelineNullable(pipeline);
        return compiled == null ? "missing" : compiled.getClass().getSimpleName() + (compiled.isClosed() ? "(closed)" : "");
    }

    private static void bind(RenderPass pass, RenderPipeline pipeline, GpuBufferSlice transforms) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", transforms);
        pass.setUniform("SerilisSky", uniforms);
    }

    private static void uploadStars(CommandEncoder encoder) {
        Sky.Params p = ClientSky.params();
        List<StarCatalog.Star> list = StarCatalog.stars(p.seed(), p.epochYears());
        ByteBuffer b = MemoryUtil.memAlloc(list.size() * STAR_BYTES);
        try {
            for (StarCatalog.Star s : list) {
                // flux against a first-magnitude star; drawn a pixel or two across (a point: the eye can't resolve
                // stars), a little larger for the brightest, with brightness carrying the rest
                double flux = Math.pow(10, -0.4 * (s.magnitude() - 1));
                float size = (float) Math.clamp(1.1 + 1.6 * Math.pow(flux, 0.3), 1.1, 4.5); // pixels (radius)
                float brightness = (float) Math.clamp(0.1 + 0.9 * Math.pow(flux, 0.5), 0, 1);
                b.putFloat((float) s.x()).putFloat((float) s.y()).putFloat((float) s.z()).putFloat(size);
                b.put((byte) Math.round(s.r() * 255)).put((byte) Math.round(s.g() * 255)).put((byte) Math.round(s.b() * 255))
                        .put((byte) Math.round(brightness * 255));
            }
            b.flip();
            stars = ensure(stars, "Serilis stars", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, (long) list.size() * STAR_BYTES);
            encoder.writeToBuffer(stars.slice(0, (long) list.size() * STAR_BYTES), b);
        } finally {
            MemoryUtil.memFree(b);
        }
        starCount = list.size();
        starsStale = false;
    }

    /** A cube round the camera (6 quads): every direction of the sky. */
    private static float[] domeVertices() {
        float[][] faces = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        float[] out = new float[6 * 4 * 3];
        int k = 0;
        for (float[] n : faces) {
            float[] u = n[0] != 0 ? new float[]{0, 1, 0} : new float[]{1, 0, 0};
            float[] w = {n[1] * u[2] - n[2] * u[1], n[2] * u[0] - n[0] * u[2], n[0] * u[1] - n[1] * u[0]};
            float[][] c = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
            for (float[] q : c) for (int a = 0; a < 3; a++) out[k++] = n[a] + q[0] * u[a] + q[1] * w[a];
        }
        return out;
    }

    private static void putMat3(ByteBuffer u, double[] m) {
        // a std140 mat4, column-major, holding the row-major 3×3
        for (int col = 0; col < 4; col++) for (int row = 0; row < 4; row++) u.putFloat(col < 3 && row < 3 ? (float) m[row * 3 + col] : col == row ? 1 : 0);
    }

    private static GpuBuffer upload(CommandEncoder encoder, String label, float[] data) {
        ByteBuffer b = MemoryUtil.memAlloc(data.length * 4);
        try {
            for (float f : data) b.putFloat(f);
            b.flip();
            GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, data.length * 4L);
            encoder.writeToBuffer(buffer.slice(0, data.length * 4L), b);
            return buffer;
        } finally {
            MemoryUtil.memFree(b);
        }
    }

    private static GpuBuffer ensure(@Nullable GpuBuffer buffer, String label, int usage, long size) {
        if (buffer != null && buffer.size() >= size) return buffer;
        if (buffer != null) buffer.close();
        long capacity = Math.max(256, Long.highestOneBit(Math.max(1, size - 1)) << 1);
        return RenderSystem.getDevice().createBuffer(() -> label, usage, capacity);
    }
}
