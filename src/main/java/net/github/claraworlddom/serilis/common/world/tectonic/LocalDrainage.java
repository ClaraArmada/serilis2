package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Headwater streams inside one routing cell that carries no routed river (revision 3+): the drainage below the coarse
 * river threshold, routed lazily per cell on a small sub-grid and joined to its neighbours at shared points.
 * <ul>
 *     <li>Water already in the cell (sea, lakes, ponds, river tributaries) is a sink: streams end in it.</li>
 *     <li>Otherwise the cell drains through one <b>outlet</b> on its border towards the cell the coarse routing sends
 *     it to. Both cells derive that point from the same two routing points, so the stream leaving one cell enters
 *     the next at exactly the same place and level. If that next cell holds a river, lake or sea, the stream runs on
 *     to it instead.</li>
 *     <li>Upstream cells that drain in through their outlets bring their whole routed catchment as <b>inflow</b>, so
 *     streams grow with their physical upstream area (blocks², rain-weighted) through the hierarchy, up to the size
 *     at which the coarse routing takes over with rivers.</li>
 * </ul>
 * Built from base heights before erosion; the carve keeps water below the actual ground. Immutable once built.
 * Not covered: a stream whose cell drains into internal water never feeds the next cell, and a sub-grid pit on a
 * shared outlet can leave a small level step there.
 */
final class LocalDrainage {
    /** Sub-grid cells per side of a routing cell. */
    static final int SIDE = 12;
    /** Rain-weighted upstream area (blocks²) at which a stream channel starts. */
    static final double STREAM_AREA = 40_000;
    /** Widest stream half-width; wider water is the coarse routing's business. */
    static final double MAX_HALF_WIDTH = 3;
    static final LocalDrainage NONE = new LocalDrainage(new double[0], new RiverCourse[0], 0, 0, 0, 0, false);

    /** Per branch: {upper level, lower level, head half-width, tail half-width}. */
    private final double[] branches;
    private final RiverCourse[] curves;
    /** Bounds of everything this tile can carve, for a cheap rejection test. */
    private final double minX, minZ, maxX, maxZ;
    private final boolean wet;

    private LocalDrainage(double[] branches, RiverCourse[] curves, double minX, double minZ, double maxX, double maxZ, boolean wet) {
        this.branches = branches;
        this.curves = curves;
        this.minX = minX;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxZ = maxZ;
        this.wet = wet;
    }

    /** A point that water enters or leaves the tile through, with its level and the area it brings (0 for sinks). */
    record Port(double x, double z, double level, double area) {
    }

