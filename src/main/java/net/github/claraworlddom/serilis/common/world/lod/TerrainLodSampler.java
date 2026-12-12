package net.github.claraworlddom.serilis.common.world.lod;

import net.github.claraworlddom.serilis.common.world.geology.Organism;

import net.github.claraworlddom.serilis.common.world.tectonic.ColumnProfile;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.function.BooleanSupplier;
import java.util.concurrent.CancellationException;

/**
 * Fills LoD tiles straight from the terrain functions, without generating any chunks (the advantage of a world made
 * of closed-form functions: any column, anywhere, at any spacing).
 * <ul>
 *     <li>Levels 0 and 1 (cells of 1-2 blocks) use the exact columns, sixteen by sixteen like chunk generation.</li>
 *     <li>Coarser levels take every cell's height and water from {@link TectonicTerrain#lodColumnAt} (the eroded height
 *     without the sub-cell detail), and the surface (soil, sand, snow, ice, bare rock) from full column profiles on
 *     every other cell, shared with the neighbours: materials are the costly part, and they vary slowly.</li>
 * </ul>
 * Each cell becomes one span of ground (its top material, and the rock or soil seen on its sides) and maybe a water
 * surface. Thread-safe (the terrain is).
 */
public final class TerrainLodSampler {
    /** Cells this size or smaller use exact columns. */
    private static final int EXACT_CELL = 2;
    /** Below the top, the depth whose material shows on a column's sides (under the soil). */
    private static final int SIDE_DEPTH = 5;

    private final TerrainSections terrain;
    private final IntUnaryOperator palette;
    private final int water;

    /** @param palette a packed terrain material ({@link Material}) to its palette index */
    public TerrainLodSampler(TerrainSections terrain, IntUnaryOperator palette) {
        this.terrain = terrain;
        this.palette = palette;
        this.water = palette.applyAsInt(Material.WATER.id());
    }

    public TerrainSections terrain() {
        return terrain;
    }

    /** Fills every cell of the tile at {@code level}, {@code (tileX, tileZ)} (canonical coordinates), border included. */
    public void fill(LodColumns c, int tileX, int tileZ) {
        fill(c, tileX, tileZ, () -> false);
    }

    public void fill(LodColumns c, int tileX, int tileZ, BooleanSupplier cancelled) {
        int cell = c.cellSize();
        int originX = tileX * LodTile.span(c.level), originZ = tileZ * LodTile.span(c.level);
        if (cell <= EXACT_CELL) {
            fillExact(c, originX, originZ, cell, cancelled);
        } else {
            fillSampled(c, originX, originZ, cell, cancelled);
        }
    }

    private void fillExact(LodColumns c, int originX, int originZ, int cell, BooleanSupplier cancelled) {
        Map<Long, TerrainSections.Footprint> footprints = new HashMap<>();
        for (int z = -LodTile.BORDER; z < LodTile.CELLS + LodTile.BORDER; z++) {
            if (cancelled.getAsBoolean()) throw new CancellationException();
            for (int x = -LodTile.BORDER; x < LodTile.CELLS + LodTile.BORDER; x++) {
                int bx = originX + x * cell + cell / 2, bz = originZ + z * cell + cell / 2;
                bx = terrain.terrain().shape().canonicalX(bx);
                int sx = Math.floorDiv(bx, TerrainSections.SIZE), sz = Math.floorDiv(bz, TerrainSections.SIZE);
                TerrainSections.Footprint footprint = footprints.computeIfAbsent(((long) sx << 32) | (sz & 0xFFFFFFFFL),
                        k -> terrain.footprint(sx, sz));
                ColumnProfile profile = footprint.column(bx - sx * TerrainSections.SIZE, bz - sz * TerrainSections.SIZE);
                apply(c, LodColumns.cell(x, z), profile, profile.height(), profile.waterLevel(), false);
            }
        }
    }

