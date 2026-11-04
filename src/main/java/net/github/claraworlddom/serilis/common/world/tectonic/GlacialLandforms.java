package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.Arrays;
import java.util.function.DoubleBinaryOperator;

/** Sparse former valley glaciers traced downhill before hydrology. No ice/voxel simulation or global path store. */
public final class GlacialLandforms {
    static final int CELL = 1536, NODES = 9;
    private final WorldShape shape;
    private final DoubleBinaryOperator height;
    private final ClimateModel climate;
    private final TerrainNoise noise;
    private final int sea;
    private final double thick, cellX;
    private final LossyCache<ValleySystem> systems = new LossyCache<>(512, this::build);
    private static final ValleySystem EMPTY = new ValleySystem(null, null);

    record Path(double[] x, double[] z, double[] ground, double[] floor, double[] width) {}
    record ValleySystem(Path main, Path hanging) {}
    public record Sample(double height, double debris) {}

    GlacialLandforms(TectonicTerrain terrain, int sea, DoubleBinaryOperator height) {
        this.shape = terrain.shape();
        this.height = height;
        this.sea = sea;
        climate = new ClimateModel(terrain, sea);
        noise = new TerrainNoise(terrain.seed() ^ 0x474C414349414CL);
        thick = Math.sqrt(terrain.verticalScale());
        cellX = shape.periodicCell(CELL);
    }

    ValleySystem build(int cx, int unused, int cz) {
        long key = noise.hash(cx, 0, cz, 1);
        if (TerrainNoise.unit(key) > 0.38) return EMPTY;
        double x = (cx + 0.5) * cellX, z = (cz + 0.5) * CELL;
        if (shape.bounded() && (z <= -shape.height() / 2.0 + CELL / 2.0 || z >= shape.height() / 2.0 - CELL / 2.0)) return EMPTY;
        double h = height.applyAsDouble(x, z), low = h;
        double sx = x, sz = z;
        for (int k = 0; k < 4; k++) {
            double a = k * Math.PI / 2;
            double px = x + Math.cos(a) * cellX * 0.15, pz = z + Math.sin(a) * CELL * 0.15;
            double ph = height.applyAsDouble(px, pz);
            if (ph > h) { sx = px; sz = pz; h = ph; }
            low = Math.min(low, ph);
        }
        if (h < sea + 65 * thick || h - low < 24 * thick || climate.temperature(sx, sz, h) > 1) return EMPTY;
        Path main = trace(sx, sz, h, key);
        if (main == null) return EMPTY;
        Path hanging = null;
        if (main.x.length >= 5 && (key & 2) != 0) {
            int join = main.x.length / 2;
            double dx = main.x[join] - main.x[join - 1], dz = main.z[join] - main.z[join - 1];
            double length = Math.hypot(dx, dz), side = (key & 4) == 0 ? -1 : 1;
            double hx = main.x[join] - dz / length * 220 * side;
            double hz = main.z[join] + dx / length * 220 * side;
            double hh = height.applyAsDouble(hx, hz);
            if (hh > main.floor[join] + 35 * thick) {
                double[] bx = new double[4], bz = new double[4], bg = new double[4], bf = new double[4], bw = new double[4];
                for (int k = 0; k < 4; k++) {
                    double t = k / 3.0;
                    bx[k] = TerrainNoise.lerp(t, hx, main.x[join]);
                    bz[k] = TerrainNoise.lerp(t, hz, main.z[join]);
                    bg[k] = height.applyAsDouble(bx[k], bz[k]);
                    bf[k] = TerrainNoise.lerp(t, hh - 12 * thick, main.floor[join] + 25 * thick);
                    bw[k] = main.width[join] * 0.42;
                }
                hanging = new Path(bx, bz, bg, bf, bw);
            }
        }
        return new ValleySystem(main, hanging);
    }

