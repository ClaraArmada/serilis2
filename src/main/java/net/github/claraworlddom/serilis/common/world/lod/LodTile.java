package net.github.claraworlddom.serilis.common.world.lod;

/**
 * Level-of-detail tiles: square patches of {@link #CELLS} x {@link #CELLS} cells, where a cell at level {@code L} is
 * {@code 2^L} blocks wide. Level 0 tiles are 32 blocks (2x2 chunks); each level up doubles the cell and the tile.
 * Tiles are addressed by level and tile coordinates (tile {@code (tx, tz)} at level {@code L} starts at block
 * {@code tx * span(L)}), packed into a long key. Pure Java.
 */
public final class LodTile {
    /** Cells along a tile edge. */
    public static final int CELLS = 32;
    /** Cells of border around the tile (sampled, not meshed: side faces, normals and corner heights need them). */
    public static final int BORDER = 1;
    /** Cells along an edge including the border on both sides. */
    public static final int SIDE = CELLS + 2 * BORDER;
    /** The coarsest level: cells of 512 blocks, tiles of 16384. */
    public static final int MAX_LEVEL = 9;
    /** Sub-cell units per cell in mesh positions. */
    public static final int UNITS = 16;

    private LodTile() {
    }

    public static int cellSize(int level) {
        return 1 << level;
    }

    /** Blocks along a tile edge at {@code level}. */
    public static int span(int level) {
        return CELLS << level;
    }

    public static long key(int level, int tileX, int tileZ) {
        return ((long) level << 58) | ((tileX & 0x1FFFFFFFL) << 29) | (tileZ & 0x1FFFFFFFL);
    }

    public static int level(long key) {
        return (int) (key >>> 58);
    }

    public static int tileX(long key) {
        return (int) ((key << 6) >> 35);
    }

    public static int tileZ(long key) {
        return (int) ((key << 35) >> 35);
    }

    /** The tile at {@code level} containing block x/z {@code block}. */
    public static int tileOf(int block, int level) {
        return Math.floorDiv(block, span(level));
    }

    public static String toString(long key) {
        return "L" + level(key) + "[" + tileX(key) + ", " + tileZ(key) + "]";
    }
}
