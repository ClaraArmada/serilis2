package net.github.claraworlddom.serilis.common.organisms;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Digestive openings: features placed on body parts, their position genetic (a body node, one of its faces and a
 * point on it). Each is a mouth, an anus, or both.
 * <ul>
 *     <li><b>Blind gut</b>: only combined openings. One opening eats and expels, so feeding comes in batches: fill, then
 *     digest (no eating), then expel, then feed again.</li>
 *     <li><b>Through-gut</b>: a separate mouth and anus. Feeding is continuous and waste leaves as it is made, and
 *     digestion is regional (a little more efficient), but the longer gut costs more to keep.</li>
 *     <li>Food comes in only through a mouth touching food; waste goes out at the waste opening (an anus, else a
 *     combined opening, else a mouth).</li>
 * </ul>
 * Mutation adds, removes, merges (a mouth and an anus into one opening), splits (a combined opening into a mouth and an
 * anus on the opposite face) and moves openings. Innovation IDs line them up in recombination.
 */
public final class Openings {
    static final int ID = 0, ROLE = 1, NODE = 2, FACE = 3, U = 4, V = 5, FIELDS = 6;
    public static final int BOTH = 0, MOUTH = 1, ANUS = 2;
    static final int MAX = 4;

    /** Founders: one combined opening underneath the body's core (face -y): a blind gut. */
    static final Openings FOUNDER = new Openings(new float[]{Innovations.FOUNDER_OPENING, BOTH, 0, 3, 0, 0});

    final float[] genes;

    Openings(float[] genes) {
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

    public int role(int k) {
        return (int) get(k, ROLE);
    }

    public int node(int k) {
        return (int) get(k, NODE);
    }

    public int face(int k) {
        return (int) get(k, FACE);
    }

    public boolean eats(int k) {
        return role(k) != ANUS;
    }

    /** Through-gut: some opening is a mouth only and some is an anus only. */
    public boolean throughGut() {
        boolean mouth = false, anus = false;
        for (int k = 0; k < count(); k++) {
            mouth |= role(k) == MOUTH;
            anus |= role(k) == ANUS;
        }
        return mouth && anus;
    }

    public boolean canEat() {
        for (int k = 0; k < count(); k++) if (eats(k)) return true;
        return false;
    }

    /** Where waste leaves: an anus, else a combined opening, else a mouth (-1: none at all). */
    public int wasteOpening() {
        int best = -1;
        for (int k = 0; k < count(); k++) {
            if (role(k) == ANUS) return k;
            if (role(k) == BOTH && best < 0) best = k;
        }
        if (best < 0) for (int k = 0; k < count(); k++) if (role(k) == MOUTH) return k;
        return best;
    }

    /** The first mouth (or combined opening), -1 if none: where an eversible stomach comes out. */
    public int firstMouth() {
        for (int k = 0; k < count(); k++) if (eats(k)) return k;
        return -1;
    }

    // ---------------------------------------------------------------- mutation

    private static float[] fresh(int id, int role, int nodes, RandomGenerator random) {
        return new float[]{id, role, random.nextInt(Math.max(1, nodes)), random.nextInt(6), (float) (random.nextFloat() * 1.6 - 0.8),
                (float) (random.nextFloat() * 1.6 - 0.8)};
    }

    private Openings with(float[] gene) {
        float[] g = Arrays.copyOf(genes, genes.length + FIELDS);
        System.arraycopy(gene, 0, g, genes.length, FIELDS);
        return new Openings(g);
    }

    private Openings without(int k) {
        float[] g = new float[genes.length - FIELDS];
        System.arraycopy(genes, 0, g, 0, k * FIELDS);
        System.arraycopy(genes, (k + 1) * FIELDS, g, k * FIELDS, genes.length - (k + 1) * FIELDS);
        return new Openings(g);
    }

    /**
     * A child's openings: moved now and then (another face, point or body node), and rarely added, removed, merged or
     * split. Always at least one.
     */
    Openings mutate(RandomGenerator random, double rate, int bodyNodes, Innovations innovations) {
        if (rate <= 0) return this;
        Openings o = this;
        float[] g = null;
        for (int k = 0; k < count(); k++) {
            if (random.nextDouble() >= rate * 0.3) continue;
            if (g == null) g = genes.clone();
            int b = k * FIELDS;
            switch (random.nextInt(3)) {
                case 0 -> g[b + FACE] = random.nextInt(6);
                case 1 -> {
                    g[b + U] = (float) Math.clamp(g[b + U] + random.nextGaussian() * 0.3, -0.9, 0.9);
                    g[b + V] = (float) Math.clamp(g[b + V] + random.nextGaussian() * 0.3, -0.9, 0.9);
                }
                default -> g[b + NODE] = random.nextInt(Math.max(1, bodyNodes));
            }
        }
        if (g != null) o = new Openings(g);
        // a new opening (a mouth or an anus)
        if (o.count() < MAX && random.nextDouble() < rate * 0.04) {
            o = o.with(fresh(innovations.fresh(), random.nextBoolean() ? MOUTH : ANUS, bodyNodes, random));
        }
        // one lost (never the last)
        if (o.count() > 1 && random.nextDouble() < rate * 0.03) o = o.without(random.nextInt(o.count()));
        // a combined opening split into a mouth here and an anus on the opposite face
        if (o.count() < MAX && random.nextDouble() < rate * 0.04) {
            for (int k = 0; k < o.count(); k++) {
                if (o.role(k) != BOTH) continue;
                float[] h = o.genes.clone();
                h[k * FIELDS + ROLE] = MOUTH;
                o = new Openings(h);
                float[] anus = o.gene(k);
                anus[ID] = innovations.split(o.id(k));
                anus[ROLE] = ANUS;
                anus[FACE] = anus[FACE] % 2 == 0 ? anus[FACE] + 1 : anus[FACE] - 1;
                o = o.with(anus);
                break;
            }
        }
        // a mouth and an anus merged into one opening (where the mouth is)
        if (random.nextDouble() < rate * 0.03) {
            int mouth = -1, anus = -1;
            for (int k = 0; k < o.count(); k++) {
                if (o.role(k) == MOUTH && mouth < 0) mouth = k;
                if (o.role(k) == ANUS && anus < 0) anus = k;
            }
            if (mouth >= 0 && anus >= 0) {
                float[] h = o.genes.clone();
                h[mouth * FIELDS + ROLE] = BOTH;
                o = new Openings(h).without(anus);
            }
        }
        return o.equals(this) ? this : o;
    }

    float[] gene(int k) {
        return Arrays.copyOfRange(genes, k * FIELDS, (k + 1) * FIELDS);
    }

    /** Openings on body nodes that no longer exist move to the core. */
    Openings clampNodes(int bodyNodes) {
        float[] g = null;
        for (int k = 0; k < count(); k++) {
            if (node(k) < bodyNodes) continue;
            if (g == null) g = genes.clone();
            g[k * FIELDS + NODE] = 0;
        }
        return g == null ? this : new Openings(g);
    }

    // ---------------------------------------------------------------- recombination, distance, saving

    static Openings cross(Openings mother, Openings father, RandomGenerator random) {
        Map<Integer, Integer> fatherAt = new HashMap<>();
        for (int k = 0; k < father.count(); k++) fatherAt.put(father.id(k), k);
        float[] out = new float[(mother.count() + father.count()) * FIELDS];
        int n = 0;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int k = 0; k < mother.count(); k++) {
            Integer f = fatherAt.get(mother.id(k));
            System.arraycopy(f != null && random.nextBoolean() ? father.gene(f) : mother.gene(k), 0, out, n++ * FIELDS, FIELDS);
            seen.add(mother.id(k));
        }
        for (int k = 0; k < father.count() && n < MAX; k++) {
            if (seen.contains(father.id(k)) || !random.nextBoolean()) continue;
            System.arraycopy(father.gene(k), 0, out, n++ * FIELDS, FIELDS);
        }
        return new Openings(Arrays.copyOf(out, n * FIELDS));
    }

