package net.github.claraworlddom.serilis.common.organisms;

import java.util.Arrays;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

/**
 * Every organism (tiny blob) of one world, in flat arrays: no entities, no per-organism objects, collision or path
 * finding. Each tick an organism drifts with the current and swims along its heading with its cilia, paying for
 * staying alive and for swimming. Every few ticks ({@link Rules#thinkInterval}, staggered) it senses, steps its gene
 * regulatory network, feeds, grows, turns, and splits in two when its network says so and it is big and fed enough.
 * It dies when its energy runs out, when damage destroys something vital (see below) or when it is left out of water;
 * a corpse sinks and, once settled, becomes detritus (a block that piles up) and is gone.
 * <p>
 * <b>Damage and repair</b> (disposable soma): there is no age limit. Tissue, muscles, organs and the gene network
 * take damage from metabolism, muscle use, a heart's beating, fat packed into a part, too few nutrients reaching a
 * part, starving and cancer; repair undoes it at an energy cost, as much as the genes and the {@code repair} output
 * allot and the energy allows. Damaged parts work worse; a part, muscle or organ can fail outright, and losing a vital
 * one (the core, the first stomach chamber, the network) kills. The network's damage (somatic drift) can only be
 * slowed, so it is what ends a life that nothing else ends; new tissue from growth dilutes damage, so fast-growing
 * lineages that split stay young.
 * <p>
 * <b>Nutrient delivery</b>: nutrients reach each part by diffusion from the digestive organs, over a short distance
 * (to the part, then into its thickness), so thin and flat bodies need nothing more; hearts pump them further, and
 * moving muscles help. Parts that get too little take damage.
 * <p>
 * <b>Reproduction</b> is by splitting or by broadcast spawning ({@link Gametes}): an organism whose genes let it make
 * eggs, sperm or both releases them when its network says so; an egg and sperm that meet fuse into a zygote with a
 * recombined genome ({@link Genome#cross}). Neither way is favoured by rule.
 * <p>
 * <b>Organs</b>: food goes into the stomach and becomes energy only as it is digested (the rest, and part of what
 * living burns, is waste for the water's nutrients); surplus energy goes into fat stored part by part, which comes
 * back when energy runs low. Fat is lighter than water: it lifts, and in jointed bodies it shifts the centre of
 * buoyancy, adds mass and drag to its part and makes the muscles moving that part work harder.
 * <p>
 * The world is reached only through a {@link Habitat}, and rarely: the medium when an organism crosses into another
 * block, food and the current on thinking steps.
 */
public final class Population {
    /**
     * User-controlled rules (server config).
     *
     * @param thinkInterval  ticks between an organism's sensing/regulation/feeding steps
     * @param maxPopulation  no splitting at or above this many living organisms
     * @param limits         caps on genomes and the mutation-rate bounds
     */
    public record Rules(int thinkInterval, int maxPopulation, Genome.Limits limits, Control control, int densityLimit, double crowdingCost,
                        int maxGametes, float compatibility) {
        public static final int DEFAULT_GAMETES = 20000;
        public static final float DEFAULT_COMPATIBILITY = 4f;
        /** Crowding control on, the hard cap as a fallback. */
        public static final Rules DEFAULT = new Rules(4, 20000, Genome.Limits.DEFAULT, Control.BOTH, 24, 2.0);

        public Rules {
            thinkInterval = Math.clamp(thinkInterval, 1, 40);
            maxPopulation = Math.clamp(maxPopulation, 0, 1_000_000);
            densityLimit = Math.clamp(densityLimit, 1, 4096);
            crowdingCost = Math.clamp(crowdingCost, 0, 100);
            maxGametes = Math.clamp(maxGametes, 0, 1_000_000);
            compatibility = Math.clamp(compatibility, 0f, 100f);
        }

        public Rules(int thinkInterval, int maxPopulation, Genome.Limits limits, Control control, int densityLimit, double crowdingCost) {
            this(thinkInterval, maxPopulation, limits, control, densityLimit, crowdingCost, DEFAULT_GAMETES, DEFAULT_COMPATIBILITY);
        }

        /** The hard cap only (as before crowding existed). */
        public Rules(int thinkInterval, int maxPopulation, Genome.Limits limits) {
            this(thinkInterval, maxPopulation, limits, Control.HARD, 24, 2.0);
        }
    }

    /**
     * How the population is kept in check.
     * <ul>
     *     <li>{@code DENSITY}: crowding. Above {@link Rules#densityLimit} living organisms in an 8-block cell, staying
     *     alive drains the reserve ({@link Rules#crowdingCost} × 0.05% of capacity per tick per unit of overcrowding) and nobody there
     *     splits; numbers settle where food and space allow.</li>
     *     <li>{@code HARD}: no splitting at or above {@link Rules#maxPopulation} living organisms in the dimension.</li>
     *     <li>{@code BOTH}: crowding, with the hard cap as a fallback.</li>
     * </ul>
     */
    public enum Control { DENSITY, HARD, BOTH;
        boolean density() {
            return this != HARD;
        }

        boolean hard() {
            return this != DENSITY;
        }
    }

    /** Share of the reserve lost per tick per unit of crowding cost and of overcrowding (feeding flat out makes up ~0.25%). */
    static final float CROWDING_DRAIN = 0.0005f;
    /** Crowding cells (blocks). */
    static final int CELL = 8;
    /** Living organisms per crowding cell this tick: open-addressed keys and counts. */
    private long[] cellKeys = new long[64];
    private int[] cellCounts = new int[64];

    private static long cellKey(double x, double y, double z) {
        long cx = (long) Math.floor(x / CELL), cy = (long) Math.floor(y / CELL), cz = (long) Math.floor(z / CELL);
        return (cx & 0x1FFFFF) << 42 | (cy & 0x1FFFFF) << 21 | (cz & 0x1FFFFF) | Long.MIN_VALUE; // never 0 (0 marks empty)
    }

    private int slot(long key) {
        int mask = cellKeys.length - 1, i = (int) (key ^ key >>> 29) * 0x9E3779B9 & mask;
        while (cellKeys[i] != 0 && cellKeys[i] != key) i = i + 1 & mask;
        return i;
    }

    private void countCells(int living) {
        int size = Integer.highestOneBit(Math.max(64, living * 4));
        if (cellKeys.length != size) {
            cellKeys = new long[size];
            cellCounts = new int[size];
        } else {
            Arrays.fill(cellKeys, 0);
        }
        for (int i = 0; i < count; i++) {
            if (state[i] != ALIVE) continue;
            long key = cellKey(x[i], y[i], z[i]);
            int k = slot(key);
            if (cellKeys[k] == 0) {
                cellKeys[k] = key;
                cellCounts[k] = 0;
            }
            cellCounts[k]++;
        }
    }

    /** How crowded an organism's cell is: living there ÷ the density limit (0 without density control). */
    private float crowding(int i, Rules rules) {
        return rules.control().density() ? crowd(i, rules) : 0;
    }

    /** Living in the organism's cell ÷ the density limit, whatever the control (what the crowding sensor reads). */
    private float crowd(int i, Rules rules) {
        return crowdAt(x[i], y[i], z[i], rules);
    }

    private float crowdAt(double px, double py, double pz, Rules rules) {
        int k = slot(cellKey(px, py, pz));
        return cellKeys[k] == 0 ? 0 : cellCounts[k] / (float) rules.densityLimit();
    }

    /** Living organisms by block (open-addressed cell keys to the first there, then a chain), for contact: prey. */
    private long[] bodyKeys = new long[64];
    private int[] bodyHead = new int[64], bodyNext = new int[16];

    private static long blockKey(double x, double y, double z) {
        long bx = (long) Math.floor(x), by = (long) Math.floor(y), bz = (long) Math.floor(z);
        return (bx & 0x1FFFFF) << 42 | (by & 0x1FFFFF) << 21 | (bz & 0x1FFFFF) | Long.MIN_VALUE;
    }

    private int bodySlot(long key) {
        int mask = bodyKeys.length - 1, k = (int) (key ^ key >>> 29) * 0x9E3779B9 & mask;
        while (bodyKeys[k] != 0 && bodyKeys[k] != key) k = k + 1 & mask;
        return k;
    }

    private void indexBodies(int living) {
        int size = Integer.highestOneBit(Math.max(64, living * 4));
        if (bodyKeys.length != size) {
            bodyKeys = new long[size];
            bodyHead = new int[size];
        } else {
            Arrays.fill(bodyKeys, 0);
        }
        if (bodyNext.length < count) bodyNext = new int[id.length];
        for (int i = 0; i < count; i++) {
            if (state[i] != ALIVE) continue;
            long key = blockKey(x[i], y[i], z[i]);
            int k = bodySlot(key);
            if (bodyKeys[k] == 0) {
                bodyKeys[k] = key;
                bodyHead[k] = -1;
            }
            bodyNext[i] = bodyHead[k];
            bodyHead[k] = i;
        }
    }

