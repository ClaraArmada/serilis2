package net.github.claraworlddom.serilis.common.world.lod;

import java.util.function.IntUnaryOperator;

import static net.github.claraworlddom.serilis.common.world.lod.LodMesh.*;
import static net.github.claraworlddom.serilis.common.world.lod.LodTile.BORDER;
import static net.github.claraworlddom.serilis.common.world.lod.LodTile.CELLS;
import static net.github.claraworlddom.serilis.common.world.lod.LodTile.UNITS;

/**
 * Turns a tile's {@link LodColumns} into quads ({@link LodMesh}), in one of two styles:
 * <ul>
 *     <li>{@link Style#BLOCKS}: boxes, as the world looks up close: greedy-merged tops, side faces where a column stands
 *     above its neighbour (overhangs and caves included), undersides of overhangs. Faces carry a palette material, so
 *     they can be textured.</li>
 *     <li>{@link Style#SMOOTH}: a sloped surface through the cell corners, as for distant terrain: far fewer polygons
 *     than blocks, merged into large quads wherever the ground is flat enough (a quadtree), colours blended per
 *     corner, and skirts along tile edges to cover height disagreements. Deep sea floor is retained by default
 *     for transparent water and submerged cameras.</li>
 * </ul>
 * Water surfaces are greedy-merged flat quads in both styles. Pure Java and stateless (one instance can serve all
 * threads).
 */
public final class LodMesher {
    public enum Style {BLOCKS, SMOOTH}

    /** Beyond this depth (blocks, plus a little per cell size) smooth meshes skip the sea floor. */
    private static final int DEEP_WATER = 6;
    /** Water surfaces sit this many y units below the block top, like still water. */
    private static final int WATER_SURFACE = 1;
    private static final int FULL_SHADE = 255;
    private static final int RIM_MAX_LEVEL = 2;

    private final IntUnaryOperator colours;
    private final boolean retainSeafloor;

    /** @param colours a palette material's colour, 0xRRGGBB (for smooth meshes) */
    public LodMesher(IntUnaryOperator colours) {
        this(colours,true);
    }

    public LodMesher(IntUnaryOperator colours, boolean retainSeafloor) {
        this.colours = colours;
        this.retainSeafloor = retainSeafloor;
    }

    public LodMesh mesh(LodColumns c, Style style) {
        Builder opaque = new Builder(), water = new Builder();
        if (style == Style.BLOCKS) {
            tops(c, opaque);
            sides(c, opaque);
            undersides(c, opaque);
            blockWater(c, water);
        } else {
            new Smooth(c).build(opaque, water);
        }
        int minY = Math.min(opaque.minY, water.minY), maxY = Math.max(opaque.maxY, water.maxY);
        return new LodMesh(opaque.toArray(), water.toArray(false), minY, maxY);
    }

    private static int u(int cell) {
        return (cell + BORDER) * UNITS;
    }

    // ---------------------------------------------------------------- blocks

    private static void tops(LodColumns c, Builder out) {
        boolean[] done = new boolean[CELLS * CELLS];
        for (int z = 0; z < CELLS; z++) {
            for (int x = 0; x < CELLS; x++) {
                int cell = LodColumns.cell(x, z);
                if (done[z * CELLS + x] || c.spans(cell) == 0) continue;
                int top = c.top(cell, 0), material = c.topMaterial(cell, 0), light = c.light(cell, 0);
                int w = 1;
                while (x + w < CELLS && !done[z * CELLS + x + w] && sameTop(c, LodColumns.cell(x + w, z), top, material, light)) w++;
                int h = 1;
                grow:
                while (z + h < CELLS) {
                    for (int k = 0; k < w; k++) {
                        if (done[(z + h) * CELLS + x + k] || !sameTop(c, LodColumns.cell(x + k, z + h), top, material, light)) break grow;
                    }
                    h++;
                }
                for (int dz = 0; dz < h; dz++) for (int dx = 0; dx < w; dx++) done[(z + dz) * CELLS + x + dx] = true;
                up(out, u(x), u(z), u(x + w), u(z + h), (top + 1) * Y_UNITS, material, light, 0);
            }
        }
        // the tops of lower spans (cave and overhang floors): rare, one quad per cell
        for (int z = 0; z < CELLS; z++) {
            for (int x = 0; x < CELLS; x++) {
                int cell = LodColumns.cell(x, z);
                for (int k = 1, n = c.spans(cell); k < n; k++) {
                    up(out, u(x), u(z), u(x + 1), u(z + 1), (c.top(cell, k) + 1) * Y_UNITS, c.topMaterial(cell, k), c.light(cell, k), 0);
                }
            }
        }
    }

