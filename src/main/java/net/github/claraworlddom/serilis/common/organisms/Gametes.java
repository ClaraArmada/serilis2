package net.github.claraworlddom.serilis.common.organisms;

import java.util.Arrays;
import java.util.random.RandomGenerator;

/**
 * Broadcast spawning: eggs and sperm released into the water, in flat arrays like the organisms. Gametes are cheap and
 * short-lived. They drift with the current field (sampled every {@value #CURRENT_TICKS} ticks); eggs sink a little and
 * sperm swim weakly on their own. Nobody searches for a mate: an egg and a sperm in the same block fuse, if they come
 * from different parents whose genomes are close enough ({@link Genome#distance} under the compatibility threshold).
 * How far mates can be apart emerges from drift and lifetime. A gamete that times out, strands or hits the ground is
 * lost; its energy goes to the water's nutrients.
 */
final class Gametes {
    static final byte EGG = 0, SPERM = 1;
    static final int CURRENT_TICKS = 20;
    /** Sperm swimming speed and egg sinking (blocks/tick). */
    static final float SPERM_SWIM = 0.01f, EGG_SINK = 0.0015f;

    int count;
    double[] x = new double[64], y = new double[64], z = new double[64];
    float[] vx = new float[64], vy = new float[64], vz = new float[64], sx = new float[64], sy = new float[64], sz = new float[64];
    float[] energy = new float[64];
    int[] age = new int[64], life = new int[64];
    byte[] kind = new byte[64];
    boolean[] gone = new boolean[64];
    Genome[] genome = new Genome[64];
    long[] parent = new long[64];
    private final float[] flow = new float[3];
    private long fusions, incompatible, expired;
    /** Fusions that failed: a sterile hybrid's gamete or an inviable zygote ({@link Hybrids}). */
    private long inviable;
    // eggs by block, for fusion: open-addressed keys to the first egg there, then a chain
    private long[] cellKeys = new long[64];
    private int[] cellHead = new int[64], next = new int[64];

    long fusions() {
        return fusions;
    }

    long incompatible() {
        return incompatible;
    }

    long inviable() {
        return inviable;
    }

    long expired() {
        return expired;
    }

    int eggs() {
        int n = 0;
        for (int k = 0; k < count; k++) if (kind[k] == EGG) n++;
        return n;
    }

    private void ensure(int n) {
        if (n <= x.length) return;
        int c = Math.max(n, x.length * 2);
        x = Arrays.copyOf(x, c);
        y = Arrays.copyOf(y, c);
        z = Arrays.copyOf(z, c);
        vx = Arrays.copyOf(vx, c);
        vy = Arrays.copyOf(vy, c);
        vz = Arrays.copyOf(vz, c);
        sx = Arrays.copyOf(sx, c);
        sy = Arrays.copyOf(sy, c);
        sz = Arrays.copyOf(sz, c);
        energy = Arrays.copyOf(energy, c);
        age = Arrays.copyOf(age, c);
        life = Arrays.copyOf(life, c);
        kind = Arrays.copyOf(kind, c);
        gone = Arrays.copyOf(gone, c);
        genome = Arrays.copyOf(genome, c);
        parent = Arrays.copyOf(parent, c);
    }

    /** The energy a gamete of this size carries (the same density as a body). */
    static float content(float size) {
        return Population.capacity(size);
    }

    /** How long a gamete lasts (ticks): bigger ones and better-wrapped ones (more overhead) longer. */
    static int lifetime(float content, float overhead) {
        return Math.min(20 * 60 * 20, 200 + Math.round(60_000 * content + 100_000 * overhead));
    }

    void add(byte type, double px, double py, double pz, float content, int lifetime, Genome g, long parentId, RandomGenerator random) {
        ensure(count + 1);
        int k = count++;
        x[k] = px;
        y[k] = py;
        z[k] = pz;
        vx[k] = vy[k] = vz[k] = 0;
        double a = random.nextDouble() * Math.PI * 2, v = random.nextDouble() * 2 - 1, r = Math.sqrt(1 - v * v);
        sx[k] = (float) (Math.cos(a) * r);
        sy[k] = (float) v;
        sz[k] = (float) (Math.sin(a) * r);
        energy[k] = content;
        age[k] = random.nextInt(CURRENT_TICKS); // staggers current sampling
        life[k] = lifetime + age[k];
        kind[k] = type;
        gone[k] = false;
        genome[k] = g;
        parent[k] = parentId;
    }