    /**
     * The nearest living organism touching {@code i} that it could engulf (at most {@link #ENGULF_RATIO} of its size),
     * or -1. Touching: centres closer than the two radii plus {@link #ENGULF_REACH}.
     */
    private int preyNear(int i) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        // (a mouth that bites reaches bigger prey than it can swallow: format -12)
        Mouth mouth = genome[i].mouth(maxParts);
        float limit = size[i] * (mouth.bites() ? Math.max(mouth.engulfRatio(), mouth.biteRatio()) : mouth.engulfRatio());
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            int k = bodySlot(blockKey(x[i] + dx, y[i] + dy, z[i] + dz));
            if (bodyKeys[k] == 0) continue;
            for (int j = bodyHead[k]; j >= 0; j = bodyNext[j]) {
                if (j == i || j >= count || state[j] != ALIVE || size[j] > limit) continue;
                double ex = x[j] - x[i], ey = y[j] - y[i], ez = z[j] - z[i], d = ex * ex + ey * ey + ez * ez;
                double reach = (size[i] + size[j]) * 0.5 + ENGULF_REACH;
                if (d < reach * reach && d < bestD) {
                    bestD = d;
                    best = j;
                }
            }
        }
        return best;
    }

    /**
     * Engulfing (phagocytosis, triggered by contact): with {@link #ENGULF_CHANCE} the prey is swallowed whole: its
     * reserve, fat and stomach and half its tissue go into the predator's stomach as prey, digested by the predator's
     * prey efficiency (what doesn't fit is spilt as waste). The prey is gone, with no corpse.
     */
    private void engulf(int i, int j, Genome g, Habitat habitat) {
        // an everted stomach is exposed: easier to catch; the mouth's kind, and the prey's spines and shell, change it
        // (format -12); spines hurt the one trying
        Phenotype prey = genome[j].body().phenotype(maxParts);
        if (prey.spineShare > 0 && damage[i] != null) damage[i][0] = Math.min(1, damage[i][0] + SPINE_WOUND * prey.spineShare);
        float chance = (ENGULF_CHANCE + EXPOSURE * eversion[j]) * g.mouth(maxParts).engulfChance() * (1 - SPINE_DETER * prey.spineShare) * (1 - SHELL_DETER * prey.shellShare * shellIntegrity[j]);
        if (random.nextFloat() >= Math.min(1, chance)) return;
        if (autotomy(j, i, g, habitat)) return;
        float food = Math.max(0, energy[j]) + gut[j] + capacityOf(j) * PREY_TISSUE;
        for (float f : fat[j]) food += f;
        float room = Math.max(0, stomachCapacity(i) * (1 + (float) g.trait(Genome.Trait.STRETCH)) - gut[i]);
        float taken = Math.min(food, room);
        swallow(i, taken, g.efficiency()[Habitat.Food.PREY.ordinal()]);
        waste[i] += food - taken;
        census.died(this, j, true); // (species bookkeeping)
        state[j] = GONE;
        deaths++;
        engulfed++;
    }

    /**
     * Autotomy: caught, a jointed prey may drop an outer part (one with nothing attached beyond it) instead, with the
     * chance its genes give. Half the time the predator takes the part (a decoy: its tissue as prey food), else it
     * falls as detritus. The prey escapes; the part is left as a stub in poor condition and grows back as fast as its
     * regrowth gene allows. Returns true if it escaped this way.
     */
    private boolean autotomy(int j, int predator, Genome predatorGenome, Habitat habitat) {
        BodyState b = body[j];
        if (b == null || random.nextFloat() >= genome[j].trait(Genome.Trait.AUTOTOMY)) return false;
        Phenotype ph = b.body;
        int best = -1;
        float bestVolume = 0;
        for (int p = 1; p < ph.n; p++) {
            boolean leaf = true;
            for (int q = 1; q < ph.n; q++) if (ph.parent[q] == p) leaf = false;
            float v = BodyPhysics.volume(ph, b, p);
            if (leaf && b.scale[p] > 0.3f && v > bestVolume) {
                bestVolume = v;
                best = p;
            }
        }
        if (best < 0) return false;
        float tissue = capacityOf(j) * PREY_TISSUE * bestVolume;
        if (random.nextBoolean()) {
            swallow(predator, tissue, predatorGenome.efficiency()[Habitat.Food.PREY.ordinal()]);
        } else {
            double[] at = new double[3];
            b.partWorld(best, size[j], x[j], y[j], z[j], at);
            habitat.deposit((int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2]), size[j] * (float) Math.cbrt(bestVolume));
        }
        b.scale[best] = 0.05f;
        b.condition[best] = 1;
        autotomies++;
        return true;
    }

    /**
     * Cancer: the burden grows with cell divisions (turnover in proportion to body volume, plus new tissue from growth
     * and regrowth), times the mutation rate, slowed by tumour suppression; the immune system may clear a fifth of it,
     * at the risk of autoimmune damage. At 1 the organism dies (in {@link #live}).
     */
    private void cancer(int i, Genome g, float s, float cap, float divisions, int interval, Rules rules) {
        double rate = Math.clamp(g.trait(Genome.Trait.MUTATION_RATE), rules.limits().minMutationRate(), rules.limits().maxMutationRate());
        float cells = s * s * s * interval + divisions * GROWTH_DIVISIONS;
        burden[i] += (float) (CANCER_RATE * rate * cells * (1 - 0.9 * g.trait(Genome.Trait.SUPPRESSION)));
        float immunity = (float) g.trait(Genome.Trait.IMMUNITY);
        if (immunity > 0) {
            if (random.nextFloat() < 0.05f * immunity) burden[i] *= 0.8f;
            if (random.nextFloat() < 0.002f * immunity) {
                // autoimmune damage: a loss of energy; rarely fatal
                energy[i] -= 0.05f * cap;
                if (random.nextFloat() < 0.05f) {
                    autoimmuneDeaths++;
                    die(i);
                }
            }
        }
    }

    /** Where a stomach everted this far out through an opening is: out along the opening's face (into {@link #openingAt}). */
    private void stomachPosition(int i, int k, float out) {
        openingPosition(i, k, openingAt, 0);
        Genome g = genome[i];
        int face = g.openings().face(k), normal = face / 2;
        float sign = face % 2 == 0 ? 1 : -1, reach = stomachSize(i) * out;
        // along the face's normal (in world axes for a one-part organism; for a jointed body, close enough to use the
        // body's axes too)
        float[] dir = stomachDir;
        dir[0] = dir[1] = dir[2] = 0;
        dir[normal] = sign;
        BodyState b = body[i];
        if (b != null) {
            float[] q = BodyPhysics.matrix(b.q, openingQ);
            float dx = q[normal], dy = q[3 + normal], dz = q[6 + normal];
            dir[0] = dx * sign;
            dir[1] = dy * sign;
            dir[2] = dz * sign;
        }
        openingAt[0] += dir[0] * reach;
        openingAt[1] += dir[1] * reach;
        openingAt[2] += dir[2] * reach;
    }

    /** The (first) stomach chamber's size (blocks across): its share of the body's volume. */
    public float stomachSize(int i) {
        return size[i] * (float) Math.cbrt(genome[i].anatomy(maxParts).firstChamber());
    }

    /** The first chamber's capacity (energy units): its share of the body's volume of the energy capacity. */
    public float stomachCapacity(int i) {
        return genome[i].anatomy(maxParts).firstChamber() * capacity(size[i]);
    }

    /** Where an everted stomach is (world, blocks), or null when it is in. */
    public double[] stomachAt(int i) {
        int k = genome[i].openings().firstMouth();
        if (eversion[i] <= 0 || k < 0) return null;
        stomachPosition(i, k, eversion[i]);
        return openingAt.clone();
    }

    /** Node activities kept per organism (the largest network allowed). */
    public static final int STRIDE = 64;
    static final byte ALIVE = 0, DEAD = 1, GONE = 2;
    /** Swimming speed at full power and beat, for a small body (blocks/tick). */
    static final float SWIM = 0.06f;
    static final float SINK = 0.03f;
    /** Vertical drift at full buoyancy (blocks/tick). */
    static final float BUOYANCY = 0.006f;
    /**
     * What staying alive costs per tick and unit of body surface (× metabolism): a small founder lasts about a quarter
     * of an hour without food (about thirteen minutes).
     */
    static final float BASAL = 0.002f;
    /** What beating cilia costs per tick and unit of body surface, at full beat (÷ cilia efficiency). */
    static final float SWIM_COST = 0.015f;
    /** Share of digested food that becomes energy (the rest is waste), and share of what living burns that is waste. */
    static final float ASSIMILATION = 0.85f, METABOLIC_WASTE = 0.3f;
    /** Energy per block³ of fat (four times a body's working reserve), conversion efficiency, fat's density (water 1). */
    static final float FAT_ENERGY = 1600, FAT_EFFICIENCY = 0.9f, FAT_DENSITY = 0.9f;
    /**
     * Buoyancy regulation at full strength (the {@code BUOYANCY} trait at ±1), as a share of density: enough to float a
     * fat-free body or sink a fat one. Holding it costs {@link #REGULATION_COST} × basal metabolism × its strength.
     */
    static final float REGULATION = 0.008f, REGULATION_COST = 0.5f;
    /**
     * Engulfing: prey at most this share of the predator's size; the chance an attempt succeeds; the reach beyond the
     * two bodies' radii (blocks); what keeping ready to engulf costs per tick (× engulf output × body surface); the
     * share of the prey's body tissue (beyond its reserves) the predator gets.
     */
    static final float ENGULF_RATIO = 0.5f, ENGULF_CHANCE = 0.6f, ENGULF_REACH = 0.25f, ENGULF_COST = 0.0005f, PREY_TISSUE = 0.5f;
    /** How much denser than water living tissue is (0.4%, like jellies and soft-bodied plankton): fat at 4% of the volume makes it neutral. */
    static final float TISSUE_EXCESS = 0.004f;
    /** Ticks between an organism's spawnings. */
    static final int SPAWN_PAUSE = 200;

    private int count;
    private long nextId = 1;
    private long time;
    private long births, deaths, deposits, splitBirths, sexualBirths, engulfed, cancerDeaths, autotomies, autoimmuneDeaths;

    /** Gut phases of a blind gut (a through-gut is always feeding). */
    static final byte FEEDING = 0, DIGESTING = 1, EXPELLING = 2;
    /** Ticks to expel a blind gut's waste; ticks to evert or retract a stomach fully. */
    static final int EXPEL_TICKS = 40, EVERT_TICKS = 100;
    /** Peristalsis upkeep (× basal), external digestion's speed, everted upkeep (× basal), exposure. (Organs' own upkeep: {@link Organs}.) */
    static final float PERISTALSIS_UPKEEP = 0.3f, EVERTED_BITE = 2.5f, EVERTED_UPKEEP = 0.5f, EXPOSURE = 0.3f;
    /**
     * Enzyme upkeep (× basal) per unit of breadth beyond a single food (breadth: the sum of sqrt(share) over the foods
     * invested in; a founder spread over four foods pays 0.08, a one-food specialist nothing).
     */
    static final float ENZYME_UPKEEP = 0.08f;
    /**
     * Cancer burden per tick per unit of mutation rate and body volume (cell turnover); new tissue counts as
     * {@link #GROWTH_DIVISIONS} ticks of turnover of its volume; suppression slows it by up to 90%; immunity clears 20%
     * with a chance of 5% × strength per thinking step; autoimmune damage strikes with 0.2% × strength.
     */
    static final float CANCER_RATE = 0.016f, GROWTH_DIVISIONS = 2000, SUPPRESSION_UPKEEP = 0.3f, IMMUNITY_UPKEEP = 0.3f;
    /**
     * Wear per tick (at metabolism 1 where it scales with it): every tissue, muscle and organ from metabolism; the gene
     * network (somatic drift; repair slows it by up to 3/4 but can't undo it); muscles in use (x activation); fat past
     * a quarter of its part (x the excess); a part short of nutrients (x the shortfall); starving (energy under a
     * tenth); cancer (x burden); a heart's beating (x rate squared).
     */
    static final float WEAR = 2e-5f, NETWORK_WEAR = 4e-5f, MUSCLE_WEAR = 4e-5f, FAT_WEAR = 1e-4f, SHORTAGE_WEAR = 2e-4f, STARVING_WEAR = 1e-4f,
            CANCER_WEAR = 1e-4f, HEART_WEAR = 6e-5f;
    /**
     * Repair: at full effort, a component's damage falls by up to {@code REPAIR_RATE} per tick (slower when there is
     * little damage to find, and in proportion to the nutrients reaching it); undoing all the damage of the whole body
     * costs {@code REPAIR_COST} x the energy capacity.
     */
    static final float REPAIR_RATE = 3e-4f, REPAIR_COST = 0.15f;
    /**
     * Nutrient delivery: diffusion reaches this far (blocks) from the digestive organs, through the joints and into a
     * part's thickness; a heart adds rate x its volume (share of the body's) x {@code HEART_POWER}; moving muscles (and
     * beating cilia) add {@code MUSCLE_CIRCULATION} x their activity.
     */
    static final float DIFFUSION_REACH = 0.14f, HEART_POWER = 30, MUSCLE_CIRCULATION = 0.3f;
    /**
     * Digestion along the tract: what a stomach chamber misses passes on to the next, which digests it at this share of
     * the efficiency the food went in with; a connected intestine absorbs up to 15% more (as much as its absorbing room
     * matches the first chamber).
     */
    static final float CHAMBER_RESIDUAL = 0.5f, INTESTINE_BONUS = 0.15f;
    /**
     * External digestion: an everted stomach mixes poorly (this share of the efficiency), and loses enzymes and
     * nutrients to the water: a share of what it digests when pressed against something solid (a mat, the floor),
     * more in open water; secreting the enzymes costs this share of the bite more where more is lost.
     */
    static final float EVERTED_MIXING = 0.7f, EVERTED_LOSS_PRESSED = 0.15f, EVERTED_LOSS_OPEN = 0.45f, ENZYME_LOSS = 0.05f;
    /** Damage deaths by what failed: tissue of a vital part, the first stomach chamber, the gene network; parts lost. */
    private long tissueDeaths, organDeaths, networkDeaths, partsLost;
    /**
     * Out of water: wear per tick on every tissue, muscle and organ as it dries out and suffocates (with no repair a
     * founder lasts about a minute); how fast it falls (blocks/tick).
     */
    static final float DRY_WEAR = 1f / 1200, FALL = 0.06f;
    /** Deaths out of the water (dried out, suffocated). */
    private long strandedDeaths;

    /** Organisms that died out of the water so far. */
    public long strandedDeaths() {
        return strandedDeaths;
    }

    /** Whether the organism is out of the water (in air). */
    public boolean outOfWater(int i) {
        return dry[i] != 0;
    }

    /** {vital tissue, organ, network} deaths from damage, and parts lost to it, so far. */
    public long[] damageDeaths() {
        return new long[]{tissueDeaths, organDeaths, networkDeaths, partsLost};
    }

    /** Organisms killed by cancer, parts dropped by autotomy, deaths from autoimmune damage, so far. */
    public long cancerDeaths() {
        return cancerDeaths;
    }

    public long autotomies() {
        return autotomies;
    }

    public long autoimmuneDeaths() {
        return autoimmuneDeaths;
    }
    private final RandomGenerator random;

    long[] id = new long[16];
    double[] x = new double[16], y = new double[16], z = new double[16];
    float[] hx = new float[16], hy = new float[16], hz = new float[16];
    float[] cx = new float[16], cy = new float[16], cz = new float[16];
    float[] energy = new float[16], size = new float[16];
    /** Recent diet's pigment, -1 (green, algae) .. 1 (orange-red, carotenoids); fades without food. Not saved. */
    float[] diet = new float[16];
    int[] age = new int[16];
    byte[] state = new byte[16];
    short[] timer = new short[16];
    Genome[] genome = new Genome[16];
    /** Jointed organisms' moving bodies (null for one-part organisms). */
    BodyState[] body = new BodyState[16];
    /** The part cap bodies grow with (from the rules of the latest tick). */
    private int maxParts = Genome.Limits.DEFAULT_PARTS;
    /** Muscle control: before nervous systems, for every organism yet. */
    private final MuscleControl control = PreNeuralControl.INSTANCE;
    private final float[] slip = new float[3], currentNow = new float[3];
    private int detailed, simplified;
    private Genome.Limits rulesLimits = Genome.Limits.DEFAULT;
    private Rules currentRules = Rules.DEFAULT;
    private int livingNow;
    float[] nodes = new float[16 * STRIDE];
    /**
     * Undigested food in the stomach (energy units), the share of it that will become energy (the eater's efficiency
     * on what it ate, averaged over the stomach), waste waiting to be released, tick of the last spawning.
     */
    float[] gut = new float[16], gutQuality = new float[16], waste = new float[16];
    /** Blind-gut phase and the tick its expelling ends; stomach eversion (0 in .. 1 out); cancer burden (death at 1). */
    byte[] gutPhase = new byte[16];
    int[] expelUntil = new int[16];
    float[] eversion = new float[16], burden = new float[16];
    int[] lastSpawn = new int[16];
    /**
     * Damage per organism (0..1 each): its parts' tissue (one per part), their muscles (one per part: the first is the
     * cilia), its organs (in gene order), its gene network (last). See {@link #damageIndex}.
     */
    float[][] damage = new float[16][];
    /** Nutrients reaching each part (0..1), from the last thinking step. */
    float[][] supply = new float[16][];
    /** Stomach chambers after the first: food and its quality, in pairs. */
    float[][] chambers = new float[16][];
    /** Out of the water (1) or in it (0). */
    byte[] dry = new byte[16];
    /** Buoyancy speed, cached between thinking steps (NaN: to be worked out). */
    float[] buoyant = new float[16];
    /** How well cilia work where the organism is (temperature, the floor), from its last thinking step. */
    float[] ciliaHere = new float[16];
    /**
     * Each organism's switch outcomes, in its genome's switch order: what the network reads (category / thresholds),
     * NaN until drawn at its first thinking step (see {@link Switches}).
     */
    float[][] switchLevel = new float[16][];
    /** Fat per part (energy units), one entry for a one-part organism. */
    float[][] fat = new float[16][];
    private final Innovations innovations = new Innovations();
    private final Gametes gametes = new Gametes();
    private final Census census = new Census();
    private final float[] scratch = new float[STRIDE], flow = new float[3], scratchMatrix = new float[9];

    public Population(long seed) {
        this.random = RandomGeneratorFactory.of("L64X128MixRandom").create(seed);
    }

    // ---------------------------------------------------------------- storage

    public int count() {
        return count;
    }

    public long time() {
        return time;
    }

    public long births() {
        return births;
    }

    public long deaths() {
        return deaths;
    }

    public long deposits() {
        return deposits;
    }

    /** Organisms engulfed by others so far. */
    public long engulfed() {
        return engulfed;
    }

    public long splitBirths() {
        return splitBirths;
    }

    public long sexualBirths() {
        return sexualBirths;
    }

    public Innovations innovations() {
        return innovations;
    }

    Gametes gametes() {
        return gametes;
    }

    /** Gametes in the water now. */
    public int gameteCount() {
        return gametes.count;
    }

    /** Eggs fertilised, encounters refused as incompatible, gametes lost, fusions that failed as hybrids ({@link Hybrids}), so far. */
    public long[] gameteStats() {
        return new long[]{gametes.fusions(), gametes.incompatible(), gametes.expired(), gametes.inviable()};
    }

    public Census census() {
        return census;
    }

    public void setTime(long time) {
        this.time = time;
    }

    private void ensure(int n) {
        if (n <= id.length) return;
        int c = Math.max(n, id.length * 2);
        id = Arrays.copyOf(id, c);
        x = Arrays.copyOf(x, c);
        y = Arrays.copyOf(y, c);
        z = Arrays.copyOf(z, c);
        hx = Arrays.copyOf(hx, c);
        hy = Arrays.copyOf(hy, c);
        hz = Arrays.copyOf(hz, c);
        cx = Arrays.copyOf(cx, c);
        cy = Arrays.copyOf(cy, c);
        cz = Arrays.copyOf(cz, c);
        energy = Arrays.copyOf(energy, c);
        size = Arrays.copyOf(size, c);
        diet = Arrays.copyOf(diet, c);
        age = Arrays.copyOf(age, c);
        state = Arrays.copyOf(state, c);
        timer = Arrays.copyOf(timer, c);
        genome = Arrays.copyOf(genome, c);
        body = Arrays.copyOf(body, c);
        nodes = Arrays.copyOf(nodes, c * STRIDE);
        gut = Arrays.copyOf(gut, c);
        gutQuality = Arrays.copyOf(gutQuality, c);
        gutPhase = Arrays.copyOf(gutPhase, c);
        expelUntil = Arrays.copyOf(expelUntil, c);
        eversion = Arrays.copyOf(eversion, c);
        burden = Arrays.copyOf(burden, c);
        waste = Arrays.copyOf(waste, c);
        lastSpawn = Arrays.copyOf(lastSpawn, c);
        switchLevel = Arrays.copyOf(switchLevel, c);
        fat = Arrays.copyOf(fat, c);
        damage = Arrays.copyOf(damage, c);
        supply = Arrays.copyOf(supply, c);
        chambers = Arrays.copyOf(chambers, c);
        dry = Arrays.copyOf(dry, c);
        buoyant = Arrays.copyOf(buoyant, c);
        ciliaHere = Arrays.copyOf(ciliaHere, c);
        ensureLife(c);
    }

    /** Adds an organism (living unless {@code dead}); returns its index. */
    public int add(double px, double py, double pz, float bodySize, float bodyEnergy, int bodyAge, Genome g, boolean dead) {
        ensure(count + 1);
        int i = count++;
        id[i] = nextId++;
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        randomHeading(i);
        cx[i] = cy[i] = cz[i] = 0;
        size[i] = bodySize;
        energy[i] = bodyEnergy;
        diet[i] = 0;
        age[i] = bodyAge;
        state[i] = dead ? DEAD : ALIVE;
        timer[i] = 0;
        genome[i] = g;
        Phenotype ph = g.body().phenotype(maxParts);
        body[i] = ph.jointed() ? new BodyState(ph) : null;
        gut[i] = waste[i] = gutQuality[i] = eversion[i] = burden[i] = 0;
        gutPhase[i] = FEEDING;
        expelUntil[i] = 0;
        lastSpawn[i] = -SPAWN_PAUSE;
        switchLevel[i] = undrawn(g);
        fat[i] = new float[ph.n];
        Organs.Anatomy an = g.anatomy(maxParts);
        damage[i] = new float[2 * an.parts() + an.organs() + 1];
        supply[i] = new float[an.parts()];
        Arrays.fill(supply[i], 1);
        chambers[i] = new float[2 * Math.max(0, an.chambers().length - 1)];
        dry[i] = 0;
        buoyant[i] = Float.NaN;
        ciliaHere[i] = 1;
        initLife(i);
        if (body[i] != null) {
            // facing a random way, level
            double a = random.nextDouble() * Math.PI;
            body[i].q[0] = (float) Math.cos(a);
            body[i].q[2] = (float) Math.sin(a);
        }
        Arrays.fill(nodes, i * STRIDE, (i + 1) * STRIDE, 0f);
        return i;
    }

    /** A founder: a small organism with half its energy and a founder genome. */
    public int spawn(double px, double py, double pz, double hue) {
        return spawn(px, py, pz, hue, "blob");
    }

    /** A founder with a ready-made body ({@link Body#preset}: blob, worm, paddler, radial). */
    public int spawn(double px, double py, double pz, double hue, String bodyPlan) {
        return spawn(px, py, pz, hue, bodyPlan, false);
    }

    /** A founder; {@code sexual}: a hermaphrodite broadcast spawner ({@link Genome#founder(double, String, boolean)}). */
    public int spawn(double px, double py, double pz, double hue, String bodyPlan, boolean sexual) {
        return spawn(px, py, pz, hue, bodyPlan, sexual, false);
    }

    /** A founder; {@code predator}: engulfs smaller organisms it touches ({@link Genome#founder(double, String, boolean, boolean)}). */
    public int spawn(double px, double py, double pz, double hue, String bodyPlan, boolean sexual, boolean predator) {
        Genome g = Genome.founder(hue, bodyPlan, sexual, predator);
        float s = (float) (g.trait(Genome.Trait.MAX_SIZE) * 0.6);
        return add(px, py, pz, s, capacity(s) * tissue(g) * 0.9f, 0, g, false);
    }

    public void clear() {
        count = 0;
        gametes.clear();
    }

    public long id(int i) { return id[i]; }
    public double x(int i) { return x[i]; }
    public double y(int i) { return y[i]; }
    public double z(int i) { return z[i]; }
    public float size(int i) { return size[i]; }
    public float energy(int i) { return energy[i]; }
    /** The part cap bodies grow with (from the rules of the latest tick). */
    public int maxParts() {
        return maxParts;
    }

    /** Recent diet's pigment: -1 green (algae) .. 1 orange-red (carotenoid-rich food). */
    public float diet(int i) { return diet[i]; }
    public int age(int i) { return age[i]; }
    public boolean dead(int i) { return state[i] != ALIVE; }
    public Genome genome(int i) { return genome[i]; }
    /** A jointed organism's moving body, or null for one part. */
    public BodyState body(int i) { return body[i]; }
    /** Living jointed organisms ticked with full physics and with the simplified model, last tick. */
    public int detailed() { return detailed; }
    public int simplified() { return simplified; }

    /** Restores a jointed organism's orientation (w, x, y, z) after loading. */
    public void setOrientation(int i, float w, float x, float y, float z) {
        if (body[i] == null) return;
        float len = (float) Math.sqrt(w * w + x * x + y * y + z * z);
        if (len < 1e-6f) return;
        body[i].q[0] = w / len;
        body[i].q[1] = x / len;
        body[i].q[2] = y / len;
        body[i].q[3] = z / len;
    }
    public float node(int i, int n) { return nodes[i * STRIDE + n]; }
    /** Undigested food in the stomach (energy units). */
    public float gut(int i) { return gut[i]; }
    /** Fat in each part (energy units). */
    public float[] fat(int i) { return fat[i]; }

    /**
     * The rest of an organism's moving state, for saving: diet tint, waste not yet released, when it last spawned
     * (relative to its age), and the current it last sampled.
     */
    public float[] motion(int i) {
        Switches sw = genome[i].switches();
        float[] m = new float[7 + 2 * sw.count() + 4];
        m[m.length - 4] = gutQuality[i];
        m[m.length - 3] = gutPhase[i];
        m[m.length - 2] = eversion[i];
        m[m.length - 1] = burden[i];
        float[] head = {diet[i], waste[i], age[i] - lastSpawn[i], cx[i], cy[i], cz[i], sw.count()};
        System.arraycopy(head, 0, m, 0, head.length);
        for (int k = 0; k < sw.count(); k++) {
            m[7 + 2 * k] = sw.id(k);
            m[8 + 2 * k] = switchLevel[i][k];
        }
        return m;
    }

    private static float[] undrawn(Genome g) {
        float[] levels = new float[g.switches().count()];
        Arrays.fill(levels, Float.NaN);
        return levels;
    }

    /** Switch outcomes carried over to a changed genome, by switch ID (new switches undrawn). */
    private static float[] carry(float[] levels, Genome from, Genome to) {
        float[] out = undrawn(to);
        for (int k = 0; k < to.switches().count(); k++) {
            for (int j = 0; j < from.switches().count() && j < levels.length; j++) {
                if (from.switches().id(j) == to.switches().id(k)) out[k] = levels[j];
            }
        }
        return out;
    }

    /**
     * Draws an organism's switches (its first thinking step, after its network has sensed): each value within its
     * bounds plus its bias node's activity, then the category.
     */
    private void drawSwitches(int i, Genome g, int o) {
        Switches sw = g.switches();
        float[] levels = switchLevel[i];
        // sex first, so morph switches biased by the female input read the organism's own sex
        int sex = sw.sexIndex();
        if (sex >= 0 && Float.isNaN(levels[sex])) {
            int node = (int) sw.get(sex, Switches.BIAS_NODE);
            float bias = node >= 0 && node < g.nodes() ? nodes[o + node] : 0.5f;
            levels[sex] = sw.level(sex, sw.category(sex, sw.draw(sex, random, bias)));
        }
        nodes[o + Genome.IN_SEX] = female(i) ? 1 : 0;
        for (int k = 0; k < sw.count(); k++) {
            if (!Float.isNaN(levels[k])) continue;
            int node = (int) sw.get(k, Switches.BIAS_NODE);
            float bias = node >= 0 && node < g.nodes() ? nodes[o + node] : 0.5f;
            levels[k] = sw.level(k, sw.category(k, sw.draw(k, random, bias)));
        }
    }

    /** Sets the switch sensors: the sex switch to {@code female}, each morph to its own node, the first also to {@code morph}. */
    private void senseSwitches(int i, Genome g, int o) {
        Switches sw = g.switches();
        int[] switchNodes = g.switchNodes();
        float[] levels = switchLevel[i];
        nodes[o + Genome.IN_SEX] = female(i) ? 1 : 0;
        nodes[o + Genome.IN_MORPH] = 0;
        boolean first = true;
        for (int k = 0; k < sw.count(); k++) {
            if (sw.sex(k)) continue;
            float level = Float.isNaN(levels[k]) ? 0 : levels[k];
            if (switchNodes[k] >= 0) nodes[o + switchNodes[k]] = level;
            if (first) nodes[o + Genome.IN_MORPH] = level;
            first = false;
        }
    }

    /** The speed buoyancy gives it (blocks/tick, up positive). */
    public float buoyancy(int i) {
        // (worked out on thinking steps, when fat and developed sizes change, and whenever unknown)
        if (Float.isNaN(buoyant[i])) buoyant[i] = buoyancySpeed(i);
        return buoyant[i];
    }

    /** The sex drawn by the sex switch: female (its upper category) or male; male until drawn. */
    public boolean female(int i) {
        int k = genome[i].switches().sexIndex();
        return k >= 0 && switchLevel[i][k] >= 1;
    }

    /**
     * The category of the {@code nth} morph switch (0 .. its thresholds), -1 if not yet drawn or there is no such
     * switch.
     */
    public int morph(int i, int nth) {
        Switches sw = genome[i].switches();
        int k = sw.morphIndex(nth);
        if (k < 0 || Float.isNaN(switchLevel[i][k])) return -1;
        return Math.round(switchLevel[i][k] * sw.thresholds(k));
    }

    /** Whether the organism's switches have been drawn (from its first thinking step on). */
    public boolean switchesDrawn(int i) {
        for (float level : switchLevel[i]) if (Float.isNaN(level)) return false;
        return true;
    }

    /** Restores {@link #motion}. */
    public void restoreMotion(int i, float[] m) {
        if (m == null || m.length < 6) return;
        diet[i] = m[0];
        waste[i] = m[1];
        lastSpawn[i] = age[i] - (int) m[2];
        cx[i] = m[3];
        cy[i] = m[4];
        cz[i] = m[5];
        Switches sw = genome[i].switches();
        if (m.length == 8) {
            // saved when sex and morph were drawn values (sex, then one morph): categorised by today's switches
            int sex = sw.sexIndex(), morph = sw.morphIndex(0);
            if (sex >= 0) switchLevel[i][sex] = sw.level(sex, sw.category(sex, m[6]));
            if (morph >= 0) switchLevel[i][morph] = sw.level(morph, sw.category(morph, m[7]));
        } else if (m.length >= 7) {
            int n = (int) m[6];
            if (m.length >= 8 + 2 * n) gutQuality[i] = m[7 + 2 * n];
            if (m.length >= 11 + 2 * n) {
                gutPhase[i] = (byte) Math.clamp((int) m[8 + 2 * n], 0, 2);
                eversion[i] = Math.clamp(m[9 + 2 * n], 0f, 1f);
                burden[i] = Math.max(0, m[10 + 2 * n]);
            }
            for (int j = 0; j < n && 8 + 2 * j < m.length; j++) {
                for (int k = 0; k < sw.count(); k++) if (sw.id(k) == (int) m[7 + 2 * j]) switchLevel[i][k] = m[8 + 2 * j];
            }
        }
    }

    /** The cancer burden (death at 1). */
    public float burden(int i) {
        return burden[i];
    }

    /** How far the stomach is everted (0 in .. 1 out). */
    public float eversion(int i) {
        return eversion[i];
    }

    /** The gut's phase: feeding, digesting, expelling (a through-gut is always feeding). */
    public int gutPhase(int i) {
        return gutPhase[i];
    }

    /**
     * Where an opening is (world, blocks): on its body node's first part, at the point of its face its genes say,
     * turned with the body (into {@code out} at {@code at}).
     */
    public void openingPosition(int i, int k, double[] out, int at) {
        Genome g = genome[i];
        Openings op = g.openings();
        Phenotype ph = g.body().phenotype(maxParts);
        int part = ph.partOf(op.node(k));
        BodyState b = body[i];
        float s = size[i];
        int face = op.face(k), normal = face / 2, bAxis = (normal + 1) % 3, cAxis = (normal + 2) % 3;
        float[] local = openingLocal;
        // (on the part as it is now: developed, its units grown, stretched)
        local[normal] = (face % 2 == 0 ? 1 : -1) * ph.half[part * 3 + normal] * (b == null ? 1 : b.dim[part * 3 + normal]);
        local[bAxis] = op.get(k, Openings.U) * ph.half[part * 3 + bAxis] * (b == null ? 1 : b.dim[part * 3 + bAxis]);
        local[cAxis] = op.get(k, Openings.V) * ph.half[part * 3 + cAxis] * (b == null ? 1 : b.dim[part * 3 + cAxis]);
        double px = x[i], py = y[i], pz = z[i];
        if (b == null) {
            out[at] = px + local[0] * s;
            out[at + 1] = py + local[1] * s;
            out[at + 2] = pz + local[2] * s;
            return;
        }
        float[] q = BodyPhysics.matrix(b.q, openingQ), r = openingR;
        Phenotype.mul(q, 0, b.rotation, part * 9, r, 0);
        for (int a = 0; a < 3; a++) {
            float centre = q[a * 3] * b.position[part * 3] + q[a * 3 + 1] * b.position[part * 3 + 1] + q[a * 3 + 2] * b.position[part * 3 + 2];
            float point = r[a * 3] * local[0] + r[a * 3 + 1] * local[1] + r[a * 3 + 2] * local[2];
            out[at + a] = (a == 0 ? px : a == 1 ? py : pz) + (centre + point) * s;
        }
    }

    private final double[] openingAt = new double[3];
    private final float[] openingLocal = new float[3], openingQ = new float[9], openingR = new float[9], stomachDir = new float[3];

    /** Releases the organism's waste at its waste opening. */
    private void expel(int i, Habitat habitat) {
        if (waste[i] <= 0) return;
        int k = genome[i].openings().wasteOpening();
        if (k >= 0) openingPosition(i, k, openingAt, 0);
        else {
            openingAt[0] = x[i];
            openingAt[1] = y[i];
            openingAt[2] = z[i];
        }
        habitat.excrete((int) Math.floor(openingAt[0]), (int) Math.floor(openingAt[1]), (int) Math.floor(openingAt[2]), waste[i]);
        waste[i] = 0;
    }

    /** Food into the stomach, with the efficiency the eater digests it at (the stomach's quality averages). */
    private void swallow(int i, float amount, float efficiency) {
        if (amount <= 0) return;
        gutQuality[i] = (gutQuality[i] * gut[i] + efficiency * amount) / (gut[i] + amount);
        gut[i] += amount;
    }

    /** Restores a loaded organism's stomach and fat. */
    public void restoreOrgans(int i, float stomach, float[] partFat) {
        buoyant[i] = Float.NaN;
        gut[i] = Math.max(0, stomach);
        if (partFat != null) System.arraycopy(partFat, 0, fat[i], 0, Math.min(partFat.length, fat[i].length));
    }

    /** A part's fat as a share of the organism's volume (size cubed). */
    public float fatShare(int i, int part) {
        float s = size[i];
        return fat[i][part] / FAT_ENERGY / (s * s * s);
    }

    /** The size the organism looks: its body plus its fat (one-part organisms). */
    public float displaySize(int i) {
        float total = 0;
        for (int p = 0; p < fat[i].length; p++) total += fatShare(i, p);
        return size[i] * (float) Math.cbrt(1 + total);
    }

    /** Net buoyancy of tissue and its fat, per unit of size cubed: fat (lighter than water) lifts, tissue sinks. */
    static float netBuoyancy(float volume, float fatShare) {
        return (1 - FAT_DENSITY) * fatShare - TISSUE_EXCESS * volume;
    }

    /** As {@link #netBuoyancy(float, float)} for tissue {@code excess} denser than water (watery tissue less, mineral more). */
    static float netBuoyancy(float volume, float fatShare, float excess) {
        return (1 - FAT_DENSITY) * fatShare - excess * volume;
    }

    /**
     * The speed buoyancy gives an organism (blocks/tick, up positive): the terminal speed of a body of its size whose
     * net buoyancy (fat against tissue) is balanced by quadratic drag, sqrt(2 g |b| s). Shared by every model, so a
     * jointed body swims the same with full or simplified physics.
     */
    float buoyancySpeed(int i) {
        float b = 0;
        Phenotype ph = genome[i].body().phenotype(maxParts);
        BodyState state = body[i];
        for (int p = 0; p < fat[i].length && p < ph.n; p++) {
            b += netBuoyancy(state == null ? ph.volume[p] : BodyPhysics.volume(ph, state, p), fatShare(i, p), ph.excess[p]);
        }
        // its own regulation (ions, gas, oils)
        b += (float) genome[i].trait(Genome.Trait.BUOYANCY) * REGULATION;
        b += bladderLift(genome[i], size[i]); // (kinds of life: gas bladders)
        return Math.signum(b) * (float) Math.sqrt(2 * BodyPhysics.GRAVITY * Math.abs(b) * size[i]);
    }

    /** A part's fat capacity (energy units). */
    private float fatCapacity(Phenotype ph, int p, float s) {
        return ph.fatCap[p] * ph.volume[p] * s * s * s * FAT_ENERGY;
    }

    /** Energy a body of this size can hold (proportional to its volume). */
    public static float capacity(float s) {
        return 400f * s * s * s;
    }

    /**
     * Living tissue's weight in energy capacity and upkeep: 1 for ordinary tissue; watery tissue (jelly, mesoglea) is
     * cheap volume, holding and costing little (a quarter at the extreme: a jellyfish is mostly water).
     */
    float tissue(Genome g) {
        return g.body().phenotype(maxParts).tissue;
    }

    /** Energy an organism can hold: {@link #capacity(float)} for its size, less for watery tissue. */
    public float capacityOf(int i) {
        return capacity(size[i]) * tissue(genome[i]);
    }

    /**
     * Cilia lose their grip on the water as bodies grow: their thrust follows the ciliated surface while a body's drag
     * and mass grow faster, and real cilia work only at low Reynolds number (a few centimetres is about their limit;
     * ctenophores, the largest animals swimming by cilia, are slow). Scaled to the game's sizes, which are larger: at
     * {@value #CILIA_SCALE} blocks they give half their small-body push, a quarter of that at twice the size, little
     * beyond, so muscles are the better deal for big bodies.
     */
    static float ciliaSize(float s) {
        float r = s / CILIA_SCALE;
        return 1 / (1 + r * r * r);
    }

    /** The size at which cilia give half their push (blocks). */
    static final float CILIA_SCALE = 0.3f;

    /**
     * Cilia in water of this temperature (°C): cold water is more viscous (1.8 mPa·s at 0 °C, 1.1 at 15, 0.8 at 30), so
     * the same beat moves less of it (relative to 15 °C; at most 1.3).
     */
    static float ciliaTemperature(float celsius) {
        return Math.clamp((float) Math.exp(0.0245 * (celsius - 15)), 0.3f, 1.3f);
    }

    /** Cilia against a strong current: turbulence and shear strip the thin layer of water they work in. */
    static float ciliaCurrent(float cx, float cy, float cz) {
        float r = (cx * cx + cy * cy + cz * cz) / (CILIA_CURRENT * CILIA_CURRENT);
        return 1 / (1 + r);
    }

    /** A current this strong (blocks/tick) halves the cilia's effect. */
    static final float CILIA_CURRENT = 0.08f;
    /** What an outer skeleton costs: growing it (×(1 + this × mineral share) the tissue's cost), and its upkeep (× basal). */
    static final float SKELETON_GROWTH = 5, SKELETON_UPKEEP = 2;
    /**
     * What a rigid cell wall adds to the cost of new tissue (3 December 2026): every new cell builds its wall too, and
     * cellulose and other wall polymers are a third to half of a walled cell's dry mass (plants, algae, fungi), so
     * walled tissue costs this much more to grow.
     */
    static final float WALL_GROWTH = 0.4f;

    private void randomHeading(int i) {
        double a = random.nextDouble() * Math.PI * 2, v = random.nextDouble() * 2 - 1, r = Math.sqrt(1 - v * v);
        hx[i] = (float) (Math.cos(a) * r);
        hy[i] = (float) v * 0.5f;
        hz[i] = (float) (Math.sin(a) * r);
    }

    // ---------------------------------------------------------------- simulation

    /** Advances every organism one tick. */
    public void tick(Habitat habitat, Rules rules) {
        time++;
        maxParts = rules.limits().maxParts();
        rulesLimits = rules.limits();
        detailed = simplified = 0;
        int interval = rules.thinkInterval();
        int living = 0;
        producersLiving = 0;
        for (int i = 0; i < count; i++) {
            if (state[i] != ALIVE) continue;
            living++;
            if (lineage(genome[i]).grazeable()) producersLiving++; // (kinds of life: grazers bite living producers)
        }
        countCells(living);
        indexBodies(living);
        indexCorpses(habitat);
        int n = count; // children added this tick wait for the next
        for (int i = 0; i < n; i++) {
            if (state[i] == ALIVE) {
                if ((id[i] + time) % interval == 0 && think(i, habitat, rules, interval, living)) living++;
                if (state[i] == ALIVE) live(i, habitat, rules);
            } else if (state[i] == DEAD) {
                sink(i, habitat);
            }
        }
        compact();
        currentRules = rules;
        livingNow = living;
        gametes.tick(habitat, time, random, rules.compatibility(), this);
        compact();
        if (time % Census.INTERVAL == 0) census.take(this, rules.compatibility(), time);
    }

    /**
     * A fertilised egg becomes an organism: the egg and sperm's energy, a recombined (and mutated) genome. Population
     * control applies as to splitting: at the hard cap, or where the cell is crowded, the zygote doesn't make it (its
     * energy goes to the water's nutrients).
     */
    void zygote(double px, double py, double pz, float zygoteEnergy, Genome mother, Genome father, Habitat habitat) {
        zygote(px, py, pz, zygoteEnergy, mother, father, habitat, 1);
    }

    /** As above; {@code fertility}: the hybrid's ({@link Hybrids#fertility} of its parents' distance). */
    void zygote(double px, double py, double pz, float zygoteEnergy, Genome mother, Genome father, Habitat habitat, float fertility) {
        Rules rules = currentRules;
        boolean crowded = rules.control().density() && crowdAt(px, py, pz, rules) >= 1;
        if (rules.control().hard() && livingNow >= rules.maxPopulation() || crowded) {
            habitat.excrete((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz), zygoteEnergy);
            return;
        }
        livingNow++;
        Genome g = Genome.cross(mother, father, random, rulesLimits).mutate(random, rulesLimits, innovations);
        g.hybridFertility = Math.clamp(fertility, 0, 1);
        float s = Math.max(0.02f, (float) Math.cbrt(zygoteEnergy / (capacity(1) * 0.9f)));
        add(px, py, pz, s, Math.min(capacity(s) * tissue(g), zygoteEnergy), 0, g, false);
        census.book().born(mother, g, true); // (species bookkeeping: the egg's parent is the lineage)
        births++;
        sexualBirths++;
    }

    // ---------------------------------------------------------------- organs, damage and repair

    /** Where component damage is kept: a part's tissue, a part's muscle, an organ, the network. */
    public static int damageIndex(Organs.Anatomy an, char kind, int k) {
        int n = an.parts();
        return switch (kind) {
            case 't' -> k;
            case 'm' -> n + k;
            case 'o' -> 2 * n + k;
            default -> 2 * n + an.organs();
        };
    }

    /** Damage per component (see {@link #damageIndex}). */
    public float[] damage(int i) {
        return damage[i];
    }

    /** Nutrients reaching each part (0..1), from the last thinking step. */
    public float[] supply(int i) {
        return supply[i];
    }

    /** Keeps an organism's per-component arrays the shape its anatomy needs (after loading or a change of genome). */
    private void fitOrgans(int i, Organs.Anatomy an) {
        int need = 2 * an.parts() + an.organs() + 1;
        if (damage[i] == null || damage[i].length != need) {
            float[] d = new float[need];
            if (damage[i] != null && damage[i].length > 0) d[need - 1] = damage[i][damage[i].length - 1];
            damage[i] = d;
        }
        if (supply[i] == null || supply[i].length != an.parts()) {
            supply[i] = new float[an.parts()];
            Arrays.fill(supply[i], 1);
        }
        int later = 2 * Math.max(0, an.chambers().length - 1);
        if (chambers[i] == null || chambers[i].length != later) chambers[i] = chambers[i] == null ? new float[later] : Arrays.copyOf(chambers[i], later);
    }

    /** Damage carried to a changed genome: parts by index, organs by innovation ID, the network as it is. */
    private float[] carryDamage(float[] d, Genome from, Genome to) {
        Organs.Anatomy a = from.anatomy(maxParts), b = to.anatomy(maxParts);
        float[] out = new float[2 * b.parts() + b.organs() + 1];
        if (d == null || d.length != 2 * a.parts() + a.organs() + 1) return out;
        int parts = Math.min(a.parts(), b.parts());
        for (int p = 0; p < parts; p++) {
            out[p] = d[p];
            out[b.parts() + p] = d[a.parts() + p];
        }
        for (int k = 0; k < b.organs(); k++) {
            for (int j = 0; j < a.organs(); j++) if (from.organs().id(j) == to.organs().id(k)) out[2 * b.parts() + k] = d[2 * a.parts() + j];
        }
        out[out.length - 1] = d[d.length - 1];
        return out;
    }

    /**
     * Food along the tract: each connected chamber digests at its own speed (its volume, the digestion and peristalsis
     * genes, less its damage); what it digests becomes energy at the food's efficiency (more with a connected
     * intestine), and what it misses passes to the next chamber, which gets a second, poorer go at it; after the last,
     * it is waste.
     */
    private void digest(int i, Genome g, Organs.Anatomy an, float cap) {
        int[] ch = an.chambers();
        if (ch.length == 0) return;
        float[] later = chambers[i], dmg = damage[i];
        int organs = 2 * an.parts();
        float absorb = 1;
        if (an.throughGut()) {
            absorb += INTESTINE_BONUS * Math.min(1, an.absorbing / Math.max(1e-4f, an.firstChamber())) * (1 - dmg[organs + an.intestine()]);
        }
        float speed = (float) g.trait(Genome.Trait.DIGESTION) * cap * (1 + (float) g.trait(Genome.Trait.PERISTALSIS));
        for (int c = 0; c < ch.length; c++) {
            float amount = c == 0 ? gut[i] : later[2 * c - 2], quality = c == 0 ? gutQuality[i] : later[2 * c - 1];
            if (amount <= 0) continue;
            float q = Math.clamp(quality * absorb, 0.01f, 0.98f);
            float d = Math.min(amount, speed * an.volume(ch[c]) * (1 - dmg[organs + ch[c]]));
            d = Math.min(d, Math.max(0, cap - energy[i]) / q);
            if (d <= 0) continue;
            energy[i] += d * q;
            float rest = d * (1 - q);
            if (c + 1 < ch.length) {
                int at = 2 * c;
                float held = later[at], second = Math.max(0, quality) * CHAMBER_RESIDUAL;
                later[at + 1] = (later[at + 1] * held + second * rest) / (held + rest);
                later[at] = held + rest;
            } else {
                waste[i] += rest;
            }
            if (c == 0) gut[i] = amount - d;
            else later[2 * c - 2] = amount - d;
        }
    }

    /** What a part's muscle can do (0..1): the room its organs leave it, less damage to the muscle and its tissue. */
    private float muscle(int i, Organs.Anatomy an, int p) {
        float[] d = damage[i];
        return Math.min(1, an.muscleShare(p) / 0.7f) * (1 - d[an.parts() + p]) * (1 - 0.5f * d[p]);
    }

    /** How damaged the organism is overall (0..1): its tissue's mean damage by volume, or its network's if higher. */
    public float damageLevel(int i) {
        Organs.Anatomy an = genome[i].anatomy(maxParts);
        float[] d = damage[i];
        if (d == null || d.length != 2 * an.parts() + an.organs() + 1) return 0;
        float mean = 0;
        for (int p = 0; p < an.parts(); p++) mean += d[p] * an.body.volume[p];
        return Math.clamp(Math.max(mean, d[d.length - 1]), 0f, 1f);
    }

    /** Fat held as a share of what the parts can hold. */
    private float fatLevel(int i, float s) {
        Phenotype ph = genome[i].body().phenotype(maxParts);
        float held = 0, room = 0;
        for (int p = 0; p < ph.n && p < fat[i].length; p++) {
            held += fat[i][p];
            room += fatCapacity(ph, p, s);
        }
        return room > 0 ? Math.clamp(held / room, 0f, 1f) : 0;
    }

    /** New tissue dilutes damage: the old share of the volume keeps it (the network, half as much). */
    private void dilute(int i, float old) {
        float[] d = damage[i];
        if (d == null) return;
        for (int k = 0; k < d.length - 1; k++) d[k] *= old;
        d[d.length - 1] *= (float) Math.sqrt(old);
    }

    /**
     * Damage, delivery and repair, on thinking steps: what reaches each part (diffusion, hearts, moving muscles), what
     * wears each component, what repair undoes and its cost; then what fails. A failed muscle stops until repaired; a
     * failed part is lost (left as a stub that may regrow), unless it is vital; a failed first stomach chamber, vital
     * part or network kills.
     */
    private void maintain(int i, Genome g, Organs.Anatomy an, int interval, float s, float cap, float metabolism) {
        float[] d = damage[i], sup = supply[i];
        int n = an.parts(), m = an.organs(), o = i * STRIDE, net = d.length - 1;
        Phenotype ph = an.body;
        BodyState b = body[i];
        float beat = nodes[o + Genome.OUT_CILIA] * (float) g.trait(Genome.Trait.CILIA_POWER);
        // delivery
        float pump = 0;
        for (int k : an.hearts()) pump += an.rate(k) * (1 - d[2 * n + k]) * an.volume(k) * HEART_POWER;
        for (int p = 0; p < n; p++) {
            float diffusion = Math.min(1, DIFFUSION_REACH / Math.max(1e-4f, an.reach(p) * s));
            float moving = MUSCLE_CIRCULATION * (b != null && p > 0 ? Math.abs(b.activation[p]) : beat);
            // (what a part takes in through its own surface needs no delivery: each part of a body fed through its skin
            // or sole feeds itself, so a flat one needs no heart)
            sup[p] = Math.min(1, diffusion + pump + moving + selfFed[i]);
        }
        // repair effort: the genes' share and the network's call, as far as the energy allows (a body short of energy
        // lets its soma go: less repair below 80% of capacity, none below 30%)
        float effort = (float) g.trait(Genome.Trait.REPAIR) * (0.5f + nodes[o + Genome.OUT_REPAIR]) * Math.clamp((energy[i] / cap - 0.3f) / 0.5f, 0f, 1f);
        effort *= oxygen[i]; // (repair runs on aerobic energy: a suffocating body can't keep up)
        // the skeleton's mineral store, and broken joints: their wounds, bleeding and healing (format -12)
        skeleton(i, ph, b, d, n, effort, interval, s, cap);
        float wear = WEAR * metabolism * interval, starving = energy[i] < 0.1f * cap ? STARVING_WEAR * interval : 0;
        float cancer = CANCER_WEAR * burden[i] * interval, repaired = 0;
        for (int p = 0; p < n; p++) {
            float shortfall = SHORTAGE_WEAR * (1 - sup[p]) * interval;
            float partVolume = ph.volume[p] * s * s * s;
            float fatShare = p < fat[i].length && partVolume > 0 ? fat[i][p] / FAT_ENERGY / partVolume : 0;
            d[p] += wear + FAT_WEAR * Math.max(0, fatShare - 0.25f) * interval + shortfall + starving + cancer;
            // (the core's muscle is its cilia, and its hydrostatic muscle if it has one)
            float activity = p == 0 ? (b != null && b.body.hydro[0] != 0 ? Math.max(beat, b.activation[0]) : beat) : b != null ? Math.abs(b.activation[p]) : 0;
            d[n + p] += MUSCLE_WEAR * activity * interval + shortfall + starving;
            repaired += repair(d, p, effort, sup[p], interval) * ph.volume[p];
            repaired += repair(d, n + p, effort, sup[p], interval) * ph.volume[p] * an.muscleShare(p);
        }
        for (int k = 0; k < m; k++) {
            int host = an.span(k)[0];
            float shortfall = SHORTAGE_WEAR * (1 - sup[host]) * interval;
            d[2 * n + k] += wear + shortfall + starving + cancer + (an.type(k) == Organs.HEART ? HEART_WEAR * an.rate(k) * an.rate(k) * interval : 0);
            repaired += repair(d, 2 * n + k, effort, sup[host], interval) * an.volume(k);
        }
        // the network: somatic drift, which repair can slow but not undo
        d[net] += NETWORK_WEAR * metabolism * interval * (1 - 0.75f * Math.min(1, effort)) + 0.5f * (cancer + starving);
        energy[i] -= repaired * REPAIR_COST * cap;
        for (int k = 0; k < d.length; k++) d[k] = Math.clamp(d[k], 0f, 1f);
        if (b != null) for (int p = 0; p < n; p++) b.strength[p] = muscle(i, an, p);
        // failures
        if (dry[i] != 0 && (d[0] >= 1 || d[d.length - 1] >= 1 || an.chambers().length > 0 && d[2 * n + an.chambers()[0]] >= 1)) strandedDeaths++;
        if (d[net] >= 1) {
            networkDeaths++;
            die(i);
            return;
        }
        int[] ch = an.chambers();
        if (ch.length > 0 && d[2 * n + ch[0]] >= 1) {
            organDeaths++;
            die(i);
            return;
        }
        for (int p = 0; p < n; p++) {
            if (d[p] < 1) continue;
            if (an.vital(p) || b == null) {
                tissueDeaths++;
                die(i);
                return;
            }
            // lost: a stub in poor condition, which may grow back
            b.scale[p] = Math.min(b.scale[p], 0.05f);
            b.condition[p] = 1;
            d[p] = 0.5f;
            partsLost++;
        }
    }

    /** Repairs one component; returns the damage undone. */
    private static float repair(float[] d, int k, float effort, float supply, int interval) {
        if (d[k] <= 0 || effort <= 0) return 0;
        float r = Math.min(d[k], REPAIR_RATE * effort * supply * Math.min(1, d[k] * 10) * interval);
        d[k] -= r;
        return r;
    }

    /** Organ state for saving: the damage (prefixed by its length), then the later stomach chambers' contents. */
    public float[] organState(int i) {
        float[] d = damage[i] == null ? new float[0] : damage[i], c = chambers[i] == null ? new float[0] : chambers[i];
        float[] out = new float[1 + d.length + c.length];
        out[0] = d.length;
        System.arraycopy(d, 0, out, 1, d.length);
        System.arraycopy(c, 0, out, 1 + d.length, c.length);
        return out;
    }

    /** Restores {@link #organState} (ignored if the anatomy no longer matches). */
    public void restoreOrganState(int i, float[] in) {
        if (in == null || in.length < 1) return;
        int n = (int) in[0];
        Organs.Anatomy an = genome[i].anatomy(maxParts);
        if (n == 2 * an.parts() + an.organs() + 1 && 1 + n <= in.length) {
            damage[i] = Arrays.copyOfRange(in, 1, 1 + n);
            for (int k = 0; k < n; k++) damage[i][k] = Math.clamp(damage[i][k], 0f, 1f);
        }
        int later = 2 * Math.max(0, an.chambers().length - 1);
        if (in.length - 1 - n == later && later > 0) chambers[i] = Arrays.copyOfRange(in, 1 + n, in.length);
    }

    /** Moving, digesting and paying. */
    private void live(int i, Habitat habitat, Rules rules) {
        Genome g = genome[i];
        Phenotype form = g.body().phenotype(maxParts);
        float s = size[i], tissue = form.tissue, cap = capacity(s) * tissue;
        Organs.Anatomy an = g.anatomy(maxParts);
        fitOrgans(i, an);
        // digestion: food passes along the stomach chambers, turning into energy (most of it) and waste
        digest(i, g, an, cap);
        float gutCap = an.firstChamber() * cap;
        if (dry[i] != 0) {
            // out of the water: no swimming, no current, no buoyancy; it falls and dries out (see ashore: water loss,
            // the moist skin it breathes through failing, overheating in the sun)
            ashore(i);
            if (body[i] != null) body[i].velocity[0] = body[i].velocity[1] = body[i].velocity[2] = 0;
            float metabolism = (float) g.trait(Genome.Trait.METABOLISM) * thermalRate[i];
            // (kinds of life: a land lineage drying out falls dormant, its metabolism nearly stopped)
            burn[i] = metabolism * BASAL * s * s * tissue * dormancy(i, g);
            energy[i] -= burn[i] * (1 + (1 - oxygen[i]) * (ANAEROBIC - 1));
            boolean land = lineage(g).terrestrial();
            if (attached[i] <= 0) {
                // a land lineage creeps over the ground while moist (amoeboid, at its cilia's pace); the rest just fall
                float creep = land && contactArea[i] > 0 && !dormant(i, g)
                        ? nodes[i * STRIDE + Genome.OUT_CILIA] * (float) g.trait(Genome.Trait.CILIA_POWER) * SWIM * 0.3f * thermalPerf[i] * moist(i) : 0;
                if (!move(i, habitat, hx[i] * creep, -FALL, hz[i] * creep, true)) return;
            }
            age[i]++;
            if (energy[i] <= 0) {
                if (!land) strandedDeaths++;
                die(i);
            }
            return;
        }
        if (hydration[i] < 1) hydration[i] = Math.min(1, hydration[i] + REWET);
        burn[i] = 0;
        // a stomach stretched past its capacity costs energy and slows the organism
        float overfill = gutCap > 0 && gut[i] > gutCap ? (gut[i] - gutCap) / gutCap : 0;
        float beat = nodes[i * STRIDE + Genome.OUT_CILIA] * (float) g.trait(Genome.Trait.CILIA_POWER);
        // cilia: weaker on bigger bodies, in cold water, strong currents and on rough floors; more ciliated surface more
        float speed = beat * SWIM / (0.5f + s) / (1 + overfill) * muscle(i, an, 0) * ciliaSize(s) * form.ciliated * ciliaHere[i]
                * ciliaCurrent(cx[i], cy[i], cz[i]);
        // (spines drag, and a heavy shell or skeleton has to be carried: format -12)
        speed *= form.coverSpeed;
        // (a filter apparatus takes room from the cilia; held fast, the cilia pump water instead of moving the body)
        speed *= 1 - FILTER_ROOM * (float) g.trait(Genome.Trait.FILTER);
        boolean held = attached[i] > 0;
        float rise = 0;
        float metabolism = (float) g.trait(Genome.Trait.METABOLISM) * thermalRate[i];
        BodyState b = body[i];
        if (b != null) {
            for (int p = 0; p < b.fatShare.length; p++) b.fatShare[p] = fatShare(i, p);
            // cilia beat along the body's forward axis (+x); muscles and drag add their own motion
            float[] q = BodyPhysics.matrix(b.q, scratchMatrix);
            hx[i] = q[0];
            hy[i] = q[3];
            hz[i] = q[6];
            slip[0] = hx[i] * speed;
            slip[1] = hy[i] * speed + rise + buoyancy(i);
            slip[2] = hz[i] * speed;
            currentNow[0] = cx[i];
            currentNow[1] = cy[i];
            currentNow[2] = cz[i];
            float muscleCost;
            if (habitat.detailed(x[i], y[i], z[i])) {
                muscleCost = BodyPhysics.full(b.body, b, s, currentNow, slip, metabolism, control, nodes, i * STRIDE, g.nodes());
                // every part against the blocks (only here: simplified bodies keep the centre-only bounce)
                if (!held) {
                    BodyPhysics.collide(b.body, b, s, x[i], y[i], z[i], currentNow, slip, habitat);
                    BodyPhysics.measureCrawl(b.body, b, s);
                }
                detailed++;
            } else {
                // (lying on the floor, it crawls as it was measured to under full physics)
                muscleCost = BodyPhysics.simplified(b.body, b, s, currentNow, slip, metabolism, contactArea[i] > 0 && !held);
                simplified++;
            }
            energy[i] -= muscleCost;
            burn[i] = muscleCost;
            if (held) {
                // held fast: the parts still move about the body, the body stays where it is (moving against the water
                // at the current's speed: the current pushes on it, bends and can break its parts; 3 December 2026)
                b.velocity[0] = -cx[i];
                b.velocity[1] = -cy[i];
                b.velocity[2] = -cz[i];
            } else if (!move(i, habitat, cx[i] + slip[0] + b.velocity[0] + b.push[0], cy[i] + slip[1] + b.velocity[1] + b.push[1],
                    cz[i] + slip[2] + b.velocity[2] + b.push[2], true)) return;
            b.push[0] = b.push[1] = b.push[2] = 0;
        } else {
            // tissue is a little denser than water, fat lighter: the balance lifts or sinks it
            rise += buoyancy(i);
            if (!held && !move(i, habitat, hx[i] * speed + cx[i], hy[i] * speed + cy[i] + rise, hz[i] * speed + cz[i], true)) return;
        }
        float regulation = (float) Math.abs(g.trait(Genome.Trait.BUOYANCY)) * REGULATION_COST;
        // the organs' keep: the stomach (its size), peristalsis, a through-gut's length, an everted stomach, the enzymes
        // for each food invested in, tumour suppression and the immune system
        float organs = (float) (an.upkeep + g.trait(Genome.Trait.PERISTALSIS) * PERISTALSIS_UPKEEP
                + eversion[i] * EVERTED_UPKEEP + Math.max(0, g.enzymeBreadth() - 1) * ENZYME_UPKEEP
                + g.trait(Genome.Trait.SUPPRESSION) * SUPPRESSION_UPKEEP + g.trait(Genome.Trait.IMMUNITY) * IMMUNITY_UPKEEP
                + (form.mineralVolume + mineralExtra[i]) * SKELETON_UPKEEP + lifeUpkeep(g) + form.skinUpkeep + g.mouth(maxParts).upkeep());
        // (cilia carrying a heavy body work harder)
        float burnt = metabolism * BASAL * s * s * (tissue + 3 * overfill + regulation + organs)
                + beat * beat * SWIM_COST * s * s / (float) g.trait(Genome.Trait.CILIA_EFFICIENCY) * form.heaviness;
        energy[i] -= burnt;
        // what it burns needs oxygen (1 g per unit); the share it couldn't breathe is met anaerobically, at a much
        // poorer yield per unit of food
        burn[i] += burnt;
        energy[i] -= burn[i] * (1 - oxygen[i]) * (ANAEROBIC - 1);
        waste[i] += burnt * METABOLIC_WASTE;
        // crowding: stress (oxygen, waste) drains a share of the body's reserve, which even plenty of food can't
        // outpace in a packed cell
        float crowd = crowding(i, rules) - 1;
        if (crowd > 0) energy[i] -= (float) rules.crowdingCost() * crowd * CROWDING_DRAIN * cap;
        age[i]++; // (kept for display only: nothing reads it as a clock)
        if (energy[i] <= 0) die(i);
        else if (burden[i] >= 1) {
            cancerDeaths++;
            die(i);
        }
    }

    /**
     * Moves an organism through the water; it can't pass into solid ground or out of the water (it bounces back).
     * Returns false if its block isn't loaded (it waits, frozen).
     */
    private boolean move(int i, Habitat habitat, double dx, double dy, double dz, boolean living) {
        int ox = (int) Math.floor(x[i]), oy = (int) Math.floor(y[i]), oz = (int) Math.floor(z[i]);
        double nx = x[i] + dx, ny = y[i] + dy, nz = z[i] + dz;
        int bx = (int) Math.floor(nx), by = (int) Math.floor(ny), bz = (int) Math.floor(nz);
        if (bx != ox || by != oy || bz != oz) {
            Habitat.Medium m = habitat.medium(bx, by, bz);
            if (m == Habitat.Medium.UNLOADED) return false;
            if (living && by > oy && (bx != ox || bz != oz) && m == Habitat.Medium.AIR && habitat.medium(ox, by, oz) == Habitat.Medium.AIR
                    && !climbsOut(i, habitat, ox, oy, oz)) {
                // rising through the surface while moving sideways (over a shore's edge, diagonally from a water cell
                // into the air above the land beside it): the surface stops the rise first, as it stops a rise
                // straight up, and the sideways move is then judged at the water's level (into the bank: a bounce).
                // Taking both at once let buoyancy and the current lift floaters pressed against a shore out over it
                // (28 of 30 in the beach GameTest): a corner artefact, not a way out. Leaving the water takes the
                // waves (surf) or a body on the floor reaching up over the edge (climbsOut)
                ny = oy + 1 - 0.02 - random.nextDouble() * 0.08;
                by = oy;
                if (hy[i] > 0) hy[i] = -hy[i];
                if (body[i] != null && body[i].velocity[1] > 0) body[i].velocity[1] = 0;
                m = habitat.medium(bx, by, bz);
                if (m == Habitat.Medium.UNLOADED) return false;
            }
            // the living can leave the water (they dry out there: see live); only solid ground stops them
            byte before = dry[i];
            if (living) dry[i] = (byte) (m == Habitat.Medium.AIR ? 1 : m == Habitat.Medium.WATER ? 0 : dry[i]);
            if (m == Habitat.Medium.SOLID || !living && m != Habitat.Medium.WATER) {
                // bounce off whichever way it was crossing, back off the face by a little random distance (so those
                // pressed against a wall or floor by currents or sinking spread out instead of lining up on one plane)
                // The heading is reflected only if it points into the face: a body the current or its sinking pushed
                // in while it swam away keeps swimming away (flipping it regardless turned every other swimmer back
                // into the wall: they hugged coasts, floors and corners)
                BodyState b = living ? body[i] : null;
                if (bx != ox) { boolean up = bx > ox; nx = away(ox, up); hx[i] = reflect(hx[i], up); if (b != null) b.velocity[0] = bounce(b.velocity[0], up); }
                if (by != oy) {
                    boolean up = by > oy;
                    // (a one-part body sinking onto the floor comes to rest on it, its underside on the floor)
                    ny = !up && living && body[i] == null ? oy + restHeight(i) : away(oy, up);
                    hy[i] = reflect(hy[i], up);
                    if (b != null) b.velocity[1] = bounce(b.velocity[1], up);
                }
                if (bz != oz) { boolean up = bz > oz; nz = away(oz, up); hz[i] = reflect(hz[i], up); if (b != null) b.velocity[2] = bounce(b.velocity[2], up); }
            } else if (living && m == Habitat.Medium.AIR && by > oy && habitat.medium(bx, oy, bz) == Habitat.Medium.WATER) {
                // the water's surface from below: buoyancy, cilia or the current don't lift a body out through it (a
                // floater rests at the surface instead of bobbing out, drying and falling back in); leaving the water
                // is over a shore (sideways into air)
                ny = oy + 1 - 0.02 - random.nextDouble() * 0.08;
                if (hy[i] > 0) hy[i] = -hy[i];
                if (body[i] != null && body[i].velocity[1] > 0) body[i].velocity[1] = 0;
                dry[i] = 0;
            }
            if (living && before == 0 && dry[i] != 0) climbedOut++;
        } else if (living && ny < y[i] && body[i] == null && floorKey[i] == blockKey(x[i], y[i], z[i])) {
            // lying on the floor of its cell: the floor holds it up (its underside on it, not sunk into it), and turns a
            // heading into it as meeting the floor's face does (see reflect)
            double rest = oy + restAt[i];
            if (ny < rest) {
                ny = rest;
                hy[i] = reflect(hy[i], false);
            }
        }
        x[i] = nx;
        y[i] = ny;
        z[i] = nz;
        return true;
    }

    /** A one-part body's half height (blocks): how high its centre lies when it rests on the floor. */
    private float restHeight(int i) {
        return Math.min(0.98f, genome[i].body().phenotype(maxParts).half[1] * size[i]);
    }

    /** How close above its resting height a one-part body counts as touching the floor (blocks). */
    static final float REST_GAP = 0.03f;

    /**
     * Whether a body can reach up out of the water over the edge beside it: lying on the floor (within the gap a bounce
     * leaves, as for resting) and tall enough that its top reaches above the bank's edge (the top of the cell it is
     * in). Real animals leave the water this way, crawling up a slope, not floating up out of it. With blocks for a
     * shore it is rare: a blob can't climb a block's step, and a jointed body's parts are kept off the bank, so its
     * centre seldom gets that far (none of 10 big worms in the shallows did in 2.5 minutes: ShoreAndFloorTest).
     */
    private boolean climbsOut(int i, Habitat habitat, int ox, int oy, int oz) {
        float s = size[i];
        if (y[i] - oy >= 0.5f * s + 0.3f || habitat.medium(ox, oy - 1, oz) != Habitat.Medium.SOLID) return false;
        BodyState b = body[i];
        float reach = b != null && b.radius > 0 ? b.radius : 0.5f * s;
        return y[i] + reach >= oy + 1;
    }

    /** A heading component after meeting a face crossed upwards ({@code up}) or downwards: turned back only if it points into it. */
    static float reflect(float h, boolean up) {
        return up ? -Math.abs(h) : Math.abs(h);
    }

    /** A body's velocity component after meeting a face: an approach turned back at 0.3 of its speed; leaving is left alone. */
    static float bounce(float v, boolean up) {
        return up == v > 0 ? -0.3f * v : v;
    }

    /** A position inside block {@code cell}, a random 0.02-0.3 blocks back from the face it was crossing. */
    private double away(int cell, boolean towardsHigher) {
        double back = 0.02 + random.nextDouble() * 0.28;
        return towardsHigher ? cell + 1 - back : cell + back;
    }

    /**
     * A thinking step: senses, steps the network, then feeds, grows, turns and maybe splits. Returns true if it split
     * (one more living organism).
     */
    private boolean think(int i, Habitat habitat, Rules rules, int interval, int living) {
        Genome g = genome[i];
        int bx = (int) Math.floor(x[i]), by = (int) Math.floor(y[i]), bz = (int) Math.floor(z[i]);
        float s = size[i], cap = capacityOf(i);
        habitat.current(x[i], y[i], z[i], time, flow);
        cx[i] = flow[0];
        cy[i] = flow[1];
        cz[i] = flow[2];
        // how well cilia work here: the water's temperature, and gliding over the floor (if it lies on one)
        float glide = 1;
        // (resting on the floor: within the gap a bounce leaves, 0.3 blocks, of its underside; gliding: closer still)
        boolean resting = y[i] - by < 0.5f * s + 0.3f && habitat.medium(bx, by - 1, bz) == Habitat.Medium.SOLID, floor = resting && y[i] - by < s;
        // (a one-part body lies on the floor at its own half height, see move: resting is touching it)
        floorKey[i] = resting ? blockKey(x[i], y[i], z[i]) : 0;
        if (body[i] == null) {
            restAt[i] = restHeight(i);
            resting &= y[i] - by < restAt[i] + REST_GAP;
        }
        if (floor) glide = 1 - 0.5f * habitat.floorRoughness(bx, by - 1, bz);
        float celsius = habitat.temperature(x[i], y[i], z[i]);
        // the temperature's effect on its metabolism and performance (and, ashore, the sun and drying air)
        thermal(i, g, celsius, habitat);
        ciliaHere[i] = ciliaTemperature(celsius) * glide * thermalPerf[i];
        contactArea[i] = contact(i, g, resting);
        // the food within reach it digests best, and how well (its share of the best possible)
        float divisions = 0; // new tissue this step (volume, × size cubed), for the cancer burden
        float[] efficiency = g.efficiency();
        // food only through a mouth touching it: the best within reach of any mouth (by what the mouth handles well:
        // a rasping mouth prefers mats, a toothed one plants; format -12)
        Openings op = g.openings();
        Mouth mouthParts = g.mouth(maxParts);
        float[] choose = mouthParts.choose(efficiency);
        float food = 0;
        int mx = bx, my = by, mz = bz;
        for (int k = 0; k < op.count(); k++) {
            if (!op.eats(k)) continue;
            openingPosition(i, k, openingAt, 0);
            int ox = (int) Math.floor(openingAt[0]), oy = (int) Math.floor(openingAt[1]), oz = (int) Math.floor(openingAt[2]);
            float here = habitat.food(ox, oy, oz, choose);
            if (here > food) {
                food = here;
                mx = ox;
                my = oy;
                mz = oz;
            }
        }
        // (benthic) a corpse touching it is food too, if it digests carrion better than what its mouths reach
        int corpse = corpseNear(i);
        float carrionQuality = corpse >= 0 ? carrionEfficiency(efficiency) : 0, carrion = carrionQuality * mouthParts.carrion();
        boolean onCarrion = carrion > food;
        // (the bite's size: how fast this mouth takes the food it chose)
        float handled = onCarrion ? mouthParts.carrion() : 1;
        if (!onCarrion && choose != efficiency) {
            for (int k = 0; k < choose.length; k++) if (choose[k] == food && food > 0) handled = mouthParts.handling()[k];
        }
        if (onCarrion) food = carrion;
        // (kinds of life) a living macroalga or lichen touching it is plant food, bitten off it
        int producer = -1;
        float plantE = efficiency[Habitat.Food.PLANT.ordinal()];
        if (producersLiving > 0 && plantE > food && g.profile().ingests()) {
            producer = producerNear(i);
            if (producer >= 0) {
                food = plantE;
                onCarrion = false;
                handled = choose != efficiency ? mouthParts.handling()[Habitat.Food.PLANT.ordinal()] : 1;
            }
        }
        int prey = g.sensesPrey() ? preyNear(i) : -1; // (a search nobody reads is skipped)
        int o = i * STRIDE;
        float maxSize = (float) g.trait(Genome.Trait.MAX_SIZE);
        nodes[o + Genome.IN_ENERGY] = Math.clamp(energy[i] / cap, 0f, 1f);
        nodes[o + Genome.IN_SIZE] = Math.clamp(s / maxSize, 0f, 1f);
        Organs.Anatomy an = g.anatomy(maxParts);
        fitOrgans(i, an);
        nodes[o + Genome.IN_DAMAGE] = damageLevel(i);
        nodes[o + Genome.IN_FAT] = fatLevel(i, s);
        nodes[o + Genome.IN_FOOD] = Math.min(1, food / Genome.MAX_EFFICIENCY);
        nodes[o + Genome.IN_PREY] = prey >= 0 ? 1 : 0;
        nodes[o + Genome.IN_CANCER] = Math.min(1, burden[i]);
        nodes[o + Genome.IN_FLOW] = Math.clamp((float) Math.sqrt(flow[0] * flow[0] + flow[1] * flow[1] + flow[2] * flow[2]) / 0.05f, 0f, 1f);
        nodes[o + Genome.IN_NOISE] = random.nextFloat();
        nodes[o + Genome.IN_ONE] = 1;
        float gutCap = an.firstChamber() * cap;
        nodes[o + Genome.IN_GUT] = gutCap > 0 ? Math.clamp(gut[i] / gutCap, 0f, 1f) : 0;
        nodes[o + Genome.IN_CROWD] = Math.clamp(crowd(i, rules) / 2, 0f, 1f);
        nodes[o + Genome.IN_OXYGEN] = oxygen[i];
        nodes[o + Genome.IN_TOUCH] = contactArea[i] > 0 ? 1 : 0;
        senseSwitches(i, g, o);
        g.step(nodes, o, scratch);
        if (!switchesDrawn(i)) {
            // the first thinking step: the switches are drawn, biased by what the network now senses
            drawSwitches(i, g, o);
            senseSwitches(i, g, o);
        }
        // a damaged network misfires: its outputs weaken and turn noisy (little at first, badly near the end)
        float misfire = damage[i][damage[i].length - 1];
        misfire *= misfire;
        if (misfire > 0.001f) {
            for (int n = Genome.INPUTS; n < Genome.FIXED; n++) {
                nodes[o + n] = Math.clamp(nodes[o + n] * (1 - 0.5f * misfire) + misfire * 0.3f * (random.nextFloat() - 0.5f), 0f, 1f);
            }
        }
        // what its cells can't do whatever the network says (a wall: no cilia; no particles taken in but by a phagotroph)
        restrict(g, o);
        // holding on to the surface it touches, or letting go (or being torn off)
        attachment(i, g, o, cap);
        float metabolism = (float) g.trait(Genome.Trait.METABOLISM) * thermalRate[i];
        // feeding: a bite from the food here, and whatever is dissolved in the water
        float feed = nodes[o + Genome.OUT_FEED];
        // the gut: a blind gut feeds, then digests (no eating), then expels through the same opening; a through-gut
        // feeds all the time
        boolean through = an.throughGut();
        if (!through) {
            switch (gutPhase[i]) {
                case FEEDING -> {
                    if (gut[i] >= 0.9f * gutCap || gut[i] > 0.2f * gutCap && food <= 0) gutPhase[i] = DIGESTING;
                }
                case DIGESTING -> {
                    if (gut[i] <= 0.05f * gutCap) {
                        gutPhase[i] = EXPELLING;
                        expelUntil[i] = age[i] + EXPEL_TICKS;
                    }
                }
                default -> {
                    if (age[i] >= expelUntil[i]) {
                        expel(i, habitat);
                        gutPhase[i] = FEEDING;
                    }
                }
            }
        } else {
            gutPhase[i] = FEEDING;
        }
        // an eversible stomach: pushed out through the first mouth when the network says so (it can't push into
        // solid ground), drawn back otherwise; while it is out (even partly) the mouth doesn't take food in
        int mouth = op.firstMouth();
        boolean evert = g.trait(Genome.Trait.EVERSIBLE) >= 0.5 && mouth >= 0 && an.feeds() && nodes[o + Genome.OUT_EVERT] > 0.5f;
        float everted = 0;
        if (evert || eversion[i] > 0) {
            float step = interval / (float) EVERT_TICKS;
            if (evert) {
                stomachPosition(i, mouth, Math.min(1, eversion[i] + step));
                if (habitat.medium((int) Math.floor(openingAt[0]), (int) Math.floor(openingAt[1]), (int) Math.floor(openingAt[2])) != Habitat.Medium.SOLID) {
                    eversion[i] = Math.min(1, eversion[i] + step);
                }
            } else {
                eversion[i] = Math.max(0, eversion[i] - step);
            }
            everted = eversion[i];
        }
        if (everted >= 1 && feed > 0.05f) {
            // external digestion: the everted stomach digests the food it touches directly (faster, over a larger area)
            stomachPosition(i, mouth, 1);
            int sx = (int) Math.floor(openingAt[0]), sy = (int) Math.floor(openingAt[1]), sz = (int) Math.floor(openingAt[2]);
            if (habitat.food(sx, sy, sz, efficiency) > 0) {
                float bite = feed * (float) g.trait(Genome.Trait.FEEDING) * 0.6f * s * s * EVERTED_BITE;
                float got = habitat.eat(sx, sy, sz, bite, efficiency);
                // poorly mixed, and leaking enzymes and nutrients into the water: less when pressed against something
                // solid (a mat, the floor) than in open water
                boolean pressed = habitat.medium(sx, sy - 1, sz) == Habitat.Medium.SOLID || habitat.medium(sx, sy, sz) == Habitat.Medium.SOLID;
                float loss = pressed ? EVERTED_LOSS_PRESSED : EVERTED_LOSS_OPEN;
                float e = efficiency[habitat.lastFood().ordinal()] * EVERTED_MIXING * (1 - loss) * (1 - damage[i][2 * an.parts() + an.chambers()[0]]);
                energy[i] = Math.min(cap, energy[i] + got * e);
                energy[i] -= bite * ENZYME_LOSS * loss / EVERTED_LOSS_OPEN;
                habitat.excrete(sx, sy, sz, got * (1 - e));
            }
        }
        boolean canEat = everted <= 0 && op.canEat() && an.feeds() && (through || gutPhase[i] == FEEDING) && dry[i] == 0 && g.profile().ingests();
        if (canEat && feed > 0.05f && food > 0) {
            // into the stomach, which stretches as far as its genes let it
            float want = Math.min(gutCap * (1 + (float) g.trait(Genome.Trait.STRETCH)) - gut[i],
                    feed * (float) g.trait(Genome.Trait.FEEDING) * 0.6f * s * s * Math.min(metabolism, 1.5f) * thermalPerf[i] * handled);
            if (want > 0 && producer >= 0) {
                swallow(i, browse(producer, want), plantE);
                diet[i] += (-1 - diet[i]) * 0.05f;
            } else if (want > 0 && onCarrion) {
                swallow(i, scavenge(corpse, want), carrionQuality);
            } else if (want > 0) {
                float got = habitat.eat(mx, my, mz, want, choose);
                swallow(i, got, efficiency[habitat.lastFood().ordinal()]);
                // pigments from food tint the body a little
                if (got > 0) diet[i] += (habitat.lastPigment() - diet[i]) * 0.05f;
            }
        }
        diet[i] *= 0.998f;
        // filtering the water, and feeding through the body's surface: dissolved matter through the skin, the mat or
        // detritus under it through the sole, light, chemicals
        if (canEat && feed > 0.05f) filter(i, g, gutCap, interval, habitat);
        surfaceFeeding(i, g, an, cap, feed, interval, habitat);
        energy[i] -= feed * 0.0004f * s * s * interval; // reaching for food costs a little
        // engulfing: a smaller organism touching it, when the network says so
        float engulfOut = nodes[o + Genome.OUT_ENGULF];
        energy[i] -= engulfOut * ENGULF_COST * s * s * interval;
        // (engulfing takes in through a mouth too)
        // (too big to swallow: a mouth that bites takes a chunk instead)
        if (engulfOut > 0.5f && prey >= 0 && state[prey] == ALIVE && op.canEat() && an.feeds() && everted <= 0 && dry[i] == 0) {
            if (size[prey] <= s * mouthParts.engulfRatio()) engulf(i, prey, g, habitat);
            else if (mouthParts.bites()) bite(i, prey, g, mouthParts, gutCap);
        }
        // growth: turning energy into body (modular growth: whenever there is energy to spare, beyond any plan)
        float grow = nodes[o + Genome.OUT_GROW];
        if (g.profile().modular()) {
            grow = Math.max(grow, Math.clamp((energy[i] / cap - 0.5f) * 4, 0f, 1f));
            maxSize = modularMaxSize(g);
        }
        if (grow > 0.5f && energy[i] > 0.4f * cap && s < maxSize) {
            float ns = Math.min(maxSize, s + 0.0008f * grow * interval);
            divisions += ns * ns * ns - s * s * s;
            dilute(i, s * s * s / (ns * ns * ns));
            // (new tissue costs what it holds, half its capacity; a skeleton costs more to lay down)
            Phenotype grown = g.body().phenotype(maxParts);
            energy[i] -= (capacity(ns) * tissue(g) - cap) * 0.5f * (1 + SKELETON_GROWTH * (grown.mineralVolume + mineralExtra[i]))
                    * (g.profile().rigid() ? 1 + WALL_GROWTH : 1);
            // (a growing shell takes its carbonate from the water; 3 December 2026)
            if (grown.carbonateVolume > 0 && !silica(g)) habitat.calcify(x[i], y[i], z[i], -grown.carbonateVolume * (ns * ns * ns - s * s * s) * CARBONATE_MOL);
            size[i] = s = ns;
            cap = capacityOf(i);
        }
        fat(i, cap, s, interval);
        BodyState b = body[i];
        if (b != null) {
            sense(i, b, habitat);
            // growing parts costs energy; resorbing them gives a little back
            energy[i] -= BodyPhysics.develop(b.body, b, nodes, o, g.nodes(), interval, s, (float) g.trait(Genome.Trait.REGROWTH),
                    s / (float) g.trait(Genome.Trait.MAX_SIZE)) * (1 + SKELETON_GROWTH * (b.body.mineralVolume + mineralExtra[i])) * (g.profile().rigid() ? 1 + WALL_GROWTH : 1);
            divisions += b.grown * s * s * s;
            b.grown = 0;
        }
        // waste: a through-gut lets it out as it is made; a blind gut holds it until it expels
        if (through) expel(i, habitat);
        cancer(i, g, s, cap, divisions, interval, rules);
        // breathing (through the skin; anaerobic for the rest), and the shore: thrown up by waves, or splashed back
        respire(i, g, an, interval, s, habitat);
        if (dry[i] == 0) surf(i, interval, habitat);
        else if (!lineage(g).terrestrial()) shore(i, interval, habitat);
        maintain(i, g, an, interval, s, cap, metabolism);
        acidity(i, g, an.body, interval, s, cap, metabolism, habitat);
        if (state[i] != ALIVE) return false;
        if (fruit(i, g, cap, rules, habitat, living)) return false; // (a starved slime mould fruits: its spores tick from the next tick)
        buoyant[i] = Float.NaN; // fat and parts may have changed
        if (dry[i] == 0) spawnGametes(i, g, cap, rules, living);
        // turning: a new random heading, more often the more the network says so (a jointed body is turned by its
        // cilia: a nudge to its spin)
        if (b != null) {
            if (random.nextFloat() < nodes[o + Genome.OUT_TURN] * 0.6f) {
                b.spin[0] += (float) random.nextGaussian() * 0.004f;
                b.spin[1] += (float) random.nextGaussian() * 0.01f;
                b.spin[2] += (float) random.nextGaussian() * 0.004f;
            }
        } else if (random.nextFloat() < nodes[o + Genome.OUT_TURN] * 0.6f) {
            double a = random.nextDouble() * Math.PI * 2, v = random.nextDouble() * 2 - 1, r = Math.sqrt(1 - v * v);
            float nx = hx[i] + (float) (Math.cos(a) * r) * 1.2f, ny = hy[i] + (float) v * 0.6f, nz = hz[i] + (float) (Math.sin(a) * r) * 1.2f;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1e-6f;
            hx[i] = nx / len;
            hy[i] = ny / len;
            hz[i] = nz / len;
        }
        // splitting: when the network asks and the body is big and fed enough
        if (nodes[o + Genome.OUT_SPLIT] > 0.5f && (dry[i] == 0 || lineage(g).terrestrial() && moist(i) > 0.5f)
                && (!rules.control().hard() || living < rules.maxPopulation())
                && (!rules.control().density() || crowding(i, rules) < 1)
                && s >= g.trait(Genome.Trait.SPLIT_SIZE) * maxSize && energy[i] >= g.trait(Genome.Trait.SPLIT_ENERGY) * cap) {
            // (kinds of life) spores instead of splitting in half, with the chance the spores gene gives
            if (g.trait(Genome.Trait.SPORES) > 0 && random.nextFloat() < g.trait(Genome.Trait.SPORES)) sporulate(i, rules, habitat);
            else split(i, rules, habitat);
            return true;
        }
        return false;
    }

    /**
     * Fat, part by part (on thinking steps): surplus energy above 80% of capacity is stored, each part up to its
     * capacity at its own rate; below 40%, fat comes back out. Each way loses a tenth, so moving energy from one part's
     * fat to another's costs about a fifth.
     */
    private void fat(int i, float cap, float s, int interval) {
        Phenotype ph = genome[i].body().phenotype(maxParts);
        float[] f = fat[i];
        if (f.length != ph.n) fat[i] = f = Arrays.copyOf(f, ph.n);
        if (energy[i] > 0.8f * cap) {
            float surplus = energy[i] - 0.8f * cap;
            for (int p = 0; p < ph.n && surplus > 0; p++) {
                float fc = fatCapacity(ph, p, s), amount = Math.min(Math.min(ph.fatIn[p] * fc * interval, (fc - f[p]) / FAT_EFFICIENCY), surplus);
                if (amount <= 0) continue;
                f[p] += amount * FAT_EFFICIENCY;
                energy[i] -= amount;
                surplus -= amount;
            }
        } else if (energy[i] < 0.4f * cap) {
            for (int p = 0; p < ph.n; p++) {
                float amount = Math.min(ph.fatOut[p] * fatCapacity(ph, p, s) * interval, f[p]);
                if (amount <= 0) continue;
                f[p] -= amount;
                energy[i] += amount * FAT_EFFICIENCY;
            }
        }
    }

    /**
     * Broadcast spawning, when the network's spawn output is on, the organism can make gametes and has the energy:
     * eggs, sperm or both (a hermaphrodite's sex output picks: high eggs, low sperm, between both), each costing what
     * it carries plus the gamete overhead. It keeps at least 30% of its energy.
     */
    private void spawnGametes(int i, Genome g, float cap, Rules rules, int living) {
        int o = i * STRIDE;
        // the same population control as splitting: no spawning at the hard cap or in a crowded cell
        if (rules.control().hard() && living >= rules.maxPopulation() || rules.control().density() && crowding(i, rules) >= 1) return;
        boolean canEggs = g.makesEggs(), canSperm = g.makesSperm();
        if (nodes[o + Genome.OUT_SPAWN] <= 0.5f || !(canEggs || canSperm) || energy[i] < g.trait(Genome.Trait.SPAWN_ENERGY) * cap) return;
        if (age[i] - lastSpawn[i] < SPAWN_PAUSE || gametes.count >= rules.maxGametes()) return;
        boolean eggs = canEggs, sperm = canSperm;
        if (canEggs && canSperm) {
            float sex = nodes[o + Genome.OUT_SEX];
            eggs = sex >= 1 / 3f;
            sperm = sex <= 2 / 3f;
        }
        float overhead = (float) g.trait(Genome.Trait.GAMETE_COST);
        float budget = energy[i] - 0.3f * cap;
        for (int type = 0; type < 2; type++) {
            if (type == 0 ? !eggs : !sperm) continue;
            float gsize = (float) g.trait(type == 0 ? Genome.Trait.EGG_SIZE : Genome.Trait.SPERM_SIZE);
            int number = (int) Math.round(g.trait(type == 0 ? Genome.Trait.EGG_COUNT : Genome.Trait.SPERM_COUNT));
            if (eggs && sperm) number = Math.max(1, number / 2);
            float content = Gametes.content(gsize), cost = content + overhead;
            number = Math.min(number, (int) (budget / cost));
            number = Math.min(number, rules.maxGametes() - gametes.count);
            int life = Gametes.lifetime(content, overhead);
            for (int k = 0; k < number; k++) {
                double r = size[i] * 0.6;
                gametes.add(type == 0 ? Gametes.EGG : Gametes.SPERM, x[i] + (random.nextDouble() - 0.5) * r, y[i] + (random.nextDouble() - 0.5) * r,
                        z[i] + (random.nextDouble() - 0.5) * r, content, life, g, id[i], random);
            }
            if (number > 0) {
                energy[i] -= number * cost;
                budget -= number * cost;
                lastSpawn[i] = age[i];
            }
        }
    }

    /** Splits an organism into two of half its volume, each with a little under half its energy and its own mutations. */
    private void split(int i, Rules rules, Habitat habitat) {
        float half = size[i] * 0.7937f, e = energy[i] * 0.45f;
        Genome parent = genome[i];
        // the other half lands beside it, unless that is in a wall: then where the parent is
        double ox = x[i] + (random.nextDouble() - 0.5) * half, oz = z[i] + (random.nextDouble() - 0.5) * half;
        if (habitat.medium((int) Math.floor(ox), (int) Math.floor(y[i]), (int) Math.floor(oz)) != Habitat.Medium.WATER) {
            ox = x[i];
            oz = z[i];
        }
        int c = add(ox, y[i], oz, half, e, 0,
                parent.mutate(random, rules.limits(), innovations), false);
        diet[c] = diet[i];
        // the stomach's contents and fat are shared out
        gut[i] *= 0.5f;
        gut[c] = gut[i];
        gutQuality[c] = gutQuality[i];
        burden[c] = burden[i]; // the same cells: the halves keep the burden and the damage (a zygote starts clean)
        float[] parentDamage = damage[i];
        damage[c] = carryDamage(parentDamage, parent, genome[c]);
        for (int k = 0; k < chambers[i].length; k += 2) chambers[i][k] *= 0.5f;
        chambers[c] = chambers[i].clone();
        gutPhase[c] = gutPhase[i];
        float[] pf = fat[i];
        for (int p = 0; p < pf.length; p++) pf[p] *= 0.5f;
        fat[c] = Arrays.copyOf(pf, genome[c].body().phenotype(maxParts).n);
        splitBirths++;
        System.arraycopy(nodes, i * STRIDE, nodes, c * STRIDE, STRIDE);
        size[i] = half;
        energy[i] = e;
        age[i] = 0;
        genome[i] = parent.mutate(random, rules.limits(), innovations);
        switchLevel[i] = carry(switchLevel[i], parent, genome[i]);
        damage[i] = carryDamage(parentDamage, parent, genome[i]);
        int parts = genome[i].body().phenotype(maxParts).n;
        if (fat[i].length != parts) fat[i] = Arrays.copyOf(fat[i], parts);
        // bodies: the halves keep the parent's orientation, motion and averages, each with its own (perhaps mutated) plan
        BodyState pb = body[i];
        body[c] = rebody(pb, genome[c]);
        body[i] = rebody(pb, genome[i]);
        buoyant[c] = buoyant[i] = Float.NaN;
        splitLife(i, c);
        census.book().born(parent, genome[c], true); // (species bookkeeping: lineage of both halves)
        census.book().born(parent, genome[i], false);
        births++;
    }

    private BodyState rebody(BodyState from, Genome g) {
        Phenotype ph = g.body().phenotype(maxParts);
        if (!ph.jointed()) return null;
        return from == null ? new BodyState(ph) : from.carry(ph);
    }

    /**
     * What each jointed part senses, on thinking steps (only for muscles that use it): touch (its block is solid) and
     * chemicals (food within reach of its block). Flow past each part comes from the physics every tick.
     */
    private void sense(int i, BodyState b, Habitat habitat) {
        Phenotype ph = b.body;
        float[] q = null;
        for (int j = 1; j < ph.n; j++) {
            int drive = ph.drive[j];
            if (drive != Body.Drive.TOUCH.ordinal() && drive != Body.Drive.CHEMICAL.ordinal()) continue;
            if (q == null) q = BodyPhysics.matrix(b.q, scratchMatrix);
            float px = b.position[j * 3], py = b.position[j * 3 + 1], pz = b.position[j * 3 + 2], s = size[i];
            int bx = (int) Math.floor(x[i] + (q[0] * px + q[1] * py + q[2] * pz) * s);
            int by = (int) Math.floor(y[i] + (q[3] * px + q[4] * py + q[5] * pz) * s);
            int bz = (int) Math.floor(z[i] + (q[6] * px + q[7] * py + q[8] * pz) * s);
            // (touch: anything solid against the part's box at the last contact check, or its centre in a block)
            if (drive == Body.Drive.TOUCH.ordinal()) b.touch[j] = b.touched[j] || habitat.medium(bx, by, bz) == Habitat.Medium.SOLID ? 1 : 0;
            else b.chemical[j] = habitat.food(bx, by, bz);
        }
    }

    private void die(int i) {
        census.died(this, i, false); // (species bookkeeping, before the body becomes a carcass)
        if (oxygen[i] < 0.3f) hypoxicDeaths++;
        if (dry[i] != 0 && bodyTemperature[i] > genome[i].trait(Genome.Trait.THERMAL_OPTIMUM) + genome[i].trait(Genome.Trait.THERMAL_BREADTH)) heatDeaths++;
        state[i] = DEAD;
        timer[i] = 0;
        deaths++;
        // (benthic) a corpse keeps its food for scavengers: reserve, stomach, fat and half its tissue, in energy[]
        float carcass = Math.max(0, energy[i]) + gut[i] + capacityOf(i) * PREY_TISSUE;
        if (fat[i] != null) for (float f : fat[i]) carcass += f;
        energy[i] = carcass;
        gut[i] = 0;
    }

    /** A corpse sinks, and decomposes (see {@link #decompose}) until what is left becomes detritus. */
    private void sink(int i, Habitat habitat) {
        int bx = (int) Math.floor(x[i]), by = (int) Math.floor(y[i] - SINK), bz = (int) Math.floor(z[i]);
        Habitat.Medium below = by != (int) Math.floor(y[i]) ? habitat.medium(bx, by, bz) : Habitat.Medium.WATER;
        if (below == Habitat.Medium.UNLOADED) return;
        if (below == Habitat.Medium.WATER || below == Habitat.Medium.AIR) {
            y[i] -= SINK;
            // drifting with the current, but not through walls
            double nx = x[i] + cx[i] * 0.5, nz = z[i] + cz[i] * 0.5;
            int tx = (int) Math.floor(nx), ty = (int) Math.floor(y[i]), tz = (int) Math.floor(nz);
            Habitat.Medium there = tx == bx && tz == bz ? Habitat.Medium.WATER : habitat.medium(tx, ty, tz);
            if (there == Habitat.Medium.WATER || there == Habitat.Medium.AIR) {
                x[i] = nx;
                z[i] = nz;
            }
        }
        decompose(i, habitat);
    }

    // ---------------------------------------------------------------- corpses (benthic): decay and scavenging

    /** Most corpses kept at once (beyond it the first in the list become detritus at once); see {@link #setMaxCorpses}. */
    private int maxCorpses = 2000;
    private long scavenged;
    private int[] corpseHead = new int[64], corpseNext = new int[16];
    private long[] corpseKeys = new long[64];
    private int corpseCount;

    public void setMaxCorpses(int max) {
        maxCorpses = Math.max(0, max);
    }

    /** Bites taken from corpses (for stats and tests). */
    public long scavenged() {
        return scavenged;
    }

    /**
     * Microbes decompose a corpse (see {@link net.github.claraworlddom.serilis.common.world.geology.Decomposition}):
     * its timer runs at their rate (temperature and oxygen, asked every 20 ticks), and they use up part of its food,
     * respiring half of what they take (using the water's oxygen) and leaking half as dissolved organic matter. When
     * its lifetime (minutes for a small body, about a game day for a big one) is up, what is left settles as
     * detritus; eaten down to nothing by scavengers, it is simply gone.
     */
    private void decompose(int i, Habitat habitat) {
        int lifetime = net.github.claraworlddom.serilis.common.world.geology.Decomposition.corpseLifetime(size[i]);
        if ((id[i] + time) % 20 == 0) {
            double rate = net.github.claraworlddom.serilis.common.world.geology.Decomposition.rate(
                    habitat.temperature(x[i], y[i], z[i]), habitat.oxygen(x[i], y[i], z[i]));
            double step = 20 * rate;
            int whole = (int) step;
            timer[i] = (short) Math.min(Short.MAX_VALUE, timer[i] + whole + (random.nextDouble() < step - whole ? 1 : 0));
            corpseShell(i, habitat);
            float lost = (float) (Math.max(0, energy[i]) * net.github.claraworlddom.serilis.common.world.geology.Decomposition.CORPSE_MICROBE_SHARE * step / lifetime);
            if (lost > 0) {
                energy[i] -= lost;
                habitat.breathe(x[i], y[i], z[i], lost * 0.5f);
                habitat.release(x[i], y[i], z[i], lost * 0.5f);
            }
        }
        if (timer[i] >= lifetime) settle(i, habitat);
        else if (energy[i] <= 0 && eatenOut(i)) state[i] = GONE; // eaten away
    }

    /** Whether scavengers have eaten a corpse to nothing (it had food when it died). */
    private boolean eatenOut(int i) {
        return timer[i] > 0 && capacityOf(i) > 0;
    }

    /** What is left of a corpse becomes detritus (a smaller body leaves less). */
    private void settle(int i, Habitat habitat) {
        float full = capacityOf(i) * PREY_TISSUE, left = full > 0 ? Math.clamp(energy[i] / full, 0f, 1f) : 1;
        if (left > 0.02f) {
            habitat.deposit((int) Math.floor(x[i]), (int) Math.floor(y[i]), (int) Math.floor(z[i]), size[i] * (float) Math.cbrt(left));
            deposits++;
        }
        // what is left of its shell lies on the floor (3 December 2026)
        float shell = shellMol(i);
        if (shell > 0) habitat.depositShell((int) Math.floor(x[i]), (int) Math.floor(y[i]), (int) Math.floor(z[i]), shell);
        state[i] = GONE;
    }

    /**
     * Keeps corpses under the cap (the excess, first in the list, settle at once) and indexes the rest by block for
     * scavengers. One pass, and nothing more when there are no corpses.
     */
    private void indexCorpses(Habitat habitat) {
        int dead = 0;
        for (int i = 0; i < count; i++) if (state[i] == DEAD) dead++;
        for (int i = 0; i < count && dead > maxCorpses; i++) {
            if (state[i] != DEAD) continue;
            settle(i, habitat);
            dead--;
        }
        corpseCount = dead;
        if (dead == 0) return;
        int size = Integer.highestOneBit(Math.max(64, dead * 4));
        if (corpseKeys.length != size) {
            corpseKeys = new long[size];
            corpseHead = new int[size];
        } else {
            Arrays.fill(corpseKeys, 0);
        }
        if (corpseNext.length < count) corpseNext = new int[id.length];
        for (int i = 0; i < count; i++) {
            if (state[i] != DEAD || energy[i] <= 0) continue;
            long key = blockKey(x[i], y[i], z[i]);
            int k = corpseSlot(key);
            if (corpseKeys[k] == 0) {
                corpseKeys[k] = key;
                corpseHead[k] = -1;
            }
            corpseNext[i] = corpseHead[k];
            corpseHead[k] = i;
        }
    }

    private int corpseSlot(long key) {
        int mask = corpseKeys.length - 1, k = (int) (key ^ key >>> 29) * 0x9E3779B9 & mask;
        while (corpseKeys[k] != 0 && corpseKeys[k] != key) k = k + 1 & mask;
        return k;
    }

    /** A corpse with food left touching {@code i} (centres closer than the two radii plus a reach), or -1. Any size: it is eaten bite by bite. */
    private int corpseNear(int i) {
        if (corpseCount == 0) return -1;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            int k = corpseSlot(blockKey(x[i] + dx, y[i] + dy, z[i] + dz));
            if (corpseKeys[k] == 0) continue;
            for (int j = corpseHead[k]; j >= 0; j = corpseNext[j]) {
                if (j >= count || state[j] != DEAD || energy[j] <= 0) continue;
                double ex = x[j] - x[i], ey = y[j] - y[i], ez = z[j] - z[i];
                double reach = (size[i] + size[j]) * 0.5 + ENGULF_REACH;
                if (ex * ex + ey * ey + ez * ez < reach * reach) return j;
            }
        }
        return -1;
    }

    /**
     * How well an organism digests carrion: as prey (it is fresh tissue) or, at half its detritus efficiency, as
     * rotting organic matter, whichever is better. So founders (no prey enzymes) can scavenge, poorly.
     */
    static float carrionEfficiency(float[] efficiency) {
        return Math.max(efficiency[Habitat.Food.PREY.ordinal()], 0.5f * efficiency[Habitat.Food.DETRITUS.ordinal()]);
    }

    /** Takes a bite of up to {@code want} from a corpse; returns what was taken. */
    private float scavenge(int corpse, float want) {
        float got = Math.min(want, Math.max(0, energy[corpse]));
        energy[corpse] -= got;
        if (got > 0) scavenged++;
        return got;
    }

    /** Removes the gone, keeping order (so the snapshot order and thinking stagger stay stable). */
    private void compact() {
        int w = 0;
        for (int r = 0; r < count; r++) {
            if (state[r] == GONE) continue;
            if (w != r) {
                id[w] = id[r];
                x[w] = x[r];
                y[w] = y[r];
                z[w] = z[r];
                hx[w] = hx[r];
                hy[w] = hy[r];
                hz[w] = hz[r];
                cx[w] = cx[r];
                cy[w] = cy[r];
                cz[w] = cz[r];
                energy[w] = energy[r];
                size[w] = size[r];
                diet[w] = diet[r];
                age[w] = age[r];
                state[w] = state[r];
                timer[w] = timer[r];
                genome[w] = genome[r];
                body[w] = body[r];
                gut[w] = gut[r];
                gutQuality[w] = gutQuality[r];
                gutPhase[w] = gutPhase[r];
                expelUntil[w] = expelUntil[r];
                eversion[w] = eversion[r];
                burden[w] = burden[r];
                waste[w] = waste[r];
                lastSpawn[w] = lastSpawn[r];
                switchLevel[w] = switchLevel[r];
                fat[w] = fat[r];
                damage[w] = damage[r];
                supply[w] = supply[r];
                chambers[w] = chambers[r];
                dry[w] = dry[r];
                buoyant[w] = buoyant[r];
                ciliaHere[w] = ciliaHere[r];
                moveLife(w, r);
                System.arraycopy(nodes, r * STRIDE, nodes, w * STRIDE, STRIDE);
            }
            w++;
        }
        for (int k = w; k < count; k++) {
            genome[k] = null;
            body[k] = null;
            fat[k] = null;
            damage[k] = supply[k] = chambers[k] = null;
        }
        count = w;
    }

    /** Takes an organism out of the simulation without a death (it goes on as a count in the abstract model). */
    public void withdraw(int i) {
        state[i] = GONE;
    }

    /** Kills everything within a radius (or everything, radius &lt; 0); returns how many. */
    public int kill(double px, double py, double pz, double radius) {
        int killed = 0;
        for (int i = 0; i < count; i++) {
            if (state[i] != ALIVE) continue;
            double dx = x[i] - px, dy = y[i] - py, dz = z[i] - pz;
            if (radius < 0 || dx * dx + dy * dy + dz * dz <= radius * radius) {
                die(i);
                killed++;
            }
        }
        return killed;
    }

    /** Restores the id counter and statistics after loading. */
    public void restoreCounters(long nextId, long births, long deaths, long deposits) {
        restoreCounters(nextId, births, deaths, deposits, births, 0);
    }

    public void restoreCounters(long nextId, long births, long deaths, long deposits, long splitBirths, long sexualBirths) {
        this.splitBirths = splitBirths;
        this.sexualBirths = sexualBirths;
        this.nextId = Math.max(this.nextId, nextId);
        this.births = births;
        this.deaths = deaths;
        this.deposits = deposits;
    }

    public long nextId() {
        return nextId;
    }

    /** Sets a loaded organism's saved heading, age timer and node activities. */
    public void restore(int i, float[] heading, short deadTimer, float[] activity) {
        hx[i] = heading[0];
        hy[i] = heading[1];
        hz[i] = heading[2];
        timer[i] = deadTimer;
        System.arraycopy(activity, 0, nodes, i * STRIDE, Math.min(STRIDE, activity.length));
    }

    public float[] heading(int i) {
        return new float[]{hx[i], hy[i], hz[i]};
    }

    public short timer(int i) {
        return timer[i];
    }

    // ---------------------------------------------------------------- life (3 December 2026): attachment, filtering, feeding
    // through the surface, oxygen, the shore, temperature and cell profiles

    /**
     * Held fast to a surface by a holdfast (1), free (0), or free and regrowing a holdfast torn off (negative: thinking
     * steps to wait, counting up).
     */
    byte[] attached = new byte[16];
    /**
     * Body water (1: full; it falls only out of the water); the share of its oxygen demand met by breathing at the last
     * thinking step (0..1; the rest anaerobic); the energy it burnt aerobically last tick (its oxygen demand, 1 g a
     * unit); the share of its upkeep it fed through its own surface at the last thinking step (skin, sole, light,
     * chemicals: no delivery needed for that).
     */
    float[] hydration = new float[16], oxygen = new float[16], burn = new float[16], selfFed = new float[16];
    /**
     * The temperature's factor on its metabolism (Q10 about its optimum) and on how well it works (0..1); its body's
     * temperature (°C: the water's, or ashore the air's, heated by the sun, cooled by evaporation); its area resting on
     * the floor (blocks²); water lost per tick ashore (negative: re-wetted).
     */
    float[] thermalRate = new float[16], thermalPerf = new float[16], bodyTemperature = new float[16], contactArea = new float[16],
            dryRate = new float[16];
    private long attachments, tornOff, strandings, swashed, hypoxicDeaths, heatDeaths, nucleated;
    /** Organisms that left the water by moving out of it (not thrown by waves). */
    private long climbedOut;
    /** The block cell (key) a one-part body was last seen lying on the floor of, else 0 (for resting on it). */
    long[] floorKey = new long[16];
    /** A one-part body's half height when it was last seen there (its resting height above the floor, blocks). */
    float[] restAt = new float[16];
    /** Oxygen a phototroph made at this thinking step (grams), for its own breathing; per-part oxygen met (scratch). */
    private float photoMade;
    private final float[] partOxygen = new float[64], partVolume = new float[64];
    /** The last temperature difference whose metabolic rate was worked out, and that rate (a one-entry cache). */
    private float lastThermalDt = 0, lastThermalRate = 1;
    private double filtered, soleFed;

    /**
     * Attachment: a holdfast holds {@code HOLD} × (mucus + the holdfast gene) per block² of contact against the water's
     * push (0.5 v|v| × the body's frontal area, a quarter of its surface, as in {@link BodyPhysics}); a rigid wall
     * cements harder (×{@code WALL_HOLD}); settling costs {@code ATTACH_COST} of the energy capacity (cement), a
     * holdfast an upkeep; torn off, the core's tissue takes {@code TEAR_DAMAGE} × the holdfast gene (a strong holdfast
     * ripped out tears tissue; mucus lets go cleanly), and it can't settle again for {@link #REGROW_HOLD} thinking steps.
     */
    static final float HOLD = 0.004f, MUCUS_HOLD = 0.1f, WALL_HOLD = 1.5f, ATTACH_COST = 0.01f, TEAR_DAMAGE = 0.1f, HOLDFAST_UPKEEP = 0.05f;
    /** Thinking steps before a holdfast torn off can hold again (the cement and tissue grow back): 100 ticks at the default interval. */
    static final byte REGROW_HOLD = 25;
    /**
     * Filtering: cilia at full beat pump {@code PUMP} blocks³ of water per tick per block² of surface (sponges pump
     * their own volume every few seconds); a held body also gets the current past its frontal area. It catches
     * {@code CAPTURE_BASE} (mucus) plus {@code FILTER_CAPTURE} × the filter gene of the food in it; the apparatus costs
     * upkeep and takes room from the cilia (swimming × 1 − {@code FILTER_ROOM} × the gene).
     */
    static final float PUMP = 0.017f, CAPTURE_BASE = 0.05f, FILTER_CAPTURE = 0.75f, FILTER_UPKEEP = 0.2f, FILTER_ROOM = 0.3f;
    /**
     * Feeding through the surface: dissolved organic matter through the skin (an osmotroph's whole surface absorbs; other
     * skin {@code SKIN_UPTAKE} as well, which is what one-part founders always took in); the sole digests the mat or
     * detritus under it at {@code SOLE_RATE} energy units per tick per block² of contact (enzymes pressed against the
     * food: it keeps {@code SOLE_MIXING} × (1 − {@code SOLE_LOSS}) of the eater's efficiency, the rest leaks into the
     * water), with an upkeep for the enzymes; light gives {@code PHOTO} per tick per block² of upper surface at full
     * light, reduced chemicals {@code CHEMO} per block² of surface where they are strongest. Light at full strength
     * gives a phototroph's upper surface about four times the basal upkeep of the tissue under it (3 December 2026: it
     * was 0.003, barely over the upkeep, so phototrophs could only hold on): macroalgae and algal mats photosynthesise 3
     * to 10 times what they respire in saturating light (their P:R ratios), which is what lets them grow and replace
     * what grazers and storms take.
     */
    static final float SKIN_UPTAKE = 1 / 6f, SOLE_RATE = 0.02f, SOLE_MIXING = 0.85f, SOLE_LOSS = 0.15f, SOLE_UPKEEP = 0.05f, PHOTO = 0.008f, CHEMO = 0.004f;
    /** What an osmotroph's external enzymes get from each food ({@link Habitat.Food} order): broad, nothing alive to catch. */
    static final float[] OSMOTROPH_EFFICIENCY = {0.7f, 0.6f, 0.6f, 0.8f, 0.6f, 0};
    /**
     * Oxygen through the skin: each part takes up at most {@code OXYGEN_UPTAKE} × the water's oxygen (share of
     * saturation) × its surface ÷ its diffusion distance (half its thickness) grams per tick, the distance shortened by
     * circulation (1 + {@code OXYGEN_CIRCULATION} × what hearts and moving muscles deliver). Harvey's limit: a body
     * thicker than about sqrt(6 D C / M) can't breathe through its skin, so thin, flat and small bodies manage and
     * thick ones need circulation. A founder blob breathes freely to about 0.6 blocks at full metabolism in saturated
     * water. What it can't breathe is burnt anaerobically at {@code ANAEROBIC} times the cost (fermentation yields a
     * small share of what respiration does), and a part short of oxygen wears ({@code HYPOXIA_WEAR} × the shortfall²).
     * A cuticle slows uptake (× 1 − 0.6 × the gene), an outer skeleton covers the skin it is on.
     */
    static final float OXYGEN_UPTAKE = 1.7e-4f, OXYGEN_CIRCULATION = 2, ANAEROBIC = 5, HYPOXIA_WEAR = 4e-4f;
    /**
     * Ashore: a moist skin takes up {@code AIR_OXYGEN} times what it would from saturated water (air holds about thirty
     * times more oxygen than water and it diffuses much faster), but only while moist, and a soft body's exchange
     * surfaces collapse out of the water ({@code COLLAPSE}); a rigid one keeps its shape.
     */
    static final float AIR_OXYGEN = 3, COLLAPSE = 0.5f;
    /**
     * Water loss ashore: {@code EVAPORATION} × surface/volume (per block) × the air's drying power (× 1 + the sun) per
     * tick, as a share of body water; a rigid wall keeps {@code WALL_DRYING} of it, a cuticle cuts it by 90% at full;
     * {@code REWET} a tick back in the water; {@code SPLASH} × the waves per tick from spray at the water's edge. Below
     * {@code DESICCATION} of its water, every tissue, muscle and organ wears ({@link #DRY_WEAR} at 0.4).
     */
    static final float EVAPORATION = 1e-5f, WALL_DRYING = 0.3f, REWET = 0.01f, SPLASH = 0.002f, DESICCATION = 0.75f;
    /**
     * Temperature: metabolism × {@code Q10}^((T − optimum)/10); performance (cilia, bites, light, the sole) is full from
     * the optimum to 0.3 × the breadth above it and 0.5 × below, falling to nothing at the breadth above (heat is the
     * sharper edge) and twice it below; past those, damage ({@code THERMAL_WEAR} per tick per breadth of excess); a wide
     * window costs {@code THERMAL_UPKEEP} × basal per 10 °C of breadth. Ashore, full sun heats a body by
     * {@code SUN_HEAT} °C and evaporation from a moist one cools it by up to {@code EVAPORATIVE_COOLING}.
     */
    static final float Q10 = 2.5f, THERMAL_WEAR = 3e-4f, THERMAL_UPKEEP = 0.05f, SUN_HEAT = 12, EVAPORATIVE_COOLING = 6;
    /**
     * The shore: a drifting organism within two blocks of the surface is thrown up on a beach beside it (open air on
     * solid ground at the water's top, or a block above, up to two blocks away) with a chance of {@code SURF} × the
     * waves per tick; one stranded at the water's edge is carried back with {@code SWASH} × the waves per tick. (3
     * December 2026: 0.001 before; with floaters no longer climbing out over the edge, that threw two thirds of those
     * pressed against a beach up it in 5 minutes of ordinary waves: washing up should be a risk, likely in storms.)
     */
    static final float SURF = 0.0002f, SWASH = 0.0005f;
    /** A modular body grows as long as it is fed, to this many times its genetic size (and at most the trait's bound). */
    static final float MODULAR_GROWTH = 2;

    // ---------------------------------------------------------------- skin and skeletons (3 December 2026, format -12)

    /**
     * Defences: spines make a body harder to swallow ({@code SPINE_DETER} × their share of the surface off the chance)
     * and wound whoever tries ({@code SPINE_WOUND} × the share to its core's tissue); a shell makes it harder to
     * swallow too ({@code SHELL_DETER}). Drying ashore: a shell keeps {@code 1 − SHELL_DRYING} × its share of the loss.
     * Symbionts give {@code SYMBIONT_YIELD} of a phototroph's yield per area. Red marrow adds {@code MARROW_BLOOD} ×
     * its volume share to circulation.
     */
    static final float SPINE_DETER = 0.8f, SPINE_WOUND = 0.05f, SHELL_DETER = 0.4f, SHELL_DRYING = 0.85f, SYMBIONT_YIELD = 0.5f, MARROW_BLOOD = 2;
    /**
     * Biting (rasping and toothed mouths): a chunk of {@code BITE_VOLUME} × the biter's size cubed × its bite force,
     * less the armour it doesn't get through, off one part of a body too big to swallow (its tissue damaged by the
     * share of the part taken, at most half; the chunk is prey food; the prey loses as much energy again, bleeding), and
     * {@code BITE_MOMENT} × force × size cubed on that part's joint. Spines turn a bite away with the chance
     * {@code SPINE_DETER} × their share (wounding the biter).
     */
    static final float BITE_VOLUME = 0.01f, BITE_MOMENT = 1e-3f;
    /**
     * Broken joints: the wound a break makes in the part's tissue ({@code BREAK_WOUND}; half that in its parent's, its
     * muscle torn), bleeding while broken ({@code BLEED} × the part's volume share of the energy capacity per tick),
     * healing ({@code JOINT_HEAL} per tick at full repair effort: a few minutes), costing
     * {@code JOINT_HEAL_COST} × the part's share of capacity per unit healed (less with mineral in store).
     */
    static final float BREAK_WOUND = 0.25f, BLEED = 2e-6f, JOINT_HEAL = 1e-3f, JOINT_HEAL_COST = 0.05f;
    /**
     * The skeleton's labile mineral store (spongy bone most, solid and marrow bone some, shell a little): starving
     * (under a tenth of its capacity), a body resorbs it (all in {@code 1 / RESORB} ticks), getting back
     * {@code STORE_ENERGY} per block³ of store (bone's organic matrix, about a third of it, is protein) and weakening
     * its skeleton (joints half as strong when emptied); well fed (over 60%), it refills ten times slower at half as
     * much again in cost.
     */
    static final float RESORB = 1 / 2400f, REFILL = 1 / 24000f, STORE_ENERGY = 120;

    /** The labile mineral left in each organism's skeleton (0..1 of its store). */
    float[] mineralReserve = new float[16];
    private long bites, deterred, jointsBroken;

    /** Bites taken out of organisms, bites turned away by spines, joints broken, so far. */
    public long[] skinStats() {
        return new long[]{bites, deterred, jointsBroken};
    }

    /** The labile mineral left in its skeleton (0..1). */
    public float mineralReserve(int i) {
        return mineralReserve[i];
    }

    private void ensureSkin(int c) {
        mineralReserve = Arrays.copyOf(mineralReserve, c);
    }

    /** Biting a chunk off organism {@code j}, too big to swallow (see {@link #BITE_VOLUME}). */
    private void bite(int i, int j, Genome g, Mouth mouth, float gutCap) {
        Phenotype prey = genome[j].body().phenotype(maxParts);
        BodyState pb = body[j];
        float[] dj = damage[j];
        if (dj == null) return;
        float spines = prey.spineShare;
        if (spines > 0 && random.nextFloat() < SPINE_DETER * spines) {
            if (damage[i] != null) damage[i][0] = Math.min(1, damage[i][0] + SPINE_WOUND * spines);
            deterred++;
            return;
        }
        int p = pb == null ? 0 : random.nextInt(prey.n);
        float si = size[i], sj = size[j];
        float armour = prey.armour[p] * (1 - (1 - shellIntegrity[j]) * Math.min(1, prey.shell[p])) * (1 - mouth.penetration());
        float chunk = BITE_VOLUME * si * si * si * mouth.biteForce() * (1 - armour);
        float partVolume = (pb == null ? prey.volume[p] : BodyPhysics.volume(prey, pb, p)) * sj * sj * sj;
        float share = Math.min(0.5f, chunk / Math.max(1e-9f, partVolume));
        if (p < dj.length - 1) dj[p] = Math.min(1, dj[p] + share);
        float food = capacityOf(j) * PREY_TISSUE * share * (pb == null ? prey.volume[p] : BodyPhysics.volume(prey, pb, p));
        float room = Math.max(0, gutCap * (1 + (float) g.trait(Genome.Trait.STRETCH)) - gut[i]);
        float taken = Math.min(food, room);
        swallow(i, taken, g.efficiency()[Habitat.Food.PREY.ordinal()]);
        waste[i] += food - taken;
        energy[j] -= food; // (bleeding)
        if (pb != null && p > 0) BodyPhysics.stress(prey, pb, p, BITE_MOMENT * mouth.biteForce() * si * si * si, sj);
        bites++;
    }

    /**
     * On thinking steps: the skeleton's mineral store (drawn on when starving, refilled when fed, weakening the joints
     * while low) and broken joints (the wound each break makes, bleeding, healing with repair).
     */
    private void skeleton(int i, Phenotype ph, BodyState b, float[] d, int n, float effort, int interval, float s, float cap) {
        if (ph.calciumStore > 0) {
            float store = ph.calciumStore * s * s * s * STORE_ENERGY, reserve = mineralReserve[i];
            if (energy[i] < 0.1f * cap && reserve > 0) {
                float draw = Math.min(reserve, RESORB * interval);
                mineralReserve[i] = reserve - draw;
                energy[i] += draw * store;
            } else if (energy[i] > 0.6f * cap && reserve < 1) {
                float add = Math.min(1 - reserve, REFILL * interval);
                mineralReserve[i] = reserve + add;
                energy[i] -= 1.5f * add * store;
            }
            if (b != null) b.weakness = (1 - mineralReserve[i]) * Math.min(1, ph.calciumStore / Math.max(1e-6f, ph.skeletal + 0.1f * ph.mineralVolume));
        }
        if (b == null) return;
        int parts = Math.min(n, b.body.n);
        if (b.newBreaks != 0) {
            for (int p = 1; p < parts && p < 64; p++) {
                if ((b.newBreaks & 1L << p) == 0) continue;
                d[p] += BREAK_WOUND;
                d[n + p] += 2 * BREAK_WOUND;
                d[b.body.parent[p]] += 0.5f * BREAK_WOUND;
                jointsBroken++;
            }
            b.newBreaks = 0;
        }
        for (int p = 1; p < parts; p++) {
            float f = b.fracture[p];
            if (f <= 0) continue;
            float share = ph.volume[p] * cap;
            energy[i] -= BLEED * f * share * interval;
            float heal = Math.min(f, JOINT_HEAL * effort * interval);
            b.fracture[p] = f - heal <= 1e-4f ? 0 : f - heal;
            energy[i] -= heal * JOINT_HEAL_COST * share * (1 - 0.5f * mineralReserve[i] * Math.min(1, ph.calciumStore * 10));
        }
    }

    // ---------------------------------------------------------------- acidity: shells, skeletons and the water's carbonate (3 December 2026)

    /**
     * Shells dissolving: below saturation (Ω < 1 for the shell's mineral: calcite, aragonite or their mix by the
     * {@code ARAGONITE} trait) a shell loses {@code DISSOLVE} × (1 − Ω) of itself a tick (half gone in about eight
     * minutes at Ω = 0.5; pteropods' aragonite shells pit within days at Ω ≈ 0.7, Bednaršek et al. 2012), less what a
     * cuticle (an organic periostracum: × 1 − 0.7 × the trait) and mucus over it hold off (× 1 − 3 × its share of the
     * surface; at most 90% together). A corpse's shell, with nothing living to defend it, dissolves
     * {@code CORPSE_DISSOLVE} times as fast. Saturated again, a fed body ({@code REBUILD} of the shell a tick) builds it
     * back at its growing cost.
     */
    static final float DISSOLVE = 1e-4f, CORPSE_DISSOLVE = 2, REBUILD = 2e-4f;
    /**
     * Calcifying in water that is less supersaturated costs more (pumping protons out of the calcifying fluid to raise
     * its own saturation: corals and molluscs grow more slowly in acidified water): carbonate's growing cost × 1 +
     * 0.5 × ({@code CALCIFY_EASY} / Ω − 1), between 1 and 3 (Ω of 3 or more, today's tropical surface water: no
     * extra).
     */
    static final float CALCIFY_EASY = 3;
    /**
     * Calcium carbonate exchanged with the water per block³ of shell (mol): 27,100 a block (2.71 g/cm³), times
     * {@code 0.01}: organisms grow and live hundreds of times faster than the water's chemistry runs (minutes against
     * days), so their exchange is scaled down with them, or a bed of shells growing would strip a cell's alkalinity in
     * minutes.
     */
    static final float CARBONATE_MOL = 271;
    /**
     * Bone and teeth are apatite (calcium phosphate), not carbonate: sea water's Ω doesn't touch them. Acid does: below
     * pH {@code APATITE_PH} they cost more to lay down (up to twice by a unit lower), and an acidotic body buffers its
     * blood from its bone's mineral store ({@code ACIDOSIS} × the pH below it a tick: internal bone, under tissue, is
     * drawn on slowly rather than eaten away). Enamel's critical pH is about 5.5, bone's mineral starts to go at 6-6.5.
     */
    static final float APATITE_PH = 7, ACIDOSIS = 1e-4f;
    /**
     * Soft bodies: water outside pH {@code ACID_PH}..{@code ALKALINE_PH} costs ion regulation, {@code ACID_STRESS} ×
     * basal metabolism per pH unit beyond (CO2 seeps: below about 7 most animals but the hardiest are gone).
     */
    static final float ACID_PH = 7, ALKALINE_PH = 9.5f, ACID_STRESS = 0.5f;

    /** The shell left on each organism (0..1 of what its genes build): acid water dissolves it. */
    float[] shellIntegrity = new float[16];
    /** Extra mineral cost from the water's chemistry (as a volume share of mineral: carbonate at low Ω, bone in acid). */
    float[] mineralExtra = new float[16];
    private final float[] chemistry = new float[3];
    private long shellsDissolved;

    /** The shell left on an organism (0..1). */
    public float shellIntegrity(int i) {
        return shellIntegrity[i];
    }

    /** Organisms' shells dissolved so far (whole shells' worth, living and dead). */
    public long shellsDissolved() {
        return shellsDissolved;
    }

    /** Sponges' spicules and choanoflagellates' loricae are silica: carbonate saturation doesn't matter to them. */
    static boolean silica(Genome g) {
        Lineage l = lineage(g);
        return l == Lineage.SPONGE || l == Lineage.CHOANOFLAGELLATE;
    }

    /** The saturation its shell mineral sees: calcite's and aragonite's mixed by the trait. */
    private static float omega(Genome g, float calcite, float aragonite) {
        float a = (float) g.trait(Genome.Trait.ARAGONITE);
        return (1 - a) * calcite + a * aragonite;
    }

    /** What a shell's cover keeps off it (0..0.9): an organic cuticle (periostracum) and mucus. */
    private static float shellCover(Genome g, Phenotype ph) {
        return Math.min(0.9f, 0.7f * (float) g.trait(Genome.Trait.CUTICLE) + 3 * ph.mucus * Integument.MUCUS_REF);
    }

    /** The carbonate (mol) left in a body's shell and spines. */
    private float shellMol(int i) {
        Genome g = genome[i];
        Phenotype ph = g.body().phenotype(maxParts);
        if (ph.carbonateVolume <= 0 || silica(g)) return 0;
        float s = size[i];
        return ph.carbonateVolume * s * s * s * shellIntegrity[i] * CARBONATE_MOL;
    }

    /**
     * On thinking steps, in water: the water's pH and saturation (one look-up), the shell dissolving or being rebuilt,
     * the cost of laying down mineral in it, acidosis drawing on bone, and soft bodies' ion regulation at extreme pH.
     */
    private void acidity(int i, Genome g, Phenotype ph, int interval, float s, float cap, float metabolism, Habitat habitat) {
        mineralExtra[i] = 0;
        if (dry[i] != 0 || !habitat.carbonate(x[i], y[i], z[i], chemistry)) return;
        float pH = chemistry[0];
        BodyState b = body[i];
        float carbonate = silica(g) ? 0 : ph.carbonateVolume;
        if (carbonate > 0) {
            float omega = omega(g, chemistry[1], chemistry[2]), whole = carbonate * s * s * s * CARBONATE_MOL;
            mineralExtra[i] += carbonate * (Math.clamp(1 + 0.5f * (CALCIFY_EASY / Math.max(0.01f, omega) - 1), 1f, 3f) - 1);
            float integrity = shellIntegrity[i];
            if (omega < 1 && integrity > 0) {
                float loss = Math.min(integrity, DISSOLVE * (1 - Math.max(0, omega)) * (1 - shellCover(g, ph)) * interval);
                shellIntegrity[i] = integrity - loss;
                habitat.calcify(x[i], y[i], z[i], loss * whole);
                if (shellIntegrity[i] <= 0) shellsDissolved++;
            } else if (omega >= 1 && integrity < 1 && energy[i] > 0.3f * cap) {
                float gain = Math.min(1 - integrity, REBUILD * interval);
                shellIntegrity[i] = integrity + gain;
                energy[i] -= gain * 0.5f * SKELETON_GROWTH * carbonate * cap * (1 + mineralExtra[i] / carbonate);
                habitat.calcify(x[i], y[i], z[i], -gain * whole);
            }
            // a shell eaten away no longer holds joints as it did
            if (b != null && ph.shellShare > 0) {
                float weak = (1 - shellIntegrity[i]) * Math.min(1, 2 * ph.shellShare);
                b.weakness = ph.calciumStore > 0 ? Math.max(b.weakness, weak) : weak;
            }
        }
        if (pH < APATITE_PH) {
            float acid = APATITE_PH - pH;
            float bone = Math.max(0, ph.mineralVolume - ph.carbonateVolume);
            if (bone > 0) mineralExtra[i] += bone * Math.min(1, acid);
            if (ph.calciumStore > 0 && pH < APATITE_PH - 0.5f) mineralReserve[i] = Math.max(0, mineralReserve[i] - ACIDOSIS * (APATITE_PH - 0.5f - pH) * interval);
        }
        float stress = Math.max(0, ACID_PH - pH) + Math.max(0, pH - ALKALINE_PH);
        if (stress > 0) energy[i] -= ACID_STRESS * Math.min(2, stress) * metabolism * BASAL * s * s * interval;
    }

    /** A corpse's shell dissolving in corrosive water (every 20 ticks, with its decay). */
    private void corpseShell(int i, Habitat habitat) {
        if (shellIntegrity[i] <= 0) return;
        Genome g = genome[i];
        Phenotype ph = g.body().phenotype(maxParts);
        if (ph.carbonateVolume <= 0 || silica(g) || !habitat.carbonate(x[i], y[i], z[i], chemistry)) return;
        float omega = omega(g, chemistry[1], chemistry[2]);
        if (omega >= 1) return;
        float s = size[i], loss = Math.min(shellIntegrity[i], CORPSE_DISSOLVE * DISSOLVE * (1 - Math.max(0, omega)) * 20);
        shellIntegrity[i] -= loss;
        habitat.calcify(x[i], y[i], z[i], loss * ph.carbonateVolume * s * s * s * CARBONATE_MOL);
        if (shellIntegrity[i] <= 0) shellsDissolved++;
    }

    private void ensureLife(int c) {
        ensureSkin(c);
        shellIntegrity = Arrays.copyOf(shellIntegrity, c);
        mineralExtra = Arrays.copyOf(mineralExtra, c);
        attached = Arrays.copyOf(attached, c);
        hydration = Arrays.copyOf(hydration, c);
        oxygen = Arrays.copyOf(oxygen, c);
        burn = Arrays.copyOf(burn, c);
        selfFed = Arrays.copyOf(selfFed, c);
        thermalRate = Arrays.copyOf(thermalRate, c);
        thermalPerf = Arrays.copyOf(thermalPerf, c);
        bodyTemperature = Arrays.copyOf(bodyTemperature, c);
        contactArea = Arrays.copyOf(contactArea, c);
        dryRate = Arrays.copyOf(dryRate, c);
        floorKey = Arrays.copyOf(floorKey, c);
        restAt = Arrays.copyOf(restAt, c);
    }

    private void initLife(int i) {
        attached[i] = 0;
        hydration[i] = oxygen[i] = thermalRate[i] = thermalPerf[i] = mineralReserve[i] = shellIntegrity[i] = 1;
        mineralExtra[i] = 0;
        burn[i] = selfFed[i] = contactArea[i] = dryRate[i] = 0;
        floorKey[i] = 0;
        bodyTemperature[i] = (float) genome[i].trait(Genome.Trait.THERMAL_OPTIMUM);
        if (body[i] != null) body[i].rigid = genome[i].profile().rigid();
    }

    private void moveLife(int w, int r) {
        attached[w] = attached[r];
        hydration[w] = hydration[r];
        mineralReserve[w] = mineralReserve[r];
        shellIntegrity[w] = shellIntegrity[r];
        mineralExtra[w] = mineralExtra[r];
        oxygen[w] = oxygen[r];
        burn[w] = burn[r];
        selfFed[w] = selfFed[r];
        thermalRate[w] = thermalRate[r];
        thermalPerf[w] = thermalPerf[r];
        bodyTemperature[w] = bodyTemperature[r];
        contactArea[w] = contactArea[r];
        dryRate[w] = dryRate[r];
        floorKey[w] = floorKey[r];
        restAt[w] = restAt[r];
    }

    /** The halves of a split: the parent stays where it is held; the other half drifts off (fragments, buds, young). */
    private void splitLife(int i, int c) {
        attached[c] = 0;
        floorKey[c] = 0;
        hydration[c] = hydration[i];
        mineralReserve[c] = mineralReserve[i];
        shellIntegrity[c] = shellIntegrity[i];
        mineralExtra[c] = mineralExtra[i];
        oxygen[c] = oxygen[i];
        thermalRate[c] = thermalRate[i];
        thermalPerf[c] = thermalPerf[i];
        bodyTemperature[c] = bodyTemperature[i];
        if (body[i] != null) body[i].rigid = genome[i].profile().rigid();
        if (body[c] != null) body[c].rigid = genome[c].profile().rigid();
    }

    /** Upkeep (× basal) of the holdfast, filter, sole enzymes, cuticle and thermal breadth genes. */
    static float lifeUpkeep(Genome g) {
        return (float) (g.trait(Genome.Trait.HOLDFAST) * HOLDFAST_UPKEEP + g.trait(Genome.Trait.FILTER) * FILTER_UPKEEP
                + g.trait(Genome.Trait.SOLE) * SOLE_UPKEEP + g.trait(Genome.Trait.CUTICLE) * 0.1
                + g.trait(Genome.Trait.THERMAL_BREADTH) / 10 * THERMAL_UPKEEP) + kindUpkeep(g);
    }

    /** The largest size a modular body grows to. */
    static float modularMaxSize(Genome g) {
        return (float) Math.min(Genome.Trait.MAX_SIZE.max, MODULAR_GROWTH * g.trait(Genome.Trait.MAX_SIZE));
    }

    /** What its cells can't do whatever the network says: a wall has no cilia; only a flexible phagotroph engulfs or everts. */
    private void restrict(Genome g, int o) {
        CellProfile cp = g.profile();
        if (cp == CellProfile.ANIMAL) return;
        if (cp.rigid()) nodes[o + Genome.OUT_CILIA] = 0;
        if (!cp.ingests()) nodes[o + Genome.OUT_ENGULF] = nodes[o + Genome.OUT_EVERT] = 0;
    }

    /** The body's surface now (blocks²). */
    float surface(int i, Genome g) {
        float s = size[i];
        BodyState b = body[i];
        if (b == null) return g.body().phenotype(maxParts).surface(0) * s * s;
        float a = 0;
        for (int p = 0; p < b.body.n; p++) a += b.surfaceArea(p, s);
        return a;
    }

    /** The upper surface facing the light (blocks²): a one-part body's top face, a jointed body's parts as if level. */
    private float upper(int i, Genome g) {
        float s = size[i];
        BodyState b = body[i];
        Phenotype ph = g.body().phenotype(maxParts);
        if (b == null) return ph.area[1] * s * s;
        float a = 0;
        for (int p = 0; p < b.body.n; p++) a += b.extent(p, 0, s) * b.extent(p, 2, s);
        return a;
    }

    /**
     * Area resting on the floor (blocks²): a jointed body's measured contact (full physics), else its underside (the
     * core's lower face) when it lies on the floor.
     */
    private float contact(int i, Genome g, boolean floor) {
        BodyState b = body[i];
        if (b != null) {
            float a = 0;
            for (int p = 0; p < b.body.n; p++) a += b.floorContact(p);
            if (a > 0) return a;
        }
        if (!floor) return 0;
        // a one-part body's underside; a jointed one's parts as if lying level (under the simplified model, which
        // measures no contacts; or under full physics between contact checks)
        if (b != null) return upper(i, g);
        float s = size[i];
        return g.body().phenotype(maxParts).area[1] * s * s;
    }

    /** How hard its holdfast holds (against the water's push). */
    private float hold(int i, Genome g) {
        return HOLD * (MUCUS_HOLD * g.body().phenotype(maxParts).soleMucus + (float) g.trait(Genome.Trait.HOLDFAST)) * contactArea[i] * (g.profile().rigid() ? WALL_HOLD : 1);
    }

    /**
     * Attaching and letting go, on thinking steps: with the {@code attach} output on and something under it, it settles
     * (cement costs a little); held, it lets go when the output falls, it is out of the water or has nothing under it,
     * and is torn off (damaged) when the current pushes harder than its holdfast holds.
     */
    private void attachment(int i, Genome g, int o, float cap) {
        float want = nodes[o + Genome.OUT_ATTACH];
        if (attached[i] < 0) {
            attached[i]++;
            return;
        }
        if (attached[i] > 0) {
            if (want < 0.5f || dry[i] != 0 && !lineage(g).terrestrial() || contactArea[i] <= 0) {
                attached[i] = 0;
                return;
            }
            float push = 0.5f * (cx[i] * cx[i] + cy[i] * cy[i] + cz[i] * cz[i]) * surface(i, g) * 0.25f;
            if (push > hold(i, g)) {
                attached[i] = (byte) -REGROW_HOLD;
                tornOff++;
                damage[i][0] = Math.min(1, damage[i][0] + TEAR_DAMAGE * (float) g.trait(Genome.Trait.HOLDFAST));
            }
        } else if (want > 0.5f && contactArea[i] > 0 && (dry[i] == 0 || lineage(g).terrestrial())) {
            attached[i] = 1;
            attachments++;
            energy[i] -= ATTACH_COST * cap;
        }
    }

    /**
     * Filter feeding (a flexible phagotroph that can digest suspended food): water its cilia pump past it, and the
     * current past a held body, give up the share of their plankton and marine snow it catches, into the stomach as
     * suspended food (what doesn't fit goes back as waste).
     */
    private void filter(int i, Genome g, float gutCap, int interval, Habitat habitat) {
        float e = g.efficiency()[Habitat.Food.SUSPENDED.ordinal()];
        if (e < 0.05f) return; // (it can't digest what it would catch: it doesn't keep it)
        float room = gutCap * (1 + (float) g.trait(Genome.Trait.STRETCH)) - gut[i];
        if (room <= 0) return;
        float area = surface(i, g), beat = nodes[i * STRIDE + Genome.OUT_CILIA] * (float) g.trait(Genome.Trait.CILIA_POWER);
        float pumped = PUMP * beat * area * ciliaHere[i];
        float passive = attached[i] > 0 ? (float) Math.sqrt(cx[i] * cx[i] + cy[i] * cy[i] + cz[i] * cz[i]) * area * 0.25f : 0;
        // (mucus on the skin catches particles; cilia pump in proportion to their share of the surface; a mouth for
        // bigger food filters poorly: format -12)
        Phenotype form = g.body().phenotype(maxParts);
        pumped *= form.ciliaCover;
        float capture = (CAPTURE_BASE * form.mucus + FILTER_CAPTURE * (float) g.trait(Genome.Trait.FILTER)) * g.mouth(maxParts).filter();
        float got = habitat.filter(x[i], y[i], z[i], (pumped + passive) * interval, capture);
        if (got <= 0) return;
        float taken = Math.min(got, room);
        swallow(i, taken, e);
        waste[i] += got - taken;
        filtered += taken;
    }

    /**
     * Feeding through the surface, on thinking steps: dissolved organic matter through the skin (in proportion to its
     * area); the mat or detritus under the body through the sole (external digestion over the whole underside, for
     * osmotrophs always, others by the sole gene); light on the upper surface (phototrophs); reduced chemicals
     * (chemotrophs, with oxygen to burn them). Straight into energy: each part feeds itself, which is the share of its
     * upkeep {@link #selfFed} remembers.
     */
    private void surfaceFeeding(int i, Genome g, Organs.Anatomy an, float cap, float feed, int interval, Habitat habitat) {
        CellProfile cp = g.profile();
        boolean osmotroph = cp.trophic() == CellProfile.Trophic.OSMOTROPH;
        float area = -1, gained = 0, perf = thermalPerf[i]; // (the surface, worked out when something needs it)
        photoMade = 0;
        Phenotype skinForm = g.body().phenotype(maxParts);
        if (dry[i] == 0) {
            float dissolved = habitat.dissolved(x[i], y[i], z[i]);
            if (dissolved > 0) {
                area = surface(i, g);
                // (through the skin that lets it pass: bare skin and cilia, not shell; format -12)
                gained += habitat.absorb(x[i], y[i], z[i], dissolved * area * (osmotroph ? 1 : SKIN_UPTAKE) * skinForm.absorptive * interval);
            }
            float sole = (osmotroph ? 1 : cp.ingests() ? (float) g.trait(Genome.Trait.SOLE) : 0) * skinForm.soleUptake;
            if (sole > 0.02f && contactArea[i] > 0 && feed > 0.05f) {
                int bx = (int) Math.floor(x[i]), by = (int) Math.floor(y[i]), bz = (int) Math.floor(z[i]);
                float[] e = osmotroph ? OSMOTROPH_EFFICIENCY : g.efficiency();
                if (habitat.food(bx, by, bz, e) > 0) {
                    float bite = SOLE_RATE * sole * contactArea[i] * feed * perf * interval * (osmotroph ? osmotrophBoost(g) : 1);
                    float got = habitat.eat(bx, by, bz, bite, e);
                    float q = e[habitat.lastFood().ordinal()] * SOLE_MIXING * (1 - SOLE_LOSS);
                    gained += got * q;
                    habitat.excrete(bx, by, bz, got * (1 - q));
                    energy[i] -= bite * ENZYME_LOSS * EVERTED_LOSS_PRESSED / EVERTED_LOSS_OPEN;
                    soleFed += got * q;
                }
            }
            if (cp.trophic() == CellProfile.Trophic.CHEMOTROPH) {
                float chemicals = habitat.chemicals(x[i], y[i], z[i]);
                if (chemicals > 0) gained += CHEMO * (area < 0 ? surface(i, g) : area) * chemicals * Math.min(1, 2 * oxygen[i]) * perf * interval;
            }
        } else if (lineage(g).terrestrial() && moist(i) > 0.2f) {
            gained += landFeeding(i, g, feed, interval, habitat); // (kinds of life: slime moulds on damp ground)
        }
        if (cp.trophic() != CellProfile.Trophic.PHOTOTROPH && skinForm.symbiont > 0.01f && dry[i] == 0) {
            // photosynthetic symbionts in the upper skin (zooxanthellae in corals and giant clams): part of the
            // phototrophs' yield per area, and their oxygen (format -12)
            float light = habitat.light(x[i], y[i], z[i]);
            if (light > 0) {
                float made = PHOTO * SYMBIONT_YIELD * skinForm.symbiont * upper(i, g) * light * perf * interval;
                gained += made;
                photoMade += made;
            }
        }
        if (cp.trophic() == CellProfile.Trophic.PHOTOTROPH) {
            // (ashore, only while moist)
            // (kinds of life: light at the thallus's top, through its pigments; see lightFor)
            boolean kindLight = lineage(g) != Lineage.UNSPECIFIED || g.trait(Genome.Trait.PIGMENT) > 0 || g.trait(Genome.Trait.GAS_BLADDER) > 0;
            float light = (kindLight ? lightFor(i, g, habitat) : habitat.light(x[i], y[i], z[i])) * (dry[i] == 0 ? 1 : moist(i));
            if (light > 0) {
                float made = PHOTO * upper(i, g) * light * perf * interval;
                gained += made;
                photoMade = made; // (1 g of oxygen per unit made)
                if (lineage(g).alga() && dry[i] == 0) {
                    // macroalgae exude part of what they fix as dissolved organic matter
                    gained -= made * EXUDATION;
                    habitat.release(x[i], y[i], z[i], made * EXUDATION);
                }
            }
        }
        float drought = (float) g.trait(Genome.Trait.DROUGHT);
        if (drought > 0) gained *= 1 - 0.4f * drought; // (protective compounds slow a drought-tolerant lineage)
        energy[i] = Math.min(cap, energy[i] + gained);
        float upkeep = burn[i] * interval;
        selfFed[i] = upkeep > 0 ? Math.clamp(gained / upkeep, 0f, 1f) : 0;
    }

    /** How moist its skin is (0..1) by its body water: wet down to 0.8 of it, dry at 0.45. */
    private float moist(int i) {
        return Math.clamp((hydration[i] - 0.45f) / 0.35f, 0f, 1f);
    }

    /**
     * Breathing, on thinking steps: what it burnt needs oxygen (less what it made by light); each part takes up what
     * its surface, the water's oxygen and its thickness allow (circulation helps), and the water gives what it has.
     * The share met is {@link #oxygen}; the rest is burnt anaerobically (in {@link #live}), and parts short of it wear.
     * Ashore it breathes air through a moist skin only.
     */
    private void respire(int i, Genome g, Organs.Anatomy an, int interval, float s, Habitat habitat) {
        float demand = burn[i] * interval, made = photoMade;
        photoMade = 0;
        if (dormant(i, g)) {
            oxygen[i] = 1; // (dormant: nothing to fuel)
            return;
        }
        if (demand <= 0) {
            oxygen[i] = 1;
            return;
        }
        float need = demand - made;
        if (need <= 0) {
            oxygen[i] = 1;
            if (dry[i] == 0) habitat.photosynthesise(x[i], y[i], z[i], -need);
            return;
        }
        boolean ashore = dry[i] != 0;
        CellProfile cp = g.profile();
        // (a shell keeps a body's shape ashore, as a wall does)
        float o2 = ashore ? AIR_OXYGEN * moist(i) * (cp.rigid() ? 1 : COLLAPSE + (1 - COLLAPSE) * an.body.shellShare * shellIntegrity[i]) : habitat.oxygen(x[i], y[i], z[i]);
        float skin = 1 - 0.6f * (float) g.trait(Genome.Trait.CUTICLE);
        // circulation: hearts and moving muscles (or cilia) shorten the distance oxygen must diffuse
        float[] d = damage[i];
        int n = an.parts();
        float pump = 0;
        for (int k : an.hearts()) pump += an.rate(k) * (1 - d[2 * n + k]) * an.volume(k) * HEART_POWER;
        float beat = nodes[i * STRIDE + Genome.OUT_CILIA] * (float) g.trait(Genome.Trait.CILIA_POWER);
        Phenotype ph = an.body;
        pump += ph.marrow * MARROW_BLOOD; // (red marrow: more blood to carry it)
        BodyState b = body[i];
        int parts = Math.min(n, Math.min(ph.n, partOxygen.length));
        float volume = 0;
        float[] partVolume = this.partVolume;
        for (int p = 0; p < parts; p++) volume += partVolume[p] = b == null ? ph.volume[p] : BodyPhysics.volume(ph, b, p);
        float uptake = 0;
        for (int p = 0; p < parts; p++) {
            float v = partVolume[p];
            float area = b == null ? ph.surface(p) * s * s : b.surfaceArea(p, s);
            float half = b == null ? Math.min(ph.half[p * 3], Math.min(ph.half[p * 3 + 1], ph.half[p * 3 + 2])) * s
                    : 0.5f * Math.min(b.extent(p, 0, s), Math.min(b.extent(p, 1, s), b.extent(p, 2, s)));
            area *= ph.permeable[p]; // (what its covers let through: format -12)
            float moving = MUSCLE_CIRCULATION * (b != null && p > 0 ? Math.abs(b.activation[p]) : beat);
            float capacity = OXYGEN_UPTAKE * o2 * area * skin * (1 + OXYGEN_CIRCULATION * (pump + moving)) / Math.max(1e-4f, half) * interval;
            float wants = need * v / Math.max(1e-6f, volume);
            float got = Math.min(capacity, wants);
            partOxygen[p] = wants > 0 ? got / wants : 1;
            uptake += got;
        }
        float actual = ashore ? uptake : uptake > 0 ? habitat.breathe(x[i], y[i], z[i], uptake) : 0;
        float scale = uptake > 0 ? actual / uptake : 0;
        oxygen[i] = Math.clamp((made + actual) / demand, 0f, 1f);
        // parts short of oxygen wear (little for a small shortfall, much in anoxia)
        for (int p = 0; p < parts; p++) {
            float shortfall = 1 - partOxygen[p] * scale;
            if (shortfall <= 0.05f) continue;
            float wear = HYPOXIA_WEAR * shortfall * shortfall * interval;
            d[p] += wear;
            d[n + p] += wear;
        }
    }

    /**
     * The temperature, on thinking steps: the body's (the water's, or ashore the air's plus the sun, less evaporation),
     * and with it the metabolism's rate (Q10), performance, and damage past the window; ashore also how fast it dries.
     */
    private void thermal(int i, Genome g, float celsius, Habitat habitat) {
        float t = celsius;
        if (dry[i] != 0) {
            float sun = habitat.sun(x[i], y[i], z[i]), drying = habitat.drying(x[i], y[i], z[i]), wet = moist(i);
            t += SUN_HEAT * sun * (lineage(g).terrestrial() ? 1 - 0.5f * (float) g.trait(Genome.Trait.PIGMENT) : 1) - EVAPORATIVE_COOLING * Math.clamp(drying, 0f, 1f) * wet;
            // water lost through the surface for the volume it has; a wall or a cuticle slows it; rain and spray re-wet
            float s = size[i], volume = 0;
            BodyState b = body[i];
            if (b == null) volume = s * s * s;
            else for (int p = 0; p < b.body.n; p++) volume += b.volume(p, s);
            float perVolume = surface(i, g) / Math.max(1e-6f, volume);
            dryRate[i] = drying > 0
                    ? EVAPORATION * perVolume * drying * (1 + sun) * (g.profile().rigid() ? WALL_DRYING : 1) * (1 - 0.9f * (float) g.trait(Genome.Trait.CUTICLE))
                    * (1 - SHELL_DRYING * g.body().phenotype(maxParts).shellShare * shellIntegrity[i])
                    : drying * REWET * 0.2f;
        }
        bodyTemperature[i] = t;
        float optimum = (float) g.trait(Genome.Trait.THERMAL_OPTIMUM), breadth = (float) g.trait(Genome.Trait.THERMAL_BREADTH);
        float dt = t - optimum;
        // (the power only when the temperature differs from the last one worked out: most share their water's)
        if (dt != lastThermalDt) {
            lastThermalDt = dt;
            lastThermalRate = Math.clamp((float) Math.pow(Q10, dt / 10), 0.25f, 4f);
        }
        thermalRate[i] = lastThermalRate;
        float off = dt >= 0 ? Math.max(0, dt - 0.3f * breadth) / (0.7f * breadth) : Math.max(0, -dt - 0.5f * breadth) / (1.5f * breadth);
        thermalPerf[i] = Math.clamp(1 - off * off, 0.05f, 1f);
        float excess = dt > breadth ? (dt - breadth) / breadth : -dt > 2 * breadth ? 0.5f * (-dt - 2 * breadth) / (2 * breadth) : 0;
        if (excess > 0) {
            float[] d = damage[i];
            if (d == null) return;
            float wear = THERMAL_WEAR * excess * currentRules.thinkInterval();
            for (int k = 0; k < d.length; k++) d[k] = Math.min(1, d[k] + wear);
        }
    }

    /** Ashore, each tick: water lost (or regained in rain), and below {@link #DESICCATION} of it, wear everywhere. */
    private void ashore(int i) {
        float h = hydration[i] = Math.clamp(hydration[i] - dryRate[i], 0f, 1f);
        if (h >= DESICCATION) return;
        float wear = DRY_WEAR * (DESICCATION - h) / 0.35f * (1 - (float) genome[i].trait(Genome.Trait.DROUGHT)); // (kinds: dormant, not worn)
        float[] d = damage[i];
        for (int k = 0; k < d.length - 1; k++) d[k] = Math.min(1, d[k] + wear);
    }

    /**
     * Surf, on thinking steps: a drifting organism (not held fast) within two blocks of the surface may be thrown up on
     * a beach beside it by the waves.
     */
    private void surf(int i, int interval, Habitat habitat) {
        if (attached[i] > 0) return;
        float waves = habitat.waves(x[i], z[i]);
        if (waves <= 0 || random.nextFloat() >= SURF * waves * interval) return;
        int bx = (int) Math.floor(x[i]), by = (int) Math.floor(y[i]), bz = (int) Math.floor(z[i]);
        int top;
        Habitat.Medium above = habitat.medium(bx, by + 1, bz);
        if (above == Habitat.Medium.AIR) top = by + 1;
        else if (above == Habitat.Medium.WATER && habitat.medium(bx, by + 2, bz) == Habitat.Medium.AIR) top = by + 2;
        else return;
        int turn = random.nextInt(4);
        for (int k = 0; k < 4; k++) {
            int dir = (k + turn) & 3, dx = dir == 0 ? 1 : dir == 1 ? -1 : 0, dz = dir == 2 ? 1 : dir == 3 ? -1 : 0;
            for (int reach = 1; reach <= 2; reach++) {
                for (int up = 0; up <= 1; up++) {
                    int tx = bx + dx * reach, ty = top + up, tz = bz + dz * reach;
                    if (habitat.medium(tx, ty, tz) != Habitat.Medium.AIR || habitat.medium(tx, ty - 1, tz) != Habitat.Medium.SOLID) continue;
                    x[i] = tx + 0.2 + random.nextDouble() * 0.6;
                    y[i] = ty + 0.02;
                    z[i] = tz + 0.2 + random.nextDouble() * 0.6;
                    dry[i] = 1;
                    strandings++;
                    return;
                }
            }
        }
    }

    /** Stranded at the water's edge, on thinking steps: spray re-wets it, and the swash may carry it back in. */
    private void shore(int i, int interval, Habitat habitat) {
        float waves = habitat.waves(x[i], z[i]);
        if (waves <= 0) return;
        int bx = (int) Math.floor(x[i]), by = (int) Math.floor(y[i]), bz = (int) Math.floor(z[i]);
        for (int dir = 0; dir < 4; dir++) {
            int tx = bx + (dir == 0 ? 1 : dir == 1 ? -1 : 0), tz = bz + (dir == 2 ? 1 : dir == 3 ? -1 : 0);
            for (int dy = 0; dy >= -1; dy--) {
                if (habitat.medium(tx, by + dy, tz) != Habitat.Medium.WATER) continue;
                hydration[i] = Math.min(1, hydration[i] + SPLASH * waves * interval);
                if (random.nextFloat() < SWASH * waves * interval) {
                    x[i] = tx + 0.5;
                    y[i] = by + dy + 0.5;
                    z[i] = tz + 0.5;
                    dry[i] = 0;
                    swashed++;
                }
                return;
            }
        }
    }

    // ---- founders, nucleation and reports

    /** Sets a founder's thermal optimum to the water it is seeded in (°C). */
    public void acclimate(int i, float celsius) {
        genome[i] = genome[i].withTrait(Genome.Trait.THERMAL_OPTIMUM, celsius);
        bodyTemperature[i] = celsius;
    }

    /**
     * A colonial cluster arising from a microbial mat (nucleation): 2-4 identical units with a random cell profile and a
     * simple network ({@link Nucleation}), its thermal optimum the water's. Returns its index.
     */
    public int nucleate(double px, double py, double pz, float celsius) {
        return nucleate(px, py, pz, celsius, CellProfile.random(random));
    }

    /** As {@link #nucleate(double, double, double, float)} with a chosen profile (tests, commands). */
    public int nucleate(double px, double py, double pz, float celsius, CellProfile profile) {
        int units = 2 + random.nextInt(3);
        Genome g = Nucleation.genome(random, profile, units, celsius);
        float s = Nucleation.size(units);
        nucleated++;
        return add(px, py, pz, s, capacity(s) * tissue(g) * 0.8f, 0, g, false);
    }

    public boolean attached(int i) {
        return attached[i] > 0;
    }

    /** Puts an organism out of the water where it is (tests, demonstrations): it is ashore until it gets back in. */
    public void strand(int i) {
        dry[i] = 1;
        attached[i] = 0;
    }

    public float hydration(int i) {
        return hydration[i];
    }

    /** The share of its oxygen demand it met at its last thinking step (0..1). */
    public float oxygenLevel(int i) {
        return oxygen[i];
    }

    public float bodyTemperature(int i) {
        return bodyTemperature[i];
    }

    /** How well it works at its temperature (0..1). */
    public float thermalPerformance(int i) {
        return thermalPerf[i];
    }

    /** Share of its upkeep fed through its own surface at its last thinking step. */
    public float selfFed(int i) {
        return selfFed[i];
    }

    /**
     * {attachments, torn off, thrown ashore by waves, carried back by the swash, deaths short of oxygen, deaths
     * overheated ashore, clusters nucleated} so far.
     */
    public long[] lifeStats() {
        return new long[]{attachments, tornOff, strandings, swashed, hypoxicDeaths, heatDeaths, nucleated};
    }

    /** Organisms that left the water by their own (or the water's) movement so far, not thrown up by waves. */
    public long climbedOut() {
        return climbedOut;
    }

    /** Food taken by filtering and through the sole so far (energy units). */
    public double[] surfaceFood() {
        return new double[]{filtered, soleFed};
    }

    /** Living organisms per cell profile ({@link CellProfile#key}). */
    public int[] profileCounts() {
        int[] counts = new int[CellProfile.KEYS];
        for (int i = 0; i < count; i++) if (state[i] == ALIVE) counts[genome[i].profile().key()]++;
        return counts;
    }

    /** State saved for these: {attached, hydration, oxygen, the skeleton's mineral reserve (since format -12), the shell left (since 3 December 2026)}. */
    public float[] lifeState(int i) {
        return new float[]{attached[i] > 0 ? 1 : 0, hydration[i], oxygen[i], mineralReserve[i], shellIntegrity[i]};
    }

    public void restoreLife(int i, float[] in) {
        if (in == null || in.length < 3) return;
        attached[i] = (byte) (in[0] > 0.5f ? 1 : 0);
        hydration[i] = Math.clamp(in[1], 0f, 1f);
        oxygen[i] = Math.clamp(in[2], 0f, 1f);
        if (in.length >= 4) mineralReserve[i] = Math.clamp(in[3], 0f, 1f);
        if (in.length >= 5) shellIntegrity[i] = Math.clamp(in[4], 0f, 1f);
    }

    // ---------------------------------------------------------------- kinds of life (3 December 2026): macroalgae, sponges,
    // choanoflagellate colonies, slime moulds and lichens (see Lineage); kind-gated traits

    /**
     * Macroalgae release a share of what they fix as dissolved organic matter ({@code EXUDATION}: real kelps and
     * rockweeds exude roughly 10-40% of their carbon), feeding the water's microbes and absorbers. Upkeep (× basal) of
     * accessory pigments, gas bladders, hyphae and decomposing enzymes; a gas bladder's lift (as the buoyancy gene's
     * regulation, at full gene), which grows in with the thallus (none below {@code BLADDER_FROM} blocks: spores and
     * young sporophytes have none).
     */
    static final float EXUDATION = 0.1f, PIGMENT_UPKEEP = 0.1f, BLADDER_UPKEEP = 0.05f, BLADDER_LIFT = 1.5f * REGULATION, BLADDER_FROM = 0.1f,
            HYPHAE_UPKEEP = 0.15f, ENZYMES_UPKEEP = 0.1f;
    /**
     * Grazing a living producer (a macroalga or lichen touching the grazer's body): the bite comes out of its reserve,
     * and its tissue takes {@code GRAZE_DAMAGE} × the bite's share of its capacity in damage (it regrows by repair).
     * Soil microbes give a land lineage's underside {@code SOIL_RATE} energy units per tick per block² of contact.
     */
    static final float GRAZE_DAMAGE = 0.5f, SOIL_RATE = 0.004f;
    /** Spores released at a time (modular lineages with the spores gene), and the smallest spore (blocks). */
    static final int SPORES_PER_RELEASE = 3;
    static final float SPORE_SIZE = 0.03f;
    /** Living producers grazers can bite (macroalgae and lichens), this tick: none, no search. */
    private int producersLiving;
    private long sporesReleased, fruitings, grazed;

    static Lineage lineage(Genome g) {
        return g.profile().lineage();
    }

    /** Upkeep (× basal) of the kind-gated organs: pigments, gas bladders, hyphae, enzymes (0 for lineages without them). */
    static float kindUpkeep(Genome g) {
        return (float) (g.trait(Genome.Trait.PIGMENT) * PIGMENT_UPKEEP + g.trait(Genome.Trait.GAS_BLADDER) * BLADDER_UPKEEP
                + g.trait(Genome.Trait.HYPHAE) * HYPHAE_UPKEEP + g.trait(Genome.Trait.ENZYMES) * ENZYMES_UPKEEP);
    }

    /** A gas bladder's lift (regulation units), grown in with the thallus. */
    static float bladderLift(Genome g, float size) {
        float bladder = (float) g.trait(Genome.Trait.GAS_BLADDER);
        return bladder <= 0 ? 0 : bladder * BLADDER_LIFT * Math.clamp((size - BLADDER_FROM) / BLADDER_FROM, 0f, 1f);
    }

    /** An osmotroph's hyphae and enzymes speed what its underside digests: (1 + 3 × hyphae) × (1 + 2 × enzymes). */
    static float osmotrophBoost(Genome g) {
        return (float) ((1 + 3 * g.trait(Genome.Trait.HYPHAE)) * (1 + 2 * g.trait(Genome.Trait.ENZYMES)));
    }

    /**
     * Light as a phototroph uses it: sampled at the top of its body (a tall thallus reaches up towards the surface,
     * held up by gas bladders: without them a long frond droops to 60% of its height), then its accessory pigments:
     * light^(1 − 0.5 × pigment) × (1 − 0.2 × pigment × light) in the water (more of dim light, less of bright); a
     * lichen's sunscreen pigments cost it 30% of its light at full pigment.
     */
    float lightFor(int i, Genome g, Habitat habitat) {
        float top = 0;
        BodyState b = body[i];
        if (b != null) {
            float[] q = BodyPhysics.matrix(b.q, scratchMatrix);
            float s = size[i];
            for (int j = 0; j < b.body.n; j++) {
                float px = b.position[j * 3], py = b.position[j * 3 + 1], pz = b.position[j * 3 + 2];
                top = Math.max(top, (q[3] * px + q[4] * py + q[5] * pz) * s);
            }
            top *= 0.6f + 0.4f * (float) g.trait(Genome.Trait.GAS_BLADDER);
        }
        float light = habitat.light(x[i], y[i] + top, z[i]);
        float pigment = (float) g.trait(Genome.Trait.PIGMENT);
        if (pigment <= 0 || light <= 0) return light;
        if (lineage(g).terrestrial()) return light * (1 - 0.3f * pigment);
        return (float) Math.pow(light, 1 - 0.5f * pigment) * (1 - 0.2f * pigment * light);
    }

    /** Whether a land lineage has dried out enough to be dormant (its body water low, it tolerates drying). */
    private boolean dormant(int i, Genome g) {
        return dry[i] != 0 && g.trait(Genome.Trait.DROUGHT) > 0 && moist(i) < 0.2f;
    }

    /** The share of its metabolism a drying land lineage keeps (1 − 0.98 × drought tolerance × how dry it is). */
    private float dormancy(int i, Genome g) {
        float drought = (float) g.trait(Genome.Trait.DROUGHT);
        return drought <= 0 || dry[i] == 0 ? 1 : 1 - 0.98f * drought * (1 - moist(i));
    }

    /**
     * Feeding on land (land lineages while moist): the underside digests rotting matter, moss or mats under it (as the
     * sole does in water) and grazes the soil's microbes. Returns the energy gained.
     */
    private float landFeeding(int i, Genome g, float feed, int interval, Habitat habitat) {
        if (contactArea[i] <= 0 || feed <= 0.05f) return 0;
        float perf = thermalPerf[i] * moist(i), gained = 0;
        CellProfile cp = g.profile();
        float sole = cp.trophic() == CellProfile.Trophic.OSMOTROPH ? 1 : (float) g.trait(Genome.Trait.SOLE);
        if (sole <= 0.02f) return 0;
        int bx = (int) Math.floor(x[i]), by = (int) Math.floor(y[i]), bz = (int) Math.floor(z[i]);
        float[] e = cp.trophic() == CellProfile.Trophic.OSMOTROPH ? OSMOTROPH_EFFICIENCY : g.efficiency();
        if (habitat.food(bx, by, bz, e) > 0) {
            float bite = SOLE_RATE * sole * contactArea[i] * feed * perf * interval;
            float got = habitat.eat(bx, by, bz, bite, e);
            float q = e[habitat.lastFood().ordinal()] * SOLE_MIXING * (1 - SOLE_LOSS);
            gained += got * q;
            habitat.excrete(bx, by, bz, got * (1 - q));
            soleFed += got * q;
        }
        float soil = habitat.soil(x[i], y[i], z[i]);
        if (soil > 0) gained += SOIL_RATE * soil * sole * contactArea[i] * feed * perf * interval;
        return gained;
    }

    /**
     * The nearest living producer grazers can bite (a macroalga or lichen, any size) touching {@code i}, or -1. Only
     * looked for while producers live.
     */
    private int producerNear(int i) {
        if (producersLiving <= 0) return -1;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            int k = bodySlot(blockKey(x[i] + dx, y[i] + dy, z[i] + dz));
            if (bodyKeys[k] == 0) continue;
            for (int j = bodyHead[k]; j >= 0; j = bodyNext[j]) {
                if (j == i || j >= count || state[j] != ALIVE || !lineage(genome[j]).grazeable()) continue;
                double ex = x[j] - x[i], ey = y[j] - y[i], ez = z[j] - z[i];
                BodyState b = body[j];
                double reach = (b != null && b.radius > 0 ? b.radius : size[j] * 0.5) + size[i] * 0.5 + ENGULF_REACH;
                if (ex * ex + ey * ey + ez * ez < reach * reach) return j;
            }
        }
        return -1;
    }

    /** A grazer's bite from a living producer: out of its reserve, and its tissue damaged in proportion. */
    private float browse(int j, float want) {
        float got = Math.min(want, Math.max(0, energy[j]));
        if (got <= 0) return 0;
        energy[j] -= got;
        float[] d = damage[j];
        if (d != null && d.length > 0) d[0] = Math.min(1, d[0] + GRAZE_DAMAGE * got / Math.max(1e-6f, capacityOf(j)));
        grazed++;
        return got;
    }

    /**
     * A spot on the ground within {@code radius} blocks (open air over something solid, up to 3 above and 6 below),
     * into {@code out}; false if none was found at the first try (or it isn't loaded).
     */
    private boolean landSpot(Habitat habitat, double ox, double oy, double oz, float radius, double[] out) {
        double a = random.nextDouble() * Math.PI * 2, r = random.nextDouble() * radius;
        int bx = (int) Math.floor(ox + Math.cos(a) * r), bz = (int) Math.floor(oz + Math.sin(a) * r), by0 = (int) Math.floor(oy);
        for (int dy = 3; dy >= -6; dy--) {
            int by = by0 + dy;
            Habitat.Medium m = habitat.medium(bx, by, bz);
            if (m == Habitat.Medium.UNLOADED) return false;
            if (m == Habitat.Medium.AIR && habitat.medium(bx, by - 1, bz) == Habitat.Medium.SOLID) {
                out[0] = bx + 0.2 + random.nextDouble() * 0.6;
                out[1] = by + 0.02;
                out[2] = bz + 0.2 + random.nextDouble() * 0.6;
                return true;
            }
        }
        return false;
    }

    private final double[] spot = new double[3];

    /** Places one propagule (spore, soredium) of {@code parent}'s lineage; returns its index, or -1 if it found no place. */
    private int propagule(int i, Genome parent, float sporeSize, float sporeEnergy, float landRadius, Rules rules, Habitat habitat) {
        double px, py, pz;
        boolean ashore = dry[i] != 0;
        if (ashore) {
            if (!landSpot(habitat, x[i], y[i], z[i], landRadius, spot)) return -1;
            px = spot[0];
            py = spot[1];
            pz = spot[2];
        } else {
            // released from the thallus, into the water beside it (the current takes it from there)
            float s = size[i];
            px = x[i] + random.nextGaussian() * 0.4 * s;
            py = y[i] + random.nextDouble() * s;
            pz = z[i] + random.nextGaussian() * 0.4 * s;
            if (habitat.medium((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz)) != Habitat.Medium.WATER) {
                px = x[i];
                py = y[i];
                pz = z[i];
            }
        }
        int c = add(px, py, pz, sporeSize, sporeEnergy, 0, parent.mutate(random, rules.limits(), innovations), false);
        if (ashore) dry[c] = 1;
        census.book().born(parent, genome[c], true);
        births++;
        splitBirths++;
        sporesReleased++;
        return c;
    }

    /**
     * Reproduction by spores (instead of splitting, with the chance the spores gene gives): a few small spores, each
     * with a tenth of the parent's energy, drift off in the water (or are scattered over land within the dispersal
     * gene's reach, up to 8 blocks) and settle where they touch; the parent keeps its body.
     */
    private void sporulate(int i, Rules rules, Habitat habitat) {
        Genome parent = genome[i];
        float spore = Math.max(SPORE_SIZE, 0.2f * size[i]);
        float each = Math.min(energy[i] * 0.1f, capacity(spore) * tissue(parent) * 0.9f);
        float radius = 1 + 7 * (float) parent.trait(Genome.Trait.DISPERSAL);
        for (int k = 0; k < SPORES_PER_RELEASE; k++) {
            if (propagule(i, parent, spore, each, radius, rules, habitat) >= 0) energy[i] -= each;
        }
    }

    /**
     * A slime mould starved below its aggregation threshold (energy under 0.5 × the gene × capacity) fruits: it stops
     * feeding, raises a fruiting body and scatters its spores (fewer the farther: 2-5) over the ground within the
     * dispersal gene's reach (1-8 blocks); the fruiting body is spent (it dies). As Physarum and Dictyostelium do when
     * their food runs out. Returns whether it fruited.
     */
    private boolean fruit(int i, Genome g, float cap, Rules rules, Habitat habitat, int living) {
        if (lineage(g) != Lineage.SLIME_MOULD || size[i] < 0.06f || energy[i] <= 0) return false;
        if (energy[i] >= g.trait(Genome.Trait.AGGREGATION) * 0.5f * cap) return false;
        if (rules.control().hard() && living >= rules.maxPopulation()) return false;
        float dispersal = (float) g.trait(Genome.Trait.DISPERSAL);
        int n = 2 + Math.round(3 * (1 - dispersal));
        float spore = 0.04f, each = Math.min(energy[i] * 0.7f / n, capacity(spore) * tissue(g) * 0.9f);
        float radius = 1 + 7 * dispersal;
        for (int k = 0; k < n; k++) if (propagule(i, g, spore, each, radius, rules, habitat) >= 0) energy[i] -= each;
        fruitings++;
        die(i);
        return true;
    }

    /** {spores released, slime mould fruitings, bites grazed off living producers} so far. */
    public long[] kindStats() {
        return new long[]{sporesReleased, fruitings, grazed};
    }

    /** Living organisms of each lineage ({@link Lineage} order). */
    public int[] lineageCounts() {
        int[] counts = new int[Lineage.values().length];
        for (int i = 0; i < count; i++) if (state[i] == ALIVE) counts[lineage(genome[i]).ordinal()]++;
        return counts;
    }

    /** A founder of a kind of life ({@link Lineage#founder}) at a place, its optimum the place's temperature; on land if {@code ashore}. */
    public int seed(Lineage lineage, double px, double py, double pz, float celsius, boolean ashore) {
        Genome g = lineage.founder(random, celsius);
        float s = (float) (g.trait(Genome.Trait.MAX_SIZE) * 0.5);
        int i = add(px, py, pz, s, capacity(s) * tissue(g) * 0.8f, 0, g, false);
        if (ashore) dry[i] = 1;
        return i;
    }
}
