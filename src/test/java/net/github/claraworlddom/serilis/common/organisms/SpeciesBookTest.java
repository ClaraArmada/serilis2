package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

class SpeciesBookTest {
    static final float THRESHOLD = 4;
    static final Genome.Limits LIMITS = new Genome.Limits(24, 64, 0.05, 0.05, 8);

    private static RandomGenerator random(long seed) {
        return RandomGeneratorFactory.of("L64X128MixRandom").create(seed);
    }

    /** Living organisms as plain lists. */
    static final class Living implements SpeciesBook.Members {
        final List<Genome> genomes = new ArrayList<>();
        final List<double[]> at = new ArrayList<>();

        void add(Genome g, double x, double z) {
            genomes.add(g);
            at.add(new double[]{x, z});
        }

        public int count() { return genomes.size(); }

        public boolean alive(int i) { return true; }

        public Genome genome(int i) { return genomes.get(i); }

        public double x(int i) { return at.get(i)[0]; }

        public double z(int i) { return at.get(i)[1]; }

        public float size(int i) { return 0.2f; }
    }

    /** A child genome from a parent, recorded as a birth (mutated until it differs). */
    private static Genome child(SpeciesBook book, Genome parent, RandomGenerator r, Innovations inn) {
        Genome c = parent;
        for (int k = 0; k < 20 && c == parent; k++) c = parent.mutate(r, LIMITS, inn);
        book.born(parent, c, true);
        return c;
    }

    /** A child differing a little in one trait (a small mutation), recorded as a birth. */
    private static Genome nudge(SpeciesBook book, Genome parent, RandomGenerator r) {
        Genome.Trait t = Genome.Trait.values()[r.nextInt(Genome.Trait.values().length)];
        double v = parent.trait(t) + (t.max - t.min) * 0.05 * (r.nextBoolean() ? 1 : -1);
        Genome c = parent.withTrait(t, Math.clamp(v, t.min, t.max));
        book.born(parent, c, true);
        return c;
    }

    @Test
    void speciesKeepTheirIdsAndMutantsJoinTheirParents() {
        Innovations inn = new Innovations();
        RandomGenerator r = random(1);
        Genome a = Genome.founder(0.2, "worm"), b = Genome.founder(0.7, "blob").withProfile(new CellProfile(CellProfile.Trophic.PHOTOTROPH,
                CellProfile.Wall.RIGID, CellProfile.Growth.MODULAR));
        SpeciesBook book = new SpeciesBook();
        Living l = new Living();
        for (int k = 0; k < 20; k++) {
            l.add(a, k, 0);
            l.add(b, 200 + k, 0);
        }
        book.update(l, null, THRESHOLD, 200);
        int sa = book.speciesOf(a), sb = book.speciesOf(b);
        assertTrue(sa > 0 && sb > 0 && sa != sb, "two unrelated lineages, two species");
        // mutants of each join their parent's species; the IDs stay over many censuses
        for (int census = 2; census < 12; census++) {
            Genome ca = nudge(book, a, r), cb = nudge(book, b, r);
            assertEquals(sa, book.speciesOf(ca), "provisionally the parent's");
            l.add(ca, 5, 5);
            l.add(cb, 205, 5);
            book.update(l, null, THRESHOLD, census * 200L);
            assertEquals(sa, book.speciesOf(a));
            assertEquals(sb, book.speciesOf(b));
            assertEquals(sa, book.speciesOf(ca), "distance " + Genome.distance(ca, a) + " to rep " + Genome.distance(ca, book.get(sa).representative()));
            assertEquals(sb, book.speciesOf(cb));
        }
        assertEquals(2, book.living().size());
        SpeciesBook.Species s = book.get(sa);
        assertEquals(0, s.parent());
        assertEquals("plant-like", book.get(sb).kind());
        assertTrue(s.living() >= 20 && s.genomes() >= 2 && s.meanTraits() != null);
        assertEquals(1, s.topRegions().length, "all in one region");
        assertEquals(11, s.history().size());
        assertEquals(10, s.totalBirths(), "a birth a census, counted to the species");
    }

