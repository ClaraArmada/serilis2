package net.github.claraworlddom.serilis.common.organisms;

/**
 * Fitness estimated from traits, for the abstract model ({@link RegionModel}): what an adult of a species gains and
 * spends per tick, how long it lives, how fast it breeds. The same rules as the detailed model where they can be read
 * off the genome (costs, digestion, organs, cancer, network wear, nutrient delivery), with the network's behaviour
 * probed by stepping it on typical inputs; what can't be read off (how much of the time it finds food, what a birth
 * really costs) comes from {@link Calibration}, fitted against detailed runs.
 */
public final class RegionFitness {
    private RegionFitness() {
    }

    /**
     * The free parameters, fitted so the abstract model follows detailed simulations of the same species (see the
     * calibration report in {@code RegionCalibrationTest}).
     *
     * @param search      share of its full intake an adult realises where its food stands
     * @param birthCost   energy capacities a birth costs the population (the offspring's reserve and growth, losses)
     * @param starve      capacities of shortfall per death when costs exceed gains
     * @param halfFood    food per floor column at which finding it is half as easy
     * @param encounter   predator encounters per tick per predator and prey per unit volume
     * @param drift       share of a region's current that carries populations on to the next region
     * @param spread      share of swimming speed that spreads populations to neighbours
     * @param selection   how strongly a variant's fitness advantage changes its share
     * @param maturity    scale on the time the young take to grow to breeding size (read off the genome)
     */
    public record Calibration(double search, double birthCost, double starve, double halfFood, double encounter, double drift, double spread,
                              double selection, double maturity) {
        public static final Calibration DEFAULT = new Calibration(0.6, 2.2, 0.1, 2.0, 10.0, 0.5, 0.05, 200, 0.1); // fitted 2026-12-03 (RegionCalibrationTest, with cell profiles)

        public Calibration withSearch(double v) {
            return new Calibration(v, birthCost, starve, halfFood, encounter, drift, spread, selection, maturity);
        }

        public Calibration withBirthCost(double v) {
            return new Calibration(search, v, starve, halfFood, encounter, drift, spread, selection, maturity);
        }

        public Calibration withStarve(double v) {
            return new Calibration(search, birthCost, v, halfFood, encounter, drift, spread, selection, maturity);
        }

        public Calibration withEncounter(double v) {
            return new Calibration(search, birthCost, starve, halfFood, v, drift, spread, selection, maturity);
        }

        public Calibration withMaturity(double v) {
            return new Calibration(search, birthCost, starve, halfFood, encounter, drift, spread, selection, v);
        }
    }

    /** What a species' adults are like, read off a genome once per step. */
    public static final class Profile {
        float size, capacity;
        /** Energy per unit of each food eaten (mats, plants, floating, detritus), after the tract (chambers, intestine). */
        final float[] efficiency = new float[RegionModel.FOODS];
        float preyEfficiency, absorb = 1;
        /** Most food an adult takes in per tick, when its food stands everywhere. */
        float intake;
        /** Energy spent per tick (metabolism, organs, swimming, muscles, repair). */
        float cost;
        /** Ticks to die of network wear, of cancer; extra deaths per tick from parts starved of nutrients. */
        float lifespan, cancerTime, supplyDeaths;
        /** Ticks a newborn takes to grow to breeding size. */
        float maturity;

        public boolean predator() {
            return predator;
        }
        /** Swimming speed (blocks/tick); whether it floats (net buoyancy up). */
        float swim;
        boolean floats, predator, reproduces, sexual;
        /**
         * How it lives besides its mouth (3 December 2026), from its cell profile and genes, as the detailed model feeds
         * it: food through its sole (energy units a tick it can digest from the floor food under it, and what it keeps of
         * each food); light on its upper surface (energy a tick at full light, and the floor area it shades, blocks²);
         * reduced chemicals (energy a tick where they seep, and the floor it covers); filtering (blocks³ of water a tick
         * it strains, and what it keeps of the plankton); dissolved matter through its skin (blocks² absorbing). Whether
         * it feeds through a mouth at all; whether its adults settle (held fast, they don't migrate: only the young do).
         */
        float sole, photo, shade, chemo, footprint, filterVolume, suspendedEfficiency, skin;
        final float[] soleEfficiency = new float[RegionModel.FOODS];
        boolean mouth, settles;
        CellProfile cell = CellProfile.ANIMAL;

        public float size() {
            return size;
        }