    private static boolean sameTop(LodColumns c, int cell, int top, int material, int light) {
        return c.spans(cell) > 0 && c.top(cell, 0) == top && c.topMaterial(cell, 0) == material && c.light(cell, 0) == light;
    }

    private static void up(Builder out, int x0, int z0, int x1, int z1, int y, int material, int light, int aux) {
        out.vertex(x0, z0, y, FULL_SHADE, FACE_UP, 0, material, light, aux);
        out.vertex(x0, z1, y, FULL_SHADE, FACE_UP, 0, material, light, aux);
        out.vertex(x1, z1, y, FULL_SHADE, FACE_UP, 0, material, light, aux);
        out.vertex(x1, z0, y, FULL_SHADE, FACE_UP, 0, material, light, aux);
    }

    /** One exposed stretch of a column's side: blocks {@code lo..hi}. */
    private record Side(int lo, int hi, int material, int light) {
    }

    private static final int[][] DIRECTIONS = {{0, -1, FACE_NORTH}, {0, 1, FACE_SOUTH}, {-1, 0, FACE_WEST}, {1, 0, FACE_EAST}};

    private static void sides(LodColumns c, Builder out) {
        for (int[] d : DIRECTIONS) {
            boolean alongX = d[1] != 0; // north/south faces run along x
            for (int row = 0; row < CELLS; row++) {
                java.util.List<Side> run = null;
                int runStart = 0;
                for (int i = 0; i < CELLS; i++) {
                    int x = alongX ? i : row, z = alongX ? row : i;
                    // along the tile's edge the neighbour belongs to another tile, maybe of another level that samples
                    // it differently: walls there reach a little lower (a skirt), so no crack shows between the tiles
                    int nx = x + d[0], nz = z + d[1];
                    boolean edge = nx < 0 || nz < 0 || nx >= CELLS || nz >= CELLS;
                    java.util.List<Side> sides = exposed(c, LodColumns.cell(x, z), LodColumns.cell(nx, nz), edge ? 2 * c.cellSize() + 2 : 0);
                    // neighbouring columns with the same walls merge into one stretch of quads
                    if (run != null && !run.equals(sides)) {
                        for (Side s : run) sideQuad(out, d[2], alongX, row, runStart, i, s);
                        run = null;
                    }
                    if (run == null && !sides.isEmpty()) {
                        run = sides;
                        runStart = i;
                    }
                }
                if (run != null) for (Side s : run) sideQuad(out, d[2], alongX, row, runStart, CELLS, s);
            }
        }
    }

    /**
     * The parts of {@code cell}'s spans not covered by {@code neighbour}'s, as seen from the neighbour's side, with the
     * neighbour's tops lowered by {@code skirt} blocks.
     */
    private static java.util.List<Side> exposed(LodColumns c, int cell, int neighbour, int skirt) {
        java.util.List<Side> result = new java.util.ArrayList<>(2);
        int spans = c.spans(cell), others = c.spans(neighbour);
        for (int k = 0; k < spans; k++) {
            int lo = c.bottom(cell, k), hi = c.top(cell, k);
            // off the map there's nothing to stand against: show a short wall rather than one down to bedrock
            if (others == 0) lo = Math.max(lo, hi - 8 * c.cellSize());
            int y = hi;
            for (int j = 0; j < others && y >= lo; j++) {
                int nt = c.top(neighbour, j) - (j == 0 ? skirt : 0), nb = c.bottom(neighbour, j);
                if (nb > y) continue;
                if (nt < y) addSide(result, c, cell, k, Math.max(nt + 1, lo), y);
                y = Math.min(y, nb - 1);
            }
            if (y >= lo && lo > LodColumns.DEEP) addSide(result, c, cell, k, lo, y);
        }
        return result;
    }

