package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

/** Incipient varieties, the species line and hybrid fertility (3 December 2026). */
class SpeciationTest {
    static final float THRESHOLD = 4;
    static final Genome.Limits LIMITS = new Genome.Limits(24, 64, 0.05, 0.05, 8);

    private static RandomGenerator random(long seed) {
        return RandomGeneratorFactory.of("L64X128MixRandom").create(seed);
    }

    /** A line of births from {@code from}, unseen by any census, until it is {@code times} the threshold away. */
    private static Genome drift(SpeciesBook book, Genome from, float times, long seed) {
        Innovations inn = new Innovations();
        RandomGenerator r = random(seed);
        Genome g = from;
        for (int k = 0; k < 2000 && Genome.distance(g, from) < THRESHOLD * times; k++) {
            Genome c = g;
            for (int j = 0; j < 20 && c == g; j++) c = g.mutate(r, LIMITS, inn);
            book.born(g, c, true);
            g = c;
        }
        assertTrue(Genome.distance(g, from) >= THRESHOLD * times, "drifted far enough");
        return g;
    }

    private static SpeciesBookTest.Living founders(Genome g, int n) {
        SpeciesBookTest.Living l = new SpeciesBookTest.Living();
        for (int k = 0; k < n; k++) l.add(g, k, 0);
        return l;
    }

    @Test
    void aSingleDistantMutantIsNotASpecies() {
        Genome founder = Genome.founder(0.4, "paddler");
        SpeciesBook book = new SpeciesBook();
        book.criteria(SpeciesBook.Criteria.DEFAULT);
        SpeciesBookTest.Living l = founders(founder, 30);
        book.update(l, null, THRESHOLD, 200);
        int parent = book.speciesOf(founder);
        Genome mutant = drift(book, founder, 1.5f, 3);
        l.add(mutant, 1, 1);
        // it lives on alone for many censuses, never breeding: an incipient variety, never a species
        for (int c = 2; c < 20; c++) {
            book.update(l, null, THRESHOLD, c * 200L);
            assertEquals(parent, book.speciesOf(mutant), "counted in its parent species");
            assertEquals(1, book.living().size(), "one species");
            assertEquals(1, book.diversity()[0], "richness counts species only");
        }
        int v = book.varietyOf(mutant);
        assertTrue(v > 0, "an incipient variety");
        assertEquals(31, book.get(parent).living(), "its members count in the parent species");
        assertEquals(1, book.variety(v).living());
        assertTrue(book.variety(v).distance() >= THRESHOLD);
        assertFalse(book.ready(book.variety(v), THRESHOLD), "too few and no generations");
        // it dies: never counted
        l.genomes.removeLast();
        l.at.removeLast();
        book.update(l, null, THRESHOLD, 4200);
        assertNull(book.variety(v));
        assertEquals(1, book.all().size(), "no species ever made of it");
        assertEquals(1, book.speciationStats()[2], "one variety died out uncounted");
    }

    @Test
    void persistentDivergenceBeyondTheLineBecomesASpecies() {
        Genome founder = Genome.founder(0.4, "paddler");
        SpeciesBook book = new SpeciesBook();
        book.criteria(SpeciesBook.Criteria.DEFAULT); // 3 generations, 5 members, 3 censuses
        SpeciesBookTest.Living l = founders(founder, 30);
        book.update(l, null, THRESHOLD, 200);
        int parent = book.speciesOf(founder);
        Genome mutant = drift(book, founder, 1.5f, 5);
        l.add(mutant, 1, 1);
        book.update(l, null, THRESHOLD, 400);
        int v = book.varietyOf(mutant);
        assertTrue(v > 0);
        // it breeds: 8 living, 8 births a census (a generation each census)
        int daughter = 0;
        for (int c = 3; c < 12 && daughter == 0; c++) {
            while (l.count() < 38) l.add(mutant, 2, 2);
            for (int b = 0; b < 8; b++) book.born(mutant, mutant, true);
            book.update(l, null, THRESHOLD, c * 200L);
            if (book.speciesOf(mutant) != parent) daughter = book.speciesOf(mutant);
        }
        assertNotEquals(0, daughter, "a lasting group beyond the line becomes a species");
        SpeciesBook.Species s = book.get(daughter);
        assertEquals(parent, s.parent());
        assertEquals(400, s.firstSeen(), "it began when the variety did");
        assertTrue(s.confirmedAt() > s.firstSeen(), "confirmed later");
        assertTrue(s.divergence() >= THRESHOLD);
        assertTrue(s.history().size() >= 3, "the variety's history came with it: " + s.history().size());
        assertEquals(0, book.varietyOf(mutant));
        assertEquals(2, book.living().size());
        assertEquals(1, book.speciationStats()[0]);
        assertEquals(30, book.get(parent).living(), "no longer counted in the parent");
    }