        public float cost() {
            return cost;
        }

        public float intake() {
            return intake;
        }

        public float lifespan() {
            return lifespan;
        }

        public boolean reproduces() {
            return reproduces;
        }
    }

    /** The adult size the abstract model gives a genome: between its splitting size and its largest. */
    public static float adultSize(Genome g) {
        float max = (float) g.trait(Genome.Trait.MAX_SIZE);
        return max * (float) (0.5 * (Math.max(0.4, g.trait(Genome.Trait.SPLIT_SIZE)) + 1)) * 0.9f;
    }

    /** Network outputs after a few steps on these sensor values ({@link Genome#INPUTS} of them). */
    static float[] probe(Genome g, float[] inputs) {
        float[] state = new float[Math.max(g.nodes(), Genome.FIXED)], scratch = new float[state.length];
        for (int k = 0; k < 8; k++) {
            System.arraycopy(inputs, 0, state, 0, Genome.INPUTS);
            g.step(state, 0, scratch);
        }
        return state;
    }

    static Profile profile(Genome g, float size, Population.Rules rules) {
        Profile p = new Profile();
        float s = size <= 0 ? adultSize(g) : size, cap = Population.capacity(s);
        p.size = s;
        p.capacity = cap;
        int maxParts = rules.limits().maxParts();
        Organs.Anatomy an = g.anatomy(maxParts);
        // the network, well fed and on food; and the same with prey touching it
        float[] in = new float[Genome.INPUTS];
        in[Genome.IN_ENERGY] = 0.9f;
        in[Genome.IN_SIZE] = 0.95f;
        in[Genome.IN_DAMAGE] = 0.1f;
        in[Genome.IN_FOOD] = 0.7f;
        in[Genome.IN_NOISE] = 0.5f;
        in[Genome.IN_ONE] = 1;
        in[Genome.IN_GUT] = 0.5f;
        in[Genome.IN_CROWD] = 0.3f;
        in[Genome.IN_FAT] = 0.3f;
        float[] fed = probe(g, in);
        in[Genome.IN_PREY] = 1;
        float[] hunting = probe(g, in);
        float feed = Math.max(0.3f, fed[Genome.OUT_FEED]), beat = fed[Genome.OUT_CILIA] * (float) g.trait(Genome.Trait.CILIA_POWER);
        if (g.profile().rigid()) beat = 0; // (a wall has no cilia)
        // settling: does it hold on when it touches the floor?
        float[] touching = in.clone();
        touching[Genome.IN_TOUCH] = 1;
        touching[Genome.IN_PREY] = 0;
        touching[Genome.IN_OXYGEN] = 1;
        p.settles = probe(g, touching)[Genome.OUT_ATTACH] > 0.5f;
        boolean splits = fed[Genome.OUT_SPLIT] > 0.5f, spawns = fed[Genome.OUT_SPAWN] > 0.5f && (g.makesEggs() || g.makesSperm());
        p.reproduces = splits || spawns;
        p.sexual = spawns && !splits;
        // growing up: from a half's size (or an egg's) to the splitting size, at the network's growth rate when fed
        float grow = g.profile().modular() ? 1 : Math.max(0.05f, fed[Genome.OUT_GROW]), splitSize = (float) (g.trait(Genome.Trait.SPLIT_SIZE) * g.trait(Genome.Trait.MAX_SIZE));
        float born = p.sexual ? (float) g.trait(Genome.Trait.EGG_SIZE) : splitSize * 0.7937f;
        p.maturity = Math.max(0, splitSize - born) / (0.0008f * grow);
        // digestion: what the tract gets out of each food
        float[] e = g.efficiency();
        CellProfile cp = g.profile();
        p.cell = cp;
        // (only a flexible phagotroph takes anything in through a mouth: osmotrophs, phototrophs, chemotrophs and walled
        // cells live by their surface, below)
        boolean feeds = an.feeds() && g.openings().canEat() && cp.ingests();
        p.mouth = feeds;
        if (an.throughGut()) p.absorb = 1 + Population.INTESTINE_BONUS * Math.min(1, an.absorbing / Math.max(1e-4f, an.firstChamber()));
        for (int k = 0; k < RegionModel.FOODS; k++) {
            float first = Math.min(0.98f, e[k] * p.absorb);
            float more = an.chambers().length > 1 ? (1 - first) * e[k] * Population.CHAMBER_RESIDUAL : 0;
            p.efficiency[k] = feeds ? first + more : 0;
        }
        p.efficiency[Habitat.Food.DETRITUS.ordinal()] *= 1; // (the yield of detritus is in its budget)
        p.preyEfficiency = feeds ? e[Habitat.Food.PREY.ordinal()] : 0;
        p.predator = p.preyEfficiency > 0.2f && hunting[Genome.OUT_ENGULF] > 0.5f;
        // intake: the smaller of what it bites and what its stomach digests; a blind gut pauses to digest and expel
        float metabolism = (float) g.trait(Genome.Trait.METABOLISM);
        float bite = feed * (float) g.trait(Genome.Trait.FEEDING) * 0.6f * s * s * Math.min(metabolism, 1.5f) / rules.thinkInterval();
        float digest = (float) g.trait(Genome.Trait.DIGESTION) * an.firstChamber() * cap * (1 + (float) g.trait(Genome.Trait.PERISTALSIS));
        p.intake = feeds ? Math.min(bite, digest) * (an.throughGut() ? 1 : 0.85f) : 0;
        // costs, as the detailed model charges them
        float regulation = (float) Math.abs(g.trait(Genome.Trait.BUOYANCY)) * Population.REGULATION_COST;
        float organs = (float) (an.upkeep + g.trait(Genome.Trait.PERISTALSIS) * Population.PERISTALSIS_UPKEEP
                + Math.max(0, g.enzymeBreadth() - 1) * Population.ENZYME_UPKEEP + g.trait(Genome.Trait.SUPPRESSION) * Population.SUPPRESSION_UPKEEP
                + g.trait(Genome.Trait.IMMUNITY) * Population.IMMUNITY_UPKEEP + Population.lifeUpkeep(g));
        float basal = metabolism * Population.BASAL * s * s * (1 + regulation + organs);
        float swimming = beat * beat * Population.SWIM_COST * s * s / (float) g.trait(Genome.Trait.CILIA_EFFICIENCY);
        Phenotype ph = g.body().phenotype(maxParts);
        float muscles = 0;
        for (int j = 1; j < ph.n; j++) muscles += 0.3f * ph.strength[j];
        muscles *= BodyPhysics.MUSCLE_COST * s * s * metabolism;
        float reach = feed * 0.0004f * s * s;
        // repair: undoing the steady wear of tissue, muscles and organs
        float effort = (float) g.trait(Genome.Trait.REPAIR) * (0.5f + fed[Genome.OUT_REPAIR]);
        float components = 0;
        for (int q = 0; q < ph.n; q++) components += ph.volume[q] * (1 + an.muscleShare(q));
        for (int k = 0; k < an.organs(); k++) components += an.volume(k);
        float wear = Population.WEAR * metabolism, repair = Math.min(1, effort * 5) * wear * components * Population.REPAIR_COST * cap;
        // nutrient delivery at adult size: parts short of it wear faster (repaired at a cost, or failing)
        float pump = 0;
        for (int k : an.hearts()) pump += an.rate(k) * an.volume(k) * Population.HEART_POWER;
        float shortage = 0;
        for (int q = 0; q < ph.n; q++) {
            float supply = Math.min(1, Population.DIFFUSION_REACH / Math.max(1e-4f, an.reach(q) * s) + pump + Population.MUSCLE_CIRCULATION * beat);
            shortage += ph.volume[q] * (1 - supply);
        }
        float shortWear = Population.SHORTAGE_WEAR * shortage, repairable = Population.REPAIR_RATE * effort;
        repair += Math.min(shortWear, repairable) * Population.REPAIR_COST * cap;
        p.supplyDeaths = Math.max(0, shortWear - repairable) * 0.5f;
        surface(p, g, cp, ph, s, feed, beat, e);
        p.cost = basal + swimming + muscles + reach + repair + p.sole * Population.ENZYME_LOSS * Population.EVERTED_LOSS_PRESSED / Population.EVERTED_LOSS_OPEN;
        // lifespan: the network's wear (which repair slows); cancer, from turnover and the mutation rate
        p.lifespan = 1 / Math.max(1e-9f, Population.NETWORK_WEAR * metabolism * (1 - 0.75f * Math.min(1, effort)));
        double rate = Math.clamp(g.trait(Genome.Trait.MUTATION_RATE), rules.limits().minMutationRate(), rules.limits().maxMutationRate());
        double burden = Population.CANCER_RATE * rate * s * s * s * (1 - 0.9 * g.trait(Genome.Trait.SUPPRESSION)) * (1 - 0.5 * g.trait(Genome.Trait.IMMUNITY));
        p.cancerTime = (float) (1 / Math.max(1e-12, burden));
        // where it lives: net buoyancy (tissue, a little fat, its regulation)
        float b = Population.netBuoyancy(1, 0.03f) + (float) g.trait(Genome.Trait.BUOYANCY) * Population.REGULATION;
        p.floats = b > 0;
        p.swim = beat * Population.SWIM / (0.5f + s) * Math.min(1, an.muscleShare(0) / 0.7f);
        return p;
    }