    private static void addSide(java.util.List<Side> out, LodColumns c, int cell, int span, int lo, int hi) {
        if (hi < lo) return;
        int light = c.light(cell, span), side = c.sideMaterial(cell, span);
        // near by, the top block keeps its own material on the side (a rim of grass or snow over the cliff)
        if (hi == c.top(cell, span) && hi > lo && c.level <= RIM_MAX_LEVEL && c.topMaterial(cell, span) != side) {
            out.add(new Side(hi, hi, c.topMaterial(cell, span), light));
            out.add(new Side(lo, hi - 1, side, light));
        } else {
            out.add(new Side(lo, hi, hi == c.top(cell, span) && hi == lo ? c.topMaterial(cell, span) : side, light));
        }
    }

    private static void sideQuad(Builder out, int face, boolean alongX, int row, int from, int to, Side s) {
        int y0 = s.lo * Y_UNITS, y1 = (s.hi + 1) * Y_UNITS;
        int a0 = u(from), a1 = u(to);
        switch (face) {
            case FACE_NORTH -> {
                int z = u(row);
                quad(out, face, s, a0, z, y0, a0, z, y1, a1, z, y1, a1, z, y0);
            }
            case FACE_SOUTH -> {
                int z = u(row + 1);
                quad(out, face, s, a1, z, y0, a1, z, y1, a0, z, y1, a0, z, y0);
            }
            case FACE_WEST -> {
                int x = u(row);
                quad(out, face, s, x, a1, y0, x, a1, y1, x, a0, y1, x, a0, y0);
            }
            default -> {
                int x = u(row + 1);
                quad(out, face, s, x, a0, y0, x, a0, y1, x, a1, y1, x, a1, y0);
            }
        }
    }

    private static void quad(Builder out, int face, Side s, int... xzy) {
        for (int v = 0; v < 4; v++) out.vertex(xzy[v * 3], xzy[v * 3 + 1], xzy[v * 3 + 2], FULL_SHADE, face, 0, s.material, s.light, 0);
    }

    private static void undersides(LodColumns c, Builder out) {
        for (int z = 0; z < CELLS; z++) {
            for (int x = 0; x < CELLS; x++) {
                int cell = LodColumns.cell(x, z);
                for (int k = 0, n = c.spans(cell); k < n - 1; k++) {
                    int y = c.bottom(cell, k) * Y_UNITS, material = c.sideMaterial(cell, k), light = c.light(cell, k + 1);
                    int x0 = u(x), x1 = u(x + 1), z0 = u(z), z1 = u(z + 1);
                    out.vertex(x1, z0, y, FULL_SHADE, FACE_DOWN, 0, material, light, 0);
                    out.vertex(x1, z1, y, FULL_SHADE, FACE_DOWN, 0, material, light, 0);
                    out.vertex(x0, z1, y, FULL_SHADE, FACE_DOWN, 0, material, light, 0);
                    out.vertex(x0, z0, y, FULL_SHADE, FACE_DOWN, 0, material, light, 0);
                }
            }
        }
    }

