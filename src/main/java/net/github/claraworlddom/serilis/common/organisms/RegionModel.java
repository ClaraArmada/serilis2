package net.github.claraworlddom.serilis.common.organisms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

/**
 * The abstract population model, for the world beyond the detailed areas (inspired by Thrive's auto-evo). The world is
 * divided into square regions ({@link #SIZE} blocks across, full depth). A region holds its environment (depth, light,
 * salinity; temperature later), a food budget (what its producers make, its detritus, and marine snow from shallower
 * neighbours), and per species a population count. A species is a representative genome plus its variation (a few
 * variant genomes with their shares).
 * <ul>
 *     <li><b>Fitness</b> is estimated from traits against the region ({@link RegionFitness}): what the species can reach
 *     and digest of the local food, its costs (metabolism, organs, swimming, repair), its lifespan (network wear,
 *     cancer, nutrient delivery), its size against local predators.</li>
 *     <li><b>Populations</b> grow and shrink by births and deaths, competing for the food budget (shared out by demand);
 *     below half an individual a species is gone from the region.</li>
 *     <li><b>Evolution</b>: births mutate variants (as the detailed model's offspring do); variants gain or lose share
 *     by their fitness; the fittest becomes the representative; a variant that drifts past the compatibility threshold
 *     splits off as a new species.</li>
 *     <li><b>Migration</b> follows the current between neighbouring regions (floaters ride the faster surface current,
 *     rafting on floating algae), plus what swimming spreads; detritus sinks as marine snow into deeper neighbours.</li>
 * </ul>
 * Pure: the world is reached through a {@link Sampler} (each region's environment) and a {@link Flow} (currents).
 */
public final class RegionModel {
    /** Region side (blocks). */
    public static final int SIZE = 64;
    /** Ticks between abstract steps. */
    public static final int STEP = 100;
    /** Variant genomes kept per species. */
    static final int VARIANTS = 6;
    /** Species and region populations below this are gone. */
    static final double EXTINCT = 0.5;

    /** Food kinds a region produces (the {@link Habitat.Food} order without prey). */
    static final int FOODS = 4;

    /**
     * A region's surroundings and producers.
     *
     * @param depth      mean water depth (blocks)
     * @param floorArea  water columns (block columns with water over the floor)
     * @param volume     water cells
     * @param light      light reaching the floor, 0..1 (at the surface it is 1)
     * @param salinity   0 fresh .. 1 sea
     * @param temperature not used yet (NaN)
     * @param production food made per tick, per kind (energy units; mats, plants, floating algae, detritus)
     * @param stockCap   the most of each food that stands at once
     * @param suspended  plankton and marine snow in its water (energy units per block), what filter feeders strain
     * @param dissolved  labile dissolved organic matter in its water (energy units per block), absorbed through skins
     * @param chemicals  share of its floor where reduced chemicals seep out (vents, hot springs), for chemotrophs
     */
    public record Environment(double depth, double floorArea, double volume, double light, double salinity, double temperature,
                              float[] production, float[] stockCap, double suspended, double dissolved, double chemicals) {
        /** Without the water's chemistry (a little plankton, as tests and worlds without a water field see it). */
        public Environment(double depth, double floorArea, double volume, double light, double salinity, double temperature, float[] production,
                           float[] stockCap) {
            this(depth, floorArea, volume, light, salinity, temperature, production, stockCap, Habitat.SUSPENDED, 0, 0);
        }

        public boolean water() {
            return volume > 0;
        }
    }

    /**
     * How fast plankton and dissolved matter are made again in a region's water (share of what stands, per tick: about
     * a day's turnover for plankton growing, grazed and mixed by the currents), which caps what filter feeders and
     * absorbing skins can take from it.
     */
    static final double SUSPENDED_RENEWAL = 1.0 / 24000, DISSOLVED_RENEWAL = 1.0 / 24000;

    /** A region's environment, or null where there is no water (land, or unknown). */
    public interface Sampler {
        Environment sample(int rx, int rz);
    }

    /** The current at a point (blocks/tick), as {@link Currents} gives it. */
    public interface Flow {
        void at(double x, double z, double depth, long time, float[] out);
    }

