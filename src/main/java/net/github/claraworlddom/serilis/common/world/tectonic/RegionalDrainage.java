package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.*;
import java.util.function.DoubleBinaryOperator;

/** A bounded tributary catchment rooted in a known river window. No world-sized fine routing grid.
 * It discovers side drainage, but does not route isolated basins far from the coarse network. */
public final class RegionalDrainage {
    static final int SIDE = 9, N = SIDE * SIDE, MID = SIDE / 2;
    static final double THRESHOLD = 3.5;
    public record Branch(double ax, double az, double bx, double bz, double upper, double lower,
                         double headWidth, double tailWidth) {}
    private final Branch[] branches;
    private final RiverCourse[] curves;

    private RegionalDrainage(Branch[] branches, RiverCourse[] curves) { this.branches = branches; this.curves = curves; }
    public List<Branch> branches() { return List.of(branches); }

    static double radius(RiverCourse trunk) {
        return Math.min(192, Math.max(64, Math.hypot(trunk.x[16] - trunk.x[0], trunk.z[16] - trunk.z[0]) * 0.7));
    }

    static RegionalDrainage build(RiverCourse trunk, double upper, double lower,
                                  DoubleBinaryOperator ground, double rain, long seed) {
        if (lower > upper || rain < 0.2) return new RegionalDrainage(new Branch[0], new RiverCourse[0]);
        double[] x = new double[N], z = new double[N], raw = new double[N], level = new double[N], flow = new double[N];
        int[] parent = new int[N], order = new int[N]; Arrays.fill(parent, -1);
        boolean[] seen = new boolean[N];
        double radius = radius(trunk);
        var queue = new PriorityQueue<Integer>(Comparator.<Integer>comparingDouble(i -> level[i]).thenComparingInt(i -> i));
        for (int a = 0; a < SIDE; a++) {
            double t = a / (double) (SIDE - 1);
            double[] p = trunk.point(t), before = trunk.point(t - 0.01), after = trunk.point(t + 0.01);
            double length = Math.max(1e-6, Math.hypot(after[0] - before[0], after[1] - before[1]));
            double nx = -(after[1] - before[1]) / length, nz = (after[0] - before[0]) / length;
            for (int b = 0; b < SIDE; b++) {
                int i = a * SIDE + b;
                long hash = TerrainNoise.mix(seed + i * 7919L);
                double across = (b - MID) * radius / MID;
                double jitter = b == MID ? 0 : (TerrainNoise.unit(hash) - 0.5) * radius / MID * 0.35;
                x[i] = p[0] + nx * (across + jitter); z[i] = p[1] + nz * (across + jitter);
                raw[i] = b == MID ? TerrainNoise.lerp(t, upper, lower) : ground.applyAsDouble(x[i], z[i]) - 1.5;
                flow[i] = Math.max(0.05, rain);
                if (b == MID) { level[i] = raw[i]; seen[i] = true; queue.add(i); }
            }
        }
        // Multi-outlet priority flood: each branch terminates at an exact point and level on the shared trunk.
        int count = 0;
        while (!queue.isEmpty()) {
            int i = queue.remove(); order[count++] = i;
            for (int da = -1; da <= 1; da++) for (int db = -1; db <= 1; db++) {
                int a = i / SIDE + da, b = i % SIDE + db;
                if ((da == 0 && db == 0) || a < 0 || a >= SIDE || b < 0 || b >= SIDE) continue;
                int j = a * SIDE + b;
                if (seen[j]) continue;
                seen[j] = true; parent[j] = i;
                level[j] = Math.max(raw[j], level[i] + 0.01);
                queue.add(j);
            }
        }
        for (int k = count - 1; k >= 0; k--) {
            int i = order[k]; if (parent[i] >= 0) flow[parent[i]] += flow[i];
        }
        var result = new ArrayList<Branch>();
        var paths = new ArrayList<RiverCourse>();
        int[] upstream = new int[N]; Arrays.fill(upstream, -1);
        for (int i = 0; i < N; i++) {
            int j = parent[i];
            if (j >= 0 && (upstream[j] < 0 || flow[i] > flow[upstream[j]])) upstream[j] = i;
        }
        for (int i = 0; i < N; i++) {
            int j = parent[i];
            if (j < 0 || flow[i] <= THRESHOLD) continue;
            result.add(new Branch(x[i], z[i], x[j], z[j], level[i], level[j], width(flow[i]), width(flow[j])));
            double[] a = tangent(i, parent, upstream, x, z), b = tangent(j, parent, upstream, x, z);
            paths.add(RiverCourse.trace(x[i], z[i], x[j], z[j], a[0], a[1], b[0], b[1], 0, 0));
        }
        return new RegionalDrainage(result.toArray(Branch[]::new), paths.toArray(RiverCourse[]::new));
    }

    private static double[] tangent(int i, int[] parent, int[] upstream, double[] x, double[] z) {
        int a = upstream[i] < 0 ? i : upstream[i], b = parent[i];
        if (b < 0) { a = Math.max(0, i / SIDE - 1) * SIDE + MID; b = Math.min(SIDE - 1, i / SIDE + 1) * SIDE + MID; }
        double dx = x[b] - x[a], dz = z[b] - z[a], length = Math.max(1e-8, Math.hypot(dx, dz));
        return new double[]{dx / length, dz / length};
    }

    private static double width(double flow) {
        double onset = Math.clamp((flow - THRESHOLD) / THRESHOLD, 0, 1);
        return onset * onset * (3 - 2 * onset) * Math.min(3, 0.65 + Math.sqrt(flow) * 0.4);
    }

    Hydrology.Column carve(double x, double z, double height) {
        double carved = height, water = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < branches.length; i++) {
            Branch b = branches[i];
            RiverCourse.Hit hit = curves[i].nearest(x, z, 52);
            if (hit == null) continue;
            double t = hit.t(), distance = hit.distance();
            double width = TerrainNoise.lerp(t, b.headWidth, b.tailWidth);
            if (width < 0.05) continue;
            double level = Math.min(TerrainNoise.lerp(t, b.upper, b.lower), height - 0.5);
            // Continuous bed/bank joins; valley relief runs out smoothly instead of ending at a search radius.
            double u = Math.min(1, distance / width);
            double bed = level - 1.5 + 1.5 * u * u * (3 - 2 * u) + Math.max(0, distance - width) * 0.6;
            double influence = Math.clamp(1 - distance / (width + 48), 0, 1);
            bed = TerrainNoise.lerp(influence * influence * (3 - 2 * influence), height, bed);
            if (bed < carved) { carved = bed; if (bed < level) water = Math.max(water, level); }
        }
        return new Hydrology.Column(carved, water);
    }
}
