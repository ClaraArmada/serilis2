package net.github.claraworlddom.serilis.client.weather;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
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
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.client.sky.ClientSky;
import net.github.claraworlddom.serilis.common.sky.Sky;
import net.github.claraworlddom.serilis.common.world.weather.WeatherSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Draws the planetary weather's clouds: a first, simple 2.5D raymarch (see {@code clouds.fsh}). After the opaque
 * world and distant terrain (whose depth it reads from a copy, so clouds stop at mountains and are hidden behind
 * them), before water and other translucent things, one screen-filling pass blends the clouds over the scene. The
 * weather's cells round the camera go to two small textures each frame (blended between the server's steps):
 * cover, cloud base and top (heights between the lowest base and highest top round the camera), darkness (thick and
 * stormy cloud); convection, storm, rain. Cloud heights come from the weather (the lifting condensation level and the
 * cloud's depth), not from the world's build height. The detail noise drifts with the wind where the camera is.
 * Optional: {@code clouds.enabled}, {@code clouds.distance}, {@code clouds.steps} in the client config.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class SerilisClouds {
    static final int UNIFORM_BYTES = 192;
    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform("SerilisClouds", UniformType.UNIFORM_BUFFER)
            .withUniform("CloudFieldA", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("CloudFieldB", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("SceneDepth", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();
    /** Debug: flat colours (cover, convection, storm) instead of lighting (-Dserilis.cloudDebug). */
    private static final boolean DEBUG = System.getProperty("serilis.cloudDebug") != null;

    public static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(Serilis.MODID, "pipeline/clouds"))
            .withVertexShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/clouds"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/clouds"))
            .withBindGroupLayout(LAYOUT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .build();

    private static @Nullable GpuTexture fieldA, fieldB, depth;
    private static @Nullable GpuTextureView fieldAView, fieldBView, depthView;
    private static @Nullable GpuBuffer uniforms;
    private static int fieldWidth, fieldHeight;
    private static long prepareNanos;
    private static boolean drawn;

    private SerilisClouds() {
    }

    @SubscribeEvent
    public static void registerPipelines(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(PIPELINE);
    }

    /**
     * After opaque geometry (and distant terrain, organisms): closes {@code pass}, draws the clouds, and hands back a
     * resumed pass for the native translucent geometry (or {@code pass} itself when there is nothing to draw).
     */
    public static RenderPass afterOpaque(RenderPass pass, RenderTarget target, CameraRenderState camera) {
        drawn = false;
        if (!SerilisClientConfig.cloudsEnabled() || !ClientWeather.active() || RenderSystem.getCompiledPipelineNullable(PIPELINE) == null) return pass;
        long start = System.nanoTime();
        if (ClientWeather.latest() == null) return pass;
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        // uploads (texture and buffer writes) are refused while a render pass is open: close it first
        pass.close();
        if (!prepare(encoder, camera)) return resume(encoder, target);
        captureDepth(encoder, target);
        var linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (RenderPass clouds = encoder.createRenderPass(() -> "Serilis clouds", target.getColorTextureView(), Optional.empty(),
                target.getDepthTextureView(), OptionalDouble.empty())) {
            clouds.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            clouds.setUniform("SerilisClouds", uniforms);
            clouds.setUniform("CloudFieldA", fieldAView, linear);
            clouds.setUniform("CloudFieldB", fieldBView, linear);
            clouds.setUniform("SceneDepth", depthView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            clouds.draw(3, 1, 0, 0);
        }
        drawn = true;
        prepareNanos = System.nanoTime() - start;
        return resume(encoder, target);
    }

    /** A new pass for the native translucent geometry, after the one {@link #afterOpaque} closed. */
    private static RenderPass resume(CommandEncoder encoder, RenderTarget target) {
        RenderPass resumed = encoder.createRenderPass(() -> "Native transparency after clouds", target.getColorTextureView(), Optional.empty(),
                target.getDepthTextureView(), OptionalDouble.empty());
        RenderSystem.bindDefaultUniforms(resumed);
        return resumed;
    }

    private static void captureDepth(CommandEncoder encoder, RenderTarget target) {
        GpuTexture source = target.getDepthTexture();
        int width = source.getWidth(0), height = source.getHeight(0);
        if (depth == null || depth.getWidth(0) != width || depth.getHeight(0) != height || depth.getFormat() != source.getFormat()) {
            if (depthView != null) depthView.close();
            if (depth != null) depth.close();
            depth = RenderSystem.getDevice().createTexture("Serilis cloud depth", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                    source.getFormat(), width, height, 1, 1);
            depthView = RenderSystem.getDevice().createTextureView(depth);
        }
        encoder.copyTextureToTexture(source, depth, 0, 0, 0, 0, 0, width, height);
    }

    /** Uploads this frame's field and uniforms; false when there is no cloud round the camera. */
    private static boolean prepare(CommandEncoder encoder, CameraRenderState camera) {
        WeatherSnapshot s = ClientWeather.latest();
        if (s == null) return false;
        Minecraft mc = Minecraft.getInstance();
        float partial = camera.cameraEntityPartialTicks;
        double t = ClientWeather.blend(partial);
        WeatherSnapshot p = t >= 1 ? null : ClientWeather.previousSnapshot();
        int w = s.width(), h = s.height(), n = w * h;
        float[] cover = new float[n], base = new float[n], top = new float[n], dark = new float[n], convective = new float[n], storm = new float[n],
                rain = new float[n];
        double lowest = Double.MAX_VALUE, highest = -Double.MAX_VALUE;
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                int k = j * w + i, o = p == null ? -1 : p.index(s.ix0() + i, s.iz0() + j);
                cover[k] = mix(p, o, WeatherSnapshot::cover, s.cover()[k], t);
                base[k] = mix(p, o, WeatherSnapshot::base, s.base()[k], t);
                top[k] = mix(p, o, WeatherSnapshot::top, s.top()[k], t);
                convective[k] = mix(p, o, WeatherSnapshot::instability, s.instability()[k], t);
                storm[k] = mix(p, o, WeatherSnapshot::storm, s.storm()[k], t);
                rain[k] = mix(p, o, WeatherSnapshot::rain, s.rain()[k], t);
                dark[k] = (float) Math.clamp(0.7 * storm[k] + 0.6 * Math.sqrt(rain[k] / 20) + 0.25 * cover[k] * cover[k], 0, 1);
                if (cover[k] > 0.01) {
                    lowest = Math.min(lowest, base[k]);
                    highest = Math.max(highest, top[k]);
                }
            }
        }
        if (lowest > highest) return false;
        highest = Math.max(highest, lowest + 64);
        double span = highest - lowest;
        if (fieldA == null || fieldWidth != w || fieldHeight != h) {
            if (fieldAView != null) fieldAView.close();
            if (fieldBView != null) fieldBView.close();
            if (fieldA != null) fieldA.close();
            if (fieldB != null) fieldB.close();
            fieldA = RenderSystem.getDevice().createTexture("Serilis cloud field A", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, GpuFormat.RGBA8_UNORM, w, h, 1, 1);
            fieldB = RenderSystem.getDevice().createTexture("Serilis cloud field B", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, GpuFormat.RGBA8_UNORM, w, h, 1, 1);
            fieldAView = RenderSystem.getDevice().createTextureView(fieldA);
            fieldBView = RenderSystem.getDevice().createTextureView(fieldB);
            fieldWidth = w;
            fieldHeight = h;
        }
        ByteBuffer a = MemoryUtil.memAlloc(n * 4), b = MemoryUtil.memAlloc(n * 4), u = MemoryUtil.memAlloc(UNIFORM_BYTES);
        try {
            for (int k = 0; k < n; k++) {
                a.put(unit(cover[k])).put(unit((base[k] - lowest) / span)).put(unit((top[k] - lowest) / span)).put(unit(dark[k]));
                b.put(unit(convective[k])).put(unit(storm[k])).put(unit(Math.sqrt(rain[k] / 60))).put((byte) 0);
            }
            a.flip();
            b.flip();
            encoder.writeToTexture(fieldA, a, 0, 0, 0, 0, w, h);
            encoder.writeToTexture(fieldB, b, 0, 0, 0, 0, w, h);

            var cam = camera.pos;
            Matrix4f inverse = new Matrix4f(camera.projectionMatrix).mul(camera.viewRotationMatrix).invert();
            float[] m = inverse.get(new float[16]);
            for (float f : m) u.putFloat(f);
            boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
            float seconds = (float) (((mc.level == null ? 0 : mc.level.getGameTime()) % 200000 + partial) / 20.0);
            u.putFloat((float) cam.y).putFloat(SerilisClientConfig.cloudsDistance()).putFloat(seconds).putFloat(zeroToOne ? 1 : 0);
            // the sun (or by night the moon) as the light, from the real sky where there is one
            float[] light = light();
            u.putFloat(light[0]).putFloat(light[1]).putFloat(light[2]).putFloat(light[3]);
            u.putFloat(light[4]).putFloat(light[5]).putFloat(light[6]).putFloat(light[7]);
            var fog = camera.fogData.color;
            u.putFloat(fog.x()).putFloat(fog.y()).putFloat(fog.z()).putFloat(SerilisClientConfig.cloudsSteps());
            double cornerX = s.gridX0() + s.ix0() * s.cellX(), cornerZ = s.gridZ0() + s.iz0() * s.cellZ();
            u.putFloat((float) (cornerX - cam.x)).putFloat((float) (cornerZ - cam.z)).putFloat((float) s.cellX()).putFloat((float) s.cellZ());
            u.putFloat(w).putFloat(h).putFloat((float) lowest).putFloat((float) highest);
            double nx = cam.x - ClientWeather.driftX(), nz = cam.z - ClientWeather.driftZ();
            long ox = Math.floorDiv((long) Math.floor(nx), 1024L) * 1024L, oz = Math.floorDiv((long) Math.floor(nz), 1024L) * 1024L;
            u.putFloat((float) (nx - ox)).putFloat((float) (nz - oz)).putFloat(0).putFloat(DEBUG ? 1 : 0);
            u.putInt((int) ox).putInt((int) oz).putInt(0).putInt(0);
            u.flip();
            if (uniforms == null) uniforms = RenderSystem.getDevice().createBuffer(() -> "Serilis cloud uniforms", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 256);
            encoder.writeToBuffer(uniforms.slice(0, UNIFORM_BYTES), u);
        } finally {
            MemoryUtil.memFree(a);
            MemoryUtil.memFree(b);
            MemoryUtil.memFree(u);
        }
        return true;
    }

    /** {direction x, y, z, daylight; colour r, g, b, ambient strength}. */
    private static float[] light() {
        Sky.State s = ClientSky.state();
        double[] sun = s == null ? new double[]{0.3, 0.9, 0.3} : s.sun();
        double up = sun[1];
        double daylight = Math.clamp((up + 0.1) / 0.25, 0, 1) * (s == null ? 1 : s.sunVisible());
        double warm = Math.clamp(up / 0.35, 0, 1);
        float[] out = {(float) sun[0], (float) sun[1], (float) sun[2], (float) daylight, 1f, (float) (0.6 + 0.4 * warm), (float) (0.42 + 0.58 * warm), 0.75f};
        if (daylight < 0.05 && s != null) {
            // night: the moon lights the clouds faintly, bluish, as much as it is lit and up
            double[] moon = s.moon();
            double moonUp = Math.clamp(moon[1] * 5 + 0.2, 0, 1);
            out[0] = (float) moon[0];
            out[1] = (float) moon[1];
            out[2] = (float) moon[2];
            out[3] = (float) (0.12 * s.moonIllumination() * moonUp);
            out[4] = 0.75f;
            out[5] = 0.82f;
            out[6] = 1f;
        }
        return out;
    }

    private interface Field {
        float[] of(WeatherSnapshot s);
    }

    private static float mix(@Nullable WeatherSnapshot p, int o, Field field, float latest, double t) {
        if (p == null || o < 0) return latest;
        float old = field.of(p)[o];
        return (float) (old + (latest - old) * t);
    }

    private static byte unit(double v) {
        return (byte) Math.round(Math.clamp(v, 0, 1) * 255);
    }

    static String debugLine() {
        return drawn ? String.format(Locale.ROOT, "clouds %dx%d cells, %.2f ms to prepare", fieldWidth, fieldHeight, prepareNanos / 1e6) : "clouds not drawn";
    }
}