    /** A species: its representative genome and its variants (genomes with their shares of the species). */
    public static final class Species {
        final int id, parent;
        final long born;
        Genome representative;
        final List<Genome> variants = new ArrayList<>();
        final List<Double> shares = new ArrayList<>();
        /** Mean adult size of its members (blocks). */
        float size;

        Species(int id, int parent, long born, Genome representative, float size) {
            this.id = id;
            this.parent = parent;
            this.born = born;
            this.representative = representative;
            this.size = size;
            variants.add(representative);
            shares.add(1.0);
        }

        public int id() {
            return id;
        }

        public int parent() {
            return parent;
        }

        public Genome representative() {
            return representative;
        }

        public List<Genome> variants() {
            return variants;
        }

        public float size() {
            return size;
        }

        /** A member genome drawn by the variants' shares. */
        Genome draw(RandomGenerator random) {
            double r = random.nextDouble(), total = 0;
            for (double s : shares) total += s;
            r *= total;
            for (int k = 0; k < variants.size(); k++) {
                r -= shares.get(k);
                if (r <= 0) return variants.get(k);
            }
            return representative;
        }
    }

    /** One region: its environment, food stocks, and counts by species. */
    public static final class Region {
        final int rx, rz;
        Environment env;
        final float[] stock = new float[FOODS];
        /** Marine snow arriving per tick (detritus from shallower neighbours), set each step. */
        float snow;
        /** Living count by species ID. */
        final Map<Integer, Double> counts = new HashMap<>();
        /** Of those, the young (not yet breeding), by species ID. */
        final Map<Integer, Double> young = new HashMap<>();
        /** Whether the detailed simulation runs here now (counts handed to it); individuals still owed to it. */
        boolean detailed;
        final Map<Integer, Double> owed = new HashMap<>();

        public boolean hasOwed() {
            return !owed.isEmpty();
        }

        Region(int rx, int rz, Environment env) {
            this.rx = rx;
            this.rz = rz;
            this.env = env;
            if (env != null) for (int k = 0; k < FOODS; k++) stock[k] = env.stockCap[k] * 0.5f;
        }

        public int rx() {
            return rx;
        }

        public int rz() {
            return rz;
        }

        public Environment environment() {
            return env;
        }

        public Map<Integer, Double> counts() {
            return counts;
        }

        public boolean detailed() {
            return detailed;
        }

        public double total() {
            double t = 0;
            for (double c : counts.values()) t += c;
            return t;
        }

        public float stock(int food) {
            return stock[food];
        }
    }

    private final Map<Long, Region> regions = new HashMap<>();
    private final Map<Integer, Species> species = new HashMap<>();
    private final Innovations innovations;
    private final RandomGenerator random;
    private RegionFitness.Calibration calibration = RegionFitness.Calibration.DEFAULT;
    private int nextSpecies = 1;
    private long time;
    /** Statistics: abstract births, deaths, speciations, extinctions (region-wide), migrants. */
    private double births, deaths, migrants;
    private long speciations, extinctions;

    public RegionModel(long seed, Innovations innovations) {
        this.random = RandomGeneratorFactory.of("L64X128MixRandom").create(seed);
        this.innovations = innovations;
    }

    public static long key(int rx, int rz) {
        return (long) rx << 32 | (rz & 0xFFFFFFFFL);
    }

    public static int regionOf(double blockCoordinate) {
        return Math.floorDiv((int) Math.floor(blockCoordinate), SIZE);
    }

    public Region region(int rx, int rz) {
        return regions.get(key(rx, rz));
    }

    public java.util.Collection<Region> regions() {
        return regions.values();
    }

    public Species species(int id) {
        return species.get(id);
    }

    public java.util.Collection<Species> allSpecies() {
        return species.values();
    }

    public void setCalibration(RegionFitness.Calibration c) {
        this.calibration = c;
    }

    public RegionFitness.Calibration calibration() {
        return calibration;
    }

    public long time() {
        return time;
    }

    /** {abstract births, deaths, migrants (individuals), speciations, extinctions (species gone everywhere)}. */
    public double[] stats() {
        return new double[]{births, deaths, migrants, speciations, extinctions};
    }