    /**
     * @param x0         west edge of the cell, in the tile's own (unwrapped) frame
     * @param sinkLevels water level before local streams at each sub-cell {@link #point}, or NaN where dry
     * @param outlet     where the cell's water leaves if it holds no water of its own (null: no outlet)
     * @param inflows    neighbouring cells draining in, at their shared outlet points
     * @param rain       rain weight of the cell (as in the coarse routing)
     * @param wet        whether channels hold water (dry washes in arid climates)
     */
    static LocalDrainage build(double x0, double z0, double cellX, double cellZ, java.util.function.DoubleBinaryOperator ground,
                               double[] sinkLevels, Port outlet, List<Port> inflows, double rain, boolean wet, long seed) {
        int cells = SIDE * SIDE, extra = (outlet == null ? 0 : 1) + inflows.size(), n = cells + extra;
        double[] x = new double[n], z = new double[n], raw = new double[n], level = new double[n], area = new double[n];
        boolean[] sink = new boolean[n];
        double sx = cellX / SIDE, sz = cellZ / SIDE, subArea = sx * sz * rain;
        boolean anySink = false;
        for (int b = 0; b < SIDE; b++) {
            for (int a = 0; a < SIDE; a++) {
                int i = b * SIDE + a;
                double[] at = point(seed, i, x0, z0, cellX, cellZ);
                x[i] = at[0];
                z[i] = at[1];
                double water = sinkLevels[i];
                if (!Double.isNaN(water)) {
                    sink[i] = true;
                    anySink = true;
                    raw[i] = water;
                } else {
                    raw[i] = ground.applyAsDouble(x[i], z[i]);
                    area[i] = subArea;
                }
            }
        }
        // ports: the outlet is a sink only when the cell has no water of its own; inflows carry their catchments
        int k = cells;
        int outletNode = -1;
        if (outlet != null) {
            outletNode = k;
            x[k] = outlet.x;
            z[k] = outlet.z;
            raw[k] = outlet.level;
            sink[k] = !anySink;
            k++;
        }
        for (Port in : inflows) {
            x[k] = in.x;
            z[k] = in.z;
            raw[k] = in.level;
            area[k] = in.area;
            k++;
        }
        if (!anySink && outletNode < 0) return NONE;

        // multi-sink priority flood over the sub-grid's 8-neighbourhood; ports join the sub-cells around them
        int[] parent = new int[n], order = new int[n];
        Arrays.fill(parent, -1);
        boolean[] seen = new boolean[n];
        PriorityQueue<Integer> queue = new PriorityQueue<>(Comparator.<Integer>comparingDouble(i -> level[i]).thenComparingInt(i -> i));
        for (int i = 0; i < n; i++) {
            if (sink[i]) {
                level[i] = raw[i];
                seen[i] = true;
                queue.add(i);
            }
        }
        int count = 0;
        int[] near = new int[9 + extra];
        while (!queue.isEmpty()) {
            int i = queue.remove();
            order[count++] = i;
            int m = neighbours(i, x, z, x0, z0, sx, sz, cells, n, near);
            for (int q = 0; q < m; q++) {
                int j = near[q];
                if (seen[j]) continue;
                seen[j] = true;
                parent[j] = i;
                level[j] = Math.max(raw[j], level[i] + 0.01);
                queue.add(j);
            }
        }
        double[] flow = area.clone();
        for (int q = count - 1; q >= 0; q--) {
            int i = order[q];
            if (parent[i] >= 0) flow[parent[i]] += flow[i];
        }
        int[] upstream = new int[n];
        Arrays.fill(upstream, -1);
        for (int i = 0; i < n; i++) {
            int j = parent[i];
            if (j >= 0 && (upstream[j] < 0 || flow[i] > flow[upstream[j]])) upstream[j] = i;
        }
        List<double[]> result = new ArrayList<>();
        List<RiverCourse> paths = new ArrayList<>();
        double bx0 = x0, bz0 = z0, bx1 = x0 + cellX, bz1 = z0 + cellZ;
        for (int i = 0; i < n; i++) {
            int j = parent[i];
            if (j < 0 || flow[i] < STREAM_AREA) continue;
            result.add(new double[]{level[i], level[j], halfWidth(flow[i]), halfWidth(flow[j])});
            double[] ta = tangent(i, parent, upstream, x, z), tb = tangent(j, parent, upstream, x, z);
            paths.add(RiverCourse.trace(x[i], z[i], x[j], z[j], ta[0], ta[1], tb[0], tb[1], 0, 0));
            bx0 = Math.min(bx0, Math.min(x[i], x[j]));
            bz0 = Math.min(bz0, Math.min(z[i], z[j]));
            bx1 = Math.max(bx1, Math.max(x[i], x[j]));
            bz1 = Math.max(bz1, Math.max(z[i], z[j]));
        }
        if (result.isEmpty()) return NONE;
        double[] packed = new double[result.size() * 4];
        for (int b = 0; b < result.size(); b++) System.arraycopy(result.get(b), 0, packed, b * 4, 4);
        double margin = valley(MAX_HALF_WIDTH) + 8;
        return new LocalDrainage(packed, paths.toArray(RiverCourse[]::new), bx0 - margin, bz0 - margin, bx1 + margin, bz1 + margin, wet);
    }

    /** The jittered centre of sub-cell {@code i} of a cell whose west/north edges are {@code x0}, {@code z0}. */
    static double[] point(long seed, int i, double x0, double z0, double cellX, double cellZ) {
        long hash = TerrainNoise.mix(seed + i * 0x9E3779B97F4A7C15L);
        return new double[]{x0 + (i % SIDE + 0.3 + 0.4 * TerrainNoise.unit(hash)) * cellX / SIDE,
                z0 + (i / SIDE + 0.3 + 0.4 * TerrainNoise.unit(TerrainNoise.mix(hash))) * cellZ / SIDE};
    }

