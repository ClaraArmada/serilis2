package net.github.claraworlddom.serilis.common.organisms;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.random.RandomGenerator;

/**
 * Switch genes: developmental switches that pick a discrete phenotype (a morph) at the start of life. Each switch:
 * <ul>
 *     <li>draws a value uniformly between two evolvable bounds (either way round);</li>
 *     <li>adds a bias from a gene-network node, if it has one: {@code gain × (activity − 0.5)}, so a switch can be
 *     random, condition-dependent (energy, crowding, food...) or sex-limited (biased by the sex input);</li>
 *     <li>compares the value with its thresholds (1-3, evolvable): the number passed is its category, 2-4 morphs;</li>
 *     <li>feeds the category to the gene network like a sensor, as {@code category / thresholds} (0, ..., 1), through
 *     its own network node (whose ID is the switch's), so anything the network controls can depend on it.</li>
 * </ul>
 * One switch has the sex role: two categories, female at or above its threshold, read by the {@code female} sensor;
 * it can't be lost or copied. Morph switches arise, are duplicated (the copy keeps the original's outgoing links and
 * then diverges) and are lost by mutation, in {@link Genome#mutate}; each carries an innovation ID, so they recombine
 * and are compared gene by gene. A newborn's switches are drawn at its first thinking step (so a bias reads real
 * conditions); until then they read 0.
 */
public final class Switches {
    static final int ID = 0, ROLE = 1, LOW = 2, HIGH = 3, COUNT = 4, T1 = 5, BIAS_NODE = 8, BIAS_GAIN = 9, FIELDS = 10;
    static final int MORPH = 0, SEX = 1, MAX_THRESHOLDS = 3, MAX_SWITCHES = 8;
    /** Bounds per field (min, max); IDs, roles and counts are handled apart. */
    private static final float[][] BOUNDS = {{0, 0}, {0, 1}, {0, 1}, {0, 1}, {1, MAX_THRESHOLDS}, {0, 1}, {0, 1}, {0, 1}, {-1, 63}, {-1, 1}};

    /** Founders' switches: sex only, even odds, unbiased. */
    static final Switches FOUNDER = new Switches(new float[]{Innovations.SEX_SWITCH, SEX, 0, 1, 1, 0.5f, 0.75f, 0.9f, -1, 0});

    final float[] genes;

    Switches(float[] genes) {
        this.genes = genes;
    }

    public int count() {
        return genes.length / FIELDS;
    }

    float get(int k, int field) {
        return genes[k * FIELDS + field];
    }

    public int id(int k) {
        return (int) get(k, ID);
    }

    public boolean sex(int k) {
        return get(k, ROLE) == SEX;
    }

    public int thresholds(int k) {
        return (int) get(k, COUNT);
    }

    /** The sex switch's index (-1 if none). */
    public int sexIndex() {
        for (int k = 0; k < count(); k++) if (sex(k)) return k;
        return -1;
    }

    /** The k-th morph (non-sex) switch's index, or -1. */
    public int morphIndex(int nth) {
        for (int k = 0; k < count(); k++) if (!sex(k) && nth-- == 0) return k;
        return -1;
    }

    public int morphs() {
        int n = 0;
        for (int k = 0; k < count(); k++) if (!sex(k)) n++;
        return n;
    }

    /** A switch's draw: uniform within its bounds, plus the bias from its network node's activity. */
    float draw(int k, RandomGenerator random, float biasActivity) {
        float a = get(k, LOW), b = get(k, HIGH);
        float v = Math.min(a, b) + random.nextFloat() * Math.abs(b - a);
        if (get(k, BIAS_NODE) >= 0) v += get(k, BIAS_GAIN) * (biasActivity - 0.5f);
        return v;
    }

    /** The category a value falls in: how many thresholds it reaches. */
    int category(int k, float value) {
        int c = 0;
        for (int t = 0; t < thresholds(k); t++) if (value >= get(k, T1 + t)) c++;
        return c;
    }

    /** What the network reads for a category: category / thresholds (0 .. 1). */
    float level(int k, int category) {
        return category / (float) thresholds(k);
    }