    /** The region at (rx, rz), made (its environment sampled) if new; null where there is no water. */
    public Region regionAt(int rx, int rz, Sampler sampler) {
        long k = key(rx, rz);
        Region r = regions.get(k);
        if (r == null) {
            Environment env = sampler.sample(rx, rz);
            r = new Region(rx, rz, env);
            regions.put(k, r);
        }
        return r.env == null || !r.env.water() ? null : r;
    }

    /** Adds a region with a known environment (tests, loading). */
    public Region put(int rx, int rz, Environment env) {
        Region r = new Region(rx, rz, env);
        regions.put(key(rx, rz), r);
        return r;
    }

    /** A new species from a genome (its first member), adult size {@code size}. */
    public Species newSpecies(Genome g, float size, int parent) {
        Species s = new Species(nextSpecies++, parent, time, g, size);
        species.put(s.id, s);
        return s;
    }

    /** The species a genome belongs to: the first whose representative is within the threshold, or a new one. */
    public Species classify(Genome g, float size, float threshold) {
        for (Species s : species.values()) if (Genome.distance(g, s.representative) < threshold) return s;
        return newSpecies(g, size, 0);
    }

    // ---------------------------------------------------------------- the step

    /** One abstract step ({@link #STEP} ticks) of every region not simulated in detail. */
    public void step(Population.Rules rules, Flow flow, Sampler sampler) {
        time += STEP;
        Map<Integer, RegionFitness.Profile> profiles = new HashMap<>();
        for (Species s : species.values()) profiles.put(s.id, RegionFitness.profile(s.representative, s.size, rules));
        List<Region> active = new ArrayList<>();
        for (Region r : regions.values()) if (!r.detailed && r.env != null && r.env.water()) active.add(r);
        for (Region r : active) stepRegion(r, profiles, rules);
        migrate(active, profiles, flow, sampler);
        evolve(profiles, rules);
        // species gone from every region (and not in a detailed area: those are counted by the world) are extinct
        java.util.Set<Integer> present = new java.util.HashSet<>();
        for (Region r : regions.values()) {
            present.addAll(r.counts.keySet());
            present.addAll(r.owed.keySet());
        }
        for (Iterator<Species> it = species.values().iterator(); it.hasNext(); ) {
            Species s = it.next();
            if (!present.contains(s.id) && !protectedSpecies.contains(s.id)) {
                it.remove();
                extinctions++;
            }
        }
    }

    /** Species the world still has individuals of (in detailed areas): never dropped as extinct. */
    public final java.util.Set<Integer> protectedSpecies = new java.util.HashSet<>();