    /** Sub-grid neighbours of node {@code i}; a port node joins the sub-cell it lies in (or at the edge of) and its ring. */
    private static int neighbours(int i, double[] x, double[] z, double x0, double z0, double sx, double sz, int cells, int n, int[] out) {
        int count = 0;
        if (i >= cells) {
            int a = Math.clamp((int) Math.floor((x[i] - x0) / sx), 0, SIDE - 1), b = Math.clamp((int) Math.floor((z[i] - z0) / sz), 0, SIDE - 1);
            for (int db = -1; db <= 1; db++) for (int da = -1; da <= 1; da++) {
                int aa = a + da, bb = b + db;
                if (aa >= 0 && aa < SIDE && bb >= 0 && bb < SIDE) out[count++] = bb * SIDE + aa;
            }
            return count;
        }
        int a = i % SIDE, b = i / SIDE;
        for (int db = -1; db <= 1; db++) for (int da = -1; da <= 1; da++) {
            if (da == 0 && db == 0) continue;
            int aa = a + da, bb = b + db;
            if (aa >= 0 && aa < SIDE && bb >= 0 && bb < SIDE) out[count++] = bb * SIDE + aa;
        }
        // ports next to this sub-cell
        for (int p = cells; p < n; p++) {
            int pa = Math.clamp((int) Math.floor((x[p] - x0) / sx), 0, SIDE - 1), pb = Math.clamp((int) Math.floor((z[p] - z0) / sz), 0, SIDE - 1);
            if (Math.abs(pa - a) <= 1 && Math.abs(pb - b) <= 1) out[count++] = p;
        }
        return count;
    }

    private static double[] tangent(int i, int[] parent, int[] upstream, double[] x, double[] z) {
        int a = upstream[i] < 0 ? i : upstream[i], b = parent[i] < 0 ? i : parent[i];
        double dx = x[b] - x[a], dz = z[b] - z[a], length = Math.hypot(dx, dz);
        return length > 1e-8 ? new double[]{dx / length, dz / length} : new double[]{0, 0};
    }

    /** Channel half-width for an upstream area: from nothing at the threshold to {@link #MAX_HALF_WIDTH}. */
    static double halfWidth(double area) {
        double onset = Math.clamp((area - STREAM_AREA) / STREAM_AREA, 0, 1);
        return onset * onset * (3 - 2 * onset) * Math.min(MAX_HALF_WIDTH, 0.5 + 0.6 * Math.sqrt(area / STREAM_AREA));
    }

    /** How far a stream's valley sides reach from its centre line. */
    private static double valley(double halfWidth) {
        return halfWidth * 6 + 20;
    }

    boolean covers(double x, double z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    /** Carves the streams into a column (coordinates in the tile's frame); water only in wet climates. */
    Hydrology.Column carve(double x, double z, double height) {
        double carved = height, water = Double.NEGATIVE_INFINITY;
        if (!covers(x, z)) return new Hydrology.Column(height, water);
        for (int i = 0; i < curves.length; i++) {
            double head = branches[i * 4 + 2], tail = branches[i * 4 + 3];
            double reach = valley(Math.max(head, tail));
            RiverCourse.Hit hit = curves[i].nearest(x, z, reach);
            if (hit == null || hit.distance() >= reach) continue;
            double t = hit.t(), distance = hit.distance();
            double width = TerrainNoise.lerp(t, head, tail);
            if (width < 0.05) continue;
            double level = Math.min(TerrainNoise.lerp(t, branches[i * 4], branches[i * 4 + 1]), height - 0.5);
            // a small incised channel: bed below the water, banks rising into a V-shaped valley that fades out
            double u = Math.min(1, distance / width);
            double depth = Math.min(1.5, 0.5 + width * 0.4);
            double bed = level - depth + depth * u * u * (3 - 2 * u) + Math.max(0, distance - width) * 0.6;
            double influence = Math.clamp(1 - distance / valley(width), 0, 1);
            bed = TerrainNoise.lerp(influence * influence * (3 - 2 * influence), height, bed);
            if (bed < carved) {
                carved = bed;
                if (wet && width >= 1 && bed < level) water = Math.max(water, level);
            }
        }
        return new Hydrology.Column(carved, water);
    }

    int branchCount() {
        return curves.length;
    }
}
