package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import java.util.*;

/** A small, host-checked conduit graph. Surface shafts feed a descending trunk ending at a selected spring mouth.
 * This is a geometric drainage candidate, not groundwater transport or a guarantee of flowing cave water. */
final class KarstNetwork {
    static final int REGION = 512;
    static final KarstNetwork EMPTY = new KarstNetwork(new Passage[0]);
    record Passage(double ax, double ay, double az, double bx, double by, double bz, double radius, double height) {}
    final Passage[] passages;
    KarstNetwork(Passage[] passages) { this.passages = passages; }

    static KarstNetwork build(TectonicTerrain terrain, Geology geology, int cx, int cz, double rain) {
        if (rain < 0.45) return EMPTY;
        WorldShape shape = terrain.shape(); double step = shape.periodicCell(REGION);
        var exposures = new ArrayList<double[]>();
        // Select actual carbonate exposures, not arbitrary holes in whatever rock happens to occupy a cell.
        for (int a = 0; a < 4; a++) for (int b = 0; b < 4; b++) {
            double x = (cx + 0.2 + a * 0.2) * step, z = (cz + 0.2 + b * 0.2) * REGION;
            if (!shape.contains((int) Math.floor(x), (int) Math.floor(z))) continue;
            // candidate exposures only: headwater streams barely change them, and routing them per probe is costly
            int[] column = terrain.groundColumnAt((int) Math.floor(x), (int) Math.floor(z));
            if (column[1] > column[0]) continue;
            Strata strata = geology.column(x, z, column[0]);
            RockType rock = RockType.byIndex(strata.rockAt(column[0]));
            if (!carbonate(rock) || strata.solubleThickness(column[0] - 24, 80) < 40) continue;
            exposures.add(new double[]{x, column[0], z});
        }
        exposures.sort(Comparator.<double[]>comparingDouble(p -> p[1]).reversed());
        int attempts = 0;
        for (double[] inlet : exposures) for (int k = exposures.size() - 1; k >= 0; k--) {
            double[] outlet = exposures.get(k);
            if (inlet[1] - outlet[1] < 40) continue;
            KarstNetwork network = connect(terrain, geology, cx, cz, rain, inlet, outlet);
            if (network.passages.length > 0) return network;
            if (++attempts == 12) return EMPTY;
        }
        return EMPTY;
    }

    private static KarstNetwork connect(TectonicTerrain terrain, Geology geology, int cx, int cz, double rain,
                                       double[] inlet, double[] outlet) {
        double dx = outlet[0] - inlet[0], dz = outlet[2] - inlet[2], length = Math.hypot(dx, dz);
        if (length < 48) return EMPTY;
        long hash = TerrainNoise.mix(terrain.seed() ^ cx * 7919L ^ cz * 104729L);
        double bend = (TerrainNoise.unit(hash) - 0.5) * 24;
        double radius = 1.05 + TerrainNoise.unit(TerrainNoise.mix(hash)) * 0.4;
        boolean developed = rain > 0.8 && TerrainNoise.unit(TerrainNoise.mix(hash + 1)) < 0.04;
        double[] x = new double[9], y = new double[9], z = new double[9];
        x[0] = inlet[0]; y[0] = inlet[1] + 1; z[0] = inlet[2];
        for (int k = 1; k < 9; k++) {
            double t = (k - 1) / 7.0, offset = bend * Math.sin(Math.PI * t);
            x[k] = inlet[0] + t * dx - dz / length * offset;
            z[k] = inlet[2] + t * dz + dx / length * offset;
            y[k] = TerrainNoise.lerp(t, inlet[1] - 24, outlet[1] + 1);
        }
        var passages = new ArrayList<Passage>();
        for (int k = 1; k < 9; k++) {
            double r = developed && k > 2 && k < 7 ? 4.5 : radius;
            Passage p = new Passage(x[k - 1], y[k - 1], z[k - 1], x[k], y[k], z[k], r, Math.max(1.2, r * 1.4));
            if (!valid(terrain, geology, p, developed && r > radius, k > 1 && k < 8)) return EMPTY;
            passages.add(p);
        }
        // Confined side joints meet the trunk exactly, rather than forming unrelated spherical rooms.
        double strike = geology.province(geology.setting(inlet[0], inlet[2], geology.fields(inlet[0], inlet[2])).province()).dikeAngle();
        for (int k : new int[]{3, 5}) {
            double side = k == 3 ? 1 : -1;
            Passage p = new Passage(x[k] + Math.cos(strike) * 24 * side, y[k] + 3,
                    z[k] + Math.sin(strike) * 24 * side, x[k], y[k], z[k], 0.65, 1.2);
            if (valid(terrain, geology, p, false, true)) passages.add(p);
        }
        return new KarstNetwork(passages.toArray(Passage[]::new));
    }

    static boolean carbonate(RockType rock) {
        return rock == RockType.LIMESTONE || rock == RockType.DOLOMITE || rock == RockType.CHALK || rock == RockType.MARBLE;
    }

    private static boolean valid(TectonicTerrain terrain, Geology geology, Passage p, boolean large, boolean covered) {
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(Math.hypot(p.bx - p.ax, p.bz - p.az), p.by - p.ay)));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            double x = TerrainNoise.lerp(t, p.ax, p.bx), y = TerrainNoise.lerp(t, p.ay, p.by), z = TerrainNoise.lerp(t, p.az, p.bz);
            int px = (int) Math.round(x), py = (int) Math.round(y), pz = (int) Math.round(z);
            int h = terrain.columnAt(px, pz)[0];
            Strata strata = geology.column(px, pz, h);
            if (!carbonate(RockType.byIndex(strata.rockAt(Math.min(h, py))))) return false;
            if (large && strata.solubleThickness(py, 160) < 160) return false;
            // Intermediate daylight would turn the whole candidate into an open trench. Entrances are selected ends.
            if (covered && h < y + p.height + 2) return false;
            if (!covered && i > 0 && i < steps && h < y - p.height) return false;
        }
        return true;
    }

    boolean carved(double x, double y, double z) {
        for (Passage p : passages) {
            if (x < Math.min(p.ax, p.bx) - p.radius || x > Math.max(p.ax, p.bx) + p.radius
                    || z < Math.min(p.az, p.bz) - p.radius || z > Math.max(p.az, p.bz) + p.radius
                    || y < Math.min(p.ay, p.by) - p.height || y > Math.max(p.ay, p.by) + p.height) continue;
            double dx = p.bx - p.ax, dz = p.bz - p.az, dy = (p.by - p.ay) * p.radius / p.height;
            double qy = (y - p.ay) * p.radius / p.height;
            double square = dx * dx + dy * dy + dz * dz;
            double t = square == 0 ? 0 : Math.clamp(((x - p.ax) * dx + qy * dy + (z - p.az) * dz) / square, 0, 1);
            double ex = x - p.ax - t * dx, ey = qy - t * dy, ez = z - p.az - t * dz;
            if (ex * ex + ey * ey + ez * ez < p.radius * p.radius) return true;
        }
        return false;
    }
}