    private void fillSampled(LodColumns c, int originX, int originZ, int cell, BooleanSupplier cancelled) {
        TectonicTerrain tectonic = terrain.terrain();
        int side = LodTile.SIDE;
        // materials on every other cell (the even ones), each shared with the cells up to one step east and south
        ColumnProfile[] donors = new ColumnProfile[(side / 2 + 1) * (side / 2 + 1)];
        for (int z = -LodTile.BORDER; z < LodTile.CELLS + LodTile.BORDER; z++) {
            if (cancelled.getAsBoolean()) throw new CancellationException();
            for (int x = -LodTile.BORDER; x < LodTile.CELLS + LodTile.BORDER; x++) {
                double bx = originX + (x + 0.5) * cell, bz = originZ + (z + 0.5) * cell;
                bx = tectonic.shape().canonicalX((int) Math.floor(bx));
                int at = LodColumns.cell(x, z);
                if (!tectonic.shape().contains((int) Math.floor(bx), (int) Math.floor(bz))) {
                    c.clear(at);
                    continue;
                }
                int[] column = tectonic.lodColumnAt(bx, bz);
                int dx = Math.floorDiv(x + LodTile.BORDER, 2), dz = Math.floorDiv(z + LodTile.BORDER, 2);
                int di = dz * (side / 2 + 1) + dx;
                ColumnProfile donor = donors[di];
                if (donor == null) {
                    // the donor sits on the even cell of the pair, with its own height and water
                    double ex = originX + (dx * 2 - LodTile.BORDER + 0.5) * cell, ez = originZ + (dz * 2 - LodTile.BORDER + 0.5) * cell;
                    ex = tectonic.shape().canonicalX((int) Math.floor(ex));
                    int[] own = ex == bx && ez == bz ? column : tectonic.lodColumnAt(ex, ez);
                    donor = donors[di] = terrain.profile(ex, ez, own[0], own[1], cell);
                }
                apply(c, at, donor, column[0], column[1], true);
            }
        }
        if (shoreSampling) shores(c, originX, originZ, cell, cancelled);
    }

    /** Off only to measure what shore sampling costs (tests and benchmarks). */
    static boolean shoreSampling = true;

    /** Sub-cell points sampled in a shore cell (a square of SHORE_POINTS by SHORE_POINTS, the centre one known). */
    private static final int SHORE_POINTS = 3;

    /**
     * Where a sampled cell's wetness differs from a neighbour's (a coast), how much of it is dry land, from a few
     * points inside it (4 December 2026): smooth meshes then put the coastline where it runs inside the cells, rather
     * than along cell edges and diagonals. Only shore cells pay (a few percent of a coastal tile's cells; heights are
     * {@link TectonicTerrain#lodColumnAt}, about 50 us each).
     */
    private void shores(LodColumns c, int originX, int originZ, int cell, BooleanSupplier cancelled) {
        TectonicTerrain tectonic = terrain.terrain();
        int lo = -LodTile.BORDER, hi = LodTile.CELLS + LodTile.BORDER - 1;
        for (int z = lo; z <= hi; z++) {
            if (cancelled.getAsBoolean()) throw new CancellationException();
            for (int x = lo; x <= hi; x++) {
                int at = LodColumns.cell(x, z);
                if (c.groundTop(at) == LodColumns.NONE) continue;
                // a neighbour beyond the tile's border is looked up, so every tile agrees on which cells are shores
                boolean wet = wet(c, at), shore = false;
                int[][] sides = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
                for (int[] d : sides) {
                    int nx = x + d[0], nz = z + d[1];
                    boolean other = nx < lo || nx > hi || nz < lo || nz > hi
                            ? wetAt(originX + (nx + 0.5) * cell, originZ + (nz + 0.5) * cell) : wet(c, LodColumns.cell(nx, nz));
                    if (other != wet) {
                        shore = true;
                        break;
                    }
                }
                if (!shore) continue;
                int dry = 0, n = 0;
                for (int j = 0; j < SHORE_POINTS; j++) for (int i = 0; i < SHORE_POINTS; i++) {
                    n++;
                    if (i == SHORE_POINTS / 2 && j == SHORE_POINTS / 2) {
                        if (!wet) dry++;
                        continue;
                    }
                    double px = originX + (x + (i + 0.5) / SHORE_POINTS) * cell, pz = originZ + (z + (j + 0.5) / SHORE_POINTS) * cell;
                    if (!wetAt(px, pz)) dry++;
                }
                c.setDryShare(at, dry / (double) n);
            }
        }
    }

    /** Whether the terrain has water over the ground at a point (distant-terrain heights). */
    private boolean wetAt(double x, double z) {
        TectonicTerrain tectonic = terrain.terrain();
        double cx = tectonic.shape().canonicalX((int) Math.floor(x));
        if (!tectonic.shape().contains((int) Math.floor(cx), (int) Math.floor(z))) return false;
        int[] col = tectonic.lodColumnAt(cx, z);
        return col[1] != TectonicTerrain.NO_WATER && col[1] > col[0];
    }

