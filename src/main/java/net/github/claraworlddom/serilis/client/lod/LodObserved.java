package net.github.claraworlddom.serilis.client.lod;

import net.github.claraworlddom.serilis.common.world.lod.LodColumns;
import net.github.claraworlddom.serilis.common.world.lod.ByteBoundedCache;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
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

/**
 * Chunks the player has seen, remembered for distant terrain: for every column, the solid spans near the surface
 * (overhangs, trees, buildings), the water on top and the light, packed small (a few KB per chunk). They stand in for
 * the terrain functions wherever they exist, so distant terrain shows what's really there, builds included. Keyed by
 * canonical chunk position (see {@link LodManager#canonicalChunk}); the least recently seen are forgotten first.
 */
public final class LodObserved {
    /** How far below the surface a column is scanned for spans. */
    private static final int SCAN_DEPTH = 96;
    private static final int NO_WATER = Integer.MIN_VALUE;

    /** One chunk's columns: spans of column {@code i} are {@code spans[start[i] .. start[i + 1])}. */
    static final class Chunk {
        final short[] start = new short[257];
        int[] top, bottom, materials; // full signed heights; materials remain two unsigned 16-bit palette indices
        byte[] light;
        final int[] waterTop = new int[256];
        final short[] waterMaterial = new short[256];
    }

    private final ByteBoundedCache<Long, Chunk> chunks = new ByteBoundedCache<>(c ->
            128L + 2L * (c.start.length + c.waterMaterial.length) + 4L * c.waterTop.length + 12L * c.top.length + c.light.length);
    private final LodPalette palette;

    public LodObserved(LodPalette palette) {
        this.palette = palette;
    }

    public int size() {
        return chunks.size();
    }

    public long bytes() { return chunks.bytes(); }

    public void trim() { chunks.trim(SerilisClientConfig.lodRememberedChunks(), SerilisClientConfig.lodRememberedBytes()); }

    public void clear() {
        chunks.clear();
    }

    public void close() { chunks.close(); }

    public boolean has(int canonicalChunkX, int chunkZ) {
        return chunks.contains(ChunkPos.pack(canonicalChunkX, chunkZ));
    }

    /** Scans a loaded chunk (any thread: reads may race with the main thread's edits, at worst a block out of date). */
    public void scan(Level level, LevelChunk chunk, int canonicalChunkX, int limit) {
        if (level instanceof net.minecraft.client.multiplayer.ClientLevel client) {
            if (!net.github.claraworlddom.serilis.client.ClientCubes.surfaceKnown(client,chunk)) return;
        }
        Chunk c = new Chunk();
        List<int[]> collected = new ArrayList<>(320);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minY = level.getMinY(), baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
        int count = 0;
        for (int i = 0; i < 256; i++) {
            int lx = i & 15, lz = i >> 4;
            c.start[i] = (short) count;
            c.waterTop[i] = NO_WATER;
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
            BlockState surface = chunk.getBlockState(pos.set(baseX+lx,y,baseZ+lz));
            if (isWater(surface)) {
                c.waterTop[i] = y;
                c.waterMaterial[i] = (short)palette.index(surface.getFluidState().createLegacyBlock());
                // The heightmap can locate a deep bed without walking hundreds of water blocks per column.
                // An unavailable bed in a streamed cube still falls back to the procedural column.
                int bed = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR,lx,lz);
                if (bed < y && solid(chunk.getBlockState(pos.setY(bed)))) y = bed;
            }
            int floor = Math.max(minY, y - SCAN_DEPTH);
            int spans = 0;
            while (y >= floor && spans < LodColumns.MAX_SPANS) {
                BlockState state = chunk.getBlockState(pos.set(baseX + lx, y, baseZ + lz));
                if (isWater(state)) {
                    if (c.waterTop[i] == NO_WATER && spans == 0) {
                        c.waterTop[i] = y;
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
                int bottom = last ? LodColumns.DEEP : y + 1;
                pos.setY(top + 1);
                // the column's top is open to the sky by definition (and freshly arrived chunks aren't lit yet); below
                // overhangs the light engine says how dark it is
                int sky = spans == 0 && c.waterTop[i] <= top ? 15 : level.getBrightness(LightLayer.SKY, pos);
                int block = level.getBrightness(LightLayer.BLOCK, pos);
                int topMaterial = palette.index(topState), sideMaterial = sideState == null ? topMaterial : palette.index(sideState);
                collected.add(new int[]{top, bottom, topMaterial << 16 | sideMaterial, sky << 4 | block});
                count++;
                spans++;
                if (last) break;
            }
            // No solid found is unknown seabed, not a black/blue plate 96 blocks below the surface.
        }
        c.start[256] = (short) count;
        c.top = new int[count]; c.bottom = new int[count]; c.materials = new int[count];
        c.light = new byte[count];
        for (int k = 0; k < count; k++) {
            c.top[k] = collected.get(k)[0]; c.bottom[k] = collected.get(k)[1]; c.materials[k] = collected.get(k)[2];
            c.light[k] = (byte) collected.get(k)[3];
        }
        chunks.put(ChunkPos.pack(canonicalChunkX, chunk.getPos().z()), c, limit, SerilisClientConfig.lodRememberedBytes());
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

    /** The remembered chunk at a canonical chunk position, or null. */
    @Nullable Chunk chunk(int canonicalChunkX, int chunkZ) {
        return chunks.get(ChunkPos.pack(canonicalChunkX, chunkZ));
    }

    /** Copies column (lx, lz) of a remembered chunk into a tile cell. */
    static void copy(Chunk c, int lx, int lz, LodColumns columns, int cell) {
        int i = lz << 4 | lx;
        if (c.start[i] < c.start[i + 1]) columns.clear(cell); // otherwise retain the procedural seabed, if available
        for (int k = c.start[i]; k < c.start[i + 1]; k++) {
            columns.addSpan(cell, c.top[k], c.bottom[k], c.materials[k] >>> 16, c.materials[k] & 0xFFFF, c.light[k] & 0xFF);
        }
        if (c.waterTop[i] != NO_WATER) columns.setWater(cell, c.waterTop[i], c.waterMaterial[i] & 0xFFFF);
    }
}