    @Test
    void aLineageDriftingPastTheThresholdSplitsOffAsADaughterSpecies() {
        Innovations inn = new Innovations();
        RandomGenerator r = random(7);
        Genome founder = Genome.founder(0.4, "paddler");
        SpeciesBook book = new SpeciesBook();
        book.criteria(SpeciesBook.Criteria.IMMEDIATE); // a species at the census after it is seen (SpeciationTest has the criteria)
        Living l = new Living();
        for (int k = 0; k < 30; k++) l.add(founder, k, k);
        book.update(l, null, THRESHOLD, 200);
        int parent = book.speciesOf(founder);
        // a long line of births, unseen by any census in between
        Genome g = nudge(book, founder, r);
        for (int k = 0; k < 400 && Genome.distance(g, founder) < THRESHOLD * 1.5f; k++) g = child(book, g, r, inn);
        assertTrue(Genome.distance(g, founder) >= THRESHOLD, "the line drifted past the threshold");
        assertEquals(parent, book.speciesOf(g), "provisionally its ancestor's species");
        int[] lineage = book.lineage(g);
        assertTrue(lineage[2] >= 2, "its generation counts the mutations from the founder: " + lineage[2]);
        l.add(g, 1, 1);
        book.update(l, null, THRESHOLD, 400);
        assertEquals(parent, book.speciesOf(g), "an incipient variety first");
        assertTrue(book.varietyOf(g) > 0);
        book.update(l, null, THRESHOLD, 600);
        int daughter = book.speciesOf(g);
        assertNotEquals(parent, daughter, "split");
        assertEquals(parent, book.speciesOf(founder), "the parent species keeps its ID");
        assertEquals(parent, book.get(daughter).parent(), "the parent species recorded");
        assertEquals(1, book.get(daughter).depth());
        assertEquals(book.get(parent).genus(), book.get(daughter).genus(), "same genus a few splits down");
        assertTrue(book.get(daughter).name().startsWith(book.get(parent).name().split(" ")[0] + " "), "named in its parent's genus");
        assertEquals(List.of(book.get(daughter)), book.children(parent));
    }

    @Test
    void extinctLeavesArePrunedButTheBackboneIsKept() {
        Innovations inn = new Innovations();
        RandomGenerator r = random(3);
        Genome founder = Genome.founder(0.1, "worm");
        SpeciesBook book = new SpeciesBook();
        book.criteria(SpeciesBook.Criteria.IMMEDIATE);
        Living l = new Living();
        l.add(founder, 0, 0);
        book.update(l, null, THRESHOLD, 200);
        int root = book.speciesOf(founder);
        // two daughters: one line will die out, the other lives on
        Genome alive = founder, doomed = founder;
        for (int k = 0; k < 400 && Genome.distance(alive, founder) < THRESHOLD * 1.5f; k++) alive = child(book, alive, r, inn);
        for (int k = 0; k < 400 && (Genome.distance(doomed, founder) < THRESHOLD * 1.5f || Genome.distance(doomed, alive) < THRESHOLD * 1.5f); k++) {
            doomed = child(book, doomed, r, inn);
        }
        l.add(alive, 1, 1);
        l.add(doomed, 2, 2);
        book.update(l, null, THRESHOLD, 400);
        book.update(l, null, THRESHOLD, 500); // (incipient varieties at the first census, species at the next)
        int a = book.speciesOf(alive), d = book.speciesOf(doomed);
        assertEquals(3, book.all().size());
        assertEquals(root, book.get(a).parent());
        assertEquals(root, book.get(d).parent());
        // the root and the doomed line die out
        Living later = new Living();
        later.add(alive, 1, 1);
        book.update(later, null, THRESHOLD, 600);
        assertFalse(book.get(root).alive());
        assertEquals(600, book.get(d).extinct());
        assertEquals(1, book.extinctions().stream().filter(e -> e[1] == d).count());
        // long after: the extinct leaf goes, the extinct root (an ancestor of the living) stays
        book.update(later, null, THRESHOLD, 600 + SpeciesBook.EXTINCT_KEEP + 200);
        assertNull(book.get(d), "extinct leaf pruned");
        assertNotNull(book.get(root), "backbone kept");
        assertNotNull(book.get(a));
        // and once the last of the line dies, the whole tree goes in time
        book.update(new Living(), null, THRESHOLD, 100_000);
        book.update(new Living(), null, THRESHOLD, 100_000 + SpeciesBook.EXTINCT_KEEP + 200);
        assertNull(book.get(a));
        assertNull(book.get(root));
    }

    @Test
    void namesAreDeterministicAndPronounceable() {
        assertEquals(SpeciesBook.name(3, 17), SpeciesBook.name(3, 17));
        Set<String> names = new HashSet<>();
        for (int id = 1; id <= 500; id++) {
            String n = SpeciesBook.name(id, id);
            assertTrue(n.matches("[A-Z][a-z]+ [a-z]+"), n);
            names.add(n);
        }
        assertTrue(names.size() >= 495, "few clashes: " + names.size());
        assertEquals(SpeciesBook.name(3, 17).split(" ")[0], SpeciesBook.name(3, 99).split(" ")[0], "the genus comes from the genus id");
    }

