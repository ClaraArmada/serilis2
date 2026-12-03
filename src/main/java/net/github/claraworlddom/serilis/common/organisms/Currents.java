package net.github.claraworlddom.serilis.common.organisms;

/**
 * Very simple water currents (blocks per tick): slow gyres from a smooth stream function (so the flow neither
 * converges nor diverges), strongest near the surface and fading with depth, plus a weak tidal sloshing that reverses
 * every half tidal period. A placeholder for real ocean circulation (wind-driven, density and tidal flows): see the
 * roadmap.
 */
public final class Currents {
    /** Gyre scale (blocks), surface speed (blocks/tick), tidal period (ticks). */
    static final double SCALE = 220, SPEED = 0.03, TIDE_SPEED = 0.008, TIDE_PERIOD = 12_000;
    private final long seed;

    public Currents(long seed) {
        this.seed = seed;
    }

    /** How deep the water is over a column (blocks; 0 on land), for currents that follow the coast. */
    @FunctionalInterface
    public interface Column {
        double waterDepth(double x, double z);
    }

    /**
     * Water shallower than this (blocks) carries less of the gyres' flow; at the shore none. The stream function is
     * multiplied by a factor rising from 0 on land to 1 at this depth, so the flow still neither converges nor
     * diverges but runs along the coast instead of into it (a streamline follows the shore), as real currents do
     * (no flow through a solid boundary).
     */
    static final double COAST_DEPTH = 12;
    /** The fastest current anywhere (blocks/tick): where steep coasts squeeze a gyre's flow into a narrow jet. */
    static final double MAX_SPEED = 2 * SPEED;

    /**
     * Current at a point under {@code depth} blocks of water, with no coasts (open water everywhere).
     *
     * @param out {x, y, z}
     */
    public void at(double x, double z, double depth, long time, float[] out) {
        at(x, z, depth, time, out, null);
    }

    /**
     * Current at a point under {@code depth} blocks of water; {@code column} (null: open water everywhere) gives the
     * water's depth round it, so the flow follows the coasts and the vertical drift fades at the surface and the floor.
     * Before coasts were taken into account the gyres ran straight into land, pressing whatever drifted against the
     * shore (organisms piled up along coasts and in corners).
     *
     * @param out {x, y, z}
     */
    public void at(double x, double z, double depth, long time, float[] out, Column column) {
        double h = 2.0;
        // velocity = curl of the stream function psi: (d psi / dz, -d psi / dx)
        double dpsiDz = (stream(x, z + h, column) - stream(x, z - h, column)) / (2 * h), dpsiDx = (stream(x + h, z, column) - stream(x - h, z, column)) / (2 * h);
        double surface = Math.exp(-Math.max(0, depth) / 24.0);
        double vx = dpsiDz * SCALE * SPEED * surface, vz = -dpsiDx * SCALE * SPEED * surface;
        double speed = Math.sqrt(vx * vx + vz * vz);
        if (speed > MAX_SPEED) {
            vx *= MAX_SPEED / speed;
            vz *= MAX_SPEED / speed;
        }
        double tide = Math.sin(time * 2 * Math.PI / TIDE_PERIOD) * TIDE_SPEED * Math.exp(-Math.max(0, depth) / 40.0);
        double a = (seed & 1023) * 0.006;
        double tx = Math.cos(a) * tide, tz = Math.sin(a) * tide;
        double vy = 0.002 * psi(x * 3 + 17, z * 3 - 11);
        if (column != null) {
            // the tide sloshes less in the shallows, and not into the shore; up- and downwelling vanish at the surface
            // and the floor (no flow through either), peaking mid-water, so they no longer pin drifters to one or the other
            double here = column.waterDepth(x, z);
            double shallow = coast(here);
            tx *= shallow;
            tz *= shallow;
            double f = here <= 0 ? 0 : Math.clamp(depth / here, 0, 1);
            vy *= 4 * f * (1 - f);
        }
        out[0] = (float) (vx + tx);
        out[1] = (float) vy;
        out[2] = (float) (vz + tz);
    }

    /** The stream function, damped towards the coast (see {@link #COAST_DEPTH}). */
    private double stream(double x, double z, Column column) {
        double psi = psi(x, z);
        return column == null ? psi : psi * coast(column.waterDepth(x, z));
    }

    /** 0 on land, rising smoothly to 1 at {@link #COAST_DEPTH}. */
    static double coast(double waterDepth) {
        double t = Math.clamp(waterDepth / COAST_DEPTH, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** A smooth field roughly -1..1 at the gyre scale (value noise, two octaves). */
    double psi(double x, double z) {
        return value(x / SCALE, z / SCALE) * 0.7 + value(x / (SCALE * 0.4) + 31.7, z / (SCALE * 0.4) - 12.3) * 0.3;
    }

    private double value(double x, double z) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = corner(ix, iz), b = corner(ix + 1, iz), c = corner(ix, iz + 1), d = corner(ix + 1, iz + 1);
        return a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz;
    }

    private double corner(int x, int z) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
    }
}
