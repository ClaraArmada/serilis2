package net.github.claraworlddom.serilis.common.world.wind;

/**
 * How much of the free wind reaches a block: shelter from walls, roofs, hills and caves, and the wind's increase with
 * height above the ground. Pure Java (no Minecraft types), shared by the server and the client so both agree.
 * <p>
 * <b>Shelter.</b> Three parallel rays are marched upwind (through the point and a block to either side, the width of
 * a wake's edge) over the column heights, every
 * block for {@link #NEAR} blocks, then every {@link #FAR_STEP} to {@link #FAR}. A column that stands above the point
 * and rises <i>abruptly</i> from the ground just in front of it (a wall two or more blocks high, a cliff, a steep lee
 * slope) is an obstacle of height {@code He} (above the point, and no more than the abrupt rise itself) at distance
 * {@code d}; it shelters the
 * point by the windbreak rule of thumb: strongly within 2–5 heights downwind, partly to 10, recovering by ~15
 * (shelterbelt measurements: a dense barrier cuts the wind 60–80% at 2–5 H and ~30% at 10 H). Gentle slopes don't
 * shelter: the flow stays attached to them. Close by ({@link #NEAR_WALL} blocks) a column only counts if it is solid
 * at the point's own level, so a roof or canopy overhead is not mistaken for a wall; a roofed point walled in on every
 * ray (a room, a cave) gets no wind at all. Leaves and fences are porous and shelter about half as much.
 * <p>
 * <b>Height.</b> Over open ground the wind grows with the logarithm of height (the log wind profile,
 * {@code u(z) ∝ ln(z / z0)}, roughness {@code z0} = 3 cm, short grass): 1 at {@link #REFERENCE_HEIGHT} (where the
 * climate's wind is meant), ~0.7 half a metre up, ~1.3 at 6 m, capped at {@link #MAX_PROFILE}.
 */
public final class WindShelter {
    /** What the shelter function needs to know about the blocks around. */
    public interface Air {
        /** How much the block blocks the wind: 0 open air (or plants), 1 a solid block, about 0.5 leaves and fences. */
        float density(int x, int y, int z);

        /** Whether the block holds a liquid: no wind under water. */
        boolean liquid(int x, int y, int z);

        /**
         * The lowest open y above the column's highest wind-blocking block or liquid surface (the motion-blocking
         * heightmap), or {@link #UNKNOWN} where it isn't known (an unloaded chunk), which counts as open.
         */
        int top(int x, int z);
    }

    public static final int UNKNOWN = Integer.MIN_VALUE;
    /** Every block upwind is sampled up to here... */
    static final int NEAR = 40;
    /** ...then every few blocks up to here (a 4-block wall shelters to ~60 blocks). */
    static final int FAR = 64, FAR_STEP = 3;
    /** Within this distance a column must be solid at the point's level to count (not a roof overhead). */
    static final int NEAR_WALL = 8;
    /** Side rays, blocks to the side of the point. */
    static final double SIDE_OFFSET = 1;
    /** Shelter right behind a dense barrier (the recirculating bubble still moves a little). */
    static final float MIN_SHELTERED = 0.05f;
    /** Shelter ends this many obstacle heights downwind... */
    static final double RECOVERED = 15;
    /** ...and is strongest within this many. */
    static final double FULL_SHELTER = 1;
    /**
     * A rise counts as an obstacle by its steepness over the three columns sampled in front of it: not at all below
     * {@code STEEP_FROM} (a one-block step, a 1-in-3 slope), fully from {@code STEEP_TO} (a two-block wall, ~35°).
     */
    static final double STEEP_FROM = 0.35, STEEP_TO = 0.65;

    public static final double REFERENCE_HEIGHT = 1.5;
    static final double ROUGHNESS = 0.03;
    public static final float MAX_PROFILE = 1.6f;
    /** How far down the ground is looked for under a roof or canopy. */
    static final int GROUND_SCAN = 16;

    private WindShelter() {
    }

    /** Shelter × height profile at the block (x, y, z) for wind blowing towards (windX, windZ): 0 (no wind) to {@link #MAX_PROFILE}. */
    public static float exposure(Air air, int x, int y, int z, double windX, double windZ) {
        float shelter = shelter(air, x, y, z, windX, windZ);
        return shelter <= 0 ? 0 : shelter * profile(heightAboveGround(air, x, y, z));
    }

