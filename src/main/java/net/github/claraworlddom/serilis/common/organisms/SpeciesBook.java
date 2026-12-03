package net.github.claraworlddom.serilis.common.organisms;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Species bookkeeping and the phylogeny (pure; updated once a {@link Census}).
 * <ul>
 *     <li><b>Genome lineage</b>: every genome gets a record when it first appears (a birth whose genome mutated, or
 *     the first census that sees it): its own ID, its parent genome's ID and its generation (mutations from its
 *     founder). Records of genomes no longer alive are dropped after {@value #GENOME_KEEP} censuses.</li>
 *     <li><b>Species</b> (as NEAT counts them, made incremental and stable): a genome keeps the species it was put in
 *     for as long as it lives (genomes never change). A new genome joins its parent's species if it is within the
 *     compatibility threshold of that species' representative; else the nearest living species (or incipient variety)
 *     within the threshold; else it founds an <b>incipient variety</b> inside its parent's species. Each census the
 *     representative becomes the commonest genome of the species' main body (its members outside varieties), so
 *     species follow their lineages as they drift (chronospecies). The abstract regional populations
 *     ({@link RegionModel}) are folded in by their representatives.</li>
 *     <li><b>Incipient varieties</b> (3 December 2026): a diverging group counted within its parent species until it
 *     has lasted: it becomes a species of its own (a split) only when its representative is still at least the
 *     threshold from the parent's and it has lasted the {@link Criteria}' censuses, generations (births over its
 *     numbers, summed) and members. The threshold is where gametes stop fusing and hybrids become sterile and
 *     inviable ({@link Hybrids}), so the species line and the reproductive line agree (the biological species
 *     concept); for asexual lineages it is distance and persistence only (the genetic-cluster species of asexuals). A
 *     variety that drifts back within {@value #DISSOLVE} of the threshold is absorbed again; one that dies out is
 *     never counted.</li>
 *     <li><b>Names</b>: a binomial from the species' genus and its own ID ({@link #name}): the genus is its lineage's
 *     founding species', renewed every {@value #GENUS_SPAN} splits down the tree. Stable and deterministic.</li>
 *     <li><b>History</b>: per species and per kind, living (detailed and abstract), births and deaths each census, in
 *     bounded rings; deaths by cause; extinctions.</li>
 *     <li><b>Pruning</b>: extinct species with no descendants left in the book are dropped {@value #EXTINCT_KEEP}
 *     ticks after they died out (sooner past {@value #MAX_EXTINCT} of them); ancestors of living species (the
 *     backbone) are kept.</li>
 * </ul>
 */
public final class SpeciesBook {
    /** What the book needs of the living: the population, or a test's arrays. */
    public interface Members {
        int count();

        boolean alive(int i);

        Genome genome(int i);

        double x(int i);

        double z(int i);

        float size(int i);
    }

    public static final int HISTORY = 180, KIND_HISTORY = 512, GENOME_KEEP = 6, MAX_EXTINCT = 1000, GENUS_SPAN = 5, EXTINCTIONS = 64;
    public static final long EXTINCT_KEEP = 72_000;
    /** History columns: living in detail, living abstractly, births and deaths since the last census. */
    public static final int LIVING = 0, ABSTRACT = 1, BIRTHS = 2, DEATHS = 3, COLUMNS = 4;
    /** Causes of death, as {@link #died} infers them. */
    public static final String[] CAUSES = {"starved", "suffocated", "stranded", "cancer", "damage", "eaten"};
    public static final int STARVED = 0, SUFFOCATED = 1, STRANDED = 2, CANCER = 3, DAMAGE = 4, EATEN = 5;
    /** Regions per species remembered (where it lives). */
    public static final int TOP_REGIONS = 4;
    /** Save layout: 1 (before incipient varieties: migrated at the first census), 2 (3 December 2026). */
    private static final int SAVE_VERSION = 2;
    /** A variety drifting back within this share of the threshold of its parent species is absorbed again. */
    public static final float DISSOLVE = 0.75f;
    /**
     * Abstract (regional model) members: one generation counted per this many censuses of theirs (no births are
     * known for them): a minute.
     */
    public static final int ABSTRACT_GENERATION = 6;

    /**
     * When a diverging group counts as a species (besides being the threshold apart): it has lasted {@code censuses}
     * censuses and {@code generations} generations (births over its living, summed over censuses) and reached
     * {@code members} at its peak.
     */
    public record Criteria(float generations, int members, int censuses) {
        public static final Criteria DEFAULT = new Criteria(3, 5, 3);
        /** The old rule (before 3 December 2026): split at the next census. */
        public static final Criteria IMMEDIATE = new Criteria(0, 1, 0);
    }

    /** The criteria books use unless given their own (set from the server config). */
    public static volatile Criteria defaults = Criteria.DEFAULT;
    private Criteria criteria;

    public void criteria(Criteria c) {
        criteria = c;
    }

    public Criteria criteria() {
        return criteria != null ? criteria : defaults;
    }
    private static final Genome.Trait[] TRAITS = Genome.Trait.values();

    /** One genome's lineage record. */
    static final class Record {
        final int id, parent, generation;
        int species, variety;
        boolean confirmed;
        int seen;

        Record(int id, int parent, int generation) {
            this.id = id;
            this.parent = parent;
            this.generation = generation;
        }
    }

    /** A species in the book. */
    public static final class Species {
        final int id, genus, genusDepth, profile;
        int parent, depth;
        final long firstSeen;
        /** When it was counted as a species (its variety confirmed; -1: from the start, or an old save). */
        long confirmedAt = -1;
        /** Genome distance of its representative from its parent species' at the last census (0: none). */
        float divergence;
        Genome representative;
        long lastSeen, extinct = -1;
        int living, peak, genomes;
        double abstractCount;
        float meanSize;
        float[] meanTraits;
        long totalBirths, totalDeaths;
        long[] topRegions = new long[0];
        float[] topCounts = new float[0];
        final SeriesRing history = new SeriesRing(HISTORY, COLUMNS);
        // during a census
        int births, deaths, bestCount, fallbackCount;
        double sizeSum;
        double[] traitSum;
        Genome best, fallback;

        Species(int id, int parent, int depth, int genus, int genusDepth, int profile, long firstSeen, Genome representative) {
            this.id = id;
            this.parent = parent;
            this.depth = depth;
            this.genus = genus;
            this.genusDepth = genusDepth;
            this.profile = profile;
            this.firstSeen = firstSeen;
            this.lastSeen = firstSeen;
            this.representative = representative;
        }

        public int id() {
            return id;
        }

        /** The species it split from (0: a founding lineage). */
        public int parent() {
            return parent;
        }

        /** Splits from its founding lineage. */
        public int depth() {
            return depth;
        }

        public int genus() {
            return genus;
        }

        public String name() {
            return SpeciesBook.name(genus, id);
        }

        public CellProfile profile() {
            return CellProfile.ofKey(profile);
        }

        public String kind() {
            return profile().kind();
        }

        public Genome representative() {
            return representative;
        }

        public long firstSeen() {
            return firstSeen;
        }

        public long lastSeen() {
            return lastSeen;
        }

        /** When it died out (-1: living). */
        public long extinct() {
            return extinct;
        }

        public boolean alive() {
            return extinct < 0;
        }

        /** Living in detail at the last census. */
        public int living() {
            return living;
        }

        /** Living in the abstract regional model at the last census. */
        public double abstractCount() {
            return abstractCount;
        }

        public double total() {
            return living + abstractCount;
        }

        public int peak() {
            return peak;
        }

        /** Distinct genomes among its detailed members at the last census. */
        public int genomes() {
            return genomes;
        }

        public float meanSize() {
            return meanSize;
        }

        /** Mean of each {@link Genome.Trait} over its members (null before its first census). */
        public float[] meanTraits() {
            return meanTraits;
        }

        public long totalBirths() {
            return totalBirths;
        }

        public long totalDeaths() {
            return totalDeaths;
        }

        /** Its most populous regions ({@link RegionModel#key}) at the last census, and their counts. */
        public long[] topRegions() {
            return topRegions;
        }

        public float[] topCounts() {
            return topCounts;
        }

        public SeriesRing history() {
            return history;
        }

        public long confirmedAt() {
            return confirmedAt;
        }

        /** Genome distance from its parent species' representative at the last census. */
        public float divergence() {
            return divergence;
        }
    }

    /** An incipient variety: a diverging group counted within its parent species until it lasts (see the class notes). */
    public static final class Variety {
        final int id, species, profile;
        final long firstSeen;
        Genome representative;
        int living, peak, censuses;
        double abstractCount;
        /** Generations it has lasted: births over its numbers, summed over censuses. */
        float generations;
        long totalBirths;
        /** Genome distance of its representative from its species' at the last census. */
        float distance;
        /** Living in detail, abstractly, births, per census. */
        final SeriesRing history = new SeriesRing(HISTORY, 3);
        // during a census
        int births, bestCount;
        Genome best;

        Variety(int id, int species, int profile, long firstSeen, Genome representative) {
            this.id = id;
            this.species = species;
            this.profile = profile;
            this.firstSeen = firstSeen;
            this.representative = representative;
        }

        public int id() {
            return id;
        }

        /** The species it is counted in. */
        public int species() {
            return species;
        }

        public long firstSeen() {
            return firstSeen;
        }

        public Genome representative() {
            return representative;
        }

        public int living() {
            return living;
        }

        public double abstractCount() {
            return abstractCount;
        }

        public double total() {
            return living + abstractCount;
        }

        public int peak() {
            return peak;
        }

        public int censuses() {
            return censuses;
        }

        public float generations() {
            return generations;
        }

        public long totalBirths() {
            return totalBirths;
        }

        public float distance() {
            return distance;
        }

        public SeriesRing history() {
            return history;
        }

        public String label() {
            return "var. " + id + " of #" + species;
        }
    }

    private final Map<Genome, Record> records = new IdentityHashMap<>();
    private final Map<Integer, Species> species = new LinkedHashMap<>();
    /** Regional species ID to book species, and the representative it was mapped by. */
    private final Map<Integer, Integer> regional = new HashMap<>();
    private final Map<Integer, Genome> regionalBy = new HashMap<>();
    /** Regional species ID to the book variety it was put in (absent: none). */
    private final Map<Integer, Integer> regionalVariety = new HashMap<>();
    private final Map<Integer, Variety> varieties = new LinkedHashMap<>();
    private int nextSpecies = 1, nextGenome = 1, censuses, nextVariety = 1;
    /** Varieties confirmed as species, absorbed again, died out (never counted); old species merged into their parents. */
    private int promoted, absorbed, lost, merged;
    /** An old save's species to check against the criteria at the first census. */
    private boolean migrate;
    /** The compatibility threshold of the last census. */
    private float lastThreshold = Population.Rules.DEFAULT_COMPATIBILITY;

    /** The compatibility threshold (the species line) the last census used. */
    public float threshold() {
        return lastThreshold;
    }
    private final SeriesRing[] kinds = new SeriesRing[Census.KINDS.length];
    private SeriesRing causes = new SeriesRing(KIND_HISTORY, CAUSES.length);
    private final long[] causeTotals = new long[CAUSES.length];
    private final int[] pendingCauses = new int[CAUSES.length];
    private final int[] kindBirths = new int[Census.KINDS.length], kindDeaths = new int[Census.KINDS.length];
    /** Recent extinctions: {time, species}. */
    private final List<long[]> extinctions = new ArrayList<>();
    /** At the last census: living per region ({@link RegionModel#key}) per species (detailed and abstract). */
    private Map<Long, Map<Integer, Double>> regionSpecies = new HashMap<>();
    private long lastCensus;
    /** Cost of the last census (ns). */
    private long lastCost;

    public SpeciesBook() {
        for (int k = 0; k < kinds.length; k++) kinds[k] = new SeriesRing(KIND_HISTORY, COLUMNS);
    }

    // ---------------------------------------------------------------- names

    private static final String[] ONSETS = {"b", "c", "d", "f", "g", "k", "l", "m", "n", "p", "r", "s", "t", "v", "z", "th", "ph", "ch", "tr",
            "pl", "cr", "st", "gl", "br", "x", "h", "sc", "dr"};
    private static final String[] VOWELS = {"a", "e", "i", "o", "u", "a", "e", "i", "o", "ae", "y", "ou", "ei", "au"};
    private static final String[] GENUS_ENDINGS = {"a", "us", "ia", "ella", "odon", "ites", "ina", "ops", "um", "aria", "ion", "ula"};
    private static final String[] EPITHETS = {"is", "ensis", "ata", "oides", "ica", "ula", "ens", "alis", "ifera", "osa", "ii", "ana"};

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static String word(long h, int syllables, String[] endings) {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < syllables; k++) {
            h = mix(h + k);
            sb.append(ONSETS[(int) Math.floorMod(h, (long) ONSETS.length)]);
            sb.append(VOWELS[(int) Math.floorMod(h >>> 20, (long) VOWELS.length)]);
        }
        h = mix(h + 99);
        sb.append(ONSETS[(int) Math.floorMod(h, (long) ONSETS.length)]);
        sb.append(endings[(int) Math.floorMod(h >>> 24, (long) endings.length)]);
        return sb.toString();
    }

    /** "Genus epithet" for a species of this genus (its genus founder's ID) and ID: deterministic, pronounceable. */
    public static String name(int genus, int id) {
        long hg = mix(genus * 0x9E3779B97F4A7C15L + 0x51A7), hs = mix(id * 0xC2B2AE3D27D4EB4FL + 0x5EC1E5);
        String g = word(hg, 1 + (int) Math.floorMod(hg >>> 40, 2L), GENUS_ENDINGS);
        String s = word(hs, 1 + (int) Math.floorMod(hs >>> 40, 2L), EPITHETS);
        return Character.toUpperCase(g.charAt(0)) + g.substring(1) + " " + s;
    }

    // ---------------------------------------------------------------- queries

    public Collection<Species> all() {
        return species.values();
    }

    public Species get(int id) {
        return species.get(id);
    }

    /** The species a genome belongs to (provisionally, its parent's, until the next census; 0 if unknown). */
    public int speciesOf(Genome g) {
        Record r = records.get(g);
        return r == null ? 0 : r.species;
    }

    /** {genome ID, parent genome ID, generation} of a genome, or null if it has no record. */
    public int[] lineage(Genome g) {
        Record r = records.get(g);
        return r == null ? null : new int[]{r.id, r.parent, r.generation};
    }

    /** The book species a regional model species was folded into at the last census (0: none). */
    public int regionalSpecies(int regionalId) {
        return regional.getOrDefault(regionalId, 0);
    }

    public int records() {
        return records.size();
    }

    public SeriesRing kindHistory(int kind) {
        return kinds[kind];
    }

    public SeriesRing causeHistory() {
        return causes;
    }

    public long[] causeTotals() {
        return causeTotals.clone();
    }

    public List<long[]> extinctions() {
        return extinctions;
    }

    /** Living per region per species at the last census. */
    public Map<Long, Map<Integer, Double>> regionSpecies() {
        return regionSpecies;
    }

    public long lastCensus() {
        return lastCensus;
    }

    /** Cost of the last census's species update (ms). */
    public double lastCostMs() {
        return lastCost / 1e6;
    }

    /** Species living now (detailed or abstract). */
    public List<Species> living() {
        List<Species> out = new ArrayList<>();
        for (Species s : species.values()) if (s.alive()) out.add(s);
        out.sort(Comparator.comparingDouble(Species::total).reversed().thenComparingInt(Species::id));
        return out;
    }

    /** Direct descendants in the book. */
    public List<Species> children(int id) {
        List<Species> out = new ArrayList<>();
        for (Species s : species.values()) if (s.parent == id) out.add(s);
        return out;
    }

    /** Incipient varieties living now (not counted as species), largest first. */
    public List<Variety> varieties() {
        List<Variety> out = new ArrayList<>(varieties.values());
        out.sort(Comparator.comparingDouble(Variety::total).reversed().thenComparingInt(Variety::id));
        return out;
    }

    public Variety variety(int id) {
        return varieties.get(id);
    }

    /** The incipient varieties within a species, largest first. */
    public List<Variety> varietiesOf(int species) {
        List<Variety> out = new ArrayList<>();
        for (Variety v : varieties()) if (v.species == species) out.add(v);
        return out;
    }

    /** The incipient variety a genome belongs to (0: none, or not counted yet). */
    public int varietyOf(Genome g) {
        Record r = records.get(g);
        return r == null || !varieties.containsKey(r.variety) ? 0 : r.variety;
    }

    /** {varieties confirmed as species, absorbed again, died out uncounted, old species merged into their parents}. */
    public int[] speciationStats() {
        return new int[]{promoted, absorbed, lost, merged};
    }

    /** {richness, Shannon index H (natural log), evenness H / ln(richness)} of a set of counts. */
    public static double[] diversity(Collection<Double> counts) {
        double total = 0;
        int n = 0;
        for (double c : counts) {
            if (c <= 0) continue;
            total += c;
            n++;
        }
        double h = 0;
        if (total > 0) for (double c : counts) if (c > 0) h -= c / total * Math.log(c / total);
        return new double[]{n, h, n > 1 ? h / Math.log(n) : 0};
    }

    /** Diversity over the whole dimension (detailed and abstract), as {@link #diversity}. */
    public double[] diversity() {
        List<Double> counts = new ArrayList<>();
        for (Species s : species.values()) if (s.alive()) counts.add(s.total());
        return diversity(counts);
    }

    /** The kind index ({@link Census#KINDS}) of a profile. */
    public static int kind(CellProfile p) {
        if (p.lineage() != Lineage.UNSPECIFIED) return Census.PROFILE_KINDS + p.lineage().ordinal() - 1;
        return switch (p.trophic()) {
            case PHAGOTROPH -> p.rigid() ? 4 : 0;
            case PHOTOTROPH -> 1;
            case OSMOTROPH -> 2;
            case CHEMOTROPH -> 3;
        };
    }

    // ---------------------------------------------------------------- events between censuses

    private Record record(Genome g) {
        Record r = records.get(g);
        if (r == null) {
            r = new Record(nextGenome++, 0, 0);
            r.seen = censuses;
            records.put(g, r);
        }
        return r;
    }

    /**
     * A birth (or, with {@code birth} false, the parent's own genome changing as it splits): {@code child} from
     * {@code parent}. A changed genome gets a record, provisionally in its parent's species.
     */
    public void born(Genome parent, Genome child, boolean birth) {
        Record p = record(parent);
        Record c = p;
        if (child != parent && !records.containsKey(child)) {
            c = new Record(nextGenome++, p.id, p.generation + 1);
            c.species = p.species;
            c.variety = p.variety;
            c.seen = censuses;
            records.put(child, c);
        } else if (child != parent) c = records.get(child);
        if (!birth) return;
        Species s = species.get(c.species);
        if (s != null) s.births++;
        Variety v = c.variety != 0 ? varieties.get(c.variety) : null;
        if (v != null) v.births++;
        kindBirths[kind(child.profile())]++;
    }

    /** A death of an organism of this genome, by cause ({@link #CAUSES}). */
    public void died(Genome g, int cause) {
        Record r = records.get(g);
        Species s = r == null ? null : species.get(r.species);
        if (s != null) s.deaths++;
        kindDeaths[kind(g.profile())]++;
        pendingCauses[cause]++;
        causeTotals[cause]++;
    }

    // ---------------------------------------------------------------- the census

    private static final class Tally {
        int n;
        double size;
    }

    /**
     * One census: settle the incipient varieties that qualified at the last census (confirmed as species, or absorbed
     * again), classify the living (and the regional model's species, if any), renew representatives, record history,
     * extinctions, the varieties' progress, and prune. Returns {living species in detail, the largest one's members}.
     */
    public int[] update(Members m, RegionModel regions, float threshold, long time) {
        long start = System.nanoTime();
        censuses++;
        lastCensus = time;
        lastThreshold = threshold;
        if (migrate) {
            migrate = false;
            migrate(threshold);
        }
        settle(threshold, time);
        Map<Genome, Tally> tallies = new IdentityHashMap<>();
        List<Genome> order = new ArrayList<>();
        for (int i = 0; i < m.count(); i++) {
            if (!m.alive(i)) continue;
            Genome g = m.genome(i);
            Tally t = tallies.get(g);
            if (t == null) {
                tallies.put(g, t = new Tally());
                order.add(g);
            }
            t.n++;
            t.size += m.size(i);
        }
        for (Species s : species.values()) {
            s.living = 0;
            s.abstractCount = 0;
            s.genomes = 0;
            s.sizeSum = 0;
            s.traitSum = null;
            s.best = s.fallback = null;
            s.bestCount = s.fallbackCount = 0;
        }
        for (Variety v : varieties.values()) {
            v.living = 0;
            v.abstractCount = 0;
            v.best = null;
            v.bestCount = 0;
        }
        List<Genome> unconfirmed = new ArrayList<>();
        for (Genome g : order) {
            Record r = record(g);
            r.seen = censuses;
            Species s = r.confirmed ? species.get(r.species) : null;
            if (s == null) unconfirmed.add(g);
            else add(s, r, g, tallies.get(g));
        }
        unconfirmed.sort(Comparator.comparingInt(g -> records.get(g).id));
        Map<Integer, Record> byId = null;
        for (Genome g : unconfirmed) {
            Record r = records.get(g);
            if (r.species == 0 && r.parent != 0) {
                // born before its parent was counted (a world's first census): its parent was placed just now (lower IDs first)
                if (byId == null) {
                    byId = new HashMap<>();
                    for (Record x : records.values()) byId.put(x.id, x);
                }
                Record p = byId.get(r.parent);
                if (p != null && p.confirmed) {
                    r.species = p.species;
                    r.variety = p.variety;
                }
            }
            int[] placed = classify(g, candidate(r), r.variety, threshold, time);
            r.species = placed[0];
            r.variety = placed[1];
            r.confirmed = true;
            add(species.get(r.species), r, g, tallies.get(g));
        }
        // where they live
        Map<Long, Map<Integer, Double>> where = new HashMap<>();
        for (int i = 0; i < m.count(); i++) {
            if (!m.alive(i)) continue;
            Record r = records.get(m.genome(i));
            long key = RegionModel.key(RegionModel.regionOf(m.x(i)), RegionModel.regionOf(m.z(i)));
            where.computeIfAbsent(key, k -> new HashMap<>()).merge(r.species, 1.0, Double::sum);
        }
        if (regions != null) fold(regions, threshold, time, where);
        regionSpecies = where;
        // where each lives: its top regions
        Map<Integer, List<Map.Entry<Long, Double>>> perSpecies = new HashMap<>();
        for (var e : where.entrySet()) {
            for (var c : e.getValue().entrySet()) perSpecies.computeIfAbsent(c.getKey(), k -> new ArrayList<>()).add(Map.entry(e.getKey(), c.getValue()));
        }
        int alive = 0, largest = 0;
        int[] kindLiving = new int[kinds.length];
        double[] kindAbstract = new double[kinds.length];
        for (Species s : species.values()) {
            boolean now = s.living > 0 || s.abstractCount >= 0.5;
            if (now) {
                if (s.extinct >= 0) s.extinct = -1;
                s.lastSeen = time;
                // the main body's commonest genome; a species made only of varieties follows the largest
                if (s.best != null) s.representative = s.best;
                else if (s.fallback != null) s.representative = s.fallback;
                if (s.living > 0) {
                    s.meanSize = (float) (s.sizeSum / s.living);
                    float[] mean = new float[s.traitSum.length];
                    for (int k = 0; k < mean.length; k++) mean[k] = (float) (s.traitSum[k] / s.living);
                    s.meanTraits = mean;
                    alive++;
                    largest = Math.max(largest, s.living);
                } else if (s.meanTraits == null) {
                    s.meanTraits = traits(s.representative);
                }
                s.peak = (int) Math.max(s.peak, Math.round(s.total()));
                List<Map.Entry<Long, Double>> places = perSpecies.getOrDefault(s.id, List.of());
                List<Map.Entry<Long, Double>> sorted = new ArrayList<>(places);
                sorted.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
                int n = Math.min(TOP_REGIONS, sorted.size());
                s.topRegions = new long[n];
                s.topCounts = new float[n];
                for (int k = 0; k < n; k++) {
                    s.topRegions[k] = sorted.get(k).getKey();
                    s.topCounts[k] = sorted.get(k).getValue().floatValue();
                }
                int kind = kind(CellProfile.ofKey(s.profile));
                kindLiving[kind] += s.living;
                kindAbstract[kind] += s.abstractCount;
            } else if (s.extinct < 0) {
                s.extinct = time;
                s.topRegions = new long[0];
                s.topCounts = new float[0];
                extinctions.add(new long[]{time, s.id});
                if (extinctions.size() > EXTINCTIONS) extinctions.removeFirst();
            } else if (s.births == 0 && s.deaths == 0) {
                s.traitSum = null;
                continue; // long extinct: no new history
            }
            s.history.add(time, s.living, (float) s.abstractCount, s.births, s.deaths);
            s.totalBirths += s.births;
            s.totalDeaths += s.deaths;
            s.births = s.deaths = 0;
            s.traitSum = null;
            s.best = s.fallback = null;
        }
        for (Species s : species.values()) {
            Species p = s.alive() ? species.get(s.parent) : null;
            if (p != null) s.divergence = Genome.distance(s.representative, p.representative);
        }
        progress(time);
        for (int k = 0; k < kinds.length; k++) {
            kinds[k].add(time, kindLiving[k], (float) kindAbstract[k], kindBirths[k], kindDeaths[k]);
            kindBirths[k] = kindDeaths[k] = 0;
        }
        float[] c = new float[CAUSES.length];
        for (int k = 0; k < c.length; k++) {
            c[k] = pendingCauses[k];
            pendingCauses[k] = 0;
        }
        causes.add(time, c);
        prune(time);
        records.values().removeIf(r -> r.seen < censuses - GENOME_KEEP);
        lastCost = System.nanoTime() - start;
        return new int[]{alive, largest};
    }

    /** The species a new genome would first try: its own provisional one, else the nearest ancestor's. */
    private int candidate(Record r) {
        if (r.species != 0 && species.containsKey(r.species)) return r.species;
        return 0;
    }

    private void add(Species s, Record r, Genome g, Tally t) {
        s.living += t.n;
        s.genomes++;
        s.sizeSum += t.size;
        if (s.traitSum == null) s.traitSum = new double[TRAITS.length];
        for (Genome.Trait tr : TRAITS) s.traitSum[tr.ordinal()] += g.trait(tr) * t.n;
        Variety v = r.variety != 0 ? varieties.get(r.variety) : null;
        if (v == null) {
            r.variety = 0;
            if (t.n > s.bestCount) {
                s.bestCount = t.n;
                s.best = g;
            }
            return;
        }
        if (t.n > s.fallbackCount) {
            s.fallbackCount = t.n;
            s.fallback = g;
        }
        v.living += t.n;
        if (t.n > v.bestCount) {
            v.bestCount = t.n;
            v.best = g;
        }
    }

    private static float[] traits(Genome g) {
        float[] out = new float[Genome.Trait.values().length];
        for (Genome.Trait t : Genome.Trait.values()) out[t.ordinal()] = (float) g.trait(t);
        return out;
    }

    /**
     * Where a genome not yet placed goes, {species, variety (0: none)}: its parent's variety if within the threshold
     * of that variety's representative (a variety keeps its own lineage); else its parent's species if within the
     * threshold; else the nearest living species or variety of the same cell profile within the threshold; else a new
     * incipient variety in its parent's species (a genome with no parent species founds a species: a new lineage).
     */
    private int[] classify(Genome g, int candidate, int candidateVariety, float threshold, long time) {
        Species c = candidate != 0 ? species.get(candidate) : null;
        Variety cv = candidateVariety != 0 ? varieties.get(candidateVariety) : null;
        if (cv != null && species.containsKey(cv.species) && Genome.distance(g, cv.representative) < threshold) return new int[]{cv.species, cv.id};
        if (c != null && Genome.distance(g, c.representative) < threshold) return new int[]{c.id, 0};
        Species best = null;
        Variety bestVariety = null;
        float bestD = threshold;
        int profile = g.profile().key();
        for (Species s : species.values()) {
            // (a different cell profile is never within the threshold: Genome.distance adds 30)
            if (s == c || s.profile != profile || s.extinct >= 0 && s.living == 0 && s.abstractCount < 0.5) continue;
            float d = Genome.distance(g, s.representative);
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        for (Variety v : varieties.values()) {
            if (v == cv || v.profile != profile || !species.containsKey(v.species)) continue;
            float d = Genome.distance(g, v.representative);
            if (d < bestD) {
                bestD = d;
                bestVariety = v;
            }
        }
        if (bestVariety != null) return new int[]{bestVariety.species, bestVariety.id};
        if (best != null) return new int[]{best.id, 0};
        if (c == null) return new int[]{found(g, 0, time).id, 0};
        Variety v = new Variety(nextVariety++, c.id, profile, time, g);
        varieties.put(v.id, v);
        return new int[]{c.id, v.id};
    }

    private Species found(Genome g, int parent, long time) {
        Species p = parent != 0 ? species.get(parent) : null;
        int id = nextSpecies++, depth = p == null ? 0 : p.depth + 1;
        boolean newGenus = p == null || depth - p.genusDepth >= GENUS_SPAN;
        Species s = new Species(id, p == null ? 0 : p.id, depth, newGenus ? id : p.genus, newGenus ? depth : p.genusDepth,
                g.profile().key(), time, g);
        species.put(id, s);
        return s;
    }

    /** The regional model's species, folded in by their representatives (each mapped once, again when it changes). */
    private void fold(RegionModel regions, float threshold, long time, Map<Long, Map<Integer, Double>> where) {
        Map<Integer, Double> totals = new HashMap<>();
        for (RegionModel.Region r : regions.regions()) for (var e : r.counts().entrySet()) totals.merge(e.getKey(), e.getValue(), Double::sum);
        Map<Integer, Integer> map = new HashMap<>();
        List<Integer> ids = new ArrayList<>(totals.keySet());
        ids.sort(null);
        for (int rid : ids) {
            if (totals.get(rid) <= 0) continue;
            RegionModel.Species rs = regions.species(rid);
            if (rs == null || rs.representative() == null) continue;
            Integer mapped = regional.get(rid);
            if (mapped == null || regionalBy.get(rid) != rs.representative() || !species.containsKey(mapped)) {
                Record rec = records.get(rs.representative());
                Species s = rec != null && rec.confirmed ? species.get(rec.species) : null;
                int variety = s != null && varieties.containsKey(rec.variety) ? rec.variety : 0;
                if (s == null) {
                    Integer parent = rs.parent() != 0 ? regional.get(rs.parent()) : null;
                    Integer parentVariety = rs.parent() != 0 ? regionalVariety.get(rs.parent()) : null;
                    int[] placed = classify(rs.representative(), parent == null ? 0 : parent, parentVariety == null ? 0 : parentVariety, threshold, time);
                    s = species.get(placed[0]);
                    variety = placed[1];
                }
                mapped = s.id;
                regional.put(rid, mapped);
                regionalBy.put(rid, rs.representative());
                if (variety != 0) regionalVariety.put(rid, variety);
                else regionalVariety.remove(rid);
            }
            Species s = species.get(mapped);
            s.abstractCount += totals.get(rid);
            Integer vid = regionalVariety.get(rid);
            Variety v = vid == null ? null : varieties.get(vid);
            if (v != null) {
                v.abstractCount += totals.get(rid);
                if (v.best == null) v.best = rs.representative();
                if (s.fallback == null) s.fallback = rs.representative();
            } else {
                if (vid != null) regionalVariety.remove(rid);
                if (s.best == null) s.best = rs.representative();
            }
            map.put(rid, mapped);
        }
        for (RegionModel.Region r : regions.regions()) {
            if (r.counts().isEmpty()) continue;
            long key = RegionModel.key(r.rx(), r.rz());
            for (var e : r.counts().entrySet()) {
                Integer s = map.get(e.getKey());
                if (s != null && e.getValue() > 0) where.computeIfAbsent(key, k -> new HashMap<>()).merge(s, e.getValue(), Double::sum);
            }
        }
        regional.keySet().retainAll(regions.allSpecies().stream().map(RegionModel.Species::id).toList());
        regionalBy.keySet().retainAll(regional.keySet());
        regionalVariety.keySet().retainAll(regional.keySet());
    }

    // ---------------------------------------------------------------- incipient varieties

    /**
     * After a census: each variety's numbers, generations, distance from its species and history; varieties with
     * nobody left are dropped, never counted.
     */
    private void progress(long time) {
        for (var it = varieties.values().iterator(); it.hasNext(); ) {
            Variety v = it.next();
            Species s = species.get(v.species);
            double total = v.total();
            if (total < 0.5 || s == null) {
                it.remove();
                lost++;
                continue;
            }
            if (v.best != null) v.representative = v.best;
            v.censuses++;
            v.peak = (int) Math.max(v.peak, Math.round(total));
            v.generations += (float) ((v.births + v.abstractCount / ABSTRACT_GENERATION) / Math.max(1, total));
            v.totalBirths += v.births;
            v.distance = Genome.distance(v.representative, s.representative);
            v.history.add(time, v.living, (float) v.abstractCount, v.births);
            v.births = 0;
            v.best = null;
        }
    }

    /** Whether a variety qualified at the last census to be counted as a species. */
    public boolean ready(Variety v, float threshold) {
        Criteria c = criteria();
        return v.censuses > 0 && v.distance >= threshold && v.censuses >= c.censuses() && v.generations >= c.generations() && v.peak >= c.members();
    }

    /**
     * Before a census: varieties that qualified at the last one become species (keeping their history from when
     * they began to diverge); those that drifted back within {@value #DISSOLVE} of the threshold are absorbed.
     */
    private void settle(float threshold, long time) {
        List<Variety> confirm = new ArrayList<>(), absorb = new ArrayList<>();
        for (Variety v : varieties.values()) {
            if (v.censuses == 0) continue;
            if (ready(v, threshold)) confirm.add(v);
            else if (v.distance < threshold * DISSOLVE) absorb.add(v);
        }
        if (confirm.isEmpty() && absorb.isEmpty()) return;
        Map<Integer, Integer> becomes = new HashMap<>(); // variety -> new species (0: absorbed)
        for (Variety v : confirm) {
            Species s = found(v.representative, v.species, v.firstSeen);
            s.confirmedAt = time;
            s.divergence = v.distance;
            s.peak = v.peak;
            s.totalBirths = v.totalBirths;
            for (int k = 0; k < v.history.size(); k++) s.history.add(v.history.time(k), v.history.value(k, 0), v.history.value(k, 1), v.history.value(k, 2), 0);
            becomes.put(v.id, s.id);
            promoted++;
        }
        for (Variety v : absorb) {
            becomes.put(v.id, 0);
            absorbed++;
        }
        for (Record r : records.values()) {
            Integer to = r.variety != 0 ? becomes.get(r.variety) : null;
            if (to == null) continue;
            if (to != 0) r.species = to;
            r.variety = 0;
        }
        for (var e : regionalVariety.entrySet()) {
            Integer to = becomes.get(e.getValue());
            if (to != null && to != 0) regional.put(e.getKey(), to);
        }
        regionalVariety.values().removeIf(becomes::containsKey);
        varieties.keySet().removeAll(becomes.keySet());
    }

    /**
     * An old save's species (made by the one-census rule): those that never reached the criteria' members at their
     * peak, or whose representative is within the threshold of their parent's, are merged back into their parents
     * (deepest first; IDs and names of the rest kept).
     */
    private void migrate(float threshold) {
        Criteria c = criteria();
        List<Species> order = new ArrayList<>(species.values());
        order.sort(Comparator.comparingInt(Species::depth).reversed().thenComparing(Comparator.comparingInt(Species::id).reversed()));
        for (Species s : order) {
            Species p = species.get(s.parent);
            if (p == null) continue;
            float d = Genome.distance(s.representative, p.representative);
            if (s.peak >= c.members() && d >= threshold) {
                s.divergence = d;
                continue;
            }
            mergeInto(s, p);
        }
        // split depths again from the parents left
        for (Species s : species.values()) {
            int depth = 0;
            for (Species a = species.get(s.parent); a != null && depth < 10_000; a = species.get(a.parent)) depth++;
            s.depth = depth;
        }
    }

    private void mergeInto(Species s, Species p) {
        for (Record r : records.values()) if (r.species == s.id) r.species = p.id;
        for (Species k : species.values()) if (k.parent == s.id) k.parent = p.id;
        for (var e : regional.entrySet()) if (e.getValue() == s.id) e.setValue(p.id);
        p.totalBirths += s.totalBirths;
        p.totalDeaths += s.totalDeaths;
        p.peak = Math.max(p.peak, s.peak);
        if (s.alive() && !p.alive()) p.extinct = -1;
        // history: summed by census time, the latest kept
        Map<Long, float[]> rows = new java.util.TreeMap<>();
        for (SeriesRing h : new SeriesRing[]{p.history, s.history}) {
            for (int k = 0; k < h.size(); k++) {
                float[] row = rows.computeIfAbsent(h.time(k), t -> new float[COLUMNS]);
                for (int col = 0; col < COLUMNS; col++) row[col] += h.value(k, col);
            }
        }
        SeriesRing combined = new SeriesRing(HISTORY, COLUMNS);
        for (var e : rows.entrySet()) combined.add(e.getKey(), e.getValue());
        p.history.clear();
        for (int k = 0; k < combined.size(); k++) {
            float[] row = new float[COLUMNS];
            for (int col = 0; col < COLUMNS; col++) row[col] = combined.value(k, col);
            p.history.add(combined.time(k), row);
        }
        extinctions.removeIf(e -> e[1] == s.id);
        species.remove(s.id);
        merged++;
    }

    /** Drops extinct leaves that died out long ago (or the oldest, past the cap); keeps every living species' ancestors. */
    private void prune(long time) {
        for (int pass = 0; pass < 8; pass++) {
            Set<Integer> backbone = new HashSet<>(), parents = new HashSet<>();
            for (Species s : species.values()) {
                if (s.parent != 0) parents.add(s.parent);
                if (!s.alive()) continue;
                for (Species a = s; a != null && backbone.add(a.id); a = species.get(a.parent)) {
                }
            }
            List<Species> leaves = new ArrayList<>();
            int extinct = 0;
            for (Species s : species.values()) {
                if (s.alive() || backbone.contains(s.id)) continue;
                extinct++;
                if (!parents.contains(s.id)) leaves.add(s);
            }
            leaves.sort(Comparator.comparingLong(Species::extinct));
            int removed = 0;
            for (Species s : leaves) {
                if (time - s.extinct > EXTINCT_KEEP || extinct - removed > MAX_EXTINCT) {
                    species.remove(s.id);
                    removed++;
                }
            }
            if (removed == 0) return;
        }
    }

    // ---------------------------------------------------------------- reports

    /** One line about a species: "#12 Velora muris (from #7), animal-like, 312 living + 40 abstract". */
    public String label(Species s) {
        return String.format(Locale.ROOT, "#%d %s%s, %s, %s", s.id, s.name(), s.parent == 0 ? "" : " (from #" + s.parent + ")", s.kind(),
                s.alive() ? String.format(Locale.ROOT, "%d living%s", s.living, s.abstractCount >= 0.5 ? String.format(Locale.ROOT, " + %.0f abstract", s.abstractCount) : "")
                        : "extinct at t" + s.extinct);
    }

    /** For the inspector: the species of a genome, its parent, depth, the genome's generation and the species' numbers. */
    public String describe(Genome g) {
        Record r = records.get(g);
        if (r == null) return "species: not counted yet";
        Species s = species.get(r.species);
        if (s == null) return String.format(Locale.ROOT, "species: next census (genome %d, gen %d)", r.id, r.generation);
        Species p = species.get(s.parent);
        return String.format(Locale.ROOT, "#%d %s%s%s\nsplit depth %d, genome %d gen %d; %d living%s",
                s.id, s.name(), r.confirmed ? "" : "?", p == null ? (s.parent == 0 ? "  (founding lineage)" : "  (from #" + s.parent + ")") : "  from #" + p.id + " " + p.name(),
                s.depth, r.id, r.generation, s.living, s.abstractCount >= 0.5 ? String.format(Locale.ROOT, " + %.0f abstract", s.abstractCount) : "")
                + variety(r) + (g.hybridFertility() < 1 ? String.format(Locale.ROOT, "\nhybrid: %.0f%% of its gametes work", g.hybridFertility() * 100) : "");
    }

    /** The inspector's line about a genome's incipient variety ("" if none). */
    private String variety(Record r) {
        Variety v = r.variety != 0 ? varieties.get(r.variety) : null;
        if (v == null) return "";
        Criteria c = criteria();
        return String.format(Locale.ROOT, "\nincipient %s: %d living, %.1f from the species (line %.1f), %.1f of %.0f generations",
                v.label(), v.living, v.distance, lastThreshold, v.generations, c.generations());
    }

    // ---------------------------------------------------------------- saving

    /**
     * Flat form: a header; the lineage records of the genomes being saved ({@code index}: genome to its index in the
     * save); each species; the kind and cause histories; extinctions; (since layout 2) the incipient varieties.
     */
    public List<int[]> save(Map<Genome, Integer> index) {
        List<int[]> out = new ArrayList<>();
        out.add(new int[]{SAVE_VERSION, nextSpecies, nextGenome, censuses, species.size(), Genome.Trait.values().length, kinds.length,
                nextVariety, varieties.size(), promoted, absorbed, lost, merged});
        List<Integer> recs = new ArrayList<>();
        for (var e : index.entrySet()) {
            Record r = records.get(e.getKey());
            if (r == null) continue;
            recs.add(e.getValue());
            recs.add(r.id);
            recs.add(r.parent);
            recs.add(r.generation);
            recs.add(r.species);
            recs.add(r.confirmed ? 1 : 0);
            recs.add(r.variety);
            recs.add(Float.floatToRawIntBits(e.getKey().hybridFertility()));
        }
        out.add(recs.stream().mapToInt(Integer::intValue).toArray());
        for (Species s : species.values()) {
            List<Integer> v = new ArrayList<>();
            v.add(s.id);
            v.add(s.parent);
            v.add(s.depth);
            v.add(s.genus);
            v.add(s.genusDepth);
            v.add(s.profile);
            for (long l : new long[]{s.firstSeen, s.lastSeen, s.extinct, s.totalBirths, s.totalDeaths}) {
                v.add((int) (l >>> 32));
                v.add((int) l);
            }
            v.add(s.living);
            v.add(Float.floatToRawIntBits((float) s.abstractCount));
            v.add(s.peak);
            v.add(s.genomes);
            v.add(Float.floatToRawIntBits(s.meanSize));
            float[] mt = s.meanTraits == null ? new float[0] : s.meanTraits;
            v.add(mt.length);
            for (float f : mt) v.add(Float.floatToRawIntBits(f));
            v.add(s.topRegions.length);
            for (int k = 0; k < s.topRegions.length; k++) {
                v.add((int) (s.topRegions[k] >>> 32));
                v.add((int) s.topRegions[k]);
                v.add(Float.floatToRawIntBits(s.topCounts[k]));
            }
            float[] genome = s.representative.encode();
            v.add(genome.length);
            for (float f : genome) v.add(Float.floatToRawIntBits(f));
            for (int h : s.history.save()) v.add(h);
            // (layout 2) after the history
            v.add((int) (s.confirmedAt >>> 32));
            v.add((int) s.confirmedAt);
            v.add(Float.floatToRawIntBits(s.divergence));
            out.add(v.stream().mapToInt(Integer::intValue).toArray());
        }
        for (SeriesRing k : kinds) out.add(k.save());
        out.add(causes.save());
        int[] ext = new int[extinctions.size() * 3 + CAUSES.length * 2];
        int o = 0;
        for (long t : causeTotals) {
            ext[o++] = (int) (t >>> 32);
            ext[o++] = (int) t;
        }
        for (long[] e : extinctions) {
            ext[o++] = (int) (e[0] >>> 32);
            ext[o++] = (int) e[0];
            ext[o++] = (int) e[1];
        }
        out.add(ext);
        for (Variety var : varieties.values()) {
            List<Integer> v = new ArrayList<>(List.of(var.id, var.species, var.profile, (int) (var.firstSeen >>> 32), (int) var.firstSeen, var.living,
                    Float.floatToRawIntBits((float) var.abstractCount), var.peak, var.censuses, Float.floatToRawIntBits(var.generations),
                    (int) (var.totalBirths >>> 32), (int) var.totalBirths, Float.floatToRawIntBits(var.distance)));
            float[] genome = var.representative.encode();
            v.add(genome.length);
            for (float f : genome) v.add(Float.floatToRawIntBits(f));
            for (int h : var.history.save()) v.add(h);
            out.add(v.stream().mapToInt(Integer::intValue).toArray());
        }
        return out;
    }

    private static long readLong(int[] v, int at) {
        return (long) v[at] << 32 | v[at + 1] & 0xFFFFFFFFL;
    }

    /** Reads {@link #save}; {@code genomes}: the saved genomes by index (as loaded). Malformed parts are skipped. */
    public void load(List<int[]> in, Genome[] genomes, Genome.Limits limits, Innovations innovations) {
        if (in == null || in.isEmpty() || in.getFirst().length < 6 || in.getFirst()[0] < 1 || in.getFirst()[0] > SAVE_VERSION) return;
        int[] head = in.getFirst();
        int version = head[0];
        // layout 1 (before incipient varieties): its species are checked against the criteria at the first census
        migrate = version < 2;
        if (version >= 2 && head.length >= 13) {
            nextVariety = head[7];
            promoted = head[9];
            absorbed = head[10];
            lost = head[11];
            merged = head[12];
        }
        int stride = version >= 2 ? 8 : 6;
        nextSpecies = head[1];
        nextGenome = head[2];
        censuses = head[3];
        int count = head[4];
        if (in.size() < 2 + count) return;
        int[] recs = in.get(1);
        for (int k = 0; k + stride - 1 < recs.length; k += stride) {
            int gi = recs[k];
            if (gi < 0 || gi >= genomes.length || genomes[gi] == null) continue;
            Record r = new Record(recs[k + 1], recs[k + 2], recs[k + 3]);
            r.species = recs[k + 4];
            r.confirmed = recs[k + 5] != 0;
            if (stride >= 8) {
                r.variety = recs[k + 6];
                float f = Float.intBitsToFloat(recs[k + 7]);
                if (f >= 0 && f < 1) genomes[gi].hybridFertility = f;
            }
            r.seen = censuses;
            records.put(genomes[gi], r);
        }
        for (int n = 0; n < count; n++) {
            int[] v = in.get(2 + n);
            try {
                int o = 0;
                int id = v[o++], parent = v[o++], depth = v[o++], genus = v[o++], genusDepth = v[o++], profile = v[o++];
                long first = readLong(v, o), last = readLong(v, o + 2), extinct = readLong(v, o + 4), births = readLong(v, o + 6), deaths = readLong(v, o + 8);
                o += 10;
                int living = v[o++];
                float abs = Float.intBitsToFloat(v[o++]);
                int peak = v[o++], gen = v[o++];
                float meanSize = Float.intBitsToFloat(v[o++]);
                int mtLength = v[o++];
                float[] mt = mtLength == 0 ? null : new float[Genome.Trait.values().length];
                for (int k = 0; k < mtLength; k++, o++) if (mt != null && k < mt.length) mt[k] = Float.intBitsToFloat(v[o]);
                int regions = v[o++];
                long[] top = new long[regions];
                float[] topCounts = new float[regions];
                for (int k = 0; k < regions; k++) {
                    top[k] = readLong(v, o);
                    topCounts[k] = Float.intBitsToFloat(v[o + 2]);
                    o += 3;
                }
                int gl = v[o++];
                float[] enc = new float[gl];
                for (int k = 0; k < gl; k++) enc[k] = Float.intBitsToFloat(v[o++]);
                Genome rep = Genome.decode(enc, limits, innovations);
                Species s = new Species(id, parent, depth, genus, genusDepth, profile, first, rep);
                s.lastSeen = last;
                s.extinct = extinct;
                s.totalBirths = births;
                s.totalDeaths = deaths;
                s.living = living;
                s.abstractCount = abs;
                s.peak = peak;
                s.genomes = gen;
                s.meanSize = meanSize;
                s.meanTraits = mt;
                s.topRegions = top;
                s.topCounts = topCounts;
                SeriesRing h = SeriesRing.load(v, o, HISTORY, COLUMNS, COLUMNS);
                for (int k = 0; k < h.size(); k++) {
                    float[] row = new float[COLUMNS];
                    for (int c = 0; c < COLUMNS; c++) row[c] = h.value(k, c);
                    s.history.add(h.time(k), row);
                }
                o += SeriesRing.savedLength(v, o, COLUMNS);
                if (version >= 2 && o + 2 < v.length) {
                    s.confirmedAt = readLong(v, o);
                    s.divergence = Float.intBitsToFloat(v[o + 2]);
                }
                species.put(id, s);
            } catch (RuntimeException e) {
                // a malformed species: skipped
            }
        }
        int at = 2 + count;
        // (the kind histories saved: 5 before the kinds of life, 3 December 2026; the header says how many since)
        int savedKinds = head.length > 6 ? head[6] : Census.PROFILE_KINDS;
        for (int k = 0; k < savedKinds && at < in.size(); k++, at++) {
            if (k < kinds.length) kinds[k] = SeriesRing.load(in.get(at), 0, KIND_HISTORY, COLUMNS, COLUMNS);
        }
        if (at < in.size()) causes = SeriesRing.load(in.get(at++), 0, KIND_HISTORY, CAUSES.length, CAUSES.length);
        if (at < in.size()) {
            int[] ext = in.get(at);
            int o = 0;
            for (int k = 0; k < CAUSES.length && o + 1 < ext.length; k++, o += 2) causeTotals[k] = readLong(ext, o);
            for (; o + 2 < ext.length; o += 3) extinctions.add(new long[]{readLong(ext, o), ext[o + 2]});
            at++;
        }
        int savedVarieties = version >= 2 && head.length > 8 ? head[8] : 0;
        for (int n = 0; n < savedVarieties && at < in.size(); n++, at++) {
            int[] v = in.get(at);
            try {
                long first = readLong(v, 3);
                Variety var = new Variety(v[0], v[1], v[2], first, null);
                var.living = v[5];
                var.abstractCount = Float.intBitsToFloat(v[6]);
                var.peak = v[7];
                var.censuses = v[8];
                var.generations = Float.intBitsToFloat(v[9]);
                var.totalBirths = readLong(v, 10);
                var.distance = Float.intBitsToFloat(v[12]);
                int o = 13, gl = v[o++];
                float[] enc = new float[gl];
                for (int k = 0; k < gl; k++) enc[k] = Float.intBitsToFloat(v[o++]);
                var.representative = Genome.decode(enc, limits, innovations);
                SeriesRing h = SeriesRing.load(v, o, HISTORY, 3, 3);
                for (int k = 0; k < h.size(); k++) var.history.add(h.time(k), h.value(k, 0), h.value(k, 1), h.value(k, 2));
                if (var.representative != null && species.containsKey(var.species)) varieties.put(var.id, var);
            } catch (RuntimeException e) {
                // a malformed variety: skipped (its members rejoin their species)
            }
        }
        // confirmed records whose species was not saved: classified again
        for (Record r : records.values()) {
            if (r.confirmed && !species.containsKey(r.species)) r.confirmed = false;
            if (r.variety != 0 && !varieties.containsKey(r.variety)) r.variety = 0;
        }
    }
}
