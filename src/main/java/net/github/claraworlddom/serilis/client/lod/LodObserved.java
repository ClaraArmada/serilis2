package net.github.claraworlddom.serilis.client.lod;

import net.github.claraworlddom.serilis.common.world.lod.LodColumns;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Chunks the player has seen, remembered for distant terrain: for every column, the solid spans near the surface
 * (overhangs, trees, buildings), the water on top and the light, packed small (a few KB per chunk). They stand in for
 * the terrain functions wherever they exist, so distant terrain shows what's really there, builds included. Keyed by
 * canonical chunk position (see {@link LodManager#canonicalChunk}); the least recently seen are forgotten first.
 */
public final class LodObserved {
    /** How far below the surface a column is scanned for spans. */
    private static final int SCAN_DEPTH = 96;
    private static final short NO_WATER = Short.MIN_VALUE;

    /** One chunk's columns: spans of column {@code i} are {@code spans[start[i] .. start[i + 1])}. */
    static final class Chunk {
        final short[] start = new short[257];
        long[] spans; // top 16 | bottom 16 | top material 16 | side material 16; bottom Short.MIN_VALUE = down to the bottom
        byte[] light;
        final short[] waterTop = new short[256];
        final short[] waterMaterial = new short[256];
        volatile long stamp;
    }

    private final Map<Long, Chunk> chunks = new ConcurrentHashMap<>();
    private final AtomicLong clock = new AtomicLong();
    private final LodPalette palette;

    public LodObserved(LodPalette palette) {
        this.palette = palette;
    }

    public int size() {
        return chunks.size();
    }

    public void clear() {
        chunks.clear();
    }

    public boolean has(int canonicalChunkX, int chunkZ) {
        return chunks.containsKey(ChunkPos.pack(canonicalChunkX, chunkZ));
    }

    /** Scans a loaded chunk (any thread: reads may race with the main thread's edits, at worst a block out of date). */
    public void scan(Level level, LevelChunk chunk, int canonicalChunkX, int limit) {
        Chunk c = new Chunk();
        List<long[]> collected = new ArrayList<>(320);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minY = level.getMinY(), baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
        int count = 0;
        for (int i = 0; i < 256; i++) {
            int lx = i & 15, lz = i >> 4;
            c.start[i] = (short) count;
            c.waterTop[i] = NO_WATER;
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
            int floor = Math.max(minY, y - SCAN_DEPTH);
            int spans = 0;
            while (y >= floor && spans < LodColumns.MAX_SPANS) {
                BlockState state = chunk.getBlockState(pos.set(baseX + lx, y, baseZ + lz));
                if (isWater(state)) {
                    if (c.waterTop[i] == NO_WATER && spans == 0) {
                        c.waterTop[i] = (short) y;
                        c.waterMaterial[i] = (short) palette.index(state.getFluidState().createLegacyBlock());
                    }
                    y--;
                    continue;
                }
                if (!solid(state)) {
                    y--;
                    continue;
                }
                int top = y;
                BlockState topState = state, sideState = null;
                y--;
                while (y >= floor) {
                    BlockState below = chunk.getBlockState(pos.setY(y));
                    if (!solid(below)) break;
                    if (sideState == null) sideState = below;
                    y--;
                }
                boolean last = y < floor || spans == LodColumns.MAX_SPANS - 1;
                int bottom = last ? Short.MIN_VALUE : y + 1;
                pos.setY(top + 1);
                // the column's top is open to the sky by definition (and freshly arrived chunks aren't lit yet); below
                // overhangs the light engine says how dark it is
                int sky = spans == 0 ? 15 : level.getBrightness(LightLayer.SKY, pos), block = level.getBrightness(LightLayer.BLOCK, pos);
                int topMaterial = palette.index(topState), sideMaterial = sideState == null ? topMaterial : palette.index(sideState);
                collected.add(new long[]{pack(top, bottom, topMaterial, sideMaterial), sky << 4 | block});
                count++;
                spans++;
                if (last) break;
            }
            // nothing solid within reach (a deep ocean, a ravine): the lowest point scanned, as ground
            if (spans == 0) {
                int material = palette.index(chunk.getBlockState(pos.set(baseX + lx, floor, baseZ + lz)));
                collected.add(new long[]{pack(floor, Short.MIN_VALUE, material, material), 0});
                count++;
            }
        }
        c.start[256] = (short) count;
        c.spans = new long[count];
        c.light = new byte[count];
        for (int k = 0; k < count; k++) {
            c.spans[k] = collected.get(k)[0];
            c.light[k] = (byte) collected.get(k)[1];
        }
        c.stamp = clock.incrementAndGet();
        chunks.put(ChunkPos.pack(canonicalChunkX, chunk.getPos().z()), c);
        if (chunks.size() > limit) evict(limit);
    }

    private static long pack(int top, int bottom, int topMaterial, int sideMaterial) {
        return (long) (top & 0xFFFF) << 48 | (long) (bottom & 0xFFFF) << 32 | (long) (topMaterial & 0xFFFF) << 16 | (sideMaterial & 0xFFFF);
    }

    private static boolean isWater(BlockState state) {
        return state.getFluidState().is(FluidTags.WATER) && !state.isSolid();
    }

    /**
     * What counts as ground at a distance: blocks you can't walk through, and leaves (tree crowns); not small things
     * without a map colour (loose rocks and the like) or see-through ones (glass).
     */
    private static boolean solid(BlockState state) {
        if (state.isAir()) return false;
        if (state.is(BlockTags.LEAVES)) return true;
        return state.isSolid() && state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) != MapColor.NONE;
    }

    private void evict(int limit) {
        // forget the oldest tenth beyond the limit in one go (sorting is rare and cheap next to the scans)
        long[] stamps = chunks.values().stream().mapToLong(c -> c.stamp).sorted().toArray();
        int drop = chunks.size() - limit + limit / 10;
        if (drop <= 0 || stamps.length == 0) return;
        long cutoff = stamps[Math.min(drop, stamps.length) - 1];
        chunks.values().removeIf(c -> c.stamp <= cutoff);
    }

    /** The remembered chunk at a canonical chunk position, or null. */
    @Nullable Chunk chunk(int canonicalChunkX, int chunkZ) {
        return chunks.get(ChunkPos.pack(canonicalChunkX, chunkZ));
    }

    /** Copies column (lx, lz) of a remembered chunk into a tile cell. */
    static void copy(Chunk c, int lx, int lz, LodColumns columns, int cell) {
        columns.clear(cell);
        int i = lz << 4 | lx;
        for (int k = c.start[i]; k < c.start[i + 1]; k++) {
            long s = c.spans[k];
            int top = (short) (s >>> 48), bottom = (short) (s >>> 32);
            columns.addSpan(cell, top, bottom == Short.MIN_VALUE ? LodColumns.DEEP : bottom, (int) (s >>> 16) & 0xFFFF, (int) s & 0xFFFF, c.light[k] & 0xFF);
        }
        if (c.waterTop[i] != NO_WATER) columns.setWater(cell, c.waterTop[i], c.waterMaterial[i] & 0xFFFF);
    }
}
