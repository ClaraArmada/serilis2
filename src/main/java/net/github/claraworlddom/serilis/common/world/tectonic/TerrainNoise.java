package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape.Vec;

/**
 * Stateless, seeded hashing and 3D gradient noise. 3D so it can be sampled on a sphere without seams or pole
 * pinching; flat worlds simply sample the y = 0 plane. Safe to share between worldgen threads.
 */
public final class TerrainNoise {
    // the 12 cube-edge gradient directions of improved Perlin noise
    private static final double[][] GRADIENTS = {
            {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}, {1, 0, 1}, {-1, 0, 1},
            {1, 0, -1}, {-1, 0, -1}, {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}};

    /** Rounds ridge crests; larger is blunter. */
    static final double RIDGE_ROUNDING = 0.012;

    private final long seed;

    public TerrainNoise(long seed) {
        this.seed = seed;
    }

    // SplitMix64 finalizer
    static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** A well-mixed hash of a lattice cell; {@code salt} separates independent uses of the same cell. */
    public long hash(int x, int y, int z, int salt) {
        return mix(seed ^ mix(x * 0x9E3779B97F4A7C15L ^ mix(y * 0xD1B54A32D192ED03L ^ mix(z * 0xC2B2AE3D27D4EB4FL + salt))));
    }

    /** Uniform in [0, 1). */
    public static double unit(long hash) {
        return (hash >>> 11) * 0x1.0p-53;
    }

    /** Perlin gradient noise, roughly in [-1, 1]. */
    public double noise(double x, double y, double z, int salt) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
        double fx = x - x0, fy = y - y0, fz = z - z0;
        double u = fade(fx), v = fade(fy), w = fade(fz);
        // Adjacent corners share z and y/z hash terms. Reuse them without changing hash or floating-point order.
        long zHash0 = mix(z0 * 0xC2B2AE3D27D4EB4FL + salt), zHash1 = mix((z0 + 1) * 0xC2B2AE3D27D4EB4FL + salt);
        long yz00 = mix(y0 * 0xD1B54A32D192ED03L ^ zHash0), yz10 = mix((y0 + 1) * 0xD1B54A32D192ED03L ^ zHash0);
        long yz01 = mix(y0 * 0xD1B54A32D192ED03L ^ zHash1), yz11 = mix((y0 + 1) * 0xD1B54A32D192ED03L ^ zHash1);
        long hx0 = x0 * 0x9E3779B97F4A7C15L, hx1 = (x0 + 1) * 0x9E3779B97F4A7C15L;
        double x00 = lerp(u, grad(hx0, yz00, fx, fy, fz), grad(hx1, yz00, fx - 1, fy, fz));
        double x10 = lerp(u, grad(hx0, yz10, fx, fy - 1, fz), grad(hx1, yz10, fx - 1, fy - 1, fz));
        double x01 = lerp(u, grad(hx0, yz01, fx, fy, fz - 1), grad(hx1, yz01, fx - 1, fy, fz - 1));
        double x11 = lerp(u, grad(hx0, yz11, fx, fy - 1, fz - 1), grad(hx1, yz11, fx - 1, fy - 1, fz - 1));
        return lerp(w, lerp(v, x00, x10), lerp(v, x01, x11));
    }

    /** Fractal sum of {@code octaves} noise layers at {@code p / scale}, normalised to roughly [-1, 1]. */
    public double fbm(Vec p, double scale, int octaves, int salt) {
        double x = p.x() / scale, y = p.y() / scale, z = p.z() / scale;
        double sum = 0, amplitude = 1, norm = 0;
        for (int i = 0; i < octaves; i++) {
            sum += amplitude * noise(x, y, z, salt + i * 1013);
            norm += amplitude;
            amplitude *= 0.5;
            x *= 2.03;
            y *= 2.03;
            z *= 2.03;
        }
        return sum / norm;
    }

    /**
     * Ridged fractal noise in [0, 1]: crests along the noise's zero surfaces. The crest is rounded
     * ({@code 1 - sqrt(n^2 + e)} rather than {@code 1 - |n|}): the cusp of the plain form stacks into knife-edge fins.
     */
    public double ridged(Vec p, double scale, int octaves, int salt) {
        double x = p.x() / scale, y = p.y() / scale, z = p.z() / scale;
        double sum = 0, amplitude = 1, norm = 0, weight = 1;
        for (int i = 0; i < octaves; i++) {
            double n = noise(x, y, z, salt + i * 1013);
            double ridge = (1 - Math.sqrt(n * n + RIDGE_ROUNDING)) / (1 - Math.sqrt(RIDGE_ROUNDING));
            ridge *= ridge * weight;
            weight = Math.clamp(ridge * 1.5, 0, 1);
            sum += amplitude * ridge;
            norm += amplitude;
            amplitude *= 0.5;
            x *= 2.03;
            y *= 2.03;
            z *= 2.03;
        }
        return sum / norm;
    }

    /** A noise-displaced copy of {@code p}, for domain warping. */
    public Vec warp(Vec p, double scale, double amplitude, int octaves, int salt) {
        return new Vec(
                p.x() + amplitude * fbm(p, scale, octaves, salt),
                p.y() + amplitude * fbm(p, scale, octaves, salt + 7919),
                p.z() + amplitude * fbm(p, scale, octaves, salt + 15887));
    }

    private double grad(long xHash, long yzHash, double dx, double dy, double dz) {
        double[] g = GRADIENTS[(int) Long.remainderUnsigned(mix(seed ^ mix(xHash ^ yzHash)), 12)];
        return g[0] * dx + g[1] * dy + g[2] * dz;
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }
}