    @Test
    void aVarietyDriftingBackIsAbsorbed() {
        Genome founder = Genome.founder(0.4, "paddler");
        SpeciesBook book = new SpeciesBook();
        SpeciesBookTest.Living l = founders(founder, 3);
        book.update(l, null, THRESHOLD, 200);
        Genome mutant = drift(book, founder, 1.2f, 9);
        SpeciesBookTest.Living both = new SpeciesBookTest.Living();
        for (int k = 0; k < 10; k++) both.add(mutant, k, 0);
        both.add(founder, 0, 0);
        book.update(both, null, THRESHOLD, 400);
        assertTrue(book.varietyOf(mutant) > 0);
        // the main body dies: the species now consists of the variety, follows it, and absorbs it
        SpeciesBookTest.Living only = new SpeciesBookTest.Living();
        for (int k = 0; k < 10; k++) only.add(mutant, k, 0);
        book.update(only, null, THRESHOLD, 600);
        book.update(only, null, THRESHOLD, 800);
        assertEquals(0, book.varietyOf(mutant));
        assertEquals(1, book.all().size(), "still one species (a chronospecies), no split");
        assertEquals(1, book.speciationStats()[1], "absorbed");
    }

    @Test
    void hybridsLoseFertilityThenViabilityWithDistance() {
        assertEquals(1, Hybrids.fertility(0, 4), 1e-6);
        assertTrue(Hybrids.fertility(2, 4) > 0.9f, "close relatives breed freely");
        assertTrue(Hybrids.fertility(3.6f, 4) < 0.4f, "near the line hybrids are mostly sterile");
        assertEquals(0, Hybrids.fertility(4, 4));
        assertEquals(0, Hybrids.viability(4, 4));
        float last = 1;
        for (float d = 0; d < 4; d += 0.1f) {
            float f = Hybrids.fertility(d, 4);
            assertTrue(f <= last + 1e-6, "falls with distance");
            assertTrue(Hybrids.viability(d, 4) >= f, "sterility comes before inviability");
            last = f;
        }
        // in the water: eggs and sperm of parents near the line mostly fail, and the hybrids that live are less fertile
        Innovations inn = new Innovations();
        Genome mother = Genome.founder(0.2, "blob", true), father = mother;
        RandomGenerator r = random(4);
        while (Genome.distance(mother, father) < 1) father = father.mutate(r, Genome.Limits.DEFAULT, inn);
        float d = Genome.distance(mother, father);
        Population.Rules near = new Population.Rules(4, 100000, Genome.Limits.DEFAULT, Population.Control.HARD, 24, 2, 20000, d / 0.95f),
                far = new Population.Rules(4, 100000, Genome.Limits.DEFAULT, Population.Control.HARD, 24, 2, 20000, d * 4);
        int[] closeResult = cross(mother, father, far, 400), distantResult = cross(mother, father, near, 400);
        assertTrue(closeResult[0] > 380, "a quarter of the line apart, nearly all zygotes live: " + closeResult[0]);
        assertTrue(distantResult[0] < 300 && distantResult[0] > 50, "near the line, many die: " + distantResult[0]);
        assertEquals(Hybrids.fertility(d, d / 0.95f), distantResult[1] / 1000f, 0.002f, "the hybrids' fertility");
    }

    /** {zygotes that lived, their fertility × 1000} of {@code n} egg-sperm meetings. */
    private static int[] cross(Genome mother, Genome father, Population.Rules rules, int n) {
        OrganismsTest.Tank tank = new OrganismsTest.Tank(64, 0);
        Population p = new Population(3);
        p.tick(tank, rules);
        Gametes gametes = new Gametes();
        RandomGenerator r = random(7);
        for (int k = 0; k < n; k++) {
            double x = 2.5 + k % 50, z = 2.5 + k / 50;
            gametes.add(Gametes.EGG, x, 30.5, z, 0.02f, 400, mother, 1, r);
            gametes.add(Gametes.SPERM, x, 30.5, z, 0.002f, 400, father, 2, r);
        }
        gametes.tick(tank, 1, r, rules.compatibility(), p);
        int fertility = p.count() == 0 ? 0 : Math.round(p.genome(0).hybridFertility() * 1000);
        // an asexual descendant keeps it
        if (p.count() > 0) {
            Genome g = p.genome(0), c = g;
            for (int k = 0; k < 50 && c == g; k++) c = g.mutate(r, Genome.Limits.DEFAULT, new Innovations());
            assertEquals(g.hybridFertility(), c.hybridFertility());
        }
        return new int[]{p.count(), fertility};
    }