    private static boolean wet(LodColumns c, int at) {
        return c.waterTop(at) != LodColumns.NONE && c.waterTop(at) > c.groundTop(at);
    }

    /**
     * One cell from a column profile, at {@code height} with water up to {@code waterLevel} (the cell's own, which may
     * differ from the profile's when the profile is a neighbour's).
     */
    private void apply(LodColumns c, int at, ColumnProfile profile, int height, int waterLevel, boolean sampled) {
        c.clear(at);
        if (!profile.onMap()) return;
        int shift = height - profile.height();
        // the top: a cap block over the ground (snow, ice on water) if there's a solid one, loose rocks aside
        int top = profile.height();
        int topMaterial = profile.material(top);
        for (int y = profile.height() + 3; y > profile.height(); y--) {
            int m = profile.material(y);
            Material kind = Material.kind(m);
            if (kind.solid() && kind != Material.LOOSE_ROCK && kind != Material.BOULDER) {
                // sampled levels: a stromatolite head is a few blocks wide, and a donor column landing on one raised
                // a whole cell (16-64 blocks) out of the water; there it gives a submerged floor its colour only
                // (and none to a dry neighbour sharing the donor)
                if (sampled && stromatolite(m)) {
                    if (waterLevel != TectonicTerrain.NO_WATER && waterLevel > height) topMaterial = m;
                    break;
                }
                top = y;
                topMaterial = m;
                break;
            }
        }
        // a thin dry carpet (microbial crust, moss) colours the ground it lies on, as it does in the loaded world
        // (without it, distant terrain showed bare ground round the loaded chunks' crusted squares)
        if (top == profile.height()) {
            int cover = profile.material(top + 1);
            if (Material.kind(cover) == Material.LIFE && (Material.variant(cover) & 1) == 0) {
                Organism o = Organism.values()[(Material.variant(cover) >> 1) % Organism.values().length];
                if (o.form == Organism.Form.CARPET) topMaterial = cover;
            }
        }
        // (ice or firn at the water's surface; not the head of a stromatolite reaching it, which made reefs read as
        // ice-flat plates of stromatolite at a distance, 4 December 2026)
        boolean frozen = profile.hasWater() && waterLevel > height && frozenSurface(profile.material(profile.waterLevel()));
        if (frozen) {
            // a frozen lake or sea: the ice is the ground seen from above
            int ice = profile.material(profile.waterLevel());
            c.addSpan(at, waterLevel, LodColumns.DEEP, palette.applyAsInt(ice), palette.applyAsInt(ice), LodColumns.SKY);
            return;
        }
        int sideMaterial = profile.material(profile.height() - SIDE_DEPTH);
        c.addSpan(at, top + shift, LodColumns.DEEP, palette.applyAsInt(topMaterial), palette.applyAsInt(sideMaterial),
                submergedLight(top + shift, waterLevel));
        if (waterLevel != TectonicTerrain.NO_WATER && waterLevel > height) c.setWater(at, waterLevel, water);
    }

    private static final int LIVING_STROMATOLITE = Material.DEPOSIT.with(
            net.github.claraworlddom.serilis.common.world.geology.Deposit.STROMATOLITE.ordinal());
    private static final int FOSSIL_STROMATOLITE = Material.DEPOSIT.with(
            net.github.claraworlddom.serilis.common.world.geology.Deposit.FOSSIL_STROMATOLITE.ordinal());

    static boolean frozenSurface(int material) {
        Material kind = Material.kind(material);
        return kind == Material.ICE || kind == Material.PACKED_ICE || kind == Material.FIRN || kind == Material.SNOW;
    }

    static boolean stromatolite(int material) {
        return material == LIVING_STROMATOLITE || material == FOSSIL_STROMATOLITE
                || material == Material.DEPOSIT.with(net.github.claraworlddom.serilis.common.world.geology.Deposit.THROMBOLITE.ordinal());
    }

    /** Water removes a skylight level per block; a deep bed must not glow with surface daylight. */
    static int submergedLight(int ground, int waterLevel) {
        long depth = Math.max(0L,(long)waterLevel-ground);
        return (15-(int)Math.min(15,depth)) << 4;
    }
}