    /**
     * Feeding through the surface, as {@code Population.surfaceFeeding} and {@code filter} do it, at adult size: the
     * sole on the floor food under it (osmotrophs always, with their broad enzymes; phagotrophs by the sole gene), light
     * on its upper surface (phototrophs), chemicals (chemotrophs), filtering (a phagotroph that can digest plankton) and
     * dissolved matter through its skin (an osmotroph's whole surface, others a sixth).
     */
    private static void surface(Profile p, Genome g, CellProfile cp, Phenotype ph, float s, float feed, float beat, float[] e) {
        float area = 0, flat = 0;
        for (int q = 0; q < ph.n; q++) {
            area += ph.surface(q) * s * s;
            flat += 4 * ph.half[q * 3] * ph.half[q * 3 + 2] * s * s; // (its parts lying level: what faces up, or lies on the floor)
        }
        boolean osmotroph = cp.trophic() == CellProfile.Trophic.OSMOTROPH;
        p.skin = area * (osmotroph ? 1 : Population.SKIN_UPTAKE);
        float sole = osmotroph ? 1 : cp.ingests() ? (float) g.trait(Genome.Trait.SOLE) : 0;
        if (sole > 0.02f) {
            p.sole = Population.SOLE_RATE * sole * flat * feed;
            for (int k = 0; k < RegionModel.FOODS; k++) {
                p.soleEfficiency[k] = (osmotroph ? Population.OSMOTROPH_EFFICIENCY[k] : e[k]) * Population.SOLE_MIXING * (1 - Population.SOLE_LOSS);
            }
        }
        if (cp.trophic() == CellProfile.Trophic.PHOTOTROPH) {
            p.photo = Population.PHOTO * flat;
            p.shade = flat;
        }
        if (cp.trophic() == CellProfile.Trophic.CHEMOTROPH) {
            p.chemo = Population.CHEMO * area;
            p.footprint = flat;
        }
        float suspended = e[Habitat.Food.SUSPENDED.ordinal()];
        if (p.mouth && suspended >= 0.05f && feed > 0.05f) {
            float capture = Population.CAPTURE_BASE + Population.FILTER_CAPTURE * (float) g.trait(Genome.Trait.FILTER);
            p.filterVolume = Population.PUMP * beat * area * capture;
            p.suspendedEfficiency = suspended;
        }
    }

