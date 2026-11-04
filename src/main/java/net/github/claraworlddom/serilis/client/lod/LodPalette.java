package net.github.claraworlddom.serilis.client.lod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.github.claraworlddom.serilis.client.MaterialColours;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The block states distant terrain is drawn with, numbered as they're first met (by builder threads, from the terrain
 * functions or from seen chunks), with each one's flat colour and, for the GPU, a texel buffer of entries
 * {colour, sprite u0/v0, sprite u1/v1, tint} (RGBA32_UINT) so near tiles can sample block textures.
 */
public final class LodPalette implements AutoCloseable {
    private static final int WATER_COLOUR = 0x3F76E4, FOLIAGE = 0x48B518, GRASS = 0x79C05A;
    private static final int ENTRY_BYTES = 16;
    // Read once on the render thread, including every animation frame: flat water must represent the actual fluid.
    private final int[] waterAppearance = waterAppearance();

    private final Map<BlockState, Integer> indices = new IdentityHashMap<>();
    private final List<BlockState> states = new ArrayList<>();
    private final Map<Integer, Integer> terrainMaterials = new ConcurrentHashMap<>();
    private volatile int[] colours = new int[256];
    private int uploaded;
    private @Nullable GpuBuffer buffer;

    /** The palette index of a block state (assigned on first use). Thread-safe. */
    public synchronized int index(BlockState state) {
        Integer known = indices.get(state);
        if (known != null) return known;
        int index = states.size();
        if (index >= 0xFFFF) return 0; // a 16-bit field in the vertices; never reached in practice
        states.add(state);
        indices.put(state, index);
        int[] c = colours;
        if (index >= c.length) colours = c = java.util.Arrays.copyOf(c, c.length * 2);
        c[index] = flatColour(state);
        return index;
    }

    /** The palette index of a packed terrain material. Thread-safe. */
    public int terrainMaterial(int material) {
        return terrainMaterials.computeIfAbsent(material, m -> index(SLChunkGenerator.materialBlock(m)));
    }

    /** 0xRRGGBB of a palette entry (for smooth meshes). Thread-safe. */
    public int colour(int index) {
        int[] c = colours;
        return index < c.length ? c[index] & 0xFFFFFF : 0x808080;
    }

    private int flatColour(BlockState state) {
        if (state.is(Blocks.WATER)) return waterAppearance[0];
        int colour = MaterialColours.block(state) & 0xFFFFFF;
        // blocks without a map colour (it's black then): the average of their texture
        return colour != 0 ? colour : textureAverage(state);
    }

    float waterAlpha() { return waterAppearance[1] / 255f; }

    private static int[] waterAppearance() {
        try {
            var image=Minecraft.getInstance().getModelManager().getFluidStateModelSet()
                    .get(Blocks.WATER.defaultBlockState().getFluidState()).stillMaterial().sprite().contents().getOriginalImage();
            long r=0,g=0,b=0,a=0,n=(long)image.getWidth()*image.getHeight();
            for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++) {
                int pixel=image.getPixel(x,y);
                r+=(pixel>>16)&255;g+=(pixel>>8)&255;b+=pixel&255;a+=pixel>>>24;
            }
            if(n>0)return new int[]{(int)(r/n)*((WATER_COLOUR>>16)&255)/255<<16
                    |(int)(g/n)*((WATER_COLOUR>>8)&255)/255<<8|(int)(b/n)*(WATER_COLOUR&255)/255,(int)(a/n)};
        } catch(RuntimeException ignored) { }
        return new int[]{WATER_COLOUR,180};
    }

    private static int textureAverage(BlockState state) {
        try {
            var image = Minecraft.getInstance().getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite().contents().getOriginalImage();
            long r = 0, g = 0, b = 0, n = 0;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int p = image.getPixel(x, y);
                    if ((p >>> 24) < 128) continue;
                    r += (p >> 16) & 255;
                    g += (p >> 8) & 255;
                    b += p & 255;
                    n++;
                }
            }
            return n == 0 ? 0x808080 : (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        } catch (RuntimeException e) {
            return 0x808080;
        }
    }

    /** The colour textures are multiplied by: grass and leaves are grey in the atlas and tinted in the world. */
    private static int tint(BlockState state) {
        if (state.is(BlockTags.LEAVES)) return FOLIAGE;
        if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS)) return GRASS;
        if (state.is(Blocks.WATER)) return WATER_COLOUR;
        return 0xFFFFFF;
    }

    /** The GPU copy, brought up to date with any entries added since the last call. Render thread only. */
    public GpuBuffer gpuBuffer() {
        int count;
        BlockState[] snapshot;
        synchronized (this) {
            count = states.size();
            snapshot = count == uploaded && buffer != null ? null : states.toArray(new BlockState[0]);
        }
        if (snapshot != null) {
            int capacity = Math.max(256, Integer.highestOneBit(Math.max(1, count - 1)) << 1);
            if (buffer == null || buffer.size() < (long) capacity * ENTRY_BYTES) {
                if (buffer != null) buffer.close();
                buffer = RenderSystem.getDevice().createBuffer(() -> "Serilis LoD palette",
                        GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_COPY_DST, (long) capacity * ENTRY_BYTES);
                uploaded = 0;
            }
            ByteBuffer data = MemoryUtil.memAlloc(capacity * ENTRY_BYTES);
            try {
                var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
                for (int i = 0; i < capacity; i++) {
                    if (i < snapshot.length) {
                        BlockState state = snapshot[i];
                        TextureAtlasSprite sprite = state.is(Blocks.WATER)
                                ? Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state.getFluidState()).stillMaterial().sprite()
                                : models.getParticleMaterial(state).sprite();
                        data.putInt(0xFF000000 | colour(i));
                        data.putInt(unorm16(sprite.getU0()) | unorm16(sprite.getV0()) << 16);
                        data.putInt(unorm16(sprite.getU1()) | unorm16(sprite.getV1()) << 16);
                        data.putInt(tint(state));
                    } else {
                        data.putInt(0xFFFF00FF).putInt(0).putInt(0).putInt(0xFFFFFF);
                    }
                }
                data.flip();
                RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(), data);
            } finally {
                MemoryUtil.memFree(data);
            }
            uploaded = snapshot.length;
        }
        return buffer;
    }

    private static int unorm16(float v) {
        return Math.clamp(Math.round(v * 65535f), 0, 65535);
    }

    @Override
    public void close() {
        if (buffer != null) buffer.close();
        buffer = null;
    }
}