    private static void blockWater(LodColumns c, Builder out) {
        boolean[] done = new boolean[CELLS * CELLS];
        for (int z = 0; z < CELLS; z++) {
            for (int x = 0; x < CELLS; x++) {
                int cell = LodColumns.cell(x, z);
                if (done[z * CELLS + x] || !hasWater(c, cell)) continue;
                int level = c.waterTop(cell), material = c.waterMaterial(cell);
                int w = 1;
                while (x + w < CELLS && !done[z * CELLS + x + w] && sameWater(c, LodColumns.cell(x + w, z), level, material)) w++;
                int h = 1;
                grow:
                while (z + h < CELLS) {
                    for (int k = 0; k < w; k++) {
                        if (done[(z + h) * CELLS + x + k] || !sameWater(c, LodColumns.cell(x + k, z + h), level, material)) break grow;
                    }
                    h++;
                }
                for (int dz = 0; dz < h; dz++) for (int dx = 0; dx < w; dx++) done[(z + dz) * CELLS + x + dx] = true;
                int y = (level + 1) * Y_UNITS - WATER_SURFACE;
                out.vertex(u(x), u(z), y, FULL_SHADE, FACE_UP, 0, material, LodColumns.SKY, depth(c, LodColumns.cell(x, z)));
                out.vertex(u(x), u(z + h), y, FULL_SHADE, FACE_UP, 0, material, LodColumns.SKY, depth(c, LodColumns.cell(x, z + h - 1)));
                out.vertex(u(x + w), u(z + h), y, FULL_SHADE, FACE_UP, 0, material, LodColumns.SKY, depth(c, LodColumns.cell(x + w - 1, z + h - 1)));
                out.vertex(u(x + w), u(z), y, FULL_SHADE, FACE_UP, 0, material, LodColumns.SKY, depth(c, LodColumns.cell(x + w - 1, z)));
            }
        }
    }

    private static boolean hasWater(LodColumns c, int cell) {
        return c.waterTop(cell) != LodColumns.NONE && c.waterTop(cell) > c.groundTop(cell);
    }

    private static boolean sameWater(LodColumns c, int cell, int level, int material) {
        return hasWater(c, cell) && c.waterTop(cell) == level && c.waterMaterial(cell) == material;
    }

    private static int depth(LodColumns c, int cell) {
        int ground = c.groundTop(cell);
        return ground == LodColumns.NONE ? 255 : Math.clamp(c.waterTop(cell) - ground, 0, 255);
    }

    // ---------------------------------------------------------------- smooth

    /**
     * A corner where dry ground at or above the water's level meets water (4 December 2026). Averaging the cells'
     * tops put it under the water's surface (a sand flat flush with the sea and the floor of a channel beside it:
     * (62 + 63) / 2 against a surface at 62.75), so the water drawn over the shore ring drowned whole flats at a
     * distance. Now the corner's height follows how much of the land around it is dry ({@code dry}, 0..1: the four
     * cells' shares, sampled inside shore cells by the sampler): half a block above the surface for each half of
     * dry land over half, below it for less. The coastline, where the smooth ground crosses the water's plane, then
     * lies where half the land around is dry, inside the cells and following the sampled shore rather than cell
     * edges and diagonals. Ground already higher (or lower, on the wet side) keeps its height.
     */
    /** Dry ground this far below the water's level, or less, still shows above it at a shore (dry land below sea level). */
    static final int SHORE_BELOW = 2;

    static double filteredHeight(double centre, double wide, int cell) {
        double residual = centre - wide;
        return wide + Math.clamp(residual * 0.35, -0.5 * cell, 0.5 * cell);
    }

    static double shore(double average, int level, double dry) {
        double surface = level + 1 - WATER_SURFACE / (double) Y_UNITS;
        if (Math.abs(dry - 0.5) < 1e-6) return Math.max(average, surface + 0.05);
        double target = surface + (dry - 0.5);
        return dry > 0.5 ? Math.max(average, target) : Math.min(average, target);
    }