    /** One tick: drift, expiry, fusion. Zygotes are handed to the population. */
    void tick(Habitat habitat, long time, RandomGenerator random, float threshold, Population population) {
        if (count == 0) return;
        int eggs = 0, sperm = 0;
        for (int k = 0; k < count; k++) {
            if (++age[k] > life[k]) {
                lose(k, habitat);
                expired++;
                continue;
            }
            if (age[k] % CURRENT_TICKS == 0) {
                habitat.current(x[k], y[k], z[k], time, flow);
                vx[k] = flow[0];
                vy[k] = flow[1];
                vz[k] = flow[2];
                if (kind[k] == SPERM && random.nextInt(2) == 0) {
                    double a = random.nextDouble() * Math.PI * 2, v = random.nextDouble() * 2 - 1, r = Math.sqrt(1 - v * v);
                    sx[k] = (float) (Math.cos(a) * r);
                    sy[k] = (float) v;
                    sz[k] = (float) (Math.sin(a) * r);
                }
            }
            double dx = vx[k], dy = vy[k], dz = vz[k];
            if (kind[k] == SPERM) {
                dx += sx[k] * SPERM_SWIM;
                dy += sy[k] * SPERM_SWIM;
                dz += sz[k] * SPERM_SWIM;
            } else {
                dy -= EGG_SINK;
            }
            int ox = (int) Math.floor(x[k]), oy = (int) Math.floor(y[k]), oz = (int) Math.floor(z[k]);
            double nx = x[k] + dx, ny = y[k] + dy, nz = z[k] + dz;
            int bx = (int) Math.floor(nx), by = (int) Math.floor(ny), bz = (int) Math.floor(nz);
            if (bx != ox || by != oy || bz != oz) {
                Habitat.Medium m = habitat.medium(bx, by, bz);
                if (m == Habitat.Medium.UNLOADED) continue;
                if (m != Habitat.Medium.WATER) {
                    lose(k, habitat);
                    expired++;
                    continue;
                }
            }
            x[k] = nx;
            y[k] = ny;
            z[k] = nz;
            if (kind[k] == EGG) eggs++;
            else sperm++;
        }
        if (eggs > 0 && sperm > 0) fuse(eggs, habitat, threshold, population, random);
        compact();
    }

    private void lose(int k, Habitat habitat) {
        gone[k] = true;
        habitat.excrete((int) Math.floor(x[k]), (int) Math.floor(y[k]), (int) Math.floor(z[k]), energy[k]);
    }

    private static long cell(double x, double y, double z) {
        long cx = (long) Math.floor(x), cy = (long) Math.floor(y), cz = (long) Math.floor(z);
        return (cx & 0x1FFFFF) << 42 | (cy & 0x1FFFFF) << 21 | (cz & 0x1FFFFF) | Long.MIN_VALUE;
    }

    private int slot(long key) {
        int mask = cellKeys.length - 1, i = (int) (key ^ key >>> 29) * 0x9E3779B9 & mask;
        while (cellKeys[i] != 0 && cellKeys[i] != key) i = i + 1 & mask;
        return i;
    }

    /** Every sperm meets the eggs in its block; the first compatible one from another parent is fertilised. */
    private void fuse(int eggs, Habitat habitat, float threshold, Population population, RandomGenerator random) {
        int size = Integer.highestOneBit(Math.max(64, eggs * 4));
        if (cellKeys.length != size) {
            cellKeys = new long[size];
            cellHead = new int[size];
        } else {
            Arrays.fill(cellKeys, 0);
        }
        if (next.length < count) next = new int[x.length];
        for (int k = 0; k < count; k++) {
            if (gone[k] || kind[k] != EGG) continue;
            long key = cell(x[k], y[k], z[k]);
            int s = slot(key);
            if (cellKeys[s] == 0) {
                cellKeys[s] = key;
                cellHead[s] = -1;
            }
            next[k] = cellHead[s];
            cellHead[s] = k;
        }
        for (int k = 0; k < count; k++) {
            if (gone[k] || kind[k] != SPERM) continue;
            int s = slot(cell(x[k], y[k], z[k]));
            if (cellKeys[s] == 0) continue;
            for (int e = cellHead[s]; e >= 0; e = next[e]) {
                if (gone[e] || parent[e] == parent[k]) continue;
                float d = Genome.distance(genome[e], genome[k]);
                if (d >= threshold) {
                    incompatible++;
                    continue;
                }
                gone[e] = gone[k] = true;
                fusions++;
                // postzygotic isolation (Hybrids): a hybrid parent's gametes often fail, and so do zygotes of distant parents
                float works = genome[e].hybridFertility() * genome[k].hybridFertility() * Hybrids.viability(d, threshold);
                if (works < 1 && random.nextFloat() >= works) {
                    inviable++;
                    habitat.excrete((int) Math.floor(x[e]), (int) Math.floor(y[e]), (int) Math.floor(z[e]), energy[e] + energy[k]);
                    break;
                }
                population.zygote(x[e], y[e], z[e], energy[e] + energy[k], genome[e], genome[k], habitat, Hybrids.fertility(d, threshold));
                break;
            }
        }
    }

    private void compact() {
        int w = 0;
        for (int r = 0; r < count; r++) {
            if (gone[r]) continue;
            if (w != r) {
                x[w] = x[r];
                y[w] = y[r];
                z[w] = z[r];
                vx[w] = vx[r];
                vy[w] = vy[r];
                vz[w] = vz[r];
                sx[w] = sx[r];
                sy[w] = sy[r];
                sz[w] = sz[r];
                energy[w] = energy[r];
                age[w] = age[r];
                life[w] = life[r];
                kind[w] = kind[r];
                gone[w] = false;
                genome[w] = genome[r];
                parent[w] = parent[r];
            }
            w++;
        }
        for (int k = w; k < count; k++) genome[k] = null;
        count = w;
    }

    void clear() {
        for (int k = 0; k < count; k++) genome[k] = null;
        count = 0;
    }
}