    private Path trace(double sx, double sz, double sh, long key) {
        double[] x = new double[NODES], z = new double[NODES], ground = new double[NODES];
        x[0] = sx; z[0] = sz; ground[0] = sh;
        int count = 1;
        for (int k = 1; k < NODES; k++) {
            double best = ground[k - 1] - 1, bx = 0, bz = 0;
            for (int direction = 0; direction < 8; direction++) {
                double angle = direction * Math.PI / 4;
                double px = x[k - 1] + 96 * Math.cos(angle), pz = z[k - 1] + 96 * Math.sin(angle);
                double ph = height.applyAsDouble(px, pz);
                if (ph < best) { best = ph; bx = px; bz = pz; }
            }
            if (best == ground[k - 1] - 1 || best < sea + 8) break;
            x[k] = bx; z[k] = bz; ground[k] = best; count++;
        }
        if (count < 4 || sh - ground[count - 1] < 35 * thick) return null;
        double[] floor = new double[count], width = new double[count];
        floor[count - 1] = ground[count - 1];
        for (int k = count - 2; k >= 0; k--) {
            double incision = Math.min(42 * thick, (ground[k] - ground[count - 1]) * 0.42);
            floor[k] = Math.max(ground[k] - incision, floor[k + 1] + 0.1);
        }
        for (int k = 0; k < count; k++) {
            double variation = 0.85 + 0.3 * TerrainNoise.unit(TerrainNoise.mix(key + k));
            width[k] = Math.min(CELL * 0.13, (55 + 16 * Math.sin(Math.PI * k / (count - 1))) * thick * variation);
        }
        // The broader head is an open cirque; the trunk widens down-valley rather than becoming separate bowls.
        width[0] *= 1.18;
        return new Path(Arrays.copyOf(x, count), Arrays.copyOf(z, count), Arrays.copyOf(ground, count), floor, width);
    }

    public Sample sample(double x, double z, double base) {
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / CELL);
        double carved = base, debris = 0;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            ValleySystem system = systems.get(shape.wrapCellX(cx + dx, cellX), 0, cz + dz);
            if (system.main == null) continue;
            double qx = x;
            if (shape.wrapsX()) qx += Math.rint((system.main.x[0] - qx) / shape.width()) * shape.width();
            Sample main = apply(system.main, qx, z, base, true);
            carved = Math.min(carved, main.height);
            debris = Math.max(debris, main.debris);
            if (system.hanging != null) carved = Math.min(carved, apply(system.hanging, qx, z, base, false).height);
        }
        if (carved < base - 0.5) debris = 0; // deposits from one valley must not dam another trough
        return new Sample(carved + debris, debris);
    }

    static Sample apply(Path path, double x, double z, double base, boolean moraine) {
        double cut = base, ridge = 0;
        boolean inTrough = false;
        for (int k = 0; k < path.x.length - 1; k++) {
            double dx = path.x[k + 1] - path.x[k], dz = path.z[k + 1] - path.z[k];
            double t = Math.clamp(((x - path.x[k]) * dx + (z - path.z[k]) * dz) / (dx * dx + dz * dz), 0, 1);
            double distance = Math.hypot(x - path.x[k] - t * dx, z - path.z[k] - t * dz);
            double along = (k + t) / (path.x.length - 1);
            double floor = TerrainNoise.lerp(t, path.floor[k], path.floor[k + 1]);
            double width = TerrainNoise.lerp(t, path.width[k], path.width[k + 1]);
            double r = distance / width;
            double lateral = Math.clamp(r * r, 0, 1);
            lateral = lateral * lateral * (3 - 2 * lateral);
            // Each segment supplies a continuous cut. Selecting only the nearest segment can jump between floors
            // at a bend's bisector, leaving an artificial diagonal scarp across the trough.
            cut = Math.min(cut, TerrainNoise.lerp(lateral, floor, base));
            inTrough |= r < 1;
            if (moraine && r > 1 && r < 1.5 && base - floor < width)
                ridge = Math.max(ridge, 0.045 * width * Math.exp(-Math.pow((r - 1.12) / 0.15, 2))
                        * Math.pow(Math.sin(Math.PI * along), 2));
        }
        // Lateral deposits only: the centreline and outlet remain open; no transverse terminal dam.
        return new Sample(cut, inTrough ? 0 : ridge);
    }
}
