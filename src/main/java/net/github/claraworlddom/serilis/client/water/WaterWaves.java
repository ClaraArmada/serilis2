package net.github.claraworlddom.serilis.client.water;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A tileable, animated water-surface pattern in grey and alpha (the biome's water colour still tints it), written into
 * the block atlas every tick by {@link WaterSurfaceFx}. Pure Java: no game classes, so it is unit-tested and rendered
 * offline.
 * <p>
 * The surface is a sum of small wave trains with whole numbers of crests across the tile (so it tiles), each moving
 * at its real speed: deep-water gravity-capillary dispersion, ω² = gk + (σ/ρ)k³, plus a wind drift of the surface of
 * about 3% of the wind speed. The wind sets three things, after real measurements:
 * <ul>
 *   <li>how the trains are spread around its direction (a cos^s spreading, narrower in stronger wind; isotropic
 *   ripples in a calm, so calm water shows a faint cellular network instead of crests);</li>
 *   <li>how rough the surface is: the mean square slope of the sea surface, σ² = 0.003 + 5.12·10⁻³·U (Cox and Munk
 *   1954, from sun glitter), sets the contrast;</li>
 *   <li>how much is whitecapped: W = 3.84·10⁻⁶·U^3.41 (Monahan and O'Muircheartaigh 1980), drawn as foam on the
 *   highest crests (exaggerated a few times, as foam is the clearest sign of wind at a glance).</li>
 * </ul>
 * Shading is the look of shader-pack water (Complementary / Euphoria Patches) brought down to a texture: sharp bright
 * lines where the surface is flat between slopes (where a reflected sky highlight sits), brighter narrow crests and
 * darker troughs.
 */
public final class WaterWaves {
    private static final double G = 9.81;
    /** Surface tension over density of water, m³/s². */
    private static final double SIGMA_RHO = 7.28e-5;
    /** Surface drift as a fraction of the wind speed (wind-driven current plus Stokes drift, about 3%). */
    private static final double DRIFT = 0.03;
    /** Foam is the clearest sign of wind at a glance: drawn this many times the measured whitecap cover. */
    private static final double FOAM_BOOST = 2;
    /** Vanilla water's mean grey and alpha, so the tint and translucency stay as players know them. */
    private static final int BASE_GREY = 160;
    private static final int BASE_ALPHA = 180;
    /** Height lookup table: entries over ±{@value #LUT_RANGE} rms. */
    private static final int LUT = 2048;
    private static final float LUT_RANGE = 6;

    private final int size;
    private final double tileMetres;
    private final Wave[] waves;
    /** Per-wave weight for the current wind (amplitude), recomputed by {@link #setWind}. */
    private final double[] amp;
    private final float[] rowSin, rowCos;
    private final double[] colSin, colCos;
    private final float[] baseSin, baseCos;
    /** Grey and alpha as functions of height, rebuilt per frame (the per-pixel work is then a lookup). */
    private final float[] lutGrey = new float[LUT], lutAlpha = new float[LUT];
    private final float[] height;
    private final double[] foamNoise;
    /** Fine, tileable value noise breaking foam into streaks and flecks. */
    private final double[] foamFine;
    private final int maxActive;
    private final int[] active;
    private int activeCount;

    private double windX, windZ, flowX, flowZ;
    private double windSpeed;
    private double contrast = 1;
    private double heightRms = 1;
    private double foamCover;

    private record Wave(int kx, int ky, double k, double angle, double omega, double phase, int band) {
    }

    /**
     * @param size       pixels along a side of the tile
     * @param tileMetres metres (blocks) the tile spans
     * @param maxBands   how many wavelength bands (from long to short) to use; bands finer than five pixels are dropped
     * @param seed       phases
     */
    public WaterWaves(int size, double tileMetres, int maxBands, long seed) {
        this(size, tileMetres, maxBands, 24, seed);
    }

    /** @param maxActive most wave trains summed per frame (the cost is proportional) */
    public WaterWaves(int size, double tileMetres, int maxBands, int maxActive, long seed) {
        this.size = size;
        this.maxActive = maxActive;
        this.tileMetres = tileMetres;
        Random random = new Random(seed);
        // crests across the tile, roughly geometric (wavelengths tile/2 to tile/24)
        int[] bands = {2, 3, 5, 8, 12, 18, 24};
        List<Wave> list = new ArrayList<>();
        int bandIndex = 0;
        for (int b = 0; b < bands.length && bandIndex < maxBands; b++) {
            int m = bands[b];
            if (size / (double) m < 5) break;
            int directions = Math.min(16, Math.max(8, m * 2));
            List<long[]> seen = new ArrayList<>();
            for (int d = 0; d < directions; d++) {
                double theta = 2 * Math.PI * (d + 0.5 * (b & 1)) / directions;
                int kx = (int) Math.round(m * Math.cos(theta));
                int ky = (int) Math.round(m * Math.sin(theta));
                if (kx == 0 && ky == 0) continue;
                boolean dup = false;
                for (long[] s : seen) dup |= s[0] == kx && s[1] == ky;
                if (dup) continue;
                seen.add(new long[]{kx, ky});
                double k = 2 * Math.PI * Math.hypot(kx, ky) / tileMetres;
                double omega = Math.sqrt(G * k + SIGMA_RHO * k * k * k);
                list.add(new Wave(kx, ky, k, Math.atan2(ky, kx), omega, random.nextDouble() * 2 * Math.PI, bandIndex));
            }
            bandIndex++;
        }
        waves = list.toArray(new Wave[0]);
        amp = new double[waves.length];
        active = new int[waves.length];
        rowSin = new float[size];
        rowCos = new float[size];
        colSin = new double[size];
        colCos = new double[size];
        baseSin = new float[size];
        baseCos = new float[size];
        for (int j = 0; j < size; j++) {
            baseSin[j] = (float) Math.sin(2 * Math.PI * j / size);
            baseCos[j] = (float) Math.cos(2 * Math.PI * j / size);
        }
        height = new float[size * size];
        // slow patchiness for foam: a few long, isotropic waves (fixed shape, it drifts with the surface)
        foamNoise = new double[size * size];
        for (int i = 0; i < 4; i++) {
            double a = random.nextDouble() * 2 * Math.PI;
            int kx = (int) Math.round(2 * Math.cos(a)), ky = (int) Math.round(2 * Math.sin(a));
            double p = random.nextDouble() * 2 * Math.PI;
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++)
                    foamNoise[y * size + x] += Math.sin(2 * Math.PI * (kx * x + ky * y) / size + p) * 0.5;
        }
        foamFine = new double[size * size];
        for (int cellPx : new int[]{Math.max(2, size / 24), Math.max(2, size / 12)}) {
            int cells = Math.max(1, size / cellPx);
            double[] grid = new double[cells * cells];
            for (int i = 0; i < grid.length; i++) grid[i] = random.nextDouble();
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++) {
                    double gx = x * (double) cells / size, gy = y * (double) cells / size;
                    int x0 = (int) gx, y0 = (int) gy;
                    double fx = smoothstep(0, 1, gx - x0), fy = smoothstep(0, 1, gy - y0);
                    int x1 = (x0 + 1) % cells, y1 = (y0 + 1) % cells;
                    double v = lerp(lerp(grid[y0 * cells + x0], grid[y0 * cells + x1], fx),
                            lerp(grid[y1 * cells + x0], grid[y1 * cells + x1], fx), fy);
                    foamFine[y * size + x] += v * 0.5;
                }
        }
        setWind(0, 0);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    public int size() {
        return size;
    }

    public int waveCount() {
        return waves.length;
    }

    /** Fraction of the surface drawn as foam for the current wind (for tests and the debug overlay). */
    public double foamCover() {
        return foamCover;
    }

    /**
     * Still water: sets the wind over it, m/s, in texture axes: +x along the tile's u (east), +z along v (south).
     *
     * @param strength contrast multiplier (config), 1 = as measured
     */
    public void setWind(double windX, double windZ, double strength) {
        this.windX = windX;
        this.windZ = windZ;
        flowX = flowZ = 0;
        double u = Math.hypot(windX, windZ);
        // how directional the waves are: ripples in a calm are isotropic, wind seas are spread about its direction
        weigh(Math.atan2(windZ, windX), false, smoothstep(1.5, 7, u), 2 + 6 * smoothstep(5, 20, u), u, strength);
    }

    public void setWind(double windX, double windZ) {
        setWind(windX, windZ, 1);
    }

    /**
     * Flowing water: the surface moves along +v (texture down, the way vanilla's flowing texture runs, and down a
     * waterfall) at {@code flowSpeed} m/s. Turbulent streaks lie along the flow; the wind only roughens it (the
     * flowing sprite is turned to each block's flow, so it has no fixed compass direction).
     */
    public void setFlowing(double flowSpeed, double windSpeed, double strength) {
        windX = windZ = 0;
        flowX = 0;
        flowZ = flowSpeed;
        // streaks along the flow are wave crests across it: wave vectors along u, both ways
        double u = Math.max(windSpeed, 6); // a stream is always somewhat rough
        weigh(0, true, 0.7, 4, u, strength);
    }

    private void weigh(double dir, boolean bilateral, double directed, double spread, double u, double strength) {
        windSpeed = u;
        double meanSquareSlope = 0.003 + 5.12e-3 * u; // Cox and Munk 1954
        double rmsSlope = Math.sqrt(meanSquareSlope);
        int[] bandCount = new int[16];
        for (Wave w : waves) bandCount[w.band]++;
        double norm = (1 + spread) / 2;
        for (int i = 0; i < waves.length; i++) {
            Wave w = waves[i];
            double c = Math.cos(w.angle - dir);
            if (bilateral) c = Math.abs(c);
            double dirWeight = (1 - directed) + directed * (c > 0 ? Math.pow(c, spread) * norm : 0);
            // short ripples lead in light air; longer bands gain in stronger wind (the spectral peak moves longer)
            double bandWeight = Math.pow(1.05 - 0.3 * smoothstep(3, 18, u), w.band);
            // equal slope per band (saturation range): amplitude ~ slope / k
            amp[i] = rmsSlope * bandWeight * dirWeight / w.k / Math.sqrt(bandCount[w.band]);
        }
        // keep only the strongest trains (cost is per train); the rest are a few percent of the variance
        Integer[] order = new Integer[waves.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Double.compare(amp[b], amp[a]));
        activeCount = Math.min(maxActive, waves.length);
        double sum2 = 0;
        for (int i = 0; i < activeCount; i++) {
            active[i] = order[i];
            sum2 += amp[order[i]] * amp[order[i]] / 2;
        }
        heightRms = Math.max(1e-9, Math.sqrt(sum2));
        // contrast follows the rms slope: glassy (but not dead) in a calm, high in a gale
        contrast = strength * clamp(rmsSlope / 0.25, 0.6, 1.25);
        double whitecaps = 3.84e-6 * Math.pow(u, 3.41); // Monahan and O'Muircheartaigh 1980
        foamCover = Math.min(0.15, whitecaps * FOAM_BOOST);
    }

    /** Heights only (normalised to unit rms), for tests. */
    public float[] heights(double seconds) {
        computeHeights(seconds);
        return height;
    }

    private void computeHeights(double seconds) {
        java.util.Arrays.fill(height, 0);
        double driftX = windX * DRIFT + flowX, driftZ = windZ * DRIFT + flowZ;
        double norm = 1 / heightRms;
        for (int n = 0; n < activeCount; n++) {
            int i = active[n];
            double a = amp[i];
            Wave w = waves[i];
            double k = w.k;
            // phase speed along the wave's direction, plus the drift's component along it
            double dirX = Math.cos(w.angle), dirZ = Math.sin(w.angle);
            double phase = w.phase - (w.omega + k * (driftX * dirX + driftZ * dirZ)) * seconds;
            phase %= 2 * Math.PI;
            // whole crests across the tile: every angle is a multiple of 2π/size, read from the base table
            float sp = (float) Math.sin(phase), cp = (float) Math.cos(phase);
            int kx = Math.floorMod(w.kx, size), ky = Math.floorMod(w.ky, size);
            for (int x = 0, j = 0; x < size; x++, j = (j + kx) % size) {
                rowSin[x] = baseSin[j] * cp + baseCos[j] * sp;
                rowCos[x] = baseCos[j] * cp - baseSin[j] * sp;
            }
            for (int y = 0, j = 0; y < size; y++, j = (j + ky) % size) {
                colSin[y] = baseSin[j];
                colCos[y] = baseCos[j];
            }
            float an = (float) (a * norm);
            for (int y = 0; y < size; y++) {
                float cs = (float) (colSin[y] * an), cc = (float) (colCos[y] * an);
                int row = y * size;
                for (int x = 0; x < size; x++) {
                    // sin(A + B) = sin A cos B + cos A sin B
                    height[row + x] += rowSin[x] * cc + rowCos[x] * cs;
                }
            }
        }
    }

    /**
     * Renders the surface at a time into {@code out} (size², ARGB with equal R, G and B).
     */
    public void render(double seconds, int[] out) {
        computeHeights(seconds);
        double c = contrast;
        double foamThreshold = foamCover > 1e-4 ? inverseNormalTail(foamCover) : Double.POSITIVE_INFINITY;
        double driftX = windX * DRIFT + flowX, driftZ = windZ * DRIFT + flowZ;
        // the foam patchiness drifts with the surface
        int fx = (int) Math.floor(driftX * seconds / tileMetres * size), fz = (int) Math.floor(driftZ * seconds / tileMetres * size);
        int mask = size - 1;
        boolean pow2 = (size & mask) == 0;
        // in a calm the bright lines are wider and softer (a glassy shimmer); in wind narrow and sharp
        double lineWidth = 0.45 - 0.15 * smoothstep(2, 15, windSpeed);
        double foamStart = foamThreshold - 0.5;
        for (int j = 0; j < LUT; j++) {
            double h = (j + 0.5) / LUT * 2 * LUT_RANGE - LUT_RANGE;
            // sharp bright lines along the zero crossings: flat-lying water between slopes catches the sky
            double t = Math.abs(h) / lineWidth;
            double line = 0;
            if (t < 1) {
                double q = (1 - t) * (1 - t);
                line = q * q;
            }
            // sharp crests (Gerstner waves peak), darker troughs
            double crest = smoothstep(0.9, 2.2, h) - 0.6 * smoothstep(0.6, 2.0, -h);
            lutGrey[j] = (float) (BASE_GREY + c * (80 * line + 34 * crest));
            lutAlpha[j] = (float) (BASE_ALPHA + c * (10 * crest));
        }
        float lutScale = LUT / (2 * LUT_RANGE);
        float ridgeGain = (float) (c * 12);
        for (int y = 0; y < size; y++) {
            int yn = y == size - 1 ? 0 : y + 1, yp = y == 0 ? size - 1 : y - 1;
            for (int x = 0; x < size; x++) {
                int i = y * size + x;
                float h = height[i];
                int xn = x == size - 1 ? 0 : x + 1, xp = x == 0 ? size - 1 : x - 1;
                // curvature (Laplacian): negative on crests (brighter), positive in troughs
                float lap = height[y * size + xn] + height[y * size + xp] + height[yn * size + x] + height[yp * size + x] - 4 * h;
                float ridge = Math.clamp(-lap * 0.8f, -1f, 1f);
                int j = Math.clamp((int) ((h + LUT_RANGE) * lutScale), 0, LUT - 1);
                float grey = lutGrey[j] + ridgeGain * ridge;
                float alpha = lutAlpha[j];
                if (h > foamStart) {
                    int nx = pow2 ? (x - fx) & mask : Math.floorMod(x - fx, size);
                    int nz = pow2 ? (y - fz) & mask : Math.floorMod(y - fz, size);
                    int ni = nz * size + nx;
                    double foam = smoothstep(foamStart, foamThreshold + 0.3, h + 0.5 * foamNoise[ni])
                            * smoothstep(0.38, 0.62, foamFine[ni]);
                    grey += (float) ((255 - grey) * foam);
                    alpha += (float) ((235 - alpha) * foam);
                }
                int g = Math.clamp((int) grey, 0, 255), al = Math.clamp((int) alpha, 0, 255);
                out[i] = al << 24 | g << 16 | g << 8 | g;
            }
        }
    }

    /** z such that P(Z > z) = p for a standard normal (Abramowitz and Stegun 26.2.23, error < 4.5e-4). */
    static double inverseNormalTail(double p) {
        p = clamp(p, 1e-9, 0.5);
        double t = Math.sqrt(-2 * Math.log(p));
        return t - (2.515517 + 0.802853 * t + 0.010328 * t * t) / (1 + 1.432788 * t + 0.189269 * t * t + 0.001308 * t * t * t);
    }

    static double smoothstep(double a, double b, double x) {
        double t = clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }
}