    @Test
    void historyRingsKeepTheLatestSamplesInOrder() {
        SeriesRing ring = new SeriesRing(4, 2);
        for (int k = 1; k <= 6; k++) ring.add(k * 10L, k, -k);
        assertEquals(4, ring.size());
        assertEquals(30, ring.time(0));
        assertEquals(60, ring.time(3));
        assertArrayEquals(new float[]{3, 4, 5, 6}, ring.column(0));
        assertArrayEquals(new float[]{-3, -4, -5, -6}, ring.column(1));
        SeriesRing copy = SeriesRing.load(ring.save(), 0, 4, 2, 2);
        assertArrayEquals(ring.column(0), copy.column(0));
        assertEquals(60, copy.time(3));
        // into a smaller ring: the latest kept
        SeriesRing small = SeriesRing.load(ring.save(), 0, 2, 2, 2);
        assertArrayEquals(new float[]{5, 6}, small.column(0));
        assertEquals("▁▃▅█", SeriesRing.sparkline(new float[]{1, 3, 5, 8}, 10).replace('▂', '▁').replace('▄', '▃').replace('▆', '▅'));
        assertEquals(" █", SeriesRing.sparkline(new float[]{0, 2}, 10));
        assertEquals(3, SeriesRing.sparkline(new float[]{1, 2, 3, 4, 5}, 3).length());
    }

    @Test
    void theBookSavesAndLoads() {
        Innovations inn = new Innovations();
        RandomGenerator r = random(5);
        Genome founder = Genome.founder(0.6, "worm");
        SpeciesBook book = new SpeciesBook();
        Living l = new Living();
        for (int k = 0; k < 10; k++) l.add(founder, k, 0);
        Genome c = child(book, founder, r, inn);
        l.add(c, 70, 0);
        book.update(l, null, THRESHOLD, 200);
        book.died(founder, SpeciesBook.CANCER);
        book.update(l, null, THRESHOLD, 400);
        Map<Genome, Integer> index = new IdentityHashMap<>();
        index.put(founder, 0);
        index.put(c, 1);
        List<int[]> saved = book.save(index);
        // genomes come back as new objects after a load
        Genome[] loaded = {Genome.decode(founder.encode(), Genome.Limits.DEFAULT, inn), Genome.decode(c.encode(), Genome.Limits.DEFAULT, inn)};
        SpeciesBook copy = new SpeciesBook();
        copy.load(saved, loaded, Genome.Limits.DEFAULT, inn);
        int s = book.speciesOf(founder);
        assertEquals(s, copy.speciesOf(loaded[0]));
        assertEquals(s, copy.speciesOf(loaded[1]));
        assertArrayEquals(book.lineage(c), copy.lineage(loaded[1]));
        SpeciesBook.Species a = book.get(s), b = copy.get(s);
        assertEquals(a.name(), b.name());
        assertEquals(a.firstSeen(), b.firstSeen());
        assertEquals(a.history().size(), b.history().size());
        assertEquals(a.totalDeaths(), b.totalDeaths());
        assertArrayEquals(a.topRegions(), b.topRegions());
        assertEquals(1, copy.causeTotals()[SpeciesBook.CANCER]);
        assertEquals(book.kindHistory(0).size(), copy.kindHistory(0).size());
        // the next census keeps the species
        Living after = new Living();
        for (int k = 0; k < 10; k++) after.add(loaded[0], k, 0);
        after.add(loaded[1], 70, 0);
        copy.update(after, null, THRESHOLD, 600);
        assertEquals(s, copy.speciesOf(loaded[0]));
        assertEquals(1, copy.living().size());
        // an old save (nothing) loads as an empty book
        SpeciesBook empty = new SpeciesBook();
        empty.load(List.of(), loaded, Genome.Limits.DEFAULT, inn);
        assertTrue(empty.all().isEmpty());
    }

