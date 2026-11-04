package net.github.claraworlddom.serilis.common.world.tectonic;

/**
 * An erosion look without simulation, after Rune Skovbo Johansen's "Fast and Gorgeous Erosion Filter" (2026) and his
 * Phacelle noise. Gullies are stripes of directional noise aligned with the downhill direction of the input terrain;
 * several octaves are stacked, each confined (by a slope-driven mask) to the slopes of the previous ones, which makes
 * small gullies branch off larger ones and keeps them off ridges and creases. Every point is evaluated on its own,
 * so it works per column and per section, with no neighbourhood simulation.
 * <p>
 * This is an independent implementation from the published description, not a port of the original shader code.
 */
public final class ErosionFilter {
    /** Width of the first (largest) gully octave, in blocks. */
    static final double BASE_WAVELENGTH = 640;
    static final int OCTAVES = 5;
    /** Size ratio between octaves. */
    static final double LACUNARITY = 0.5;
    /** Splat cell size relative to the stripe wavelength (larger distorts, smaller gets grainy). */
    static final double CELL_RATIO = 1.0;
    /** Exponent controlling how far finer gullies reach down from the slopes onto flatter ground. */
    static final double DETAIL = 1.5;
    /** Slope (blocks per block) at which gullies reach full strength. */
    static final double FULL_SLOPE = 0.6;
    /** Gully depth relative to the octave's wavelength, for the largest octave. */
    static final double DEPTH_RATIO = 0.12;
    /**
     * Each finer octave is this much shallower relative to its width: real drainage flattens out at small scales, and
     * equally steep fine gullies leave knife-edge fins between them.
     */
    static final double DEPTH_FALLOFF = 0.6;

    /** Width of the smoothed sign in the gully wall slope (0 = hard triangle wave). */
    static final double SIGN_SOFTNESS = 0.35;
    /** Gradient below which an octave's stripe direction is unreliable and the octave fades out. */
    static final double MIN_STEEPNESS = 0.08;

    private static final int SALT = 31;

    private final TerrainNoise noise;
    private final WorldShape shape;

    /** @param shape the map, so gully cells repeat around a wrapping planet */
    public ErosionFilter(long seed, WorldShape shape) {
        this.noise = new TerrainNoise(seed ^ 0x9E3779B97F4A7C15L);
        this.shape = shape;
    }

    /**
     * Height change (blocks, usually negative: material removed) for a point with terrain height {@code height},
     * downhill-facing gradient ({@code gx}, {@code gz}) in blocks per block, and {@code strength} in 0..1.
     *
     * @param valley height of the surrounding valleys/sea, where gullies run out (used to fade towards crisp creases)
     * @param peak   height of the surrounding peaks, where gullies start (fade towards crisp ridges)
     */
    public double erode(double x, double z, double height, double gx, double gz, double valley, double peak, double strength) {
        return sample(x, z, gx, gz, strength).displacement();
    }

    /** Shared shape signals from the same octave traversal. Positive position denotes an incised stripe.
     * The gradient is the filter's directional approximation, not an exact derivative of the final terrain. */
    public record Sample(double displacement, double position, double dx, double dz) {}

