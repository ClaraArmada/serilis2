package net.github.claraworlddom.serilis.client.organisms;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.OrganismFlags;
import net.github.claraworlddom.serilis.common.organisms.world.OrganismEvents;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Draws every organism in view with one instanced draw: a small cube mesh, and per part one instance (position
 * relative to the camera, size along its own axes, orientation, colour); a one-part organism is one instance. No entities, renderers or per-organism draw calls; the instance buffer is
 * rebuilt each frame from the interpolated snapshots ({@link ClientOrganisms}). Runs in the frame's pass split after
 * opaque terrain (the same place distant terrain draws), before water, so water and fog lie over them.
 */
public final class OrganismRenderer {
    /** Per vertex: cube corner (-0.5..0.5) and face shade. */
    static final VertexFormat VERTEX = VertexFormat.builder(0).addAttribute("Corner", GpuFormat.RGB32_FLOAT).addAttribute("Shade", GpuFormat.R32_FLOAT).build();
    /** Per part: camera-relative position, size (x, y, z), orientation (quaternion x, y, z, w), colour. */
    static final VertexFormat INSTANCE = VertexFormat.builder(1).addAttribute("BlobPos", GpuFormat.RGBA32_FLOAT)
            .addAttribute("BlobSize", GpuFormat.RGB32_FLOAT).addAttribute("BlobRot", GpuFormat.RGBA32_FLOAT)
            .addAttribute("BlobColour", GpuFormat.RGBA8_UNORM).build();
    static final int INSTANCE_BYTES = 48, VERTEX_BYTES = 16, UNIFORM_BYTES = 64;

    private static final BindGroupLayout LAYOUT = BindGroupLayout.builder().withUniform("OrganismUniform", UniformType.UNIFORM_BUFFER).build();