    /** Corner values for a smooth mesh, and the quadtree that merges them. */
    private final class Smooth {
        private static final int N = CELLS + 1; // corners per edge
        private final LodColumns c;
        private final int cell;
        private final double[] height = new double[N * N];
        private final int[] colour = new int[N * N];
        private final int[] light = new int[N * N];
        private final int[] shade = new int[N * N];
        private final int[] waterLevel = new int[N * N];
        private final int[] waterDepth = new int[N * N];
        /** Per inner cell: ground shown (not off the map, not deep under water); water level shown (or NONE). */
        private final boolean[] ground = new boolean[CELLS * CELLS];
        private final int[] water = new int[CELLS * CELLS];
        private final int waterMaterial;
        private final double tolerance;

        Smooth(LodColumns c) {
            this.c = c;
            this.cell = c.cellSize();
            this.tolerance = Math.max(0.3, 0.3 * cell);
            int someWater = 0;
            for (int z = 0; z < CELLS; z++) {
                for (int x = 0; x < CELLS; x++) {
                    int i = LodColumns.cell(x, z), g = c.groundTop(i);
                    boolean deep = c.waterTop(i) != LodColumns.NONE && c.waterTop(i) - g > DEEP_WATER + 2 * cell;
                    ground[z * CELLS + x] = g != LodColumns.NONE && (retainSeafloor || !deep);
                    // water also covers a ring of dry cells, at its own level: the smooth shore dips under it
                    int level = LodColumns.NONE;
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int n = LodColumns.cell(x + dx, z + dz);
                            if (hasWater(c, n)) {
                                level = Math.max(level, c.waterTop(n));
                                someWater = c.waterMaterial(n);
                            }
                        }
                    }
                    water[z * CELLS + x] = level;
                }
            }
            this.waterMaterial = someWater;
            for (int j = 0; j < N; j++) {
                for (int i = 0; i < N; i++) corner(i, j);
            }
        }

        private void corner(int i, int j) {
            double sum = 0;
            int n = 0, r = 0, g = 0, b = 0, sky = 0, level = LodColumns.NONE, lowestDry = Integer.MAX_VALUE, dry = 0;
            double share = 0;
            for (int dz = -1; dz <= 0; dz++) {
                for (int dx = -1; dx <= 0; dx++) {
                    int k = LodColumns.cell(i + dx, j + dz), top = c.groundTop(k);
                    if (top == LodColumns.NONE) continue;
                    sum += top + 1;
                    share += c.dryShare(k);
                    if (!hasWater(c, k)) {
                        dry++;
                        lowestDry = Math.min(lowestDry, top);
                    }
                    int rgb = colours.applyAsInt(c.topMaterial(k, 0));
                    r += (rgb >> 16) & 255;
                    g += (rgb >> 8) & 255;
                    b += rgb & 255;
                    sky = Math.max(sky, c.light(k, 0));
                    if (hasWater(c, k)) level = Math.max(level, c.waterTop(k));
                    n++;
                }
            }
            int at = j * N + i;
            height[at] = n == 0 ? 0 : sum / n;
            // the water this corner's ground meets: its own cells' or, for a corner of a dry cell the shore ring's
            // water covers, the ring's (else the ring's square edge shows where low ground stays under its plane)
            int shoreLevel = level != LodColumns.NONE || dry == 0 ? level : ringLevel(i, j);
            if (shoreLevel != LodColumns.NONE && dry > 0 && lowestDry >= shoreLevel - SHORE_BELOW)
                height[at] = shore(height[at], shoreLevel, share / n);
            colour[at] = n == 0 ? 0 : (r / n) << 16 | (g / n) << 8 | (b / n);
            if (cell >= 8 && n == 4 && dry == 4) filterLand(i, j, at, lowestDry);
            light[at] = sky;
            waterLevel[at] = level;
            waterDepth[at] = level == LodColumns.NONE ? 0 : (int) Math.clamp(level + 1 - height[at], 0, 255);
            shade[at] = shade(slope(i, j, true), slope(i, j, false));
        }

        /** The water level drawn over the cells around corner (i, j) by the shore ring (wet cells within one), or NONE. */
        // A two-cell halo gives the same 4x4 stencil on both sides of every tile boundary.
        // Filter material independently of relief. A single high sample should not turn into
        // a needle, but a sustained cliff or a planar slope should retain its elevation.
        private void filterLand(int i, int j, int at, int floor) {
            double weight = 0, red = 0, green = 0, blue = 0, h = 0;
            for (int z = -2; z <= 1; z++) for (int x = -2; x <= 1; x++) {
                int k = LodColumns.cell(i + x, j + z), y = c.groundTop(k);
                if (y == LodColumns.NONE || hasWater(c, k)) continue;
                int rgb = colours.applyAsInt(c.topMaterial(k, 0));
                double a = (x == -1 || x == 0 ? 2 : 1) * (z == -1 || z == 0 ? 2 : 1);
                red += a * (rgb >> 16 & 255);
                green += a * (rgb >> 8 & 255);
                blue += a * (rgb & 255);
                h += a * (y + 1);
                weight += a;
            }
            colour[at] = (int) (red / weight) << 16 | (int) (green / weight) << 8 | (int) (blue / weight);
            if (weight == 36 && height[at] - floor > cell * 0.4)
                height[at] = filteredHeight(height[at], h / weight, cell);
        }

        private int ringLevel(int i, int j) {
            // not on the tile's edge: the tile beside it can't see the same cells, and both must agree on the corner
            if (i == 0 || j == 0 || i == CELLS || j == CELLS) return LodColumns.NONE;
            int lo = -LodTile.BORDER, hi = CELLS - 1 + LodTile.BORDER, level = LodColumns.NONE;
            for (int z = j - 2; z <= j + 1; z++) {
                for (int x = i - 2; x <= i + 1; x++) {
                    if (x < lo || x > hi || z < lo || z > hi) continue;
                    int k = LodColumns.cell(x, z);
                    if (hasWater(c, k)) level = Math.max(level, c.waterTop(k));
                }
            }
            return level;
        }

        /** Ground slope at a corner, from the surrounding cells' tops (x or z). */
        private double slope(int i, int j, boolean alongX) {
            int a0 = alongX ? LodColumns.cell(i - 1, j - 1) : LodColumns.cell(i - 1, j - 1);
            int a1 = alongX ? LodColumns.cell(i - 1, j) : LodColumns.cell(i, j - 1);
            int b0 = alongX ? LodColumns.cell(i, j - 1) : LodColumns.cell(i - 1, j);
            int b1 = LodColumns.cell(i, j);
            double low = top(a0) + top(a1), high = top(b0) + top(b1);
            return (high - low) / (2.0 * cell);
        }

        private double top(int k) {
            int t = c.groundTop(k);
            return t == LodColumns.NONE ? 0 : t;
        }

        /** Like the game's directional shading (top 1, east-west 0.6, north-south 0.8), blended by the normal. */
        private static int shade(double dx, double dz) {
            double nx = -dx, ny = 1, nz = -dz, len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            nx /= len;
            ny /= len;
            nz /= len;
            double s = ny * ny + nx * nx * 0.6 + nz * nz * 0.8;
            return (int) Math.round(Math.clamp(s, 0, 1) * 255);
        }

        void build(Builder opaque, Builder waterOut) {
            java.util.List<int[]> leaves = new java.util.ArrayList<>();
            groundNode(0, 0, CELLS, leaves);
            // every leaf's corners are vertices; a big leaf takes in its smaller neighbours' corners along its edges,
            // so there are no T-junctions (and no cracks where the neighbours' corners sit off its plane)
            boolean[] used = new boolean[N * N];
            for (int[] leaf : leaves) {
                int x = leaf[0], z = leaf[1], s = leaf[2];
                used[z * N + x] = used[z * N + x + s] = used[(z + s) * N + x] = used[(z + s) * N + x + s] = true;
            }
            for (int[] leaf : leaves) groundLeaf(opaque, leaf[0], leaf[1], leaf[2], used);
            waterNode(0, 0, CELLS, waterOut);
            skirts(opaque);
        }

        /** Merges the ground into leaves {x, z, size}: one per block that is all shown and flat enough. */
        private void groundNode(int x, int z, int size, java.util.List<int[]> leaves) {
            boolean all = true, any = false;
            for (int dz = 0; dz < size; dz++) {
                for (int dx = 0; dx < size; dx++) {
                    boolean shown = ground[(z + dz) * CELLS + x + dx];
                    all &= shown;
                    any |= shown;
                }
            }
            if (!any) return;
            if (all && (size == 1 || flat(x, z, size))) {
                leaves.add(new int[]{x, z, size});
                return;
            }
            int half = size / 2;
            for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) groundNode(x + dx * half, z + dz * half, half, leaves);
        }

        /** A leaf as one quad, or as a fan around its centre if neighbours have vertices along its edges. */
        private void groundLeaf(Builder out, int x, int z, int size, boolean[] used) {
            // the perimeter in the winding of an upward face: west edge south-going, south edge east-going, then back
            java.util.List<int[]> ring = new java.util.ArrayList<>(8);
            for (int k = 0; k < size; k++) if (k == 0 || used[(z + k) * N + x]) ring.add(new int[]{x, z + k});
            for (int k = 0; k < size; k++) if (k == 0 || used[(z + size) * N + x + k]) ring.add(new int[]{x + k, z + size});
            for (int k = size; k > 0; k--) if (k == size || used[(z + k) * N + x + size]) ring.add(new int[]{x + size, z + k});
            for (int k = size; k > 0; k--) if (k == size || used[z * N + x + k]) ring.add(new int[]{x + k, z});
            if (ring.size() == 4) {
                groundQuad(out, x, z, size);
                return;
            }
            int a = z * N + x, b = z * N + x + size, d = (z + size) * N + x, e = (z + size) * N + x + size;
            double centreHeight = (height[a] + height[b] + height[d] + height[e]) / 4;
            int centreShade = (shade[a] + shade[b] + shade[d] + shade[e]) / 4;
            int centreColour = 0;
            for (int shift = 0; shift <= 16; shift += 8) {
                centreColour |= ((channel(a, shift) + channel(b, shift) + channel(d, shift) + channel(e, shift)) / 4) << shift;
            }
            int centreLight = Math.max(Math.max(light[a], light[b]), Math.max(light[d], light[e]));
            int cx = u(x) + size * UNITS / 2, cz = u(z) + size * UNITS / 2, cy = (int) Math.round(centreHeight * Y_UNITS);
            for (int k = 0; k < ring.size(); k++) {
                int[] p = ring.get(k), q = ring.get((k + 1) % ring.size());
                vertex(out, p[0], p[1]);
                vertex(out, q[0], q[1]);
                out.vertex(cx, cz, cy, centreShade, FACE_SMOOTH, FLAG_RGB, rgb565(centreColour), centreLight, 0);
                out.vertex(cx, cz, cy, centreShade, FACE_SMOOTH, FLAG_RGB, rgb565(centreColour), centreLight, 0);
            }
        }

        /** One quad for the block if it's all water at one level, else its four quarters. */
        private void waterNode(int x, int z, int size, Builder out) {
            int level = water[z * CELLS + x];
            boolean all = level != LodColumns.NONE, any = false;
            for (int dz = 0; dz < size; dz++) {
                for (int dx = 0; dx < size; dx++) {
                    int w = water[(z + dz) * CELLS + x + dx];
                    all &= w == level;
                    any |= w != LodColumns.NONE;
                }
            }
            if (!any) return;
            if (all) {
                waterQuad(out, x, z, size, level);
                return;
            }
            int half = size / 2;
            for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) waterNode(x + dx * half, z + dz * half, half, out);
        }

        /** True if every corner in the block lies within tolerance of the block's corner plane, colour and light too. */
        private boolean flat(int x, int z, int size) {
            int a = z * N + x, b = z * N + x + size, d = (z + size) * N + x, e = (z + size) * N + x + size;
            for (int j = 0; j <= size; j++) {
                for (int i = 0; i <= size; i++) {
                    double fx = i / (double) size, fz = j / (double) size;
                    int at = (z + j) * N + x + i;
                    double expect = lerp(fz, lerp(fx, height[a], height[b]), lerp(fx, height[d], height[e]));
                    if (Math.abs(height[at] - expect) > tolerance) return false;
                    if (light[at] != light[a]) return false;
                    for (int shift = 0; shift <= 16; shift += 8) {
                        double ce = lerp(fz, lerp(fx, channel(a, shift), channel(b, shift)), lerp(fx, channel(d, shift), channel(e, shift)));
                        if (Math.abs(channel(at, shift) - ce) > 10) return false;
                    }
                    if (Math.abs(shade[at] - lerp(fz, lerp(fx, shade[a], shade[b]), lerp(fx, shade[d], shade[e]))) > 12) return false;
                }
            }
            return true;
        }

        private int channel(int at, int shift) {
            return (colour[at] >> shift) & 255;
        }

        private void groundQuad(Builder out, int x, int z, int size) {
            vertex(out, x, z);
            vertex(out, x, z + size);
            vertex(out, x + size, z + size);
            vertex(out, x + size, z);
        }

        private void vertex(Builder out, int i, int j) {
            int at = j * N + i;
            out.vertex(u(i), u(j), (int) Math.round(height[at] * Y_UNITS), shade[at], FACE_SMOOTH, FLAG_RGB, rgb565(colour[at]), light[at], 0);
        }

        private void waterQuad(Builder out, int x, int z, int size, int level) {
            int y = (level + 1) * Y_UNITS - WATER_SURFACE;
            int[][] corners = {{x, z}, {x, z + size}, {x + size, z + size}, {x + size, z}};
            for (int[] p : corners) {
                int at = p[1] * N + p[0];
                int depth = waterLevel[at] == LodColumns.NONE ? 0 : waterDepth[at];
                out.vertex(u(p[0]), u(p[1]), y, FULL_SHADE, FACE_UP, 0, waterMaterial, LodColumns.SKY, depth);
            }
        }

        /** Curtains hanging from the tile's edges, hiding cracks against coarser or finer neighbours. */
        private void skirts(Builder out) {
            int drop = (2 * cell + 2) * Y_UNITS;
            for (int k = 0; k < CELLS; k++) {
                if (ground[k]) skirt(out, k, 0, k + 1, 0, FACE_NORTH, drop);
                if (ground[(CELLS - 1) * CELLS + k]) skirt(out, k + 1, CELLS, k, CELLS, FACE_SOUTH, drop);
                if (ground[k * CELLS]) skirt(out, 0, k + 1, 0, k, FACE_WEST, drop);
                if (ground[k * CELLS + CELLS - 1]) skirt(out, CELLS, k, CELLS, k + 1, FACE_EAST, drop);
            }
        }

        /** A skirt below the edge from corner (i0, j0) to (i1, j1), wound to face outwards. */
        private void skirt(Builder out, int i0, int j0, int i1, int j1, int face, int drop) {
            int a = j0 * N + i0, b = j1 * N + i1;
            int ya = (int) Math.round(height[a] * Y_UNITS), yb = (int) Math.round(height[b] * Y_UNITS);
            out.vertex(u(i0), u(j0), ya - drop, shade[a], FACE_SMOOTH, FLAG_RGB, rgb565(colour[a]), light[a], 0);
            out.vertex(u(i0), u(j0), ya, shade[a], FACE_SMOOTH, FLAG_RGB, rgb565(colour[a]), light[a], 0);
            out.vertex(u(i1), u(j1), yb, shade[b], FACE_SMOOTH, FLAG_RGB, rgb565(colour[b]), light[b], 0);
            out.vertex(u(i1), u(j1), yb - drop, shade[b], FACE_SMOOTH, FLAG_RGB, rgb565(colour[b]), light[b], 0);
        }
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }
}