    /**
     * Dissolved organic matter taken in passively per tick per block² of absorbing surface per energy unit a block of
     * water holds (as {@code WaterSolver.DOM_UPTAKE}, which the world's habitat uses).
     */
    static final double DOM_UPTAKE = 1e-3;

    /** Light where it lives: at the surface for floaters, on the floor for the rest. */
    static double light(Profile p, RegionModel.Environment env) {
        return p.floats ? 1 : env.light();
    }

    /**
     * Energy an adult gets per tick through its surface here, given the share of each surface resource it gets against
     * the others using it ({light, chemicals, plankton, dissolved matter}; 1 uncontested).
     */
    static double surfaceGain(Profile p, RegionModel.Environment env, double[] shares) {
        double gain = p.photo * light(p, env) * shares[0];
        if (env.chemicals() > 0) gain += p.chemo * shares[1];
        gain += p.filterVolume * env.suspended() * p.suspendedEfficiency * shares[2];
        gain += p.skin * env.dissolved() * DOM_UPTAKE * shares[3];
        return gain;
    }

    /** How much of the floor (the bottom foods) and of the surface (floating algae) it gets to, at this depth. */
    static float floorAccess(Profile p, double depth) {
        return p.floats ? (float) Math.clamp(p.swim * 600 / Math.max(1, depth), 0, 1) : 1;
    }

    static float surfaceAccess(Profile p, double depth) {
        return p.floats ? 1 : (float) Math.clamp(p.swim * 600 / Math.max(1, depth), 0, 1) * 0.5f;
    }