    private void stepRegion(Region r, Map<Integer, RegionFitness.Profile> profiles, Population.Rules rules) {
        Environment env = r.env;
        // food: production (and marine snow) into the stocks
        for (int k = 0; k < FOODS; k++) {
            float made = env.production[k] * STEP + (k == Habitat.Food.DETRITUS.ordinal() ? r.snow * STEP : 0);
            r.stock[k] = Math.min(env.stockCap[k], r.stock[k] + made);
        }
        if (r.counts.isEmpty()) return;
        // demand: each species takes from the foods it can reach and digest, by how well
        int n = r.counts.size();
        int[] ids = new int[n];
        double[] count = new double[n];
        int j = 0;
        for (var e : r.counts.entrySet()) {
            ids[j] = e.getKey();
            count[j++] = e.getValue();
        }
        double[][] demand = new double[n][FOODS], sole = new double[n][FOODS];
        double[] totalDemand = new double[FOODS];
        // what lives by its surface shares the light and the vents' floor by area, and the water's plankton and
        // dissolved matter by what it takes of them
        double shade = 0, footprint = 0, strained = 0, absorbed = 0;
        for (int a = 0; a < n; a++) {
            RegionFitness.Profile p = profiles.get(ids[a]);
            if (p == null) continue;
            RegionFitness.demand(p, env, r.stock, calibration, demand[a], sole[a]);
            for (int k = 0; k < FOODS; k++) {
                demand[a][k] *= count[a] * STEP;
                sole[a][k] *= count[a] * STEP;
                totalDemand[k] += demand[a][k] + sole[a][k];
            }
            shade += p.shade * count[a];
            footprint += p.footprint * count[a];
            strained += p.filterVolume * env.suspended() * count[a];
            absorbed += p.skin * env.dissolved() * RegionFitness.DOM_UPTAKE * count[a];
        }
        double[] surfaceShares = {shade <= 0 ? 1 : Math.min(1, env.floorArea() / shade), footprint <= 0 ? 1 : Math.min(1, env.chemicals() * env.floorArea() / footprint),
                strained <= 0 ? 1 : Math.min(1, env.suspended() * env.volume() * SUSPENDED_RENEWAL / strained),
                absorbed <= 0 ? 1 : Math.min(1, env.dissolved() * env.volume() * DISSOLVED_RENEWAL / absorbed)};
        double[] share = new double[FOODS];
        for (int k = 0; k < FOODS; k++) {
            share[k] = totalDemand[k] <= 0 ? 0 : Math.min(1, r.stock[k] / totalDemand[k]);
            r.stock[k] = (float) Math.max(0, r.stock[k] - totalDemand[k] * share[k]);
        }
        // crowding (as the detailed model's density control: living per 8-block cell against the limit), in the cells
        // they live in: the bottom two layers of cells for floor dwellers, the top two for floaters
        double floor = 0, surface = 0;
        for (int a = 0; a < n; a++) {
            RegionFitness.Profile p = profiles.get(ids[a]);
            if (p != null && p.floats) surface += count[a];
            else floor += count[a];
        }
        double layerCells = Math.max(1, env.floorArea / 64.0) * Math.clamp(env.depth / 8.0, 0.25, 2);
        double floorCrowd = rules.control().density() ? floor / layerCells / rules.densityLimit() : 0;
        double surfaceCrowd = rules.control().density() ? surface / layerCells / rules.densityLimit() : 0;
        double detritus = 0;
        // predation first: what each predator species catches of the smaller species here (encounters in the water's
        // volume, the engulfing chance), and the energy that brings it
        double[] eaten = new double[n], preyGain = new double[n];
        for (int a = 0; a < n; a++) {
            RegionFitness.Profile p = profiles.get(ids[a]);
            if (p == null) continue;
            for (int b = 0; b < n; b++) {
                RegionFitness.Profile q = profiles.get(ids[b]);
                if (q == null || b == a || !q.predator || p.size > q.size * Population.ENGULF_RATIO) continue;
                double encounters = calibration.encounter() * count[b] / Math.max(1, env.volume) * STEP;
                double caught = Math.min(0.9, encounters * Population.ENGULF_CHANCE) * count[a];
                eaten[a] += caught;
                preyGain[b] += caught * Population.capacity(p.size) * Population.PREY_TISSUE * q.preyEfficiency;
            }
            eaten[a] = Math.min(eaten[a], count[a] * 0.9);
        }
        for (int a = 0; a < n; a++) {
            RegionFitness.Profile p = profiles.get(ids[a]);
            if (p == null) continue;
            double gained = preyGain[a] + RegionFitness.surfaceGain(p, env, surfaceShares) * count[a] * STEP;
            for (int k = 0; k < FOODS; k++) gained += (demand[a][k] * p.efficiency[k] + sole[a][k] * p.soleEfficiency[k]) * share[k];
            double perIndividual = count[a] > 0 ? gained / count[a] / STEP : 0;
            double[] rates = RegionFitness.rates(p, perIndividual, p.floats ? surfaceCrowd : floorCrowd, rules, calibration);
            // only adults breed; the young mature after the time they take to grow to breeding size
            double young = Math.min(count[a], r.young.getOrDefault(ids[a], 0.0)), adults = count[a] - young;
            double born = rates[0] * adults * STEP, died = Math.min(count[a], rates[1] * count[a] * STEP + eaten[a]);
            double matured = young * Math.min(1, STEP / Math.max(1, p.maturity * calibration.maturity()));
            young = Math.max(0, young - matured - died * (count[a] > 0 ? young / count[a] : 0) + born);
            double next = count[a] + born - died;
            births += born;
            deaths += died;
            detritus += Math.max(0, died - eaten[a]) * Population.capacity(p.size) * Population.PREY_TISSUE;
            if (next < EXTINCT) {
                r.counts.remove(ids[a]);
                r.young.remove(ids[a]);
            } else {
                r.counts.put(ids[a], next);
                r.young.put(ids[a], Math.min(young, next));
            }
            pending.merge(ids[a], born, Double::sum);
        }
        // the dead become detritus here
        r.stock[Habitat.Food.DETRITUS.ordinal()] = (float) Math.min(env.stockCap[Habitat.Food.DETRITUS.ordinal()] * 2,
                r.stock[Habitat.Food.DETRITUS.ordinal()] + detritus * WORLD_DETRITUS_YIELD);
    }

