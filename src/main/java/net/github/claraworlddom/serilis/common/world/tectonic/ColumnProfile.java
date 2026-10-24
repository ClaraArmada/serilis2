package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

/**
 * Everything one column contains, and the single source of truth for it: rock (its {@link Strata}) up to
 * {@link #height}, water up to {@link #waterLevel}, then air — with optional <b>caps</b>, short runs of layers that
 * surface features (soil, sand, snow, ice...) put in place of the rock or water at the top of those runs, or just
 * above the ground (loose rocks). Block placement, heightmaps, base-height queries and previews all read columns
 * through this class. Materials are packed ids (see {@link Material#with}).
 */
public final class ColumnProfile {
    private static final int MAX_CAPS = 4;

    private final int height;
    private final int waterLevel;
    private final boolean onMap;
    private final Strata strata;
    // caps: each has a top y and its layers from the top down; earlier caps win where they overlap
    private final int[] capTops = new int[MAX_CAPS];
    private final int[][] capLayers = new int[MAX_CAPS][];
    private int caps;

    public ColumnProfile(int height, int waterLevel, boolean onMap, Strata strata) {
        this.height = height;
        this.waterLevel = waterLevel;
        this.onMap = onMap;
        this.strata = strata;
    }

    public int height() {
        return height;
    }

    /** Water surface, or {@link TectonicTerrain#NO_WATER} if the column is dry. */
    public int waterLevel() {
        return waterLevel;
    }

    public boolean onMap() {
        return onMap;
    }

    public boolean hasWater() {
        return waterLevel > height;
    }

    public Strata strata() {
        return strata;
    }

    /** Rock index (see {@link net.github.claraworlddom.serilis.common.world.geology.RockType#byIndex}) at {@code y}. */
    public int rockAt(int y) {
        return strata.rockAt(y);
    }

    /** Puts {@code layers} (packed ids, top first) in place of whatever the column holds from {@code top} downwards. */
    public void cap(int top, int... layers) {
        if (layers.length == 0 || caps >= MAX_CAPS) return;
        capTops[caps] = top;
        capLayers[caps] = layers;
        caps++;
    }

    /** Packed material id at {@code y}. */
    public int material(int y) {
        if (!onMap) return Material.AIR.id();
        for (int c = 0; c < caps; c++) {
            int depth = capTops[c] - y;
            if (depth >= 0 && depth < capLayers[c].length) return capLayers[c][depth];
        }
        if (y <= height) return Material.ROCK.with(strata.rockAt(y));
        return y <= waterLevel ? Material.WATER.id() : Material.AIR.id();
    }

    /** Highest non-air block, water and loose rocks included (what surface style heightmaps and maps see). */
    public int topNonAirY() {
        int top = Math.max(height, waterLevel);
        for (int c = 0; c < caps; c++) {
            for (int k = 0; k < capLayers[c].length; k++) {
                if (capLayers[c][k] != Material.AIR.id() && capTops[c] - k > top) top = capTops[c] - k;
            }
        }
        return top;
    }

    /** Highest solid block (what ocean-floor style heightmaps see): rock, ice formed on water, a loose rock. */
    public int topSolidY() {
        int top = height;
        for (int c = 0; c < caps; c++) {
            for (int k = 0; k < capLayers[c].length; k++) {
                if (Material.kind(capLayers[c][k]).solid() && capTops[c] - k > top) top = capTops[c] - k;
            }
        }
        return top;
    }

    /**
     * The highest y below {@code y} that may hold something other than open water: the ground's top or a cap block.
     * Lets scans skip straight through deep water.
     */
    public int nextBelowWater(int y) {
        int next = height;
        for (int c = 0; c < caps; c++) {
            for (int k = 0; k < capLayers[c].length; k++) {
                int capY = capTops[c] - k;
                if (capY < y && capY > next) next = capY;
            }
        }
        return Math.min(next, y - 1);
    }

    /** The material of the ground or water surface seen from above (ignoring loose rocks lying on it). */
    public int surfaceMaterial() {
        return material(Math.max(height, waterLevel));
    }

    /** Lowest and highest y covered by caps, or {Integer.MAX_VALUE, Integer.MIN_VALUE} if none. */
    int capBottom() {
        int bottom = Integer.MAX_VALUE;
        for (int c = 0; c < caps; c++) bottom = Math.min(bottom, capTops[c] - capLayers[c].length + 1);
        return bottom;
    }

    int capTop() {
        int top = Integer.MIN_VALUE;
        for (int c = 0; c < caps; c++) top = Math.max(top, capTops[c]);
        return top;
    }
}