    public static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.FOG)
            .withBindGroupLayout(LAYOUT)
            .withVertexBinding(0, VERTEX)
            .withVertexBinding(1, INSTANCE)
            .withVertexShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/organism"))
            .withFragmentShader(Identifier.fromNamespaceAndPath(Serilis.MODID, "core/organism"))
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withLocation(Identifier.fromNamespaceAndPath(Serilis.MODID, "pipeline/organism"))
            // see-through bodies: blended, drawn far to near (so blobs behind one still show through it), and writing
            // depth, so what is drawn after them (water, translucent plants) lies behind or in front of them as it should,
            // instead of painting over them
            .withDepthStencilState(new DepthStencilState(com.mojang.renderpearl.api.pipeline.CompareOp.GREATER_THAN_OR_EQUAL, true))
            .withColorTargetState(new ColorTargetState(com.mojang.renderpearl.api.pipeline.BlendFunction.TRANSLUCENT))
            .build();

    /** The lineage debug view: vivid hues (related lineages are easier to tell apart) and opaque bodies. */
    private static boolean lineageView;

    private static @Nullable GpuBuffer mesh, instances, uniforms;
    private static @Nullable ByteBuffer staging;
    private static long[] order = new long[256];
    /** Organisms drawn last frame and the CPU time to prepare them (for the debug line). */
    static int drawn, drawnParts;
    static long prepareNanos;

    private OrganismRenderer() {
    }

    public static void register(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(PIPELINE);
    }

    /** After opaque terrain: draws the organisms in their own pass and hands back a resumed pass for transparency. */
    public static RenderPass afterOpaque(RenderPass pass, RenderTarget target, CameraRenderState camera) {
        ClientOrganisms.Snapshot latest = ClientOrganisms.latest();
        if (latest.count() == 0) {
            drawn = drawnParts = 0;
            prepareNanos = 0;
            return pass;
        }
        pass.close();
        draw(latest, target, camera);
        RenderPass resumed = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Native transparency after organisms", target.getColorTextureView(), Optional.empty(),
                target.getDepthTextureView(), OptionalDouble.empty());
        RenderSystem.bindDefaultUniforms(resumed);
        return resumed;
    }

    private static void draw(ClientOrganisms.Snapshot latest, RenderTarget target, CameraRenderState camera) {
        long start = System.nanoTime();
        var device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        if (mesh == null) mesh = createMesh(encoder);
        ClientOrganisms.Snapshot previous = ClientOrganisms.previous();
        float t = ClientOrganisms.blend(OrganismEvents.SYNC_INTERVAL);
        Vec3 cam = camera.pos;
        int n = latest.count(), total = latest.instances();
        int bytes = total * INSTANCE_BYTES;
        if (staging == null || staging.capacity() < bytes) {
            if (staging != null) MemoryUtil.memFree(staging);
            staging = MemoryUtil.memAlloc(Math.max(4096, Integer.highestOneBit(bytes) << 1));
        }
        ByteBuffer b = staging.clear();
        // far to near: blending through see-through bodies needs what is behind drawn first
        if (order.length < n) order = new long[Math.max(n, order.length * 2)];
        for (int i = 0; i < n; i++) {
            double dx = latest.xyz()[i * 3] - cam.x, dy = latest.xyz()[i * 3 + 1] - cam.y, dz = latest.xyz()[i * 3 + 2] - cam.z;
            // (distance squared as float bits sorts as the float does; inverted so the farthest comes first)
            order[i] = (long) (Integer.MAX_VALUE - Float.floatToRawIntBits((float) (dx * dx + dy * dy + dz * dz))) << 32 | i;
        }
        java.util.Arrays.sort(order, 0, n);
        for (int sorted = 0; sorted < n; sorted++) {
            int i = (int) order[sorted];
            double x = latest.xyz()[i * 3], y = latest.xyz()[i * 3 + 1], z = latest.xyz()[i * 3 + 2];
            int p = previous.index().getOrDefault(latest.ids()[i], -1);
            if (p >= 0) {
                x = previous.xyz()[p * 3] + (x - previous.xyz()[p * 3]) * t;
                y = previous.xyz()[p * 3 + 1] + (y - previous.xyz()[p * 3 + 1]) * t;
                z = previous.xyz()[p * 3 + 2] + (z - previous.xyz()[p * 3 + 2]) * t;
            }
            float hue = latest.hue()[i], clear = latest.translucency()[i], diet = latest.diet()[i];
            int look = latest.look()[i] & 255; // (kinds of life: their own colours)
            boolean dead = (latest.flags()[i] & OrganismFlags.FLAG_DEAD) != 0;
            int parts = latest.partCount()[i];
            float out = latest.stomach()[i * 4];
            if (out > 0) {
                // an everted stomach: a pink, partly see-through sac pushed out through the mouth
                float ss = latest.size()[i] * 0.6f * out;
                b.putFloat((float) (x + latest.stomach()[i * 4 + 1] - cam.x)).putFloat((float) (y + latest.stomach()[i * 4 + 2] - cam.y))
                        .putFloat((float) (z + latest.stomach()[i * 4 + 3] - cam.z)).putFloat(0);
                b.putFloat(ss).putFloat(ss * 0.7f).putFloat(ss);
                b.putFloat(0).putFloat(0).putFloat(0).putFloat(1);
                b.putInt(OrganismPalette.rgba(0.85f, 0.55f, 0.55f, dead ? 0.5f : 0.75f));
            }
            if (parts == 0) {
                // the original blob: a slightly flattened cube
                float s = latest.size()[i];
                b.putFloat((float) (x - cam.x)).putFloat((float) (y - cam.y)).putFloat((float) (z - cam.z)).putFloat(0);
                b.putFloat(s).putFloat(s * 0.8f).putFloat(s);
                b.putFloat(0).putFloat(0).putFloat(0).putFloat(1);
                b.putInt(SpeciesHighlight.tint(latest.ids()[i], lineageView ? OrganismPalette.lineageColour(hue, dead) : OrganismPalette.colour(hue, clear, diet, dead, look)));
                continue;
            }
            // parts: offsets and orientations interpolated when the previous snapshot had the same body
            boolean same = p >= 0 && previous.partCount()[p] == parts;
            float[] cur = latest.parts(), old = previous.parts();
            for (int k = 0; k < parts; k++) {
                int o = (latest.partStart()[i] + k) * ClientOrganisms.PART_FLOATS, po = same ? (previous.partStart()[p] + k) * ClientOrganisms.PART_FLOATS : -1;
                float ox = cur[o], oy = cur[o + 1], oz = cur[o + 2];
                float qw = cur[o + 6], qx = cur[o + 7], qy = cur[o + 8], qz = cur[o + 9];
                if (po >= 0) {
                    ox = old[po] + (ox - old[po]) * t;
                    oy = old[po + 1] + (oy - old[po + 1]) * t;
                    oz = old[po + 2] + (oz - old[po + 2]) * t;
                    float pw = old[po + 6], px = old[po + 7], py = old[po + 8], pz = old[po + 9];
                    if (pw * qw + px * qx + py * qy + pz * qz < 0) { pw = -pw; px = -px; py = -py; pz = -pz; }
                    qw = pw + (qw - pw) * t;
                    qx = px + (qx - px) * t;
                    qy = py + (qy - py) * t;
                    qz = pz + (qz - pz) * t;
                }
                float len = (float) Math.sqrt(qw * qw + qx * qx + qy * qy + qz * qz) + 1e-6f;
                qw /= len;
                qx /= len;
                qy /= len;
                qz /= len;
                float partHue = hue + cur[o + 10], partClear = Math.clamp(clear + cur[o + 11], 0f, 1f);
                int colour = SpeciesHighlight.tint(latest.ids()[i], lineageView ? OrganismPalette.lineageColour(partHue - (float) Math.floor(partHue), dead)
                        : OrganismPalette.colour(partHue, partClear, diet, dead, look, k));
                float sx = cur[o + 3], sy = cur[o + 4], sz = cur[o + 5];
                int boxes = ClientOrganisms.boxes(cur, o);
                if (boxes == 1) {
                    putPart(b, x + ox - cam.x, y + oy - cam.y, z + oz - cam.z, sx, sy, sz, qw, qx, qy, qz, colour);
                    continue;
                }
                // repeated units: boxes along the part's own x with a small gap between them, in two rows (left and
                // right, the right shifted by the glide offset) when they glide
                boolean glide = cur[o + 13] > 0;
                int units = glide ? boxes / 2 : boxes;
                float step = sx / units, shift = cur[o + 13] * step;
                for (int u = 0; u < boxes; u++) {
                    int along = glide ? u / 2 : u;
                    boolean right = glide && (u & 1) == 1;
                    float lx = -sx / 2 + step * (along + 0.5f) + (right ? shift : 0), lz = glide ? (right ? sz / 4 : -sz / 4) : 0;
                    float ux = step * 0.86f;
                    // the unit's centre, turned with the part (q v q*)
                    float tx = 2 * (qy * lz), ty = 2 * (qz * lx - qx * lz), tz = 2 * (-qy * lx);
                    float rx = lx + qw * tx + (qy * tz - qz * ty), ry = qw * ty + (qz * tx - qx * tz), rz = lz + qw * tz + (qx * ty - qy * tx);
                    putPart(b, x + ox + rx - cam.x, y + oy + ry - cam.y, z + oz + rz - cam.z, ux, sy, glide ? sz * 0.46f : sz, qw, qx, qy, qz, colour);
                }
            }
        }
        b.flip();
        instances = ensure(instances, "Serilis organism instances", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, bytes);
        encoder.writeToBuffer(instances.slice(0, bytes), b);
        ByteBuffer ubo = MemoryUtil.memAlloc(UNIFORM_BYTES);
        try {
            float[] m = new float[16];
            camera.viewRotationMatrix.get(m);
            for (float f : m) ubo.putFloat(f);
            ubo.flip();
            uniforms = ensure(uniforms, "Serilis organism uniforms", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UNIFORM_BYTES);
            encoder.writeToBuffer(uniforms.slice(0, UNIFORM_BYTES), ubo);
        } finally {
            MemoryUtil.memFree(ubo);
        }
        var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        GpuBuffer indexBuffer = indices.getBuffer(36);
        try (RenderPass pass = encoder.createRenderPass(() -> "Serilis organisms", target.getColorTextureView(), Optional.empty(),
                target.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("OrganismUniform", uniforms);
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setVertexBuffer(0, mesh.slice());
            pass.setVertexBuffer(1, instances.slice());
            pass.setIndexBuffer(indexBuffer, indices.type());
            pass.drawIndexed(36, total, 0, 0, 0);
        }
        drawn = n;
        drawnParts = total;
        prepareNanos = System.nanoTime() - start;
    }

    /** One instance: camera-relative centre, size along its own axes, orientation (w, x, y, z), colour. */
    private static void putPart(ByteBuffer b, double x, double y, double z, float sx, float sy, float sz, float qw, float qx, float qy, float qz, int colour) {
        b.putFloat((float) x).putFloat((float) y).putFloat((float) z).putFloat(0);
        b.putFloat(sx).putFloat(sy).putFloat(sz);
        b.putFloat(qx).putFloat(qy).putFloat(qz).putFloat(qw);
        b.putInt(colour);
    }

    /** A cube as six quads (24 vertices), each face with its own shade. */
    private static GpuBuffer createMesh(CommandEncoder encoder) {
        float[][] faces = {
                {-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
        float[] shades = {0.7f, 0.7f, 0.5f, 1.0f, 0.82f, 0.82f};
        ByteBuffer v = MemoryUtil.memAlloc(24 * VERTEX_BYTES);
        try {
            for (int f = 0; f < 6; f++) {
                float[] n = faces[f];
                // two axes spanning the face, wound consistently
                float[] u = n[0] != 0 ? new float[]{0, 1, 0} : new float[]{1, 0, 0};
                float[] w = {n[1] * u[2] - n[2] * u[1], n[2] * u[0] - n[0] * u[2], n[0] * u[1] - n[1] * u[0]};
                float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
                for (float[] c : corners) {
                    for (int k = 0; k < 3; k++) v.putFloat(0.5f * (n[k] + c[0] * u[k] + c[1] * w[k]));
                    v.putFloat(shades[f]);
                }
            }
            v.flip();
            GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Serilis organism cube", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, 24 * VERTEX_BYTES);
            encoder.writeToBuffer(buffer.slice(0, 24 * VERTEX_BYTES), v);
            return buffer;
        } finally {
            MemoryUtil.memFree(v);
        }
    }

    /** Switches between natural colours and the vivid lineage view; returns the new state. */
    public static boolean toggleLineageView() {
        return lineageView = !lineageView;
    }

    private static GpuBuffer ensure(@Nullable GpuBuffer buffer, String label, int usage, long size) {
        if (buffer != null && buffer.size() >= size) return buffer;
        if (buffer != null) buffer.close();
        long capacity = Math.max(4096, Long.highestOneBit(Math.max(1, size - 1)) << 1);
        return RenderSystem.getDevice().createBuffer(() -> label, usage, capacity);
    }

    /** For the debug screen. */
    public static String debugLine() {
        return String.format(java.util.Locale.ROOT, "Organisms: %d drawn (%d parts), %.3f ms to prepare%s", drawn, drawnParts, prepareNanos / 1e6,
                lineageView ? " (lineage colours)" : "");
    }
}