    /** The chance of each category, ignoring any bias (the share of the draw range in it). */
    public double[] odds(int k) {
        int n = thresholds(k);
        double lo = Math.min(get(k, LOW), get(k, HIGH)), hi = Math.max(get(k, LOW), get(k, HIGH));
        double[] p = new double[n + 1];
        if (hi - lo < 1e-9) {
            p[category(k, (float) lo)] = 1;
            return p;
        }
        double prev = lo;
        for (int c = 0; c <= n; c++) {
            double edge = c < n ? Math.clamp(get(k, T1 + c), lo, hi) : hi;
            p[c] = Math.max(0, edge - Math.max(prev, lo)) / (hi - lo);
            prev = Math.max(prev, edge);
        }
        return p;
    }

    // ---------------------------------------------------------------- building and mutation

    /** A new morph switch: full range, one threshold somewhere, unbiased. */
    static float[] fresh(int id, RandomGenerator random) {
        return new float[]{id, MORPH, 0, 1, 1, 0.2f + 0.6f * random.nextFloat(), 0.8f, 0.9f, -1, 0};
    }

    Switches with(float[] gene) {
        float[] g = Arrays.copyOf(genes, genes.length + FIELDS);
        System.arraycopy(gene, 0, g, genes.length, FIELDS);
        return new Switches(g);
    }

    Switches without(int k) {
        float[] g = new float[genes.length - FIELDS];
        System.arraycopy(genes, 0, g, 0, k * FIELDS);
        System.arraycopy(genes, (k + 1) * FIELDS, g, k * FIELDS, genes.length - (k + 1) * FIELDS);
        return new Switches(g);
    }

    float[] gene(int k) {
        return Arrays.copyOfRange(genes, k * FIELDS, (k + 1) * FIELDS);
    }

    /** Parameter drift: bounds, thresholds (kept in order), bias node and gain; morphs gain or lose a threshold. */
    Switches mutate(RandomGenerator random, double rate, int nodes) {
        if (rate <= 0 || genes.length == 0) return this;
        float[] g = genes.clone();
        boolean changed = false;
        for (int k = 0; k < count(); k++) {
            int o = k * FIELDS;
            for (int f : new int[]{LOW, HIGH, T1, T1 + 1, T1 + 2, BIAS_GAIN}) {
                if (random.nextDouble() >= rate * 0.5) continue;
                g[o + f] = (float) Math.clamp(g[o + f] + random.nextGaussian() * 0.1 * (BOUNDS[f][1] - BOUNDS[f][0]), BOUNDS[f][0], BOUNDS[f][1]);
                changed = true;
            }
            if (random.nextDouble() < rate * 0.2) {
                // a bias from another node, or none
                g[o + BIAS_NODE] = random.nextFloat() < 0.3f ? -1 : random.nextInt(Math.max(1, nodes));
                changed = true;
            }
            if (g[o + ROLE] == MORPH && random.nextDouble() < rate * 0.1) {
                g[o + COUNT] = Math.clamp(g[o + COUNT] + (random.nextBoolean() ? 1 : -1), 1, MAX_THRESHOLDS);
                changed = true;
            }
            if (g[o + ROLE] == SEX) g[o + COUNT] = 1;
            // thresholds in order
            int n = (int) g[o + COUNT];
            float[] t = Arrays.copyOfRange(g, o + T1, o + T1 + MAX_THRESHOLDS);
            Arrays.sort(t, 0, n);
            System.arraycopy(t, 0, g, o + T1, MAX_THRESHOLDS);
        }
        return changed ? new Switches(g) : this;
    }

    /** With every network reference (bias nodes) mapped; -1 stays -1. */
    Switches mapNodes(IntUnaryOperator map) {
        if (genes.length == 0) return this;
        float[] g = genes.clone();
        for (int i = BIAS_NODE; i < g.length; i += FIELDS) if (g[i] >= 0) g[i] = map.applyAsInt((int) g[i]);
        return new Switches(g);
    }

    // ---------------------------------------------------------------- recombination and distance