    /** Detritus energy left by an abstract death that becomes edible detritus (the rest rots into nutrients). */
    static final double WORLD_DETRITUS_YIELD = 0.35;
    /** Births per species this step (for mutation). */
    private final Map<Integer, Double> pending = new HashMap<>();

    // ---------------------------------------------------------------- migration and marine snow

    private final float[] current = new float[3];

    private void migrate(List<Region> active, Map<Integer, RegionFitness.Profile> profiles, Flow flow, Sampler sampler) {
        // marine snow: a share of each region's detritus drifts down into deeper neighbours
        for (Region r : active) r.snow = 0;
        for (Region r : active) {
            float det = r.stock[Habitat.Food.DETRITUS.ordinal()];
            for (int d = 0; d < 4; d++) {
                Region n = regions.get(key(r.rx + DX[d], r.rz + DZ[d]));
                if (n == null || n.env == null || !n.env.water() || n.env.depth <= r.env.depth + 4) continue;
                float moved = det * 0.02f;
                r.stock[Habitat.Food.DETRITUS.ordinal()] -= moved;
                n.snow += moved / STEP;
            }
        }
        List<Object[]> moves = new ArrayList<>();
        for (Region r : active) {
            double cx = (r.rx + 0.5) * SIZE, cz = (r.rz + 0.5) * SIZE;
            for (var e : r.counts.entrySet()) {
                RegionFitness.Profile p = profiles.get(e.getKey());
                if (p == null) continue;
                // floaters ride the surface current (rafting with floating algae); bottom dwellers the slower deep one
                flow.at(cx, cz, p.floats ? 0 : r.env.depth, time, current);
                double drift = STEP / (double) SIZE * calibration.drift();
                double fx = current[0] * drift, fz = current[2] * drift;
                double spread = p.swim * STEP / SIZE * calibration.spread();
                double[] out = {Math.max(0, fx) + spread, Math.max(0, -fx) + spread, Math.max(0, fz) + spread, Math.max(0, -fz) + spread};
                // (held fast, adults stay put: only the young drift and swim off to settle elsewhere)
                double moving = p.settles ? Math.min(e.getValue(), r.young.getOrDefault(e.getKey(), 0.0)) : e.getValue();
                for (int d = 0; d < 4; d++) {
                    double share = Math.min(0.25, out[d]);
                    double n = moving * share;
                    if (n < 1e-3) continue;
                    moves.add(new Object[]{r, r.rx + DX[d], r.rz + DZ[d], e.getKey(), n});
                }
            }
        }
        for (Object[] m : moves) {
            Region from = (Region) m[0];
            int species = (int) m[3];
            double n = (double) m[4];
            Region to = regionAt((int) m[1], (int) m[2], sampler);
            if (to == null) continue; // land: they stay
            Double have = from.counts.get(species);
            if (have == null) continue;
            n = Math.min(n, have);
            from.counts.put(species, have - n);
            if (to.detailed) to.owed.merge(species, n, Double::sum);
            else to.counts.merge(species, n, Double::sum);
            migrants += n;
        }
        for (Region r : active) {
            r.counts.values().removeIf(c -> c < EXTINCT);
            r.young.keySet().retainAll(r.counts.keySet());
            for (var y : r.young.entrySet()) y.setValue(Math.min(y.getValue(), r.counts.get(y.getKey())));
        }
    }

    static final int[] DX = {1, -1, 0, 0}, DZ = {0, 0, 1, -1};

    // ---------------------------------------------------------------- evolution

