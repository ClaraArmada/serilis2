package net.github.claraworlddom.serilis.common.organisms;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Internal organs: genes placing each one in the body (a body node, how many connected parts it spans, the share of
 * their volume it fills), with innovation IDs like other genes.
 * <ul>
 *     <li><b>Stomach</b> chambers break food down. The first must be connected to a mouth; each further chamber must
 *     touch the one before, and digests again what the one before missed (as ruminants do), for an upkeep of its
 *     own.</li>
 *     <li><b>Intestine</b>: absorbs, and joins the last chamber to an anus: without one connected all the way, there is
 *     no through-gut (waste goes back out through the mouth). It absorbs better the more horizontal room its parts
 *     give it (a long gut).</li>
 *     <li><b>Heart</b> (any number): pumps nutrients to parts beyond diffusion's reach, on its own rhythm (pacemaker
 *     cells, no neurons). Its gene sets the rate: faster delivers more, costs more and wears it faster.</li>
 * </ul>
 * Organs take room inside their parts, which the parts' muscles lose (see {@link Anatomy}).
 */
public final class Organs {
    static final int ID = 0, TYPE = 1, NODE = 2, SIZE = 3, SPAN = 4, RATE = 5, FIELDS = 6;
    public static final int STOMACH = 0, INTESTINE = 1, HEART = 2;
    public static final String[] TYPE_NAMES = {"stomach", "intestine", "heart"};
    static final int MAX = 8, MAX_SPAN = 4;
    static final float MIN_SIZE = 0.02f, MAX_SIZE = 0.8f;

    /** Founders: one stomach chamber in the core, 30% of its volume (a blind gut, with the founder opening). */
    static final Organs FOUNDER = new Organs(new float[]{Innovations.FOUNDER_STOMACH, STOMACH, 0, 0.3f, 1, 0});

    final float[] genes;