    /** An old save (layout 1): tiny or close species merge back into their parents; the rest keep their IDs. */
    @Test
    void oldSavesMigrate() {
        Genome founder = Genome.founder(0.6, "worm");
        SpeciesBook old = new SpeciesBook();
        old.criteria(SpeciesBook.Criteria.IMMEDIATE); // the old one-census rule
        SpeciesBookTest.Living l = founders(founder, 20);
        old.update(l, null, THRESHOLD, 200);
        int root = old.speciesOf(founder);
        Genome big = drift(old, founder, 1.5f, 11), tiny = drift(old, founder, 1.5f, 12);
        while (Genome.distance(big, tiny) < THRESHOLD) tiny = drift(old, tiny, 0.3f, 13);
        for (int k = 0; k < 12; k++) l.add(big, 3, 3);
        l.add(tiny, 5, 5);
        old.update(l, null, THRESHOLD, 400);
        old.update(l, null, THRESHOLD, 600);
        int sBig = old.speciesOf(big), sTiny = old.speciesOf(tiny);
        assertTrue(sBig != root && sTiny != root && sBig != sTiny, "the old rule split both off");
        assertEquals(3, old.living().size());
        Map<Genome, Integer> index = new IdentityHashMap<>();
        index.put(founder, 0);
        index.put(big, 1);
        index.put(tiny, 2);
        List<int[]> v1 = toLayoutOne(old.save(index));
        Innovations inn = new Innovations();
        Genome[] loaded = {Genome.decode(founder.encode(), Genome.Limits.DEFAULT, inn), Genome.decode(big.encode(), Genome.Limits.DEFAULT, inn), Genome.decode(tiny.encode(), Genome.Limits.DEFAULT, inn)};
        SpeciesBook book = new SpeciesBook();
        book.criteria(SpeciesBook.Criteria.DEFAULT);
        book.load(v1, loaded, Genome.Limits.DEFAULT, inn);
        SpeciesBookTest.Living after = new SpeciesBookTest.Living();
        for (int k = 0; k < 20; k++) after.add(loaded[0], k, 0);
        for (int k = 0; k < 12; k++) after.add(loaded[1], 3, 3);
        after.add(loaded[2], 5, 5);
        book.update(after, null, THRESHOLD, 800);
        assertEquals(root, book.speciesOf(loaded[0]));
        assertEquals(sBig, book.speciesOf(loaded[1]), "a species that met the criteria keeps its ID");
        assertEquals(root, book.speciesOf(loaded[2]), "the tiny one merged back into its parent");
        assertNull(book.get(sTiny));
        assertEquals(2, book.living().size());
        assertEquals(1, book.speciationStats()[3]);
        assertEquals(21, book.get(root).living());
        // and it saves in the new layout and loads again
        Map<Genome, Integer> index2 = new IdentityHashMap<>();
        for (int k = 0; k < 3; k++) index2.put(loaded[k], k);
        loaded[1].hybridFertility = 0.5f;
        SpeciesBook again = new SpeciesBook();
        Genome[] reloaded = {Genome.decode(founder.encode(), Genome.Limits.DEFAULT, inn), Genome.decode(big.encode(), Genome.Limits.DEFAULT, inn), Genome.decode(tiny.encode(), Genome.Limits.DEFAULT, inn)};
        again.load(book.save(index2), reloaded, Genome.Limits.DEFAULT, inn);
        assertEquals(sBig, again.speciesOf(reloaded[1]));
        assertEquals(0.5f, reloaded[1].hybridFertility(), "hybrid fertility saved with the genome records");
        assertEquals(book.get(sBig).divergence(), again.get(sBig).divergence(), 1e-6);
    }

    /** A layout-2 save rewritten as layout 1 (the old format: 6 ints per record, no species tail, no varieties). */
    static List<int[]> toLayoutOne(List<int[]> v2) {
        List<int[]> out = new ArrayList<>();
        int[] head = v2.getFirst();
        int species = head[4], kinds = head[6];
        out.add(new int[]{1, head[1], head[2], head[3], species, head[5], kinds});
        int[] recs = v2.get(1);
        int[] r1 = new int[recs.length / 8 * 6];
        for (int k = 0, o = 0; k + 7 < recs.length; k += 8) for (int j = 0; j < 6; j++) r1[o++] = recs[k + j];
        out.add(r1);
        for (int n = 0; n < species; n++) {
            int[] s = v2.get(2 + n);
            out.add(java.util.Arrays.copyOf(s, s.length - 3));
        }
        for (int k = 2 + species; k < 2 + species + kinds + 2; k++) out.add(v2.get(k));
        return out;
    }
}