    private void evolve(Map<Integer, RegionFitness.Profile> profiles, Population.Rules rules) {
        List<Species> newSpecies = new ArrayList<>();
        for (Species s : new ArrayList<>(species.values())) {
            double born = pending.getOrDefault(s.id, 0.0);
            // mutation: a few new variants from this step's births (each birth mutates, as in the detailed model)
            int events = born <= 0 ? 0 : (int) Math.min(3, Math.floor(born) + (random.nextDouble() < born % 1 ? 1 : 0));
            for (int e = 0; e < events; e++) {
                Genome parent = s.draw(random);
                Genome child = parent.mutate(random, rules.limits(), innovations);
                if (child == parent) continue;
                double entry = 1 / Math.max(1, totalCount(s.id) + 1);
                if (s.variants.size() >= VARIANTS) {
                    int weakest = 0;
                    for (int k = 1; k < s.variants.size(); k++) if (s.shares.get(k) < s.shares.get(weakest)) weakest = k;
                    if (s.variants.get(weakest) == s.representative) continue;
                    s.variants.remove(weakest);
                    s.shares.remove(weakest);
                }
                s.variants.add(child);
                s.shares.add(entry);
            }
            // selection: each variant's share grows or shrinks with its fitness against the representative's, where
            // the species is most numerous
            Region home = null;
            double most = 0;
            for (Region r : regions.values()) {
                double c = r.counts.getOrDefault(s.id, 0.0);
                if (c > most && !r.detailed) {
                    most = c;
                    home = r;
                }
            }
            if (s.variants.size() > 1 && home != null) {
                RegionFitness.Profile base = profiles.get(s.id);
                double baseFit = base == null ? 0 : RegionFitness.score(base, home.env, home.stock, calibration, rules);
                double total = 0;
                for (int k = 0; k < s.variants.size(); k++) {
                    RegionFitness.Profile v = RegionFitness.profile(s.variants.get(k), RegionFitness.adultSize(s.variants.get(k)), rules);
                    double fit = RegionFitness.score(v, home.env, home.stock, calibration, rules);
                    double w = s.shares.get(k) * Math.exp(Math.clamp((fit - baseFit) * STEP * calibration.selection(), -2, 2));
                    s.shares.set(k, w);
                    total += w;
                }
                int best = 0;
                for (int k = 0; k < s.variants.size(); k++) {
                    s.shares.set(k, s.shares.get(k) / total);
                    if (s.shares.get(k) > s.shares.get(best)) best = k;
                }
                s.representative = s.variants.get(best);
                s.size = RegionFitness.adultSize(s.representative);
                // speciation: a variant that has drifted past the threshold, with a real share, founds a species
                for (int k = s.variants.size() - 1; k >= 0; k--) {
                    if (k == best || s.shares.get(k) < 0.15) continue;
                    if (Genome.distance(s.variants.get(k), s.representative) < rules.compatibility()) continue;
                    Species child = new Species(nextSpecies++, s.id, time, s.variants.get(k), RegionFitness.adultSize(s.variants.get(k)));
                    double fraction = s.shares.get(k);
                    for (Region r : regions.values()) {
                        Double c = r.counts.get(s.id);
                        if (c == null) continue;
                        r.counts.put(s.id, c * (1 - fraction));
                        r.counts.put(child.id, c * fraction);
                    }
                    s.variants.remove(k);
                    s.shares.remove(k);
                    newSpecies.add(child);
                    speciations++;
                }
            }
        }
        for (Species c : newSpecies) species.put(c.id, c);
        pending.clear();
    }

    private double totalCount(int id) {
        double t = 0;
        for (Region r : regions.values()) t += r.counts.getOrDefault(id, 0.0);
        return t;
    }

    /** Living individuals of a species across the abstract regions. */
    public double count(int id) {
        return totalCount(id);
    }

    // ---------------------------------------------------------------- handoff

    /**
     * A region becomes detailed: its counts are owed to the detailed simulation, which spawns them as its chunks allow
     * ({@link #takeOwed}).
     */
    public void enterDetail(Region r) {
        if (r.detailed) return;
        r.detailed = true;
        for (var e : r.counts.entrySet()) r.owed.merge(e.getKey(), e.getValue(), Double::sum);
        r.counts.clear();
    }

