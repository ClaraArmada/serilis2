package net.github.claraworlddom.serilis.common.organisms;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * An organism's heritable makeup: bounded traits, a gene regulatory network (GRN) and a body plan ({@link Body}).
 * Immutable: a child that mutates gets a new genome, a child that doesn't shares its parent's.
 * <p>
 * <b>The network.</b> Nodes hold an activity 0..1. The first {@link #INPUTS} are sensors, set from the organism and its
 * surroundings; the next {@link #OUTPUTS} drive what it does; the rest are hidden regulators. A link from node a to
 * node b fires when a's activity passes the link's threshold, adding {@code weight * (a - threshold) / (1 - threshold)}
 * to b; each non-sensor node then takes {@code clamp(bias + sum, 0, 1)}. Links may loop, so activity carries from one
 * step to the next (state, like gene expression). Node and link counts are capped ({@link Limits}).
 * <p>
 * <b>Historical markings.</b> Every node and link carries an innovation ID ({@link Innovations}), so two genomes can be
 * recombined gene by gene ({@link #cross}) and compared ({@link #distance}), as in NEAT.
 */
public final class Genome {
    // sensors
    /**
     * {@code damage}: the organism's accumulated damage (it took the place of an age sensor: there is no clock, so
     * maturity and the like come from size, energy, fat, damage and the surroundings); {@code fat}: its fat reserve.
     */
    public static final int IN_ENERGY = 0, IN_SIZE = 1, IN_DAMAGE = 2, IN_FOOD = 3, IN_FLOW = 4, IN_NOISE = 5, IN_ONE = 6, IN_GUT = 7, IN_CROWD = 8,
            IN_SEX = 9, IN_MORPH = 10, IN_PREY = 11, IN_CANCER = 12, IN_FAT = 13,
    /**
     * {@code oxygen} (format -11): how much of its oxygen demand the organism meets by breathing (1: all, 0: none, living
     * anaerobically); {@code touch}: whether its body rests on or presses against something solid it could attach to.
     */
            IN_OXYGEN = 14, IN_TOUCH = 15;
    public static final int INPUTS = 16;
    // outputs
    public static final int OUT_CILIA = INPUTS, OUT_TURN = INPUTS + 1, OUT_SPLIT = INPUTS + 2, OUT_FEED = INPUTS + 3, OUT_GROW = INPUTS + 4,
            OUT_SPAWN = INPUTS + 5, OUT_SEX = INPUTS + 6, OUT_ENGULF = INPUTS + 7, OUT_EVERT = INPUTS + 8, OUT_REPAIR = INPUTS + 9,
    /** {@code attach} (format -11): hold on to the surface the body touches (a holdfast) while high, let go when low. */
            OUT_ATTACH = INPUTS + 10;
    public static final int OUTPUTS = 11, FIXED = INPUTS + OUTPUTS;
    public static final String[] NODE_NAMES = {"energy", "size", "damage", "food", "flow", "noise", "one", "gut", "crowd", "female", "morph", "prey",
            "cancer", "fat", "oxygen", "touch", "cilia", "turn", "split", "feed", "grow", "spawn", "sex", "engulf", "evert", "repair", "attach"};
    /** Earlier layouts of the fixed nodes (saved genomes from then are remapped): before gut, crowding, spawn and sex; before sex and morph inputs. */
    static final int LEGACY_INPUTS = 7, LEGACY_FIXED = 12, V4_INPUTS = 9, V4_FIXED = 16, V6_INPUTS = 11, V6_FIXED = 18, V7_INPUTS = 12, V7_FIXED = 20,
            V8_INPUTS = 13, V8_FIXED = 22,
            // formats -9 and -10 (before the oxygen and touch sensors and the attach output)
            V10_INPUTS = 14, V10_FIXED = 24;
    /** The sensor every layout before -9 had at index 2: age (now damage). */
    static final int OLD_AGE = 2;

    /** Heritable traits, each kept within its bounds. */
    public enum Trait {
        /** Largest size it grows to (blocks across). */
        MAX_SIZE(0.08, 0.8, 0.25),
        /** Fraction of its largest size at which it may split. */
        SPLIT_SIZE(0.4, 1.0, 0.7),
        /** Fraction of its energy capacity it needs before splitting. */
        SPLIT_ENERGY(0.3, 0.98, 0.7),
        /** Basal metabolic rate: what staying alive costs (and how fast it can use food). */
        METABOLISM(0.2, 3.0, 1.0),
        /**
         * Repair investment (0..1): the genetic share of the repair allocation (the {@code repair} output adds to it).
         * Repair undoes damage at an energy cost; what it can't keep up with wears the organism out. (In genomes saved
         * before damage existed this was the age limit: a long one becomes a high investment.)
         */
        REPAIR(0, 1, 0.5),
        /** How hard its cilia can beat: top swimming speed. */
        CILIA_POWER(0.0, 1.0, 0.4),
        /** How cheaply its cilia beat. */
        CILIA_EFFICIENCY(0.2, 1.0, 0.5),
        /** How much it takes in a bite. */
        FEEDING(0.2, 2.0, 1.0),
        /** Chance per gene of a change when it splits (bounded again by {@link Limits}). */
        MUTATION_RATE(0.0, 0.5, 0.05),
        /**
         * Lineage colour (0..1, cyclic), heritable so lineages can be told apart. Clients show it mapped onto the muted
         * colours of soft-bodied animals (whitish, beige, pale pink, brown, now and then olive or orange-red), or as a
         * vivid hue in the lineage debug view.
         */
        HUE(0.0, 1.0, 0.33),
        /**
         * Buoyancy regulation (-1..1): how the organism adjusts its own density (ions, gas, oils), as a share of
         * {@link Population#REGULATION}, on top of its tissue (a little denser than water) and its fat (lighter). Holding
         * it costs energy in proportion. Founders lean slightly heavy: they sink slowly to the floor.
         */
        BUOYANCY(-1.0, 1.0, -0.3),
        /** How see-through the body is (0 opaque .. 1 clear); shown as the blob's transparency. */
        TRANSLUCENCY(0.05, 0.95, 0.55),
        /** Whether it can make eggs (at 0.5 or more). Founders can't: sex has to evolve. */
        MAKES_EGGS(0.0, 1.0, 0.2),
        /** Whether it can make sperm (at 0.5 or more). */
        MAKES_SPERM(0.0, 1.0, 0.2),
        /** An egg's size (blocks across): its energy, how long it lasts, and how big the young start. */
        EGG_SIZE(0.01, 0.15, 0.04),
        /** Eggs released at a time. */
        EGG_COUNT(1, 32, 4),
        /** A sperm's size (blocks across). */
        SPERM_SIZE(0.002, 0.05, 0.006),
        /** Sperm released at a time. */
        SPERM_COUNT(1, 128, 24),
        /** Extra energy per gamete beyond what it carries (coats, jelly): it buys the gamete lifetime. */
        GAMETE_COST(0.0, 0.05, 0.002),
        /** Fraction of its energy capacity it needs before spawning. */
        SPAWN_ENERGY(0.2, 0.98, 0.6),
        /**
         * How far the stomach stretches past its capacity (0..1: up to twice as full), at a cost while stretched. (The
         * stomach itself is an organ gene, {@link Organs}; genomes saved before organs had its size here.)
         */
        STRETCH(0, 1, 0.5),
        /** Share of a full stomach digested per tick. */
        DIGESTION(0.0005, 0.05, 0.004),
        /**
         * Digestive investment in each kind of food (see {@link Habitat.Food}): microbial mats, plants, floating algae,
         * detritus, prey. What counts is each one's share of the total: efficiency on a food is
         * {@code 0.95 × sqrt(2 × share)} (at most 0.95), so a specialist digests its food fully and others poorly, and a
         * generalist digests everything middlingly. Founders share evenly between the four non-prey foods.
         */
        DIET_MAT(0, 1, 0.5), DIET_PLANT(0, 1, 0.5), DIET_FLOATING(0, 1, 0.5), DIET_DETRITUS(0, 1, 0.5), DIET_PREY(0, 1, 0),
        /**
         * An eversible stomach (at 0.5 or more): muscles can push the stomach out through the first mouth to digest
         * food outside, as sea stars do (the {@code evert} output); founders can't.
         */
        EVERSIBLE(0, 1, 0),
        /** Peristalsis: muscles round the stomach, speeding digestion (up to twice) at an energy cost. */
        PERISTALSIS(0, 1, 0),
        /** Autotomy: the chance, when caught, to drop an outer body part instead (jointed bodies). */
        AUTOTOMY(0, 1, 0),
        /** Regrowth: how fast lost or shrunken parts grow back (0: never). */
        REGROWTH(0, 1, 0.3),
        /** Tumour suppression: slows the cancer burden's growth (up to 90%), at an energy upkeep. */
        SUPPRESSION(0, 1, 0.05),
        /** Immune strength: a chance per check to clear part of the cancer burden; upkeep and autoimmune risk with it. */
        IMMUNITY(0, 1, 0.05),
        // ---- 3 December 2026 (format -11; older genomes get the defaults, so they behave as before)
        /**
         * Digestive investment in suspended food (plankton and marine snow caught from the water: {@link Habitat.Food#SUSPENDED}),
         * one of the diet traits. Founders have none: filter feeding has to evolve.
         */
        DIET_SUSPENDED(0, 1, 0),
        /** An adhesive holdfast (0..1): how hard it holds on to a surface once attached (the {@code attach} output), at an upkeep. */
        HOLDFAST(0, 1, 0),
        /**
         * Filtering apparatus (0..1: mucus nets, collars, choanocyte chambers): the share of the suspended food in the water
         * its cilia pump (and currents carry) past it that it catches; costs upkeep and takes room from its cilia.
         */
        FILTER(0, 1, 0),
        /**
         * Digestion through the underside (0..1): enzymes secreted from the sole over the mat or detritus under the body,
         * what dissolves absorbed (placozoans, perhaps Dickinsonia); osmotrophs do this whatever the gene says.
         */
        SOLE(0, 1, 0),
        /** A cuticle or mucus coat (0..1): slows water loss out of the water, but also oxygen uptake through the skin; upkeep. */
        CUTICLE(0, 1, 0),
        /** The water temperature (°C) it works best at: metabolism scales with temperature relative to it (Q10). */
        THERMAL_OPTIMUM(-2, 40, 15),
        /** How far from its optimum it still works well (°C): wider costs upkeep (heat-shock proteins, isozymes). */
        THERMAL_BREADTH(2, 20, 10),
        // ---- 3 December 2026, kinds of life (kind-gated: they evolve only where {@link Lineage#allows} says so; older
        // genomes get the defaults, which change nothing)
        /**
         * Accessory pigments (phototrophs, 0..1): phycoerythrin, fucoxanthin and the like catch the blue-green light that
         * reaches deep water, so a pigmented thallus makes more of dim light (light^(1 − 0.5 × this)), but costs upkeep and
         * wastes some strong light (× 1 − 0.2 × this at full light). Green algae have little, browns more, reds most;
         * shown as the colour, green to brown to red. In lichens it is a sunscreen (parietin, usnic acid): less heating in sun.
         */
        PIGMENT(0, 1, 0),
        /**
         * Gas bladders (pneumatocysts; phototrophs in the water, 0..1): lift that holds a thallus up towards the light (its
         * upper parts reach more of their height) and, unattached, floats it (sargassum's way of life), at an upkeep.
         */
        GAS_BLADDER(0, 1, 0),
        /**
         * Spores (modular lineages, 0..1): the chance that reproducing releases a few small spores that drift off and
         * settle where they touch, rather than splitting in half (fragmentation).
         */
        SPORES(0, 1, 0),
        /**
         * Desiccation tolerance (land lineages, 0..1): drying out, it falls dormant instead of wearing (lichens and slime
         * moulds' sclerotia revive when wetted), its metabolism nearly stopping; the protective compounds slow its growth
         * (feeding × 1 − 0.4 × this).
         */
        DROUGHT(0, 1, 0),
        /**
         * Aggregation threshold (slime moulds, 0..1): how starved (its energy as a share of capacity, × 0.5) it must be
         * before it stops feeding and fruits, scattering spores; high: fruits early with energy for many spores.
         */
        AGGREGATION(0, 1, 0.3),
        /** Dispersal over land (land lineages, 0..1): how far spores are scattered (up to 8 blocks), at a cost in spores. */
        DISPERSAL(0, 1, 0.5),
        /** Hyphae (osmotrophs, 0..1): threads spreading through the food under it, absorbing over up to four times its own footprint; upkeep. */
        HYPHAE(0, 1, 0),
        /** Decomposing enzymes (osmotrophs, 0..1): digest the food under it faster (up to three times), costing enzymes. */
        ENZYMES(0, 1, 0),
        // ---- 3 December 2026, acidity (older genomes get the default)
        /**
         * Shell mineral (0..1): the share of the carbonate in shell and spines laid down as aragonite rather than calcite.
         * Aragonite (most molluscs, corals, the first skeletons: Cloudina) is about one and a half times as soluble, so it
         * dissolves in water that calcite (brachiopods, echinoderms, oysters) still survives in. Founders: half and half.
         */
        ARAGONITE(0, 1, 0.5);

        /** The diet traits, in {@link Habitat.Food} order. */
        public static final Trait[] DIET = {DIET_MAT, DIET_PLANT, DIET_FLOATING, DIET_DETRITUS, DIET_PREY, DIET_SUSPENDED};

        public final double min, max, initial;

        Trait(double min, double max, double initial) {
            this.min = min;
            this.max = max;
            this.initial = initial;
        }
    }

    /** Caps and bounds on genomes, user-controlled (server config); {@code maxParts} caps a body's expanded parts. */
    public record Limits(int maxNodes, int maxLinks, double minMutationRate, double maxMutationRate, int maxParts) {
        public static final int DEFAULT_PARTS = 12;
        /** A floor on the mutation rate by default: at 0, selection would breed clones that never change again. */
        public static final double MIN_RATE = 0.01;
        /** Room for four hidden nodes beyond the fixed ones. */
        public static final Limits DEFAULT = new Limits(FIXED + 4, 64, MIN_RATE, 0.25, DEFAULT_PARTS);

        public Limits {
            maxNodes = Math.clamp(maxNodes, FIXED, 64);
            maxLinks = Math.clamp(maxLinks, 1, 512);
            minMutationRate = Math.clamp(minMutationRate, 0, Trait.MUTATION_RATE.max);
            maxMutationRate = Math.clamp(maxMutationRate, minMutationRate, Trait.MUTATION_RATE.max);
            maxParts = Math.clamp(maxParts, 1, 32);
        }

        public Limits(int maxNodes, int maxLinks, double minMutationRate, double maxMutationRate) {
            this(maxNodes, maxLinks, minMutationRate, maxMutationRate, DEFAULT_PARTS);
        }
    }

    final float[] traits;
    final int nodes;
    final float[] bias;
    final short[] from, to;
    final float[] weight, threshold;
    /** Innovation IDs: per node (the fixed ones are their index) and per link. */
    final int[] nodeId, linkId;
    /** The body plan (see {@link Body}); {@link Body#SINGLE} for one-part organisms. */
    final Body body;
    /** Switch genes: sex and any morphs ({@link Switches}); each morph switch feeds its own network node (same ID). */
    final Switches switches;
    /** Digestive openings ({@link Openings}). */
    final Openings openings;
    /** Internal organs ({@link Organs}). */
    final Organs organs;
    /** The lineage's cell profile ({@link CellProfile}): fixed, never mutated; children inherit the mother's. */
    final CellProfile profile;
    /** Network indices of the morph switches' nodes (inputs: the step leaves them alone), made when first needed. */
    private volatile int[] switchNodes;
    /** Digestive efficiencies (made when first needed). */
    private volatile float[] efficiency;
    /** Link IDs sorted, packed with their index (id << 32 | index), for lining genomes up (made when first needed). */
    private volatile long[] sortedLinks;

    Genome(float[] traits, int nodes, float[] bias, short[] from, short[] to, float[] weight, float[] threshold, int[] nodeId, int[] linkId, Body body) {
        this(traits, nodes, bias, from, to, weight, threshold, nodeId, linkId, body, Switches.FOUNDER);
    }

    Genome(float[] traits, int nodes, float[] bias, short[] from, short[] to, float[] weight, float[] threshold, int[] nodeId, int[] linkId, Body body,
           Switches switches) {
        this(traits, nodes, bias, from, to, weight, threshold, nodeId, linkId, body, switches, Openings.FOUNDER);
    }

    Genome(float[] traits, int nodes, float[] bias, short[] from, short[] to, float[] weight, float[] threshold, int[] nodeId, int[] linkId, Body body,
           Switches switches, Openings openings) {
        this(traits, nodes, bias, from, to, weight, threshold, nodeId, linkId, body, switches, openings, Organs.FOUNDER);
    }

    Genome(float[] traits, int nodes, float[] bias, short[] from, short[] to, float[] weight, float[] threshold, int[] nodeId, int[] linkId, Body body,
           Switches switches, Openings openings, Organs organs) {
        this(traits, nodes, bias, from, to, weight, threshold, nodeId, linkId, body, switches, openings, organs, CellProfile.ANIMAL);
    }

    Genome(float[] traits, int nodes, float[] bias, short[] from, short[] to, float[] weight, float[] threshold, int[] nodeId, int[] linkId, Body body,
           Switches switches, Openings openings, Organs organs, CellProfile profile) {
        this.profile = profile == null ? CellProfile.ANIMAL : profile;
        this.organs = organs;
        this.traits = traits;
        this.nodes = nodes;
        this.bias = bias;
        this.from = from;
        this.to = to;
        this.weight = weight;
        this.threshold = threshold;
        this.nodeId = nodeId;
        this.linkId = linkId;
        this.body = body;
        this.switches = switches;
        this.openings = openings;
    }

    public Body body() {
        return body;
    }

    public Openings openings() {
        return openings;
    }

    public Organs organs() {
        return organs;
    }

    /** The organs placed in this genome's body as grown with this part cap (cached for the last cap asked). */
    public Organs.Anatomy anatomy(int maxParts) {
        Organs.Anatomy a = anatomy;
        if (a == null || a.maxParts != maxParts) anatomy = a = new Organs.Anatomy(organs, body.phenotype(maxParts), openings, maxParts);
        return a;
    }

    private volatile Organs.Anatomy anatomy;

    /** The mouth (3 December 2026: kind, gape, teeth, jaw, and what they do; see {@link Mouth}), cached for the last cap asked. */
    public Mouth mouth(int maxParts) {
        Mouth m = mouth;
        if (m == null || mouthCap != maxParts) {
            mouth = m = Mouth.of(body, body.phenotype(maxParts), openings);
            mouthCap = maxParts;
        }
        return m;
    }

    private volatile Mouth mouth;
    private volatile int mouthCap = -1;

    private volatile Boolean sensesPrey;

    /**
     * Whether anything in this genome reads the prey sensor or drives engulfing (a link from {@code prey} or to
     * {@code engulf}, a switch biased by it, a muscle driven by it): if not, the search for prey can be skipped.
     */
    public boolean sensesPrey() {
        Boolean b = sensesPrey;
        if (b == null) {
            boolean uses = false;
            for (int k = 0; k < from.length; k++) uses |= from[k] == IN_PREY || to[k] == OUT_ENGULF;
            for (int k = 0; k < switches.count(); k++) uses |= (int) switches.get(k, Switches.BIAS_NODE) == IN_PREY;
            Phenotype ph = body.phenotype(Limits.DEFAULT_PARTS);
            for (int p = 0; p < ph.n; p++) uses |= ph.driveNode[p] == IN_PREY;
            sensesPrey = b = uses;
        }
        return b;
    }

    /** A copy with other organs. */
    Genome withOrgans(Organs o) {
        return new Genome(traits, nodes, bias, from, to, weight, threshold, nodeId, linkId, body, switches, openings, o, profile);
    }

    public CellProfile profile() {
        return profile;
    }

    /** A copy with another cell profile. */
    public Genome withProfile(CellProfile p) {
        return new Genome(traits, nodes, bias, from, to, weight, threshold, nodeId, linkId, body, switches, openings, organs, p);
    }

    /** A copy with one more link (from, to: network indices), for demonstrations and tests. */
    public Genome withLink(int a, int b, float w, float t) {
        int n = from.length;
        short[] f = Arrays.copyOf(from, n + 1), tt = Arrays.copyOf(to, n + 1);
        float[] ww = Arrays.copyOf(weight, n + 1), th = Arrays.copyOf(threshold, n + 1);
        int[] ids = Arrays.copyOf(linkId, n + 1);
        f[n] = (short) a;
        tt[n] = (short) b;
        ww[n] = w;
        th[n] = Math.clamp(t, 0, 0.95f);
        ids[n] = Innovations.DETACHED.link(nodeId[a], nodeId[b], occurrences(from, to, n, a, b));
        return new Genome(traits, nodes, bias, f, tt, ww, th, nodeId, ids, body, switches, openings, organs, profile);
    }

    /** A copy with one trait set (kept within its bounds). */
    public Genome withTrait(Trait t, double value) {
        float[] tr = traits.clone();
        tr[t.ordinal()] = (float) Math.clamp(value, t.min, t.max);
        return new Genome(tr, nodes, bias, from, to, weight, threshold, nodeId, linkId, body, switches, openings, organs, profile);
    }

    public Switches switches() {
        return switches;
    }

    /** For each switch, the network index of its node (-1 for the sex switch, which feeds the fixed {@code female} input). */
    int[] switchNodes() {
        int[] s = switchNodes;
        if (s == null) {
            s = new int[switches.count()];
            for (int k = 0; k < s.length; k++) s[k] = switches.sex(k) ? -1 : nodeIndex(switches.id(k));
            switchNodes = s;
        }
        return s;
    }

    public double trait(Trait t) {
        return traits[t.ordinal()];
    }

    public int nodes() {
        return nodes;
    }

    public int links() {
        return from.length;
    }

    /** Whether it can make eggs, sperm: the genetic sex (neither: asexual only; both: hermaphrodite). */
    public boolean makesEggs() {
        return trait(Trait.MAKES_EGGS) >= 0.5;
    }

    public boolean makesSperm() {
        return trait(Trait.MAKES_SPERM) >= 0.5;
    }

    /** Digestive efficiency on each kind of food ({@link Habitat.Food} order): 0.95 × sqrt(2 × share), at most 0.95. */
    public float[] efficiency() {
        float[] e = efficiency;
        if (e == null) {
            float total = 0;
            for (Trait t : Trait.DIET) total += traits[t.ordinal()];
            e = new float[Trait.DIET.length];
            for (int k = 0; k < e.length; k++) {
                float share = total <= 0 ? 0 : traits[Trait.DIET[k].ordinal()] / total;
                e[k] = Math.min(MAX_EFFICIENCY, MAX_EFFICIENCY * (float) Math.sqrt(2 * share));
            }
            efficiency = e;
        }
        return e;
    }

    public static final float MAX_EFFICIENCY = 0.95f;

    /**
     * How broad the digestion is: the sum over foods of sqrt(share) (1 for a single food, 2 for four even ones). Each
     * set of enzymes costs upkeep, so breadth costs.
     */
    public float enzymeBreadth() {
        float total = 0, breadth = 0;
        for (Trait t : Trait.DIET) total += traits[t.ordinal()];
        if (total <= 0) return 0;
        for (Trait t : Trait.DIET) breadth += (float) Math.sqrt(traits[t.ordinal()] / total);
        return breadth;
    }

    /** The chance (0..1) a newborn of this genome is female (ignoring any bias of the sex switch). */
    public double femaleChance() {
        int k = switches.sexIndex();
        if (k < 0) return 0.5;
        double[] odds = switches.odds(k);
        return odds[odds.length - 1];
    }

    private static int[] fixedIds(int nodes) {
        int[] ids = new int[nodes];
        for (int n = 0; n < Math.min(nodes, FIXED); n++) ids[n] = n;
        return ids;
    }

    /**
     * The first organisms: they swim weakly and turn now and then, feed where there is food, grow while on food (never
     * spending their reserve on growth when there is none), and split once well fed. Nothing else; everything after
     * comes from mutation. They can't make gametes: sexual reproduction has to evolve (or be seeded, {@link #founder(double, String, boolean)}).
     */
    public static Genome founder(double hue) {
        float[] traits = new float[Trait.values().length];
        for (Trait t : Trait.values()) traits[t.ordinal()] = (float) t.initial;
        traits[Trait.HUE.ordinal()] = (float) hue;
        traits[Trait.TRANSLUCENCY.ordinal()] = defaultTranslucency(hue);
        short[][] links = {
                {IN_ONE, OUT_CILIA}, {IN_NOISE, OUT_TURN}, {IN_ENERGY, OUT_SPLIT}, {IN_FOOD, OUT_FEED}, {IN_ONE, OUT_FEED}, {IN_FOOD, OUT_GROW}};
        float[] weights = {0.5f, 0.8f, 1.0f, 1.0f, 0.3f, 1.0f};
        float[] thresholds = {0f, 0.4f, 0.6f, 0f, 0f, 0f};
        return build(traits, FIXED, new float[FIXED], links, weights, thresholds, Body.SINGLE);
    }

    private static Genome build(float[] traits, int nodes, float[] bias, short[][] links, float[] weights, float[] thresholds, Body body) {
        short[] from = new short[links.length], to = new short[links.length];
        int[] ids = new int[links.length], nodeIds = fixedIds(nodes);
        if (nodes > FIXED) nodeIds[FIXED] = Innovations.RHYTHM_NODE;
        Map<Long, Integer> occurrences = new HashMap<>();
        for (int k = 0; k < links.length; k++) {
            from[k] = links[k][0];
            to[k] = links[k][1];
            int a = nodeIds[from[k]], b = nodeIds[to[k]];
            int occ = occurrences.merge((long) a << 32 | b, 1, Integer::sum) - 1;
            ids[k] = a < FIXED && b < FIXED ? Innovations.fixedLink(a, b, occ) : Innovations.RHYTHM_LINKS + k - (links.length - 3);
        }
        return new Genome(traits, nodes, bias, from, to, weights, thresholds, nodeIds, ids, body);
    }

    /** A founder with a ready-made body ({@link Body#preset}); see {@link #founder(double, String, boolean)}. */
    public static Genome founder(double hue, String body) {
        return founder(hue, body, false);
    }

    /**
     * A founder with a ready-made body ({@link Body#preset}) and, for jointed bodies, a slow rhythm in its network to
     * drive the muscles: a hidden node that climbs by 0.004 a step (it keeps its own value through a self-link) and
     * resets to zero past 0.9, a sawtooth of about 225 thinking steps (45 s at the default interval). The muscles follow
     * it from the core, joint by joint.
     * <p>
     * {@code sexual}: a hermaphrodite broadcast spawner (it still splits, too): it makes eggs and sperm, spawns when
     * well fed, and which it releases each time is down to chance (noise drives the sex output).
     */
    public static Genome founder(double hue, String body, boolean sexual) {
        return founder(hue, body, sexual, false);
    }

    /**
     * {@code predator}: also engulfs smaller organisms it touches (the prey sensor drives the engulf output) and
     * digests prey best (its diet leans to prey); a little bigger, to have something to engulf.
     */
    public static Genome founder(double hue, String body, boolean sexual, boolean predator) {
        Genome g = founder(hue);
        boolean jointed = body != null && !body.equals("blob");
        java.util.List<short[]> links = new java.util.ArrayList<>();
        java.util.List<float[]> params = new java.util.ArrayList<>();
        for (int k = 0; k < g.from.length; k++) {
            links.add(new short[]{g.from[k], g.to[k]});
            params.add(new float[]{g.weight[k], g.threshold[k]});
        }
        float[] traits = g.traits.clone();
        if (predator) {
            traits[Trait.DIET_PREY.ordinal()] = 1;
            traits[Trait.DIET_DETRITUS.ordinal()] = 0.3f;
            traits[Trait.DIET_MAT.ordinal()] = traits[Trait.DIET_PLANT.ordinal()] = traits[Trait.DIET_FLOATING.ordinal()] = 0.1f;
            traits[Trait.MAX_SIZE.ordinal()] = 0.4f;
            links.add(new short[]{IN_PREY, OUT_ENGULF});
            params.add(new float[]{1.0f, 0.5f});
        }
        if (sexual) {
            traits[Trait.MAKES_EGGS.ordinal()] = 0.8f;
            traits[Trait.MAKES_SPERM.ordinal()] = 0.8f;
            links.add(new short[]{IN_ENERGY, OUT_SPAWN});
            params.add(new float[]{1.0f, 0.65f});
            links.add(new short[]{IN_NOISE, OUT_SEX});
            params.add(new float[]{1.0f, 0f});
        }
        int nodes = FIXED;
        if (jointed) {
            nodes = FIXED + 1;
            short h = FIXED;
            links.add(new short[]{IN_ONE, h});
            params.add(new float[]{0.004f, 0f});
            links.add(new short[]{h, h});
            params.add(new float[]{1f, 0f});
            links.add(new short[]{h, h});
            params.add(new float[]{-250f, 0.9f});
        }
        short[][] l = links.toArray(new short[0][]);
        float[] w = new float[l.length], t = new float[l.length];
        for (int k = 0; k < l.length; k++) {
            w[k] = params.get(k)[0];
            t[k] = params.get(k)[1];
        }
        Genome made = build(traits, nodes, new float[nodes], l, w, t, jointed ? Body.preset(body, FIXED) : Body.SINGLE);
        Organs organs = jointed ? Organs.stomachHolding(0.3f, made.body.phenotype(Limits.DEFAULT_PARTS)) : Organs.FOUNDER;
        if (jointed || predator) {
            // a small heart: jointed and bigger founders reach beyond diffusion (a jointed body's far parts need more)
            organs = organs.with(new float[]{Innovations.FOUNDER_HEART, Organs.HEART, 0, jointed ? 0.05f : 0.04f, 1, jointed ? 0.6f : 0.4f});
        }
        return made.withOrgans(organs);
    }

    /**
     * Steps the network once: {@code state} holds this organism's node activities ({@link #nodes} of them, sensors
     * already set); outputs and hidden nodes are updated from the previous activities, synchronously.
     *
     * @param scratch at least {@link #nodes} floats
     */
    void step(float[] state, int offset, float[] scratch) {
        for (int n = INPUTS; n < nodes; n++) scratch[n] = bias[n];
        for (int k = 0; k < from.length; k++) {
            float a = state[offset + from[k]], t = threshold[k];
            if (a > t) scratch[to[k]] += weight[k] * (a - t) / (1.0001f - t);
        }
        int[] held = switchNodes();
        for (int k : held) if (k >= 0) scratch[k] = state[offset + k]; // switch nodes are inputs: kept as set
        for (int n = INPUTS; n < nodes; n++) state[offset + n] = Math.clamp(scratch[n], 0f, 1f);
    }

    // ---------------------------------------------------------------- mutation

    Genome mutate(RandomGenerator random, Limits limits) {
        return mutate(random, limits, Innovations.DETACHED);
    }

    private static int occurrences(short[] from, short[] to, int links, int a, int b) {
        int k = 0;
        for (int l = 0; l < links; l++) if (from[l] == a && to[l] == b) k++;
        return k;
    }

    private static int uniqueId(int id, int[] ids, int count, Innovations innovations) {
        for (int k = 0; k < count; k++) if (ids[k] == id) return innovations.fresh();
        return id;
    }

    /**
     * A child's genome: unchanged (this one) unless mutation strikes. Each trait, bias and link changes with the
     * genome's own mutation rate; links are added and removed, and hidden nodes inserted into links or dropped,
     * within the caps; the body mutates too ({@link Body#mutate}). New structures take their innovation IDs from
     * {@code innovations}. The mutation rate is itself a trait, kept within the limits.
     */
    Genome mutate(RandomGenerator random, Limits limits, Innovations innovations) {
        double rate = Math.clamp(trait(Trait.MUTATION_RATE), limits.minMutationRate(), limits.maxMutationRate());
        if (rate <= 0) return this;
        boolean changed = false;
        float[] traits = this.traits.clone();
        for (Trait t : Trait.values()) {
            if (!profile.allows(t)) continue; // (kind-gated traits: see Lineage.allows)
            if (random.nextDouble() >= rate) continue;
            double v = traits[t.ordinal()];
            v = t == Trait.HUE ? (v + random.nextGaussian() * 0.05 + 1) % 1 : v + random.nextGaussian() * 0.1 * (t.max - t.min);
            double lo = t == Trait.MUTATION_RATE ? limits.minMutationRate() : t.min, hi = t == Trait.MUTATION_RATE ? limits.maxMutationRate() : t.max;
            traits[t.ordinal()] = (float) Math.clamp(v, lo, hi);
            changed = true;
        }
        int nodes = this.nodes;
        float[] bias = this.bias.clone();
        int[] nodeId = this.nodeId.clone();
        for (int n = INPUTS; n < nodes; n++) {
            if (random.nextDouble() < rate * 0.5) {
                bias[n] = (float) Math.clamp(bias[n] + random.nextGaussian() * 0.15, -1, 1);
                changed = true;
            }
        }
        int links = from.length;
        short[] from = Arrays.copyOf(this.from, links), to = Arrays.copyOf(this.to, links);
        float[] weight = Arrays.copyOf(this.weight, links), threshold = Arrays.copyOf(this.threshold, links);
        int[] linkId = Arrays.copyOf(this.linkId, links);
        for (int k = 0; k < links; k++) {
            if (random.nextDouble() < rate) {
                weight[k] = (float) Math.clamp(weight[k] + random.nextGaussian() * 0.25, -2, 2);
                changed = true;
            }
            if (random.nextDouble() < rate * 0.5) {
                threshold[k] = (float) Math.clamp(threshold[k] + random.nextGaussian() * 0.1, 0, 0.95);
                changed = true;
            }
        }
        // a new link, from a sensor or hidden node to a hidden or output node
        if (random.nextDouble() < rate && links < limits.maxLinks()) {
            int a = source(random, nodes), b = target(random, nodes);
            int id = uniqueId(innovations.link(nodeId[a], nodeId[b], occurrences(from, to, links, a, b)), linkId, links, innovations);
            from = Arrays.copyOf(from, links + 1);
            to = Arrays.copyOf(to, links + 1);
            weight = Arrays.copyOf(weight, links + 1);
            threshold = Arrays.copyOf(threshold, links + 1);
            linkId = Arrays.copyOf(linkId, links + 1);
            from[links] = (short) a;
            to[links] = (short) b;
            weight[links] = (float) (random.nextGaussian() * 0.6);
            threshold[links] = (float) (random.nextDouble() * 0.6);
            linkId[links] = id;
            links++;
            changed = true;
        }
        // a link lost
        if (random.nextDouble() < rate * 0.5 && links > 0) {
            int k = random.nextInt(links);
            from[k] = from[links - 1];
            to[k] = to[links - 1];
            weight[k] = weight[links - 1];
            threshold[k] = threshold[links - 1];
            linkId[k] = linkId[links - 1];
            links--;
            from = Arrays.copyOf(from, links);
            to = Arrays.copyOf(to, links);
            weight = Arrays.copyOf(weight, links);
            threshold = Arrays.copyOf(threshold, links);
            linkId = Arrays.copyOf(linkId, links);
            changed = true;
        }
        // a hidden regulator inserted into a link (the link now passes through it: two new links)
        if (random.nextDouble() < rate * 0.3 && links > 0 && nodes < limits.maxNodes() && links < limits.maxLinks()) {
            int k = random.nextInt(links), n = nodes++;
            bias = Arrays.copyOf(bias, nodes);
            nodeId = Arrays.copyOf(nodeId, nodes);
            nodeId[n] = uniqueId(innovations.split(linkId[k]), nodeId, n, innovations);
            from = Arrays.copyOf(from, links + 1);
            to = Arrays.copyOf(to, links + 1);
            weight = Arrays.copyOf(weight, links + 1);
            threshold = Arrays.copyOf(threshold, links + 1);
            linkId = Arrays.copyOf(linkId, links + 1);
            from[links] = (short) n;
            to[links] = to[k];
            weight[links] = 1;
            threshold[links] = 0;
            linkId[links] = uniqueId(innovations.link(nodeId[n], nodeId[to[k]], 0), linkId, links, innovations);
            to[k] = (short) n;
            linkId[k] = uniqueId(innovations.link(nodeId[from[k]], nodeId[n], 0), linkId, links, innovations);
            links++;
            changed = true;
        }
        Switches switches = this.switches.mutate(random, rate, nodes);
        Body body = this.body.mutate(random, rate, innovations);
        // a hidden regulator dropped, with its links (switch nodes go only with their switch, below)
        int dropped = -1;
        if (random.nextDouble() < rate * 0.2 && nodes > FIXED) {
            int candidate = FIXED + random.nextInt(nodes - FIXED);
            boolean switchNode = false;
            for (int k = 0; k < switches.count(); k++) if (!switches.sex(k) && switches.id(k) == nodeId[candidate]) switchNode = true;
            if (!switchNode) dropped = candidate;
        }
        // a morph switch lost, with its node
        if (dropped < 0 && random.nextDouble() < rate * 0.03 && switches.morphs() > 0) {
            int k = switches.morphIndex(random.nextInt(switches.morphs()));
            for (int n = FIXED; n < nodes; n++) if (nodeId[n] == switches.id(k)) dropped = n;
            switches = switches.without(k);
        }
        if (dropped >= 0) {
            int n = dropped, kept = 0;
            for (int k = 0; k < links; k++) {
                if (from[k] == n || to[k] == n) continue;
                from[kept] = (short) (from[k] > n ? from[k] - 1 : from[k]);
                to[kept] = (short) (to[k] > n ? to[k] - 1 : to[k]);
                weight[kept] = weight[k];
                linkId[kept] = linkId[k];
                threshold[kept++] = threshold[k];
            }
            float[] newBias = new float[nodes - 1];
            System.arraycopy(bias, 0, newBias, 0, n);
            System.arraycopy(bias, n + 1, newBias, n, nodes - n - 1);
            int[] newIds = new int[nodes - 1];
            System.arraycopy(nodeId, 0, newIds, 0, n);
            System.arraycopy(nodeId, n + 1, newIds, n, nodes - n - 1);
            bias = newBias;
            nodeId = newIds;
            nodes--;
            links = kept;
            from = Arrays.copyOf(from, links);
            to = Arrays.copyOf(to, links);
            weight = Arrays.copyOf(weight, links);
            threshold = Arrays.copyOf(threshold, links);
            linkId = Arrays.copyOf(linkId, links);
            // what pointed at later nodes follows them down; what pointed at the dropped one reads the constant input
            final int gone = n;
            java.util.function.IntUnaryOperator shift = i -> i == gone ? IN_ONE : i > gone ? i - 1 : i;
            body = body.mapNetworkNodes(shift);
            switches = switches.mapNodes(shift);
            changed = true;
        }
        // a new morph switch, or a copy of one (the copy takes the original's outgoing links and then diverges)
        boolean birth = random.nextDouble() < rate * 0.05, copy = !birth && switches.morphs() > 0 && random.nextDouble() < rate * 0.05;
        if ((birth || copy) && nodes < limits.maxNodes() && switches.count() < Switches.MAX_SWITCHES) {
            int original = copy ? switches.morphIndex(random.nextInt(switches.morphs())) : -1;
            int id = copy ? innovations.duplicate(switches.id(original)) : innovations.fresh();
            for (int n = 0; n < nodes; n++) if (nodeId[n] == id) id = innovations.fresh();
            float[] gene = copy ? switches.gene(original) : Switches.fresh(id, random);
            gene[Switches.ID] = id;
            switches = switches.with(gene);
            int n = nodes++;
            bias = Arrays.copyOf(bias, nodes);
            nodeId = Arrays.copyOf(nodeId, nodes);
            nodeId[n] = id;
            if (copy) {
                int source = -1;
                for (int m = FIXED; m < n; m++) if (nodeId[m] == switches.id(original)) source = m;
                for (int k = 0, before = links; k < before && source >= 0 && links < limits.maxLinks(); k++) {
                    if (from[k] != source) continue;
                    from = Arrays.copyOf(from, links + 1);
                    to = Arrays.copyOf(to, links + 1);
                    weight = Arrays.copyOf(weight, links + 1);
                    threshold = Arrays.copyOf(threshold, links + 1);
                    linkId = Arrays.copyOf(linkId, links + 1);
                    from[links] = (short) n;
                    to[links] = to[k];
                    weight[links] = weight[k];
                    threshold[links] = threshold[k];
                    linkId[links] = uniqueId(innovations.link(id, nodeId[to[k]], 0), linkId, links, innovations);
                    links++;
                }
            }
            changed = true;
        }
        Openings openings = this.openings.mutate(random, rate, body.nodeCount(), innovations).clampNodes(body.nodeCount());
        Organs organs = this.organs.mutate(random, rate, body.nodeCount(), innovations).clampNodes(body.nodeCount());
        if (organs.equals(this.organs)) organs = this.organs;
        changed |= body != this.body || switches != this.switches || openings != this.openings || organs != this.organs;
        return changed ? new Genome(traits, nodes, bias, from, to, weight, threshold, nodeId, linkId, body, switches, openings, organs, profile).fertileAs(this) : this;
    }

    private static int source(RandomGenerator random, int nodes) {
        int n = random.nextInt(INPUTS + nodes - FIXED);
        return n < INPUTS ? n : FIXED + n - INPUTS;
    }

    private static int target(RandomGenerator random, int nodes) {
        return INPUTS + random.nextInt(nodes - INPUTS);
    }

    // ---------------------------------------------------------------- recombination and distance

    private long[] sortedLinks() {
        long[] s = sortedLinks;
        if (s == null) {
            s = new long[linkId.length];
            for (int k = 0; k < s.length; k++) s[k] = (long) linkId[k] << 32 | k;
            Arrays.sort(s);
            sortedLinks = s;
        }
        return s;
    }

    private int nodeIndex(int id) {
        if (id < FIXED) return id < nodes ? id : -1;
        for (int n = FIXED; n < nodes; n++) if (nodeId[n] == id) return n;
        return -1;
    }

    /**
     * A zygote's genome from an egg's ({@code mother}) and a sperm's ({@code father}) parents, lined up by innovation ID
     * as in NEAT. Traits come from either parent at random, one by one. Matching nodes and links (the same ID) come
     * from either parent at random; genes only the mother has are kept; genes only the father has are kept half the
     * time (with the hidden nodes they need), within the caps. The body recombines the same way ({@link Body#cross}).
     * Mutation follows separately, as for any offspring.
     */
    static Genome cross(Genome mother, Genome father, RandomGenerator random, Limits limits) {
        float[] traits = new float[mother.traits.length];
        for (int k = 0; k < traits.length; k++) traits[k] = random.nextBoolean() ? mother.traits[k] : father.traits[k];
        // nodes: the mother's (matching biases from either), then the father's that his kept links need
        int maxNodes = limits.maxNodes();
        float[] bias = new float[Math.max(maxNodes, mother.nodes)];
        int[] ids = new int[bias.length];
        int nodes = 0;
        for (int n = 0; n < mother.nodes; n++) {
            int f = father.nodeIndex(mother.nodeId[n]);
            bias[nodes] = f >= 0 && random.nextBoolean() ? father.bias[f] : mother.bias[n];
            ids[nodes++] = mother.nodeId[n];
        }
        int maxLinks = Math.max(limits.maxLinks(), mother.from.length);
        short[] from = new short[maxLinks], to = new short[maxLinks];
        float[] weight = new float[maxLinks], threshold = new float[maxLinks];
        int[] linkIds = new int[maxLinks];
        int links = 0;
        long[] fs = father.sortedLinks();
        java.util.Set<Integer> motherLinks = new java.util.HashSet<>();
        for (int k = 0; k < mother.from.length; k++) {
            motherLinks.add(mother.linkId[k]);
            int at = Arrays.binarySearch(fs, (long) mother.linkId[k] << 32);
            int fk = at < 0 ? -at - 1 : at;
            boolean match = fk < fs.length && (int) (fs[fk] >>> 32) == mother.linkId[k];
            int f = match ? (int) fs[fk] : -1;
            from[links] = mother.from[k];
            to[links] = mother.to[k];
            boolean fromFather = match && random.nextBoolean();
            weight[links] = fromFather ? father.weight[f] : mother.weight[k];
            threshold[links] = fromFather ? father.threshold[f] : mother.threshold[k];
            linkIds[links++] = mother.linkId[k];
        }
        for (int k = 0; k < father.from.length && links < limits.maxLinks(); k++) {
            if (motherLinks.contains(father.linkId[k]) || !random.nextBoolean()) continue;
            int a = indexIn(ids, nodes, father.nodeId[father.from[k]]), b = indexIn(ids, nodes, father.nodeId[father.to[k]]);
            if (a < 0) {
                if (nodes >= maxNodes) continue;
                bias[nodes] = father.bias[father.from[k]];
                ids[nodes] = father.nodeId[father.from[k]];
                a = nodes++;
            }
            if (b < 0) {
                if (nodes >= maxNodes) continue;
                bias[nodes] = father.bias[father.to[k]];
                ids[nodes] = father.nodeId[father.to[k]];
                b = nodes++;
            }
            from[links] = (short) a;
            to[links] = (short) b;
            weight[links] = father.weight[k];
            threshold[links] = father.threshold[k];
            linkIds[links++] = father.linkId[k];
        }
        // switches: the father's own ones come with their node (if there's room)
        final int[] nodeCount = {nodes};
        Switches sw = Switches.cross(mother.switches.mapNodes(i -> i < mother.nodes ? mother.nodeId[i] : IN_ONE),
                father.switches.mapNodes(i -> i < father.nodes ? father.nodeId[i] : IN_ONE), random, k -> {
                    int id = father.switches.id(k);
                    if (indexIn(ids, nodeCount[0], id) >= 0) return true;
                    if (nodeCount[0] >= maxNodes) return false;
                    bias[nodeCount[0]] = 0;
                    ids[nodeCount[0]++] = id;
                    return true;
                });
        nodes = nodeCount[0];
        int[] childIds = Arrays.copyOf(ids, nodes);
        Switches switches = sw.mapNodes(id -> Math.max(0, indexIn(childIds, childIds.length, id)));
        // the bodies, with muscle drives followed by network node ID across the recombination
        Body mb = mother.body.mapNetworkNodes(i -> i >= 0 && i < mother.nodes ? mother.nodeId[i] : IN_ONE);
        Body fb = father.body.mapNetworkNodes(i -> i >= 0 && i < father.nodes ? father.nodeId[i] : IN_ONE);
        Body body = Body.cross(mb, fb, random).mapNetworkNodes(id -> Math.max(0, indexIn(childIds, childIds.length, id)));
        return new Genome(traits, nodes, Arrays.copyOf(bias, nodes), Arrays.copyOf(from, links), Arrays.copyOf(to, links),
                Arrays.copyOf(weight, links), Arrays.copyOf(threshold, links), childIds, Arrays.copyOf(linkIds, links), body, switches,
                Openings.cross(mother.openings, father.openings, random).clampNodes(body.nodeCount()),
                Organs.cross(mother.organs, father.organs, random).clampNodes(body.nodeCount()), mother.profile);
    }

    private static int indexIn(int[] ids, int count, int id) {
        if (id < FIXED) return id;
        for (int n = FIXED; n < count; n++) if (ids[n] == id) return n;
        return -1;
    }

    /**
     * How different two genomes are, NEAT's compatibility distance: genes (network links, hidden nodes, body nodes and
     * connections) only one of them has, counted per 20 genes of the larger genome (raw below 20, as NEAT counts small
     * genomes), plus 0.4 × the mean parameter difference of matching genes (link weight and threshold; body genes as
     * shares of their ranges), plus 2 × the mean trait difference (as shares of each trait's range; hue round its
     * circle). Clones are 0; a split apart is about 0.5; lineages about 15 splits apart on each side reach the default species threshold, 4; unrelated ones settle near 30.
     */
    public static float distance(Genome a, Genome b) {
        if (a == b) return 0;
        long[] sa = a.sortedLinks(), sb = b.sortedLinks();
        int i = 0, j = 0, matching = 0;
        float diff = 0;
        while (i < sa.length && j < sb.length) {
            int ia = (int) (sa[i] >>> 32), ib = (int) (sb[j] >>> 32);
            if (ia == ib) {
                int ka = (int) sa[i], kb = (int) sb[j];
                diff += Math.abs(a.weight[ka] - b.weight[kb]) + Math.abs(a.threshold[ka] - b.threshold[kb]);
                matching++;
                i++;
                j++;
            } else if (ia < ib) i++;
            else j++;
        }
        int hiddenMatching = 0;
        for (int n = FIXED; n < a.nodes; n++) if (b.nodeIndex(a.nodeId[n]) >= 0) hiddenMatching++;
        float[] body = Body.compare(a.body, b.body), sw = Switches.compare(a.switches, b.switches), op = Openings.compare(a.openings, b.openings),
                org = Organs.compare(a.organs, b.organs);
        int genesA = a.from.length + a.nodes - FIXED, genesB = b.from.length + b.nodes - FIXED;
        float disjoint = genesA + genesB - 2 * (matching + hiddenMatching) + body[0] + sw[0] + op[0] + org[0];
        // counted as is up to 20 genes, then per 20 genes (NEAT counts small genomes raw; this avoids its jump at 20)
        float genes = Math.max(1, (Math.max(genesA, genesB) + body[1] + sw[1] + op[1] + org[1]) / 20f);
        float parameters = (diff + body[2] + sw[2] + op[2] + org[2]) / Math.max(1, matching + body[3] + sw[3] + op[3] + org[3]);
        float traitDiff = 0;
        Trait[] all = Trait.values();
        for (Trait t : all) {
            float d = Math.abs(a.traits[t.ordinal()] - b.traits[t.ordinal()]) / (float) (t.max - t.min);
            if (t == Trait.HUE) d = Math.min(d, 1 - d) * 2;
            traitDiff += d;
        }
        // a different cell profile: unrelated lineages (nucleated apart), never one species
        float profile = a.profile.equals(b.profile) ? 0 : 30;
        return disjoint / genes + 0.4f * parameters + 2 * traitDiff / all.length + profile;
    }

    // ---------------------------------------------------------------- hybrid fertility (3 December 2026)

    /**
     * The share of this genome's gametes that work: below 1 for hybrids of diverged parents ({@link Hybrids#fertility}),
     * kept by asexual descendants, 1 otherwise. Not part of the genes: saved with the species book's genome records.
     */
    float hybridFertility = 1;

    public float hybridFertility() {
        return hybridFertility;
    }

    /** Takes a parent's hybrid fertility (a mutated copy). */
    private Genome fertileAs(Genome parent) {
        hybridFertility = parent.hybridFertility;
        return this;
    }

    // ---------------------------------------------------------------- saving

    /**
     * The translucency founders and genomes saved before it existed get: moderate, varied a little by lineage colour
     * (0.43..0.67).
     */
    static float defaultTranslucency(double hue) {
        double f = hue * 7.31 + 0.17;
        return (float) (Trait.TRANSLUCENCY.initial + 0.24 * (f - Math.floor(f) - 0.5));
    }

    /**
     * Saved genomes carry their trait count after a marker: -6 (the current layout: switch genes after the body), -5 (18
     * fixed nodes, developing body parts, sex and morph as six traits), -4 (innovation IDs, 16 fixed nodes), -3 (a body,
     * no IDs, 12 fixed nodes), -2 (no body); the oldest are 11 bare traits.
     */
    private static final float FORMAT_COUNTED = -2, FORMAT_BODY = -3, FORMAT_MARKED = -4, FORMAT_V5 = -5, FORMAT_V6 = -6, FORMAT_V7 = -7, FORMAT_V8 = -8,
            FORMAT_V9 = -9,
            // -10 (3 December 2026): body nodes carry tissue (water, mineral skeleton), repeated units and hydrostatic
            // muscles, connections glide symmetry; older bodies get the defaults (soft, one unit, no stretching)
            FORMAT_V10 = -10,
            // -11 (3 December 2026): the oxygen and touch sensors and the attach output (older networks are remapped), and
            // the cell profile after the organs (older genomes: phagotroph, flexible, determinate)
            FORMAT_V11 = -11,
            // -12 (3 December 2026): skin covers, shell thickness and skeleton kinds on body nodes, ligaments on
            // connections, the toolkit and mouth genes after the body's connections (older bodies: founders' skin, an
            // outer skeleton as a shell, inner mineral as solid bone, a ciliated mouth)
            FORMAT_V12 = -12,
            // -13 (3 December 2026): the cell profile carries the lineage's kind of life (a fourth value; older: unspecified)
            FORMAT_CURRENT = -13;

    /**
     * Genomes migrated from layouts with an age sensor (before -9), since the server started: how many had links from
     * age, and how many of those links went to size (maturity outputs: split, spawn, sex, grow) or to damage (the rest).
     */
    static final java.util.concurrent.atomic.AtomicLong AGE_GENOMES = new java.util.concurrent.atomic.AtomicLong(),
            AGE_TO_SIZE = new java.util.concurrent.atomic.AtomicLong(), AGE_TO_DAMAGE = new java.util.concurrent.atomic.AtomicLong();

    /** {genomes with age links, links moved to size, links moved to damage} migrated so far. */
    public static long[] ageMigration() {
        return new long[]{AGE_GENOMES.get(), AGE_TO_SIZE.get(), AGE_TO_DAMAGE.get()};
    }

    /** The trait a saved age limit (ticks) becomes: repair investment, 0.5 at the old default, +-0.5 per factor of four. */
    static float repairFromAge(double ticks) {
        return (float) Math.clamp(0.5 + 0.5 * Math.log(Math.max(1, ticks) / 24000) / Math.log(4), 0, 1);
    }
    /** Traits in layouts -5 and -6 (before the diet traits; -5 followed them with six sex and morph values). */
    private static final int V5_TRAITS = 22;
    private static final int LEGACY_TRAITS = 11;
    /** The stomach trait's default before organs (what genomes saved without it get). */
    static final double STOMACH_BEFORE_ORGANS = 0.3;

    /** A network index from before the gut and crowding sensors and the spawn and sex outputs. */
    static int legacyIndex(int i) {
        return remap(i, LEGACY_INPUTS, LEGACY_FIXED);
    }

    /**
     * Today's network index in the -5/-6 layout (11 sensors, 7 outputs: before the prey and cancer sensors and the
     * engulf and evert outputs), -1 for nodes it didn't have (for tests building old genomes).
     */
    static int remapBack(int i) {
        if (i < V6_INPUTS) return i;
        if (i < INPUTS) return -1;
        if (i < INPUTS + (V6_FIXED - V6_INPUTS)) return i - (INPUTS - V6_INPUTS);
        if (i < FIXED) return -1;
        return i - (FIXED - V6_FIXED);
    }

    /** Where a node activity saved with the network of formats -9 and -10 sits today (saves from before format -11). */
    public static int remapActivity(int i) {
        return remap(i, V10_INPUTS, V10_FIXED);
    }

    /** A network index from a layout with {@code inputs} sensors and {@code fixed} fixed nodes (outputs kept in order). */
    static int remap(int i, int inputs, int fixed) {
        return i < inputs ? i : i < fixed ? i + (INPUTS - inputs) : i + (FIXED - fixed);
    }

    /**
     * Flat form for saving: a format marker and the trait count, traits, then nodes and links counts, each node's bias
     * and ID, each link's from, to, weight, threshold and ID, then the body ({@link Body#encode}). IDs are below
     * 2<sup>24</sup>, exact as floats.
     */
    public float[] encode() {
        int links = from.length;
        float[] bodyGenes = body.encode(), switchGenes = switches.encode(), openingGenes = openings.encode(), organGenes = organs.encode(),
                profileGenes = profile.encode();
        float[] out = new float[2 + traits.length + 2 + nodes * 2 + links * 5 + bodyGenes.length + switchGenes.length + openingGenes.length + organGenes.length
                + profileGenes.length];
        int p = 0;
        out[p++] = FORMAT_CURRENT;
        out[p++] = traits.length;
        for (float t : traits) out[p++] = t;
        out[p++] = nodes;
        out[p++] = links;
        for (int n = 0; n < nodes; n++) {
            out[p++] = bias[n];
            out[p++] = nodeId[n];
        }
        for (int k = 0; k < links; k++) {
            out[p++] = from[k];
            out[p++] = to[k];
            out[p++] = weight[k];
            out[p++] = threshold[k];
            out[p++] = linkId[k];
        }
        System.arraycopy(bodyGenes, 0, out, p, bodyGenes.length);
        System.arraycopy(switchGenes, 0, out, p + bodyGenes.length, switchGenes.length);
        System.arraycopy(openingGenes, 0, out, p + bodyGenes.length + switchGenes.length, openingGenes.length);
        System.arraycopy(organGenes, 0, out, p + bodyGenes.length + switchGenes.length + openingGenes.length, organGenes.length);
        System.arraycopy(profileGenes, 0, out, p + bodyGenes.length + switchGenes.length + openingGenes.length + organGenes.length, profileGenes.length);
        return out;
    }

    public static Genome decode(float[] in, Limits limits) {
        return decode(in, limits, Innovations.DETACHED);
    }

    /**
     * Reads {@link #encode()} (or an older format), re-applying the caps (so a lowered cap trims saved genomes); null if
     * malformed. Older genomes get their network remapped to today's sensors and outputs and innovation IDs from
     * {@code innovations}.
     */
    public static Genome decode(float[] in, Limits limits, Innovations innovations) {
        try {
            int p = 0, stored = LEGACY_TRAITS;
            float format = in[0];
            // (v11: today's network layout and the cell profile; v10: today's body layout; v9: -9 or later, damage instead of
            // age, organs; -9 and -10 had the network of 14 sensors and 10 outputs, remapped)
            boolean v13 = format == FORMAT_CURRENT, v12 = format == FORMAT_V12 || v13, v11 = format == FORMAT_V11 || v12, v10 = format == FORMAT_V10 || v11, v9 = format == FORMAT_V9 || v10, v8 = format == FORMAT_V8,
                    v7 = format == FORMAT_V7, v6 = format == FORMAT_V6, v5 = format == FORMAT_V5, v4 = format == FORMAT_MARKED;
            boolean marked = v9 || v8 || v7 || v6 || v5 || v4, hasBody = marked || format == FORMAT_BODY;
            // the fixed-node layout it was saved with, and how its network indices move to today's
            int oldInputs = v11 ? INPUTS : v9 ? V10_INPUTS : v8 ? V8_INPUTS : v7 ? V7_INPUTS : v6 || v5 ? V6_INPUTS : v4 ? V4_INPUTS : LEGACY_INPUTS;
            int oldFixed = v11 ? FIXED : v9 ? V10_FIXED : v8 ? V8_FIXED : v7 ? V7_FIXED : v6 || v5 ? V6_FIXED : v4 ? V4_FIXED : LEGACY_FIXED;
            java.util.function.IntUnaryOperator move = v11 ? i -> i : i -> remap(i, oldInputs, oldFixed);
            if (format == FORMAT_COUNTED || hasBody) {
                stored = (int) in[1];
                p = 2;
            }
            float[] traits = new float[Trait.values().length];
            for (Trait t : Trait.values()) traits[t.ordinal()] = (float) t.initial;
            // (layout -5 followed its 22 traits with the sex and morph bounds and thresholds)
            int own = v5 ? Math.min(stored, V5_TRAITS) : stored;
            float[] extra = new float[Math.max(0, stored - own)];
            float oldStomach = (float) STOMACH_BEFORE_ORGANS;
            for (int k = 0; k < stored; k++) {
                float v = in[p++];
                if (!v9 && k == Trait.REPAIR.ordinal()) v = repairFromAge(v); // the age limit, before damage
                if (!v9 && k == Trait.STRETCH.ordinal()) {
                    oldStomach = Math.clamp(v, 0.05f, 1f); // the stomach's size, before organs
                    v = (float) Trait.STRETCH.initial;
                }
                if (k < own && k < traits.length) traits[k] = (float) Math.clamp(v, Trait.values()[k].min, Trait.values()[k].max);
                else if (k >= own) extra[k - own] = v;
            }
            if (!v9 && stored <= Trait.REPAIR.ordinal()) traits[Trait.REPAIR.ordinal()] = (float) Trait.REPAIR.initial;
            if (stored <= Trait.TRANSLUCENCY.ordinal()) traits[Trait.TRANSLUCENCY.ordinal()] = defaultTranslucency(traits[Trait.HUE.ordinal()]);
            int storedNodes = (int) in[p++], storedLinks = (int) in[p++];
            int nodesNow = storedNodes + (FIXED - oldFixed);
            int nodes = Math.clamp(nodesNow, FIXED, limits.maxNodes());
            float[] bias = new float[nodes];
            int[] ids = fixedIds(nodes);
            for (int n = 0; n < storedNodes; n++) {
                float b = in[p++];
                int id = marked ? (int) in[p++] : -1;
                int at = move.applyAsInt(n);
                if (at < nodes) {
                    bias[at] = b;
                    if (at >= FIXED) ids[at] = marked ? id : innovations.fresh();
                }
            }
            short[] from = new short[storedLinks], to = new short[storedLinks];
            float[] weight = new float[storedLinks], threshold = new float[storedLinks];
            int[] linkIds = new int[storedLinks];
            int kept = 0;
            boolean aged = false;
            for (int k = 0; k < storedLinks; k++) {
                int a = (int) in[p++], b = (int) in[p++];
                float w = in[p++], t = in[p++];
                int id = marked ? (int) in[p++] : -1;
                a = move.applyAsInt(a);
                b = move.applyAsInt(b);
                if (a >= nodes || b >= nodes || b < INPUTS || kept >= limits.maxLinks()) continue;
                boolean moved = false;
                if (!v9 && a == OLD_AGE) {
                    // no clock any more: age read by a maturity output reads size; anything else reads damage (which
                    // grows over a life as age did)
                    aged = true;
                    if (b == OUT_SPLIT || b == OUT_SPAWN || b == OUT_SEX || b == OUT_GROW) {
                        a = IN_SIZE;
                        moved = true;
                        AGE_TO_SIZE.incrementAndGet();
                    } else {
                        AGE_TO_DAMAGE.incrementAndGet();
                    }
                }
                from[kept] = (short) a;
                to[kept] = (short) b;
                weight[kept] = w;
                threshold[kept] = Math.clamp(t, 0, 0.95f);
                // links between fixed nodes take today's reserved IDs (they follow the fixed nodes' indices)
                boolean fixedPair = a < FIXED && b < FIXED;
                linkIds[kept++] = v11 || marked && !fixedPair && !moved ? id : innovations.link(ids[a], ids[b], occurrences(from, to, kept - 1, a, b));
            }
            if (aged) AGE_GENOMES.incrementAndGet();
            int bodyLayout = v12 ? Body.NODE_FIELDS : v10 ? Body.V11_NODE_FIELDS : v9 || v8 || v7 || v6 || v5 ? Body.V9_NODE_FIELDS : v4 ? Body.V4_NODE_FIELDS : Body.LEGACY_NODE_FIELDS;
            // (layouts -5 and -6 stored drive and size nodes in their own indices: Body.decode maps old layouts only)
            Body body = hasBody ? Body.decode(in, p, bodyLayout, innovations, move) : Body.SINGLE;
            if (v7 || v6 || v5 || v9 && !v11) body = body.mapNetworkNodes(move);
            Switches switches = Switches.FOUNDER;
            Openings openings = Openings.FOUNDER;
            Organs organs = null;
            CellProfile profile = CellProfile.ANIMAL;
            if (v9 || v8 || v7 || v6) {
                int bodyLength = Body.encodedLength(in, p, bodyLayout);
                switches = Switches.decode(in, p + bodyLength);
                int openingsAt = p + bodyLength + 1 + switches.count() * Switches.FIELDS;
                if (v9 || v8) openings = Openings.decode(in, openingsAt);
                if (v9) organs = Organs.decode(in, openingsAt + 1 + openings.count() * Openings.FIELDS);
                if (v11 && organs != null) profile = CellProfile.decode(in, organsEnd(in, openingsAt + 1 + openings.count() * Openings.FIELDS),
                        v13 ? CellProfile.FIELDS : CellProfile.V11_FIELDS);
                if (v7 || v6 || v9 && !v11) switches = switches.mapNodes(move);
                // switch nodes that didn't survive the caps: the switch goes too
                for (int k = switches.count() - 1; k >= 0; k--) {
                    if (switches.sex(k)) continue;
                    boolean present = false;
                    for (int n = FIXED; n < nodes; n++) if (ids[n] == switches.id(k)) present = true;
                    if (!present) switches = switches.without(k);
                }
                final int count = nodes;
                switches = switches.mapNodes(i -> i < count ? i : IN_ONE);
            } else if (v5 && extra.length >= 6) {
                // the sex and morph traits become a sex switch and one morph switch (with a node of its own; the old
                // morph input keeps reading the first morph)
                float[] sex = Switches.FOUNDER.gene(0);
                sex[Switches.LOW] = extra[0];
                sex[Switches.HIGH] = extra[1];
                sex[Switches.T1] = extra[2];
                switches = new Switches(sex);
                if (nodes < limits.maxNodes()) {
                    int id = innovations.fresh();
                    float[] morph = {id, Switches.MORPH, extra[3], extra[4], 1, extra[5], 0.8f, 0.9f, -1, 0};
                    switches = switches.with(morph);
                    bias = Arrays.copyOf(bias, nodes + 1);
                    ids = Arrays.copyOf(ids, nodes + 1);
                    ids[nodes++] = id;
                }
            }
            // before organs, the stomach was a trait: one chamber on the core holding that share of the body
            if (organs == null) organs = Organs.stomachHolding(oldStomach, body.phenotype(Limits.DEFAULT_PARTS));
            return new Genome(traits, nodes, bias, Arrays.copyOf(from, kept), Arrays.copyOf(to, kept), Arrays.copyOf(weight, kept),
                    Arrays.copyOf(threshold, kept), ids, Arrays.copyOf(linkIds, kept), body, switches, openings.clampNodes(body.nodeCount()),
                    organs.clampNodes(body.nodeCount()), profile);
        } catch (ArrayIndexOutOfBoundsException e) {
            return null;
        }
    }

    /** Where saved organ genes starting at {@code at} end (they are a count and fixed-size records). */
    private static int organsEnd(float[] in, int at) {
        return at + 1 + (int) in[at] * Organs.FIELDS;
    }

    /** One line per link, for the {@code /serilis organisms inspect} command. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        for (Trait t : Trait.values()) sb.append(t.name().toLowerCase(java.util.Locale.ROOT)).append('=')
                .append(String.format(java.util.Locale.ROOT, "%.3f", trait(t))).append(' ');
        sb.append("| cells: ").append(profile.describe()).append(' ');
        sb.append("| gametes: ").append(makesEggs() ? makesSperm() ? "hermaphrodite" : "eggs" : makesSperm() ? "sperm" : "asexual only");
        sb.append(" | switches: ").append(switches.describe());
        sb.append(" | ").append(openings.describe());
        sb.append(" | ").append(organs.describe());
        sb.append(" | ").append(nodes).append(" nodes, ").append(from.length).append(" links:");
        for (int k = 0; k < from.length; k++) {
            sb.append(String.format(java.util.Locale.ROOT, " %s>%s(w%.2f,t%.2f,#%d)", name(from[k]), name(to[k]), weight[k], threshold[k], linkId[k]));
        }
        return sb.toString();
    }

    private static String name(int n) {
        return n < FIXED ? NODE_NAMES[n] : "h" + (n - FIXED);
    }
}