    /**
     * Lines two parents' switches up by ID: matching ones from either parent, the mother's own kept, the father's own
     * kept where {@code keepFathers} says (it adds the switch's network node, or refuses when the cap is reached).
     */
    static Switches cross(Switches mother, Switches father, RandomGenerator random, java.util.function.IntPredicate keepFathers) {
        Map<Integer, Integer> fatherAt = new HashMap<>();
        for (int k = 0; k < father.count(); k++) fatherAt.put(father.id(k), k);
        float[] out = new float[(mother.count() + father.count()) * FIELDS];
        int n = 0;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int k = 0; k < mother.count(); k++) {
            Integer f = fatherAt.get(mother.id(k));
            float[] gene = f != null && random.nextBoolean() ? father.gene(f) : mother.gene(k);
            System.arraycopy(gene, 0, out, n++ * FIELDS, FIELDS);
            seen.add(mother.id(k));
        }
        for (int k = 0; k < father.count(); k++) {
            if (seen.contains(father.id(k)) || father.sex(k) || n >= MAX_SWITCHES || !random.nextBoolean() || !keepFathers.test(k)) continue;
            System.arraycopy(father.gene(k), 0, out, n++ * FIELDS, FIELDS);
        }
        return new Switches(Arrays.copyOf(out, n * FIELDS));
    }

    /** {genes only one has, genes in the larger, summed parameter difference of matching ones, matching}. */
    static float[] compare(Switches a, Switches b) {
        Map<Integer, Integer> bAt = new HashMap<>();
        for (int k = 0; k < b.count(); k++) bAt.put(b.id(k), k);
        int matching = 0;
        float diff = 0;
        for (int k = 0; k < a.count(); k++) {
            Integer o = bAt.get(a.id(k));
            if (o == null) continue;
            matching++;
            float d = 0;
            for (int f : new int[]{LOW, HIGH, T1, T1 + 1, T1 + 2, BIAS_GAIN}) d += Math.abs(a.get(k, f) - b.get(o, f)) / (BOUNDS[f][1] - BOUNDS[f][0]);
            d += Math.abs(a.get(k, COUNT) - b.get(o, COUNT)) / MAX_THRESHOLDS + (a.get(k, BIAS_NODE) == b.get(o, BIAS_NODE) ? 0 : 0.5f);
            diff += d / 8;
        }
        return new float[]{a.count() + b.count() - 2 * matching, Math.max(a.count(), b.count()), diff, matching};
    }

    // ---------------------------------------------------------------- saving

    float[] encode() {
        float[] out = new float[1 + genes.length];
        out[0] = count();
        System.arraycopy(genes, 0, out, 1, genes.length);
        return out;
    }

    /** Reads {@link #encode} at {@code at}; the founder switches if malformed. */
    static Switches decode(float[] in, int at) {
        if (at >= in.length) return FOUNDER;
        int n = (int) in[at];
        if (n < 0 || n > MAX_SWITCHES || at + 1 + n * FIELDS > in.length) return FOUNDER;
        float[] g = Arrays.copyOfRange(in, at + 1, at + 1 + n * FIELDS);
        for (int i = 0; i < g.length; i++) {
            int f = i % FIELDS;
            if (f == ID || f == ROLE) continue;
            g[i] = Math.clamp(g[i], BOUNDS[f][0], BOUNDS[f][1]);
            if (f == COUNT) g[i] = Math.round(g[i]);
        }
        return new Switches(g);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Switches s && Arrays.equals(genes, s.genes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(genes);
    }

    /** One line, for {@code inspect}. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < count(); k++) {
            double[] odds = odds(k);
            sb.append(k == 0 ? "" : "; ").append(sex(k) ? "sex" : "morph #" + id(k)).append(" (");
            for (int c = 0; c < odds.length; c++) sb.append(c == 0 ? "" : "/").append(String.format(java.util.Locale.ROOT, "%.0f%%", 100 * odds[c]));
            if (get(k, BIAS_NODE) >= 0) sb.append(String.format(java.util.Locale.ROOT, ", biased by node %d x%.2f", (int) get(k, BIAS_NODE), get(k, BIAS_GAIN)));
            sb.append(')');
        }
        return sb.toString();
    }
}