    Organs(float[] genes) {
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

    public int type(int k) {
        return (int) get(k, TYPE);
    }

    public int node(int k) {
        return (int) get(k, NODE);
    }

    public float size(int k) {
        return get(k, SIZE);
    }

    public int span(int k) {
        return (int) get(k, SPAN);
    }

    /** A heart's beating rate (0..1). */
    public float rate(int k) {
        return get(k, RATE);
    }

    public int count(int type) {
        int c = 0;
        for (int k = 0; k < count(); k++) if (type(k) == type) c++;
        return c;
    }

    float[] gene(int k) {
        return Arrays.copyOfRange(genes, k * FIELDS, (k + 1) * FIELDS);
    }

    Organs with(float[] gene) {
        float[] g = Arrays.copyOf(genes, genes.length + FIELDS);
        System.arraycopy(gene, 0, g, genes.length, FIELDS);
        return new Organs(g);
    }

    Organs without(int k) {
        float[] g = new float[genes.length - FIELDS];
        System.arraycopy(genes, 0, g, 0, k * FIELDS);
        System.arraycopy(genes, (k + 1) * FIELDS, g, k * FIELDS, genes.length - (k + 1) * FIELDS);
        return new Organs(g);
    }

    /** A copy with gene {@code k}'s field set. */
    Organs set(int k, int field, float value) {
        float[] g = genes.clone();
        g[k * FIELDS + field] = value;
        return new Organs(g);
    }

    /**
     * Upkeep per unit of basal metabolism and of organ volume (share of the body's): a stomach chamber; each chamber
     * beyond the first pays {@link #CHAMBER_UPKEEP} more on top; the intestine; a heart, plus its beating ({@link
     * #BEAT_UPKEEP} x rate squared).
     */
    static final float STOMACH_UPKEEP = 0.1f, CHAMBER_UPKEEP = 0.05f, INTESTINE_UPKEEP = 1.0f, HEART_UPKEEP = 0.5f, BEAT_UPKEEP = 3f;

    // ---------------------------------------------------------------- mutation

    /**
     * A child's organs: resized, moved, spread or narrowed now and then, a heart's rate changed; rarely an organ added
     * (a stomach chamber copied from the last, an intestine, a heart) or lost (never the last stomach).
     */
    Organs mutate(RandomGenerator random, double rate, int bodyNodes, Innovations innovations) {
        if (rate <= 0) return this;
        Organs o = this;
        float[] g = null;
        for (int k = 0; k < count(); k++) {
            int b = k * FIELDS;
            if (random.nextDouble() < rate * 0.3) {
                if (g == null) g = genes.clone();
                g[b + SIZE] = (float) Math.clamp(g[b + SIZE] * Math.exp(random.nextGaussian() * 0.2), MIN_SIZE, MAX_SIZE);
            }
            if (random.nextDouble() < rate * 0.1) {
                if (g == null) g = genes.clone();
                g[b + NODE] = random.nextInt(Math.max(1, bodyNodes));
            }
            if (random.nextDouble() < rate * 0.1) {
                if (g == null) g = genes.clone();
                g[b + SPAN] = Math.clamp(g[b + SPAN] + (random.nextBoolean() ? 1 : -1), 1, MAX_SPAN);
            }
            if (g == null ? type(k) == HEART : g[b + TYPE] == HEART) {
                if (random.nextDouble() < rate * 0.3) {
                    if (g == null) g = genes.clone();
                    g[b + RATE] = (float) Math.clamp(g[b + RATE] + random.nextGaussian() * 0.1, 0, 1);
                }
            }
        }
        if (g != null) o = new Organs(g);
        if (o.count() < MAX && random.nextDouble() < rate * 0.04) {
            int type = random.nextInt(3);
            float[] gene;
            int last = -1;
            for (int k = 0; k < o.count(); k++) if (o.type(k) == STOMACH) last = k;
            if (type == STOMACH && last >= 0) {
                // a chamber copied from the last one (gene duplication), beside it
                gene = o.gene(last);
                gene[ID] = innovations.split(o.id(last));
                for (int k = 0; k < o.count(); k++) if (o.id(k) == (int) gene[ID]) gene[ID] = innovations.fresh();
                gene[SIZE] = Math.max(MIN_SIZE, gene[SIZE] * 0.5f);
            } else {
                gene = new float[]{innovations.fresh(), type, last >= 0 && random.nextBoolean() ? o.node(last) : random.nextInt(Math.max(1, bodyNodes)),
                        type == HEART ? 0.04f : 0.1f, 1, type == HEART ? 0.3f : 0};
            }
            o = o.with(gene);
        }
        if (o.count() > 1 && random.nextDouble() < rate * 0.03) {
            int k = random.nextInt(o.count());
            if (o.type(k) != STOMACH || o.count(STOMACH) > 1) o = o.without(k);
        }
        return o.equals(this) ? this : o;
    }

    /** Organs on body nodes that no longer exist move to the core. */
    Organs clampNodes(int bodyNodes) {
        float[] g = null;
        for (int k = 0; k < count(); k++) {
            if (node(k) < bodyNodes) continue;
            if (g == null) g = genes.clone();
            g[k * FIELDS + NODE] = 0;
        }
        return g == null ? this : new Organs(g);
    }

    // ---------------------------------------------------------------- recombination, distance, saving

    static Organs cross(Organs mother, Organs father, RandomGenerator random) {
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
        return new Organs(Arrays.copyOf(out, n * FIELDS));
    }

    /** {genes only one has, genes in the larger, summed difference of matching ones, matching}. */
    static float[] compare(Organs a, Organs b) {
        Map<Integer, Integer> bAt = new HashMap<>();
        for (int k = 0; k < b.count(); k++) bAt.put(b.id(k), k);
        int matching = 0;
        float diff = 0;
        for (int k = 0; k < a.count(); k++) {
            Integer o = bAt.get(a.id(k));
            if (o == null) continue;
            matching++;
            diff += ((a.node(k) == b.node(o) ? 0 : 1) + Math.abs(a.size(k) - b.size(o)) / (MAX_SIZE - MIN_SIZE)
                    + Math.abs(a.span(k) - b.span(o)) / (float) MAX_SPAN + Math.abs(a.rate(k) - b.rate(o))) / 4;
        }
        return new float[]{a.count() + b.count() - 2 * matching, Math.max(a.count(), b.count()), diff, matching};
    }

    float[] encode() {
        float[] out = new float[1 + genes.length];
        out[0] = count();
        System.arraycopy(genes, 0, out, 1, genes.length);
        return out;
    }

    static Organs decode(float[] in, int at) {
        if (at >= in.length) return FOUNDER;
        int n = (int) in[at];
        if (n < 1 || n > MAX || at + 1 + n * FIELDS > in.length) return FOUNDER;
        float[] g = Arrays.copyOfRange(in, at + 1, at + 1 + n * FIELDS);
        for (int k = 0; k < n; k++) {
            int b = k * FIELDS;
            g[b + TYPE] = Math.clamp(Math.round(g[b + TYPE]), 0, 2);
            g[b + NODE] = Math.clamp(Math.round(g[b + NODE]), 0, Body.MAX_NODES - 1);
            g[b + SIZE] = Math.clamp(g[b + SIZE], MIN_SIZE, MAX_SIZE);
            g[b + SPAN] = Math.clamp(Math.round(g[b + SPAN]), 1, MAX_SPAN);
            g[b + RATE] = Math.clamp(g[b + RATE], 0f, 1f);
        }
        boolean stomach = false;
        for (int k = 0; k < n; k++) stomach |= g[k * FIELDS + TYPE] == STOMACH;
        return stomach ? new Organs(g) : FOUNDER;
    }

    /** One stomach on the core holding {@code share} of the body's volume (for founders and genomes saved before organs). */
    static Organs stomachHolding(float share, Phenotype ph) {
        // spread over as many connected parts as it takes to fit (at most 60% of each)
        float size = share / Math.max(1e-6f, ph.volume[0]);
        int span = 1;
        if (size > 0.6f && ph.jointed()) {
            float room = ph.volume[0];
            int at = 0;
            while (span < MAX_SPAN) {
                int next = Anatomy.nextInSpan(ph, at);
                if (next < 0) break;
                room += ph.volume[next];
                at = next;
                span++;
                if (share / room <= 0.6f) break;
            }
            size = share / room;
        }
        return new Organs(new float[]{Innovations.FOUNDER_STOMACH, STOMACH, 0, Math.clamp(size, MIN_SIZE, MAX_SIZE), span, 0});
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Organs other && Arrays.equals(genes, other.genes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(genes);
    }

    public String describe() {
        StringBuilder sb = new StringBuilder("organs");
        for (int k = 0; k < count(); k++) {
            sb.append(k == 0 ? ": " : ", ").append(TYPE_NAMES[type(k)]).append(String.format(java.util.Locale.ROOT, " %.2f", size(k)))
                    .append(" on node ").append(node(k));
            if (span(k) > 1) sb.append(" over ").append(span(k)).append(" parts");
            if (type(k) == HEART) sb.append(String.format(java.util.Locale.ROOT, " rate %.2f", rate(k)));
        }
        return sb.toString();
    }

    /**
     * Organs placed in a grown body: the parts each spans, the room they take (squeezed where a part is overfull), the
     * digestive tract as connected (mouth, chambers, intestine, anus), the hearts, and how far each part lies from the
     * digestive organs (for diffusion).
     */
    public static final class Anatomy {
        /** Organs fill at most this share of a part (the rest is muscle and other tissue). */
        static final float MAX_FILL = 0.85f;
        final int maxParts;
        final Phenotype body;
        final int[][] spans;
        /** Each organ's volume (share of the body's), after squeezing. */
        final float[] volume;
        /** Per part: share of its volume organs fill; what its muscles keep (1 - that). */
        final float[] organShare, muscleShare;
        /** Connected stomach chambers in order (organ indices): the first behind the mouth. */
        final int[] chambers;
        /** The connected intestine (organ index), -1 for none; whether the tract runs through to an anus. */
        final int intestine;
        final boolean throughGut;
        /** The intestine's absorbing room: its volume weighted by how horizontal its parts are. */
        final float absorbing;
        final int[] hearts;
        /** Per part: distance from the nearest connected digestive organ plus its own half-thickness (units of size). */
        final float[] reach;
        /** Per part: whether losing it kills (the core, and the parts holding the first chamber). */
        final boolean[] vital;

        Anatomy(Organs o, Phenotype ph, Openings op, int maxParts) {
            this.maxParts = maxParts;
            this.body = ph;
            int m = o.count(), n = ph.n;
            spans = new int[m][];
            organShare = new float[n];
            for (int k = 0; k < m; k++) {
                int[] span = new int[o.span(k)];
                int at = ph.partOf(o.node(k)), c = 0;
                span[c++] = at;
                while (c < span.length) {
                    int next = nextInSpan(ph, at);
                    if (next < 0) break;
                    span[c++] = at = next;
                }
                spans[k] = Arrays.copyOf(span, c);
                for (int p : spans[k]) organShare[p] += o.size(k);
            }
            float[] squeeze = new float[n];
            muscleShare = new float[n];
            for (int p = 0; p < n; p++) {
                squeeze[p] = organShare[p] > MAX_FILL ? MAX_FILL / organShare[p] : 1;
                organShare[p] = Math.min(organShare[p], MAX_FILL);
                muscleShare[p] = 1 - organShare[p];
            }
            volume = new float[m];
            for (int k = 0; k < m; k++) for (int p : spans[k]) volume[k] += o.size(k) * squeeze[p] * ph.volume[p];
            // the tract: mouth, chambers, intestine, anus
            int mouth = op.firstMouth(), mouthPart = mouth >= 0 ? ph.partOf(op.node(mouth)) : -1;
            int[] chain = new int[m];
            int length = 0;
            int[] previous = mouthPart >= 0 ? new int[]{mouthPart} : null;
            for (int k = 0; k < m && previous != null; k++) {
                if (o.type(k) != STOMACH || !touches(ph, spans[k], previous)) continue;
                chain[length++] = k;
                previous = spans[k];
            }
            chambers = Arrays.copyOf(chain, length);
            int gut = -1;
            if (length > 0) for (int k = 0; k < m && gut < 0; k++) if (o.type(k) == INTESTINE && touches(ph, spans[k], previous)) gut = k;
            intestine = gut;
            boolean through = false;
            float absorb = 0;
            if (gut >= 0) {
                for (int k = 0; k < op.count(); k++) {
                    if (op.role(k) == Openings.ANUS && touches(ph, spans[gut], new int[]{ph.partOf(op.node(k))})) through = true;
                }
                for (int p : spans[gut]) {
                    float hx = ph.half[p * 3], hy = ph.half[p * 3 + 1], hz = ph.half[p * 3 + 2];
                    float horizontal = Math.clamp(Math.max(hx, hz) / Math.max(1e-4f, hy) * 0.5f, 0.25f, 1f);
                    absorb += o.size(gut) * squeeze[p] * ph.volume[p] * horizontal;
                }
            }
            throughGut = through;
            absorbing = absorb;
            hearts = java.util.stream.IntStream.range(0, m).filter(k -> o.type(k) == HEART).toArray();
            // diffusion distances from the digestive organs, along the joints
            float[] d = new float[n];
            Arrays.fill(d, Float.MAX_VALUE);
            for (int k : chambers) for (int p : spans[k]) d[p] = 0;
            if (gut >= 0) for (int p : spans[gut]) d[p] = 0;
            boolean any = false;
            for (float v : d) any |= v == 0;
            if (!any) d[0] = 0;
            for (int pass = 0; pass < n; pass++) {
                boolean changed = false;
                for (int p = 1; p < n; p++) {
                    int q = ph.parent[p];
                    float link = length3(ph.attach, p) + length3(ph.anchor, p);
                    if (d[q] + link < d[p]) { d[p] = d[q] + link; changed = true; }
                    if (d[p] + link < d[q]) { d[q] = d[p] + link; changed = true; }
                }
                if (!changed) break;
            }
            reach = new float[n];
            for (int p = 0; p < n; p++) {
                float thick = Math.min(ph.half[p * 3], Math.min(ph.half[p * 3 + 1], ph.half[p * 3 + 2]));
                reach[p] = d[p] + thick;
            }
            vital = new boolean[n];
            vital[0] = true;
            if (length > 0) for (int p : spans[chambers[0]]) vital[p] = true;
            float keep = 0;
            for (int k = 0; k < m; k++) {
                keep += switch (o.type(k)) {
                    case STOMACH -> volume[k] * STOMACH_UPKEEP;
                    case INTESTINE -> volume[k] * INTESTINE_UPKEEP;
                    default -> volume[k] * (HEART_UPKEEP + BEAT_UPKEEP * o.rate(k) * o.rate(k));
                };
            }
            upkeep = keep + Math.max(0, o.count(STOMACH) - 1) * CHAMBER_UPKEEP;
            rates = new float[m];
            types = new int[m];
            for (int k = 0; k < m; k++) {
                rates[k] = o.rate(k);
                types[k] = o.type(k);
            }
        }

        /** The organs' upkeep, per unit of basal metabolism. */
        final float upkeep;
        /** Each organ's type and (hearts) rate. */
        final float[] rates;
        final int[] types;

        public int type(int k) {
            return types[k];
        }

        public float rate(int k) {
            return rates[k];
        }

        public boolean vital(int p) {
            return vital[p];
        }

        public float reach(int p) {
            return reach[p];
        }

        private static float length3(float[] v, int p) {
            float x = v[p * 3], y = v[p * 3 + 1], z = v[p * 3 + 2];
            return (float) Math.sqrt(x * x + y * y + z * z);
        }

        /**
         * The part an organ spreads into from part {@code at}: its child joined across the widest joint, if that child is
         * thick enough to carry it (at least 40% of this part's thickness); -1 for none.
         */
        static int nextInSpan(Phenotype ph, int at) {
            float thick = Math.min(ph.half[at * 3 + 1], Math.min(ph.half[at * 3], ph.half[at * 3 + 2]));
            int best = -1;
            float bestThick = 0;
            for (int c = 1; c < ph.n; c++) {
                if (ph.parent[c] != at) continue;
                float t = Math.min(ph.half[c * 3 + 1], Math.min(ph.half[c * 3], ph.half[c * 3 + 2]));
                if (t >= 0.4f * thick && t > bestThick) {
                    bestThick = t;
                    best = c;
                }
            }
            return best;
        }

        /** Whether two sets of parts share a part or are joined to each other. */
        static boolean touches(Phenotype ph, int[] a, int[] b) {
            for (int p : a) for (int q : b) if (p == q || ph.parent[p] == q || ph.parent[q] == p) return true;
            return false;
        }

        public int parts() {
            return body.n;
        }

        public int organs() {
            return spans.length;
        }

        public int[] span(int k) {
            return spans[k];
        }

        public float volume(int k) {
            return volume[k];
        }

        public float muscleShare(int p) {
            return muscleShare[p];
        }

        public int[] chambers() {
            return chambers;
        }

        public boolean throughGut() {
            return throughGut;
        }

        public int intestine() {
            return intestine;
        }

        public int[] hearts() {
            return hearts;
        }

        /** Whether food can get in: a mouth with a stomach behind it. */
        public boolean feeds() {
            return chambers.length > 0;
        }

        /** The first chamber's volume (share of the body's): what an everted stomach is. */
        public float firstChamber() {
            return chambers.length > 0 ? volume[chambers[0]] : 0;
        }
    }
}