    /** {genes only one has, genes in the larger, summed difference of matching ones, matching}. */
    static float[] compare(Openings a, Openings b) {
        Map<Integer, Integer> bAt = new HashMap<>();
        for (int k = 0; k < b.count(); k++) bAt.put(b.id(k), k);
        int matching = 0;
        float diff = 0;
        for (int k = 0; k < a.count(); k++) {
            Integer o = bAt.get(a.id(k));
            if (o == null) continue;
            matching++;
            diff += ((a.role(k) == b.role(o) ? 0 : 1) + (a.node(k) == b.node(o) ? 0 : 1) + (a.face(k) == b.face(o) ? 0 : 1)
                    + (Math.abs(a.get(k, U) - b.get(o, U)) + Math.abs(a.get(k, V) - b.get(o, V))) / 1.8f) / 5;
        }
        return new float[]{a.count() + b.count() - 2 * matching, Math.max(a.count(), b.count()), diff, matching};
    }

    float[] encode() {
        float[] out = new float[1 + genes.length];
        out[0] = count();
        System.arraycopy(genes, 0, out, 1, genes.length);
        return out;
    }

    static Openings decode(float[] in, int at) {
        if (at >= in.length) return FOUNDER;
        int n = (int) in[at];
        if (n < 1 || n > MAX || at + 1 + n * FIELDS > in.length) return FOUNDER;
        float[] g = Arrays.copyOfRange(in, at + 1, at + 1 + n * FIELDS);
        for (int k = 0; k < n; k++) {
            int b = k * FIELDS;
            g[b + ROLE] = Math.clamp(Math.round(g[b + ROLE]), 0, 2);
            g[b + NODE] = Math.clamp(Math.round(g[b + NODE]), 0, Body.MAX_NODES - 1);
            g[b + FACE] = Math.clamp(Math.round(g[b + FACE]), 0, 5);
            g[b + U] = Math.clamp(g[b + U], -0.9f, 0.9f);
            g[b + V] = Math.clamp(g[b + V], -0.9f, 0.9f);
        }
        return new Openings(g);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Openings other && Arrays.equals(genes, other.genes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(genes);
    }

    public String describe() {
        StringBuilder sb = new StringBuilder(throughGut() ? "through-gut" : canEat() ? "blind gut" : "no mouth");
        String[] faces = {"+x", "-x", "+y", "-y", "+z", "-z"};
        for (int k = 0; k < count(); k++) {
            sb.append(k == 0 ? ": " : ", ").append(role(k) == BOTH ? "mouth/anus" : role(k) == MOUTH ? "mouth" : "anus")
                    .append(" on node ").append(node(k)).append(' ').append(faces[face(k)]);
        }
        return sb.toString();
    }
}
