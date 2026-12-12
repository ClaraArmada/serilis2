package net.github.claraworlddom.serilis.common.world.lod;

import java.util.Arrays;

/**
 * What a LoD tile is made of: for every cell (border included) up to {@link #MAX_SPANS} vertical spans of solid
 * ground, highest first, each with the material seen on its top and on its sides and the light at its top, plus one
 * water surface. A plain heightfield is one span per cell; overhangs, caves open to the side, trees and buildings add
 * more. Materials are palette indices (see the client's material palette). Not thread-safe; one per tile build.
 */
public final class LodColumns {
    public static final int MAX_SPANS = 4;
    public static final int NONE = Integer.MIN_VALUE;
    /** The bottom of a span that reaches down to the bottom of the world. */
    public static final int DEEP = Integer.MIN_VALUE + 1;
    /** Light of a column open to the sky in daylight, with no block light: sky 15, block 0. */
    public static final int SKY = 15 << 4;

    public final int level;
    final byte[] count = new byte[LodTile.SIDE * LodTile.SIDE];
    final int[] top = new int[count.length * MAX_SPANS];
    final int[] bottom = new int[top.length];
    final int[] topMaterial = new int[top.length];
    final int[] sideMaterial = new int[top.length];
    final byte[] light = new byte[top.length];
    final int[] waterTop = new int[count.length];
    final int[] waterMaterial = new int[count.length];
    /**
     * Per cell, the share of it that is dry land (0-254), or {@link #UNKNOWN_SHARE}: sampled at sub-cell points along
     * shores (4 December 2026), so smooth meshes can put the coastline inside cells where it really runs.
     */
    final byte[] dryShare = new byte[count.length];
    static final int UNKNOWN_SHARE = 255;

    public LodColumns(int level) {
        this.level = level;
        Arrays.fill(waterTop, NONE);
        Arrays.fill(dryShare, (byte) UNKNOWN_SHARE);
    }

    public int cellSize() {
        return 1 << level;
    }

    /** Index of cell (x, z), each in {@code -BORDER .. CELLS - 1 + BORDER}. */
    public static int cell(int x, int z) {
        return (z + LodTile.BORDER) * LodTile.SIDE + x + LodTile.BORDER;
    }

    public void clear(int cell) {
        count[cell] = 0;
        waterTop[cell] = NONE;
        dryShare[cell] = (byte) UNKNOWN_SHARE;
    }

    /** Records the share (0..1) of the cell that is dry land, sampled finer than the cell. */
    public void setDryShare(int cell, double share) {
        dryShare[cell] = (byte) Math.round(Math.clamp(share, 0, 1) * 254);
    }

    /** The share of the cell that is dry land: sampled if known, else 1 for a dry cell and 0 for a wet one. */
    public double dryShare(int cell) {
        int s = dryShare[cell] & 0xFF;
        if (s != UNKNOWN_SHARE) return s / 254.0;
        return waterTop[cell] != NONE && waterTop[cell] > groundTop(cell) ? 0 : 1;
    }

    /** Adds a span below those already in the cell ({@code bottom..top} inclusive, block y). Ignored past the limit. */
    public void addSpan(int cell, int top, int bottom, int topMaterial, int sideMaterial, int light) {
        int n = count[cell];
        if (n >= MAX_SPANS) return;
        int i = cell * MAX_SPANS + n;
        this.top[i] = top;
        this.bottom[i] = bottom;
        this.topMaterial[i] = topMaterial;
        this.sideMaterial[i] = sideMaterial;
        this.light[i] = (byte) light;
        count[cell] = (byte) (n + 1);
    }

    /** Water standing up to {@code top} (inclusive) over the cell's ground. */
    public void setWater(int cell, int top, int material) {
        waterTop[cell] = top;
        waterMaterial[cell] = material;
    }

    public int spans(int cell) {
        return count[cell];
    }

    public int top(int cell, int span) {
        return top[cell * MAX_SPANS + span];
    }

    public int bottom(int cell, int span) {
        return bottom[cell * MAX_SPANS + span];
    }

    public int topMaterial(int cell, int span) {
        return topMaterial[cell * MAX_SPANS + span];
    }

    public int sideMaterial(int cell, int span) {
        return sideMaterial[cell * MAX_SPANS + span];
    }

    public int light(int cell, int span) {
        return light[cell * MAX_SPANS + span] & 0xFF;
    }

    public int waterTop(int cell) {
        return waterTop[cell];
    }

    public int waterMaterial(int cell) {
        return waterMaterial[cell];
    }

    /** The highest solid y in the cell, or {@link #NONE}. */
    public int groundTop(int cell) {
        return count[cell] == 0 ? NONE : top[cell * MAX_SPANS];
    }

    /** The top of what's seen from above: water or ground, or {@link #NONE}. */
    public int surfaceTop(int cell) {
        return Math.max(groundTop(cell), waterTop[cell]);
    }

    /** True if some solid span of the cell covers y. */
    public boolean solidAt(int cell, int y) {
        int base = cell * MAX_SPANS;
        for (int k = 0, n = count[cell]; k < n; k++) {
            if (y <= top[base + k] && y >= bottom[base + k]) return true;
        }
        return false;
    }
}