    public Sample sample(double x, double z, double gx, double gz, double strength) {
        if (strength <= 0) return new Sample(0, 0, gx, gz);
        double slope = Math.sqrt(gx * gx + gz * gz);
        // fade target starts neutral, so gullies are centred on the input surface (ridges up, channels down) instead
        // of lifting or sinking whole slopes; it then follows each octave's result ("stacked fading")
        double fadeTarget = 0;
        double mask = easeOut(slope / FULL_SLOPE);
        double offset = 0;
        double wavelength = BASE_WAVELENGTH;
        double depthRatio = DEPTH_RATIO;
        double position = 0, weight = 0;

        for (int octave = 0; octave < OCTAVES; octave++) {
            // stripes run downhill along the current gradient, which includes the walls of the larger gullies:
            // that is what makes each octave branch off the previous one
            double steepness = Math.sqrt(gx * gx + gz * gz);
            double dirX = steepness > 1e-6 ? -gx / steepness : 1, dirZ = steepness > 1e-6 ? -gz / steepness : 0;
            // where the gradient nearly vanishes its direction is meaningless and flips within a block or two:
            // fade the octave out there, or the flip becomes a cliff along the stripe
            double octaveMask = mask * smooth(steepness / MIN_STEEPNESS);
            double acrossX = dirZ, acrossZ = -dirX;
            double[] gully = phacelle(x, z, acrossX, acrossZ, wavelength, SALT + octave * 101);
            double cos = gully[0], sin = gully[1];
            position -= cos * octaveMask;
            weight += octaveMask;
            // blend the gully profile towards the fade target where the mask is low (flat ground)
            double faded = TerrainNoise.lerp(octaveMask, fadeTarget, cos);
            offset += (faded - fadeTarget) * wavelength * depthRatio;
            fadeTarget = faded;
            // gully wall slope, close to a triangle wave so finer gullies run straight instead of curling, but with a
            // smooth sign: a hard sign makes the next octave's direction (and so its stripes) jump at every crest
            double wallSlope = -sin / Math.sqrt(sin * sin + SIGN_SOFTNESS * SIGN_SOFTNESS) * 2 * Math.PI * depthRatio * octaveMask;
            gx += wallSlope * acrossX;
            gz += wallSlope * acrossZ;
            // the next octave lives on this octave's slopes: |sin| is 1 on gully walls, 0 on ridges and creases
            mask = (1 - Math.pow(1 - Math.clamp(octaveMask, 0, 1), DETAIL)) * Math.abs(sin);
            wavelength *= LACUNARITY;
            depthRatio *= DEPTH_FALLOFF;
        }
        return new Sample(offset * strength, weight > 0 ? position / weight * Math.min(1, strength) : 0, gx, gz);
    }

    /**
     * Simple Phacelle-style noise: blended (cos, sin) of stripes running along ({@code acrossX}, {@code acrossZ})'s
     * perpendicular, one randomly placed splat per cell over a 4x4 cell window, weights reaching zero at one cell's
     * distance so nothing jumps at cell boundaries; the result is normalised with a soft clamp.
     */
    double[] phacelle(double x, double z, double acrossX, double acrossZ, double wavelength, int salt) {
        double cell = shape.periodicCell(wavelength * CELL_RATIO);
        wavelength = cell / CELL_RATIO;
        double cx = x / cell, cz = z / cell;
        // 4x4 window chosen so the point lies in its central 2x2
        int x0 = (int) Math.floor(cx - 0.5) - 1, z0 = (int) Math.floor(cz - 0.5) - 1;
        double c = 0, s = 0, total = 0;
        double frequency = 2 * Math.PI / wavelength;
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                int gx = x0 + i, gz = z0 + j;
                long h = noise.hash(shape.wrapCellX(gx, cell), 0, gz, salt);
                double px = gx + TerrainNoise.unit(h), pz = gz + TerrainNoise.unit(TerrainNoise.mix(h));
                double dx = cx - px, dz = cz - pz;
                double r2 = dx * dx + dz * dz;
                // exp falloff minus its value at distance 1, so the weight is exactly 0 where a splat can leave the window
                double weight = Math.exp(-2 * r2) - Math.exp(-2);
                if (weight <= 0) continue;
                double phase = (dx * acrossX + dz * acrossZ) * cell * frequency;
                c += weight * Math.cos(phase);
                s += weight * Math.sin(phase);
                total += weight;
            }
        }
        if (total <= 0) return new double[]{1, 0};
        c /= total;
        s /= total;
        // normalise, but leave short vectors (where waves cancel) shorter: avoids spikes
        double length = Math.sqrt(c * c + s * s);
        if (length < 1e-9) return new double[]{0, 0};
        double scale = Math.min(2 * length, 1) / length;
        return new double[]{c * scale, s * scale};
    }

    private static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double easeOut(double t) {
        double v = 1 - Math.clamp(t, 0, 1);
        return 1 - v * v;
    }
}
