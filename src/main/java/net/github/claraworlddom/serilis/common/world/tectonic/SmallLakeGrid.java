package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.Arrays;
import java.util.PriorityQueue;
import java.util.function.DoubleBinaryOperator;

/** Bounded sub-grid priority flood. The tile boundary drains freely, so a pond cannot dam a neighbouring tile. */
final class SmallLakeGrid {
    static final int SIDE = 9;
    private final double minX, minZ, stepX, stepZ;
    private final double[] levels = new double[SIDE * SIDE];
    private final DoubleBinaryOperator bankSurface;
    private final double sizeX, sizeZ;
    private volatile int bankCheck;

    SmallLakeGrid(double minX, double minZ, double sizeX, double sizeZ, DoubleBinaryOperator terrain, double humidity) {
        this(minX, minZ, sizeX, sizeZ, terrain, humidity, terrain);
    }

    SmallLakeGrid(double minX, double minZ, double sizeX, double sizeZ, DoubleBinaryOperator terrain, double humidity,
                  DoubleBinaryOperator bankSurface) {
        this.minX = minX;
        this.minZ = minZ;
        this.sizeX = sizeX; this.sizeZ = sizeZ; this.bankSurface = bankSurface;
        stepX = sizeX / (SIDE - 1);
        stepZ = sizeZ / (SIDE - 1);
        // These are local ponds, not planet-sized coarse-grid lakes. Bound the exact bank validation budget.
        if (sizeX > 512 || sizeZ > 512) { Arrays.fill(levels, Double.NaN); bankCheck = -1; return; }
        double[] h = new double[levels.length];
        boolean[] seen = new boolean[h.length];
        PriorityQueue<double[]> queue = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        for (int z = 0; z < SIDE; z++) for (int x = 0; x < SIDE; x++) {
            int i = z * SIDE + x;
            h[i] = terrain.applyAsDouble(minX + x * stepX, minZ + z * stepZ);
            if (x == 0 || z == 0 || x == SIDE - 1 || z == SIDE - 1) {
                seen[i] = true;
                queue.add(new double[]{h[i], i});
            }
        }
        Arrays.fill(levels, Double.NaN);
        // A dry tile has no permanent pond. Regional dry basins are handled by Hydrology's playa field.
        double wetness = Math.clamp((humidity - 0.25) / 0.3, 0, 1);
        while (!queue.isEmpty()) {
            double[] item = queue.poll();
            int i = (int) item[1], x = i % SIDE, z = i / SIDE;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx, nz = z + dz;
                if (nx < 0 || nz < 0 || nx >= SIDE || nz >= SIDE) continue;
                int j = nz * SIDE + nx;
                if (seen[j]) continue;
                seen[j] = true;
                double spill = Math.max(h[j], item[0]);
                // Keep each connected pond at its spill surface; aridity controls whether it survives, not a
                // per-node water depth (which would tilt the water surface inside a single pond).
                if (wetness >= 0.5 && spill - h[j] >= Hydrology.LAKE_MIN_DEPTH) levels[j] = spill;
                queue.add(new double[]{spill, j});
            }
        }
    }

    double level(double x, double z) {
        double candidate = candidateLevel(x, z);
        if (Double.isNaN(candidate)) return candidate;
        if (bankCheck == 0) synchronized (this) {
            if (bankCheck == 0) bankCheck = closedBanks() ? 1 : -1;
        }
        return bankCheck < 0 ? Double.NaN : candidate;
    }

    private boolean closedBanks() {
        boolean any = false; for (double level : levels) any |= !Double.isNaN(level);
        if (!any) return true;
        // Test the actual one-block boundary of the candidate, including tile edges and cuts by existing rivers.
        // Reject an uncontained candidate rather than erecting a retaining wall or tilting its water surface.
        for (int z = (int) Math.floor(minZ); z <= Math.ceil(minZ + sizeZ); z++) {
            for (int x = (int) Math.floor(minX); x <= Math.ceil(minX + sizeX); x++) {
                double level = candidateLevel(x, z);
                if (Double.isNaN(level)) continue;
                int head = (int) Math.floor(level);
                for (int[] d : DIRECTIONS) {
                    double next = candidateLevel(x + d[0], z + d[1]);
                    if (!Double.isNaN(next) && Math.floor(next) >= head) continue;
                    if (Math.floor(bankSurface.applyAsDouble(x + d[0], z + d[1])) < head) return false;
                }
            }
        }
        return true;
    }

    private static final int[][] DIRECTIONS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private double candidateLevel(double x, double z) {
        double gx = (x - minX) / stepX, gz = (z - minZ) / stepZ;
        int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
        if (ix < 0 || iz < 0 || ix >= SIDE - 1 || iz >= SIDE - 1) return Double.NaN;
        double fx = gx - ix, fz = gz - iz, best = Double.NaN;
        for (int dz = 0; dz <= 1; dz++) for (int dx = 0; dx <= 1; dx++) {
            double level = levels[(iz + dz) * SIDE + ix + dx];
            double w = (dx == 0 ? 1 - fx : fx) * (dz == 0 ? 1 - fz : fz);
            if (!Double.isNaN(level) && w > 0) {
                if (Double.isNaN(best) || level > best) best = level;
            }
        }
        if (Double.isNaN(best)) return best;
        // Extend the constant head through the node's full support. Fine ground decides the shoreline; a 50%
        // interpolation-weight cutoff can leave water suspended over lower ground.
        return best;
    }
}