    /** Up to {@code max} individuals owed to a detailed region: species IDs, drawn by count (and removed from what's owed). */
    public int[] takeOwed(Region r, int max) {
        List<Integer> out = new ArrayList<>();
        for (var it = r.owed.entrySet().iterator(); it.hasNext() && out.size() < max; ) {
            var e = it.next();
            double n = e.getValue();
            int whole = (int) Math.floor(n) + (random.nextDouble() < n % 1 ? 1 : 0);
            int take = Math.min(whole, max - out.size());
            for (int k = 0; k < take; k++) out.add(e.getKey());
            double left = n - take;
            if (left < EXTINCT || take >= whole) it.remove();
            else e.setValue(left);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Gives back individuals a detailed region couldn't place yet. */
    public void owe(Region r, int id, double n) {
        r.owed.merge(id, n, Double::sum);
    }

    /** Detritus (bodies of this total size) left in a region by gathered corpses. */
    public void addDetritus(Region r, float bodySize) {
        if (r.env == null || bodySize <= 0) return;
        int k = Habitat.Food.DETRITUS.ordinal();
        r.stock[k] = (float) Math.min(r.env.stockCap[k] * 2, r.stock[k] + bodySize * WORLD_DETRITUS_YIELD * 4);
    }

    /** Individuals that strayed into an abstract region become counts there (their species' genomes refreshed). */
    public void absorb(Region r, List<Genome> genomes, List<Float> sizes, float threshold) {
        boolean was = r.detailed;
        leaveDetail(r, genomes, sizes, threshold);
        r.detailed = was;
    }

    /** A genome for a new individual of a species: a variant drawn by share. */
    public Genome memberGenome(int id) {
        Species s = species.get(id);
        return s == null ? null : s.draw(random);
    }

    /**
     * A region stops being detailed: the individuals the world gathered from it ({@code genomes}, {@code sizes}) become
     * counts by species; each species' representative and variants are refreshed from its members (the most common
     * genomes).
     */
    public void leaveDetail(Region r, List<Genome> genomes, List<Float> sizes, float threshold) {
        r.detailed = false;
        // what was never spawned stays in the region
        for (var e : r.owed.entrySet()) r.counts.merge(e.getKey(), e.getValue(), Double::sum);
        r.owed.clear();
        Map<Species, Map<Genome, Integer>> members = new HashMap<>();
        Map<Species, double[]> sizeSum = new HashMap<>();
        for (int k = 0; k < genomes.size(); k++) {
            Genome g = genomes.get(k);
            Species s = classify(g, sizes.get(k), threshold);
            members.computeIfAbsent(s, x -> new java.util.IdentityHashMap<>()).merge(g, 1, Integer::sum);
            sizeSum.computeIfAbsent(s, x -> new double[2])[0] += sizes.get(k);
            sizeSum.get(s)[1]++;
            r.counts.merge(s.id, 1.0, Double::sum);
        }
        for (var e : members.entrySet()) {
            Species s = e.getKey();
            List<Map.Entry<Genome, Integer>> sorted = new ArrayList<>(e.getValue().entrySet());
            sorted.sort((a, b) -> b.getValue() - a.getValue());
            s.variants.clear();
            s.shares.clear();
            int total = 0;
            for (var m : sorted) total += m.getValue();
            for (int k = 0; k < Math.min(VARIANTS, sorted.size()); k++) {
                s.variants.add(sorted.get(k).getKey());
                s.shares.add(sorted.get(k).getValue() / (double) total);
            }
            s.representative = s.variants.getFirst();
            double[] sz = sizeSum.get(s);
            s.size = (float) Math.max(RegionFitness.adultSize(s.representative) * 0.5, sz[0] / sz[1]);
        }
    }

    // ---------------------------------------------------------------- saving

    /** Flat form: species (id, parent, size, variants as encoded genomes with shares), then regions. */
    public List<float[]> save() {
        List<float[]> out = new ArrayList<>();
        out.add(new float[]{nextSpecies, (float) time, (float) births, (float) deaths, (float) migrants, speciations, extinctions});
        out.add(new float[]{species.size()});
        for (Species s : species.values()) {
            List<Float> v = new ArrayList<>(List.of((float) s.id, (float) s.parent, s.size, (float) s.variants.size()));
            int rep = s.variants.indexOf(s.representative);
            v.add((float) Math.max(0, rep));
            for (int k = 0; k < s.variants.size(); k++) {
                float[] g = s.variants.get(k).encode();
                v.add(s.shares.get(k).floatValue());
                v.add((float) g.length);
                for (float x : g) v.add(x);
            }
            float[] a = new float[v.size()];
            for (int k = 0; k < a.length; k++) a[k] = v.get(k);
            out.add(a);
        }
        for (Region r : regions.values()) {
            Environment e = r.env;
            List<Float> v = new ArrayList<>(List.of((float) r.rx, (float) r.rz, e == null ? 0f : 1f));
            if (e != null) {
                for (double x : new double[]{e.depth, e.floorArea, e.volume, e.light, e.salinity, e.temperature}) v.add((float) x);
                for (float x : e.production) v.add(x);
                for (float x : e.stockCap) v.add(x);
                for (float x : r.stock) v.add(x);
            }
            v.add(r.detailed ? 1f : 0f);
            Map<Integer, Double> all = new HashMap<>(r.counts);
            r.owed.forEach((k, c) -> all.merge(k, c, Double::sum));
            v.add((float) all.size());
            for (var c : all.entrySet()) {
                v.add((float) c.getKey());
                v.add(c.getValue().floatValue());
            }
            // (since 3 December 2026: the water's chemistry; older saves end here and take the defaults)
            if (e != null) {
                v.add((float) e.suspended());
                v.add((float) e.dissolved());
                v.add((float) e.chemicals());
            }
            float[] a = new float[v.size()];
            for (int k = 0; k < a.length; k++) a[k] = v.get(k);
            out.add(a);
        }
        return out;
    }

    /** Restores {@link #save}; regions saved as detailed come back abstract (the world re-detects detail). */
    public void load(List<float[]> in, Genome.Limits limits) {
        regions.clear();
        species.clear();
        if (in.size() < 2) return;
        float[] head = in.get(0);
        nextSpecies = (int) head[0];
        time = (long) head[1];
        births = head[2];
        deaths = head[3];
        migrants = head[4];
        speciations = (long) head[5];
        extinctions = (long) head[6];
        int n = (int) in.get(1)[0];
        for (int k = 0; k < n && 2 + k < in.size(); k++) {
            float[] a = in.get(2 + k);
            int variants = (int) a[3], rep = (int) a[4], p = 5;
            Species s = null;
            for (int v = 0; v < variants && p + 2 <= a.length; v++) {
                double share = a[p++];
                int len = (int) a[p++];
                Genome g = Genome.decode(java.util.Arrays.copyOfRange(a, p, Math.min(a.length, p + len)), limits, innovations);
                p += len;
                if (g == null) continue;
                if (s == null) {
                    s = new Species((int) a[0], (int) a[1], time, g, a[2]);
                    s.variants.clear();
                    s.shares.clear();
                }
                s.variants.add(g);
                s.shares.add(share);
                if (v == rep) s.representative = g;
            }
            if (s != null) {
                if (!s.variants.contains(s.representative)) s.representative = s.variants.getFirst();
                species.put(s.id, s);
                nextSpecies = Math.max(nextSpecies, s.id + 1);
            }
        }
        for (int k = 2 + n; k < in.size(); k++) {
            float[] a = in.get(k);
            int p = 0;
            int rx = (int) a[p++], rz = (int) a[p++];
            boolean water = a[p++] > 0;
            Environment env = null;
            float[] stock = new float[FOODS];
            if (water) {
                double[] e = new double[6];
                for (int j = 0; j < 6; j++) e[j] = a[p++];
                float[] production = java.util.Arrays.copyOfRange(a, p, p + FOODS);
                p += FOODS;
                float[] cap = java.util.Arrays.copyOfRange(a, p, p + FOODS);
                p += FOODS;
                stock = java.util.Arrays.copyOfRange(a, p, p + FOODS);
                p += FOODS;
                env = new Environment(e[0], e[1], e[2], e[3], e[4], e[5], production, cap);
            }
            Region r = new Region(rx, rz, env);
            System.arraycopy(stock, 0, r.stock, 0, FOODS);
            p++; // detailed: re-detected
            int counts = (int) a[p++];
            for (int c = 0; c < counts && p + 1 < a.length; c++) {
                int id = (int) a[p++];
                double count = a[p++];
                if (species.containsKey(id)) r.counts.put(id, count);
            }
            if (env != null && p + 3 <= a.length) {
                r.env = new Environment(env.depth, env.floorArea, env.volume, env.light, env.salinity, env.temperature, env.production, env.stockCap, a[p],
                        a[p + 1], a[p + 2]);
            }
            regions.put(key(rx, rz), r);
        }
    }
}