    @Test
    void coverageEncodesAndDecodes() {
        Genome a = Genome.founder(0.2, "worm"), b = Genome.founder(0.7, "blob").withProfile(new CellProfile(CellProfile.Trophic.OSMOTROPH,
                CellProfile.Wall.FLEXIBLE, CellProfile.Growth.DETERMINATE));
        SpeciesBook book = new SpeciesBook();
        Living l = new Living();
        for (int k = 0; k < 6; k++) l.add(a, 3 + k * 0.1, 3);
        for (int k = 0; k < 2; k++) l.add(b, 4, 4);
        for (int k = 0; k < 5; k++) l.add(b, 40, 20);
        book.update(l, null, THRESHOLD, 200);
        // abstract counts: a region model with one region holding a species
        RegionModel regions = new RegionModel(1, new Innovations());
        float[] zero = new float[4];
        RegionModel.Region region = regions.put(1, 0, new RegionModel.Environment(10, 4096, 40960, 0.5, 1, Double.NaN, zero, zero));
        RegionModel.Species rs = regions.newSpecies(a, 0.2f, 0);
        region.counts().put(rs.id(), 64.0);
        book.update(l, regions, THRESHOLD, 400);
        assertEquals(book.speciesOf(a), book.regionalSpecies(rs.id()), "the regional species folded into the detailed one");
        assertEquals(64, book.get(book.speciesOf(a)).abstractCount(), 1e-6);
        Coverage c = Coverage.build(l, book, regions, 0, 0, 16, 8, 2, List.of(new Coverage.Station(10, 60, 12, 32, true)));
        Coverage d = Coverage.decode(c.encode());
        assertNotNull(d);
        assertEquals(c.cells(), d.cells());
        assertEquals(c.legend(), d.legend());
        assertEquals(c.stations(), d.stations());
        Coverage.Cell first = d.at(3.5, 3.5);
        assertEquals(8, first.count(), 1e-6);
        assertEquals(book.speciesOf(a), first.species(), "6 of one, 2 of the other");
        assertEquals(2, first.richness());
        assertEquals(0, first.kind(), "animal-like");
        Coverage.Cell other = d.at(40, 20);
        assertEquals(2, other.kind(), "fungus-like");
        // region (1, 0) spans x 64..127, z 0..63: 4 x 4 cells of 16 blocks, the grid sees 4 x 2 of them, 4 organisms each
        assertEquals(4, d.at(70, 5).count(), 1e-4);
        assertEquals(4, d.at(127, 31).count(), 1e-4);
        assertNull(d.at(-1, 0));
        assertNull(Coverage.decode(new byte[]{1, 2, 3}));
        // only stations
        Coverage none = Coverage.decode(Coverage.build(l, book, regions, 0, 0, 16, 0, 0, List.of()).encode());
        assertTrue(none.cells().isEmpty());
    }

    /** The census cost with 5,000 organisms of ~2,500 distinct genomes in several lineages (printed). */
    @Test
    void censusCostWithFiveThousandOrganisms() {
        Innovations inn = new Innovations();
        RandomGenerator r = random(11);
        SpeciesBook book = new SpeciesBook();
        Living l = new Living();
        String[] plans = {"worm", "blob", "paddler", "radial"};
        List<Genome> pool = new ArrayList<>();
        for (int f = 0; f < 8; f++) pool.add(Genome.founder(f / 8.0, plans[f % plans.length]));
        for (int k = 0; k < 2500; k++) pool.add(child(book, pool.get(r.nextInt(pool.size())), r, inn));
        for (int i = 0; i < 5000; i++) l.add(pool.get(r.nextInt(pool.size())), r.nextDouble() * 1000, r.nextDouble() * 1000);
        long t0 = System.nanoTime();
        book.update(l, null, THRESHOLD, 200);
        double first = (System.nanoTime() - t0) / 1e6;
        // incremental censuses: a hundred new genomes each, some old ones replaced
        double sum = 0;
        int censuses = 10;
        for (int c = 0; c < censuses; c++) {
            for (int k = 0; k < 100; k++) {
                Genome g = child(book, l.genomes.get(r.nextInt(l.count())), r, inn);
                int at = r.nextInt(l.count());
                l.genomes.set(at, g);
            }
            long t = System.nanoTime();
            book.update(l, null, THRESHOLD, 400 + c * 200L);
            sum += (System.nanoTime() - t) / 1e6;
        }
        Set<Genome> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        seen.addAll(l.genomes);
        System.out.printf(java.util.Locale.ROOT, "census of 5000 organisms, %d genomes, %d species: first %.1f ms, then %.2f ms per census (%d records)%n",
                seen.size(), book.living().size(), first, sum / censuses, book.records());
        assertTrue(book.living().size() >= 1);
        assertTrue(sum / censuses < 200, "incremental census too slow: " + sum / censuses + " ms");
    }
}