    /**
     * Food an adult takes per tick from each kind here (before competition): its intake, spread over the foods it can
     * reach and digest by how well, scaled by how easily it finds them (how much stands per floor column).
     */
    static void demand(Profile p, RegionModel.Environment env, float[] stock, Calibration c, double[] out) {
        demand(p, env, stock, c, out, null);
    }

    /**
     * As {@link #demand(Profile, RegionModel.Environment, float[], Calibration, double[])}, and in {@code sole} (if not
     * null) what it digests through its sole from each floor food it lies on (the mats, plants and detritus, as easily
     * found as for a mouth).
     */
    static void demand(Profile p, RegionModel.Environment env, float[] stock, Calibration c, double[] out, double[] sole) {
        if (sole != null) {
            java.util.Arrays.fill(sole, 0);
            if (p.sole > 0 && !p.floats) {
                double total = 0, best = 0;
                double[] w = new double[RegionModel.FOODS];
                for (int k = 0; k < RegionModel.FOODS; k++) {
                    if (k == Habitat.Food.FLOATING.ordinal()) continue;
                    double density = stock[k] / Math.max(1, env.floorArea());
                    double found = density / (density + c.halfFood());
                    w[k] = p.soleEfficiency[k] * p.soleEfficiency[k] * found;
                    total += w[k];
                    if (p.soleEfficiency[k] > 0) best = Math.max(best, found);
                }
                for (int k = 0; k < RegionModel.FOODS; k++) sole[k] = total <= 0 ? 0 : p.sole * c.search() * best * w[k] / total;
            }
        }
        if (!p.mouth) {
            java.util.Arrays.fill(out, 0);
            return;
        }
        double total = 0;
        double[] w = new double[RegionModel.FOODS];
        for (int k = 0; k < RegionModel.FOODS; k++) {
            double access = k == Habitat.Food.FLOATING.ordinal() ? surfaceAccess(p, env.depth()) : floorAccess(p, env.depth());
            double density = stock[k] / Math.max(1, env.floorArea());
            double found = density / (density + c.halfFood());
            w[k] = p.efficiency[k] * p.efficiency[k] * access * found;
            total += w[k];
        }
        double best = 0;
        for (int k = 0; k < RegionModel.FOODS; k++) {
            double access = k == Habitat.Food.FLOATING.ordinal() ? surfaceAccess(p, env.depth()) : floorAccess(p, env.depth());
            double density = stock[k] / Math.max(1, env.floorArea());
            best = Math.max(best, access * density / (density + c.halfFood()));
        }
        for (int k = 0; k < RegionModel.FOODS; k++) out[k] = total <= 0 ? 0 : p.intake * c.search() * best * w[k] / total;
    }

    /**
     * Births and deaths per adult per tick, given what it gains per tick ({@code gained}, energy) and the crowding
     * (living per cell over the density limit).
     */
    static double[] rates(Profile p, double gained, double crowd, Population.Rules rules, Calibration c) {
        double net = gained - p.cost;
        double birth = p.reproduces && net > 0 ? net / (p.capacity * c.birthCost()) * (p.sexual ? 0.6 : 1) : 0;
        if (crowd >= 1 && rules.control().density()) birth = 0; // no splitting or spawning in a crowded cell
        // senescence: the network wears out unless growth after each split dilutes it fast enough
        double senescence = 1 / p.lifespan * Math.clamp(1 - birth * p.lifespan / 2.45, 0, 1);
        double death = senescence + 1 / p.cancerTime + p.supplyDeaths;
        if (net < 0) death += -net / (p.capacity * c.starve());
        if (crowd > 1) death += rules.crowdingCost() * (crowd - 1) * Population.CROWDING_DRAIN * 2;
        return new double[]{birth, death};
    }

    /** A variant's standing in a region with this food: its births less its deaths per tick, food uncontested. */
    static double score(Profile p, RegionModel.Environment env, float[] stock, Calibration c, Population.Rules rules) {
        double[] d = new double[RegionModel.FOODS], sole = new double[RegionModel.FOODS];
        demand(p, env, stock, c, d, sole);
        double gained = surfaceGain(p, env, new double[]{1, 1, 1, 1});
        for (int k = 0; k < RegionModel.FOODS; k++) gained += d[k] * p.efficiency[k] + sole[k] * p.soleEfficiency[k];
        double[] r = rates(p, gained, 0, rules, c);
        return r[0] - r[1];
    }
}