    /**
     * The fraction of the free wind that reaches the block (x, y, z), 0..1, for wind blowing towards (windX, windZ)
     * (only the direction matters). 0 inside solid blocks and liquids.
     */
    public static float shelter(Air air, int x, int y, int z, double windX, double windZ) {
        if (air.liquid(x, y, z) || air.density(x, y, z) >= 1) return 0;
        double length = Math.sqrt(windX * windX + windZ * windZ);
        if (length < 1e-9) return 1;
        double ux = -windX / length, uz = -windZ / length; // upwind
        float total = 0;
        int walled = 0;
        for (int ray = -1; ray <= 1; ray++) {
            double side = ray * SIDE_OFFSET;
            float e = ray(air, x, y, z, x + 0.5 - uz * side, z + 0.5 + ux * side, ux, uz);
            if (e < 0) {
                walled++;
                e = -e;
            }
            total += ray == 0 ? 2 * e : e;
        }
        if (walled == 3 && roofed(air, x, y, z)) return 0;
        return total / 4;
    }

    /** Whether something solid is overhead within a few blocks (a roof, a cave ceiling). */
    static boolean roofed(Air air, int x, int y, int z) {
        int top = air.top(x, z);
        if (top == UNKNOWN || top <= y + 1) return false;
        for (int dy = 1; dy <= NEAR_WALL && y + dy < top; dy++) {
            if (air.density(x, y + dy, z) >= 1) return true;
        }
        return false;
    }

    /**
     * Exposure along one upwind ray, 0..1; negative (−exposure) when a full wall stands at the point's level within
     * {@link #NEAR_WALL} blocks.
     */
    private static float ray(Air air, int x, int y, int z, double px, double pz, double rx, double rz) {
        float exposure = 1;
        boolean walled = false;
        int own = air.top(x, z);
        // the ground of the last few columns in front (a ring), to tell abrupt rises from slopes
        int ground = own == UNKNOWN ? y : Math.min(own, y);
        int g0 = ground, g1 = ground, g2 = ground;
        int d2 = -2, d1 = -1, d0 = 0;
        int lastX = x, lastZ = z;
        for (int d = 1; d <= FAR; d += d < NEAR ? 1 : FAR_STEP) {
            int cx = (int) Math.floor(px + rx * d), cz = (int) Math.floor(pz + rz * d);
            if (cx == lastX && cz == lastZ) continue;
            lastX = cx;
            lastZ = cz;
            int top = air.top(cx, cz);
            if (top == UNKNOWN) continue;
            int he = top - y;
            float density = 0;
            int columnGround = top;
            if (he > 0) {
                if (d <= NEAR_WALL) {
                    float atLevel = air.density(cx, y, cz);
                    density = Math.max(atLevel, air.density(cx, y + 1, cz));
                    if (density <= 0) columnGround = y; // open at the point's level: a roof or a canopy overhead
                    else if (atLevel >= 1) walled = true;
                } else {
                    density = air.density(cx, top - 1, cz);
                    if (density <= 0) density = 1; // a liquid surface or an odd block: count it as solid
                }
            }
            if (density > 0) {
                // how abruptly it rises over the last few columns: walls and cliffs separate the flow, slopes don't
                int rise = top - Math.min(g0, Math.min(g1, g2));
                double obstacle = smoothstep(STEEP_FROM, STEEP_TO, rise / (double) (d - d2)) * density;
                if (obstacle > 0) {
                    double height = Math.min(he, rise);
                    float e = (float) (1 - obstacle * (1 - curve(d / height)));
                    if (e < exposure) exposure = e;
                }
            }
            // as sheltered as it gets (and whether it is walled in is known): nothing further upwind can matter
            if (exposure <= MIN_SHELTERED && (walled || d > NEAR_WALL)) break;
            g2 = g1;
            g1 = g0;
            g0 = columnGround;
            d2 = d1;
            d1 = d0;
            d0 = d;
        }
        return walled ? -exposure : exposure;
    }

    /** Wind fraction at {@code r} obstacle heights downwind of a dense barrier. */
    static double curve(double r) {
        return MIN_SHELTERED + (1 - MIN_SHELTERED) * smoothstep(FULL_SHELTER, RECOVERED, r);
    }

    /** Height above the ground (metres) of the middle of block (x, y, z): the first solid block below. */
    public static double heightAboveGround(Air air, int x, int y, int z) {
        int top = air.top(x, z);
        if (top != UNKNOWN && top <= y) return y - top + 0.5;
        for (int dy = 1; dy <= GROUND_SCAN; dy++) {
            if (air.density(x, y - dy, z) >= 0.5f || air.liquid(x, y - dy, z)) return dy - 0.5;
        }
        return GROUND_SCAN;
    }

    /** The log wind profile relative to {@link #REFERENCE_HEIGHT}, for a height in metres above the ground. */
    public static float profile(double height) {
        double h = Math.max(height, ROUGHNESS * 4);
        return (float) Math.clamp(Math.log(h / ROUGHNESS) / Math.log(REFERENCE_HEIGHT / ROUGHNESS), 0, MAX_PROFILE);
    }

    static double smoothstep(double from, double to, double v) {
        double t = Math.clamp((v - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
