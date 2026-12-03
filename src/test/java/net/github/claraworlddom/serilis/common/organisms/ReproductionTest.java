package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

class ReproductionTest {
    private static RandomGenerator random(long seed) {
        return RandomGeneratorFactory.of("L64X128MixRandom").create(seed);
    }

    /** A lineage: a founder mutated {@code generations} times with a shared registry. */
    private static Genome lineage(Genome start, int generations, long seed, Innovations innovations) {
        RandomGenerator r = random(seed);
        Genome.Limits limits = new Genome.Limits(24, 64, 0.05, 0.05, 8);
        Genome g = start;
        for (int k = 0; k < generations; k++) g = g.mutate(r, limits, innovations);
        return g;
    }

    private static Set<Integer> links(Genome g) {
        Set<Integer> ids = new HashSet<>();
        for (int id : g.linkId) ids.add(id);
        return ids;
    }

    @Test
    void theSameInnovationGetsTheSameMarkingInEveryLineage() {
        Innovations innovations = new Innovations();
        int a = innovations.link(Genome.FIXED, Genome.OUT_FEED, 0), b = innovations.link(Genome.FIXED, Genome.OUT_FEED, 0);
        assertEquals(a, b, "the same new link, twice");
        assertNotEquals(a, innovations.link(Genome.FIXED, Genome.OUT_FEED, 1), "a second link between the same nodes");
        assertEquals(innovations.split(a), innovations.split(a));
        assertEquals(Innovations.fixedLink(Genome.IN_ONE, Genome.OUT_CILIA, 0), innovations.link(Genome.IN_ONE, Genome.OUT_CILIA, 0),
                "links between fixed nodes are reserved, the same everywhere");
        Innovations copy = new Innovations();
        copy.load(innovations.save());
        assertEquals(a, copy.link(Genome.FIXED, Genome.OUT_FEED, 0), "saved and loaded");
        // markings in a genome are unique
        Genome g = lineage(Genome.founder(0.3, "worm"), 3000, 4, innovations);
        assertEquals(g.links(), links(g).size(), "duplicate link markings");
        Set<Integer> nodes = new HashSet<>();
        for (int n = 0; n < g.nodes(); n++) nodes.add(g.nodeId[n]);
        assertEquals(g.nodes(), nodes.size(), "duplicate node markings");
    }

    @Test
    void recombinationLinesGenesUpByMarking() {
        Innovations innovations = new Innovations();
        Genome founder = Genome.founder(0.3, "paddler", true);
        Genome mother = lineage(founder, 400, 1, innovations), father = lineage(founder, 400, 2, innovations);
        Set<Integer> fatherOnly = links(father);
        fatherOnly.removeAll(links(mother));
        Genome.Limits limits = Genome.Limits.DEFAULT;
        int fatherGenesInherited = 0, trials = 200;
        for (int t = 0; t < trials; t++) {
            Genome child = Genome.cross(mother, father, random(100 + t), limits);
            Set<Integer> childLinks = links(child);
            assertTrue(childLinks.containsAll(links(mother)), "every gene of the mother is kept");
            for (int k = 0; k < child.links(); k++) {
                assertTrue(child.to[k] >= Genome.INPUTS && child.to[k] < child.nodes() && child.from[k] < child.nodes(), "a link to a missing node");
            }
            for (int id : fatherOnly) if (childLinks.contains(id)) fatherGenesInherited++;
            assertTrue(child.nodes() <= limits.maxNodes() && child.links() <= limits.maxLinks());
            assertTrue(child.body().phenotype(12).parts() >= 1);
            // matching genes take either parent's values
            for (int k = 0; k < child.links(); k++) {
                for (int m = 0; m < mother.links(); m++) {
                    if (mother.linkId[m] != child.linkId[k]) continue;
                    int f = -1;
                    for (int j = 0; j < father.links(); j++) if (father.linkId[j] == child.linkId[k]) f = j;
                    assertTrue(child.weight[k] == mother.weight[m] || f >= 0 && child.weight[k] == father.weight[f]);
                }
            }
        }
        if (!fatherOnly.isEmpty()) {
            double share = fatherGenesInherited / (double) (trials * fatherOnly.size());
            assertTrue(share > 0.25 && share < 0.75, "the father's own genes should come about half the time: " + share);
        }
        // the child survives saving
        Genome child = Genome.cross(mother, father, random(7), limits);
        assertArrayEquals(child.encode(), Genome.decode(child.encode(), limits, innovations).encode());
    }

    @Test
    void distanceSeparatesRelativesFromStrangers() {
        Innovations innovations = new Innovations();
        Genome founder = Genome.founder(0.3);
        // relatives ten splits apart, at the founders' mutation rate; strangers thousands
        Genome a = lineage(founder, 30, 1, innovations), a2 = lineage(a, 10, 2, innovations);
        Genome far1 = lineage(founder, 3000, 3, innovations), far2 = lineage(founder, 3000, 4, innovations);
        assertEquals(0, Genome.distance(a, a));
        assertEquals(Genome.distance(a, a2), Genome.distance(a2, a), 1e-5, "symmetric");
        float near = Genome.distance(a, a2), far = Genome.distance(far1, far2);
        assertTrue(near < far, "relatives " + near + " vs strangers " + far);
        assertTrue(far > Population.Rules.DEFAULT_COMPATIBILITY, "long-separated lineages should be beyond the default threshold: " + far);
        assertTrue(near < Population.Rules.DEFAULT_COMPATIBILITY, "close relatives should still be compatible: " + near);
    }

    /** Sexual founders in a fed tank. */
    private static Population sexualTank(long seed, int founders, OrganismsTest.Tank tank, boolean sexual) {
        Population p = new Population(seed);
        for (int k = 0; k < founders; k++) p.spawn(4 + (k * 7.31) % 24, 4 + (k * 3.7) % 24, 4 + (k * 5.3) % 24, k / (double) founders, "blob", sexual);
        return p;
    }

    @Test
    void broadcastSpawnersBreedOnlyWithCompatibleStrangers() {
        Population.Rules rules = new Population.Rules(4, 400, Genome.Limits.DEFAULT, Population.Control.HARD, 24, 2, 20000, 0.35f);
        OrganismsTest.Tank tank = new OrganismsTest.Tank(16, 1.0);
        Population p = sexualTank(5, 40, tank, true);
        int maxGametes = 0;
        for (int t = 0; t < 6000; t++) {
            p.tick(tank, rules);
            maxGametes = Math.max(maxGametes, p.gameteCount());
        }
        assertTrue(maxGametes > 50, "gametes released: " + maxGametes);
        assertTrue(p.sexualBirths() > 5, "births by fertilisation: " + p.sexualBirths() + " (" + p.gameteStats()[0] + " fusions)");
        // a threshold nobody meets: no fusions at all, only refused encounters
        Population.Rules closed = new Population.Rules(4, 400, Genome.Limits.DEFAULT, Population.Control.HARD, 24, 2, 20000, 0f);
        Population q = sexualTank(5, 40, tank, true);
        for (int t = 0; t < 6000; t++) q.tick(tank, closed);
        assertEquals(0, q.sexualBirths());
        assertTrue(q.gameteStats()[1] > 0, "incompatible encounters should be counted");
        // a lone hermaphrodite can't fertilise itself
        Population alone = sexualTank(6, 1, tank, true);
        for (int t = 0; t < 4000; t++) alone.tick(new OrganismsTest.Tank(16, 0.0), rules);
        assertEquals(0, alone.gameteStats()[0], "selfing");
    }

    @Test
    void gametesDriftWithTheCurrentAndDieOld() {
        Gametes gametes = new Gametes();
        RandomGenerator r = random(2);
        Genome g = Genome.founder(0.1, "blob", true);
        gametes.add(Gametes.EGG, 10.5, 50.5, 10.5, 0.02f, 400, g, 1, r);
        OrganismsTest.Tank still = new OrganismsTest.Tank(1000, 0) {
            @Override
            public void current(double x, double y, double z, long time, float[] out) {
                out[0] = 0.02f;
                out[1] = 0;
                out[2] = 0;
            }
        };
        Population dummy = new Population(1);
        for (int t = 0; t < 300; t++) gametes.tick(still, t, r, 1, dummy);
        assertEquals(1, gametes.count);
        assertTrue(gametes.x[0] > 10.5 + 0.02 * 250, "an egg should drift with the current: " + gametes.x[0]);
        assertTrue(gametes.y[0] < 50.5, "eggs sink a little");
        for (int t = 300; t < 600; t++) gametes.tick(still, t, r, 1, dummy);
        assertEquals(0, gametes.count, "expired");
        assertTrue(still.excreted > 0, "a lost gamete feeds the water's nutrients");
        assertTrue(Gametes.lifetime(Gametes.content(0.04f), 0) > Gametes.lifetime(Gametes.content(0.006f), 0), "big gametes last longer");
        assertTrue(Gametes.lifetime(0.001f, 0.01f) > Gametes.lifetime(0.001f, 0), "overhead buys lifetime");
    }

    @Test
    void foodGoesThroughTheStomachAndLeavesWaste() {
        OrganismsTest.Tank rich = new OrganismsTest.Tank(16, 1.0);
        Population p = new Population(8);
        int i = p.spawn(8, 8, 8, 0.3);
        p.energy[i] = Population.capacity(p.size(i)) * 0.3f;
        Population.Rules rules = new Population.Rules(4, 1, Genome.Limits.DEFAULT);
        float maxGut = 0, sensed = 0;
        for (int t = 0; t < 3000; t++) {
            p.tick(rich, rules);
            maxGut = Math.max(maxGut, p.gut(0));
            sensed = Math.max(sensed, p.node(0, Genome.IN_GUT));
        }
        assertTrue(maxGut > 0, "food should collect in the stomach");
        float gutCap = p.stomachCapacity(0);
        assertTrue(maxGut <= gutCap * (1 + p.genome(0).trait(Genome.Trait.STRETCH)) + 1e-4f, "the stomach stretches as far as its genes say, no more");
        assertTrue(sensed > 0, "gut fullness is sensed");
        assertTrue(rich.excreted > 0, "waste goes to the water (a blind gut lets it out once it has digested a meal)");
    }

    @Test
    void fatIsStoredPartByPartLiftsAndTurnsTheBody() {
        // a one-part organism: surplus energy goes into fat, which comes back when energy runs low
        OrganismsTest.Tank empty = new OrganismsTest.Tank(1000, 0);
        Population p = new Population(9);
        p.spawn(500, 500, 500, 0.3);
        p.energy[0] = Population.capacity(p.size(0));
        Population.Rules rules = new Population.Rules(4, 1, Genome.Limits.DEFAULT);
        for (int t = 0; t < 400; t++) p.tick(empty, rules);
        float stored = p.fat(0)[0];
        assertTrue(stored > 0, "surplus should be stored as fat");
        assertTrue(p.displaySize(0) > p.size(0), "fat shows");
        p.energy[0] = Population.capacity(p.size(0)) * 0.2f;
        for (int t = 0; t < 40; t++) p.tick(empty, rules);
        assertTrue(p.fat(0)[0] < stored, "fat should come back out when energy is low");
        // buoyancy: lean tissue sinks, enough fat floats
        assertTrue(Population.netBuoyancy(1, 0) < 0 && Population.netBuoyancy(1, 0.2f) > 0);
        // a jointed body with fat in one paddle only: the centre of buoyancy is off the centre of mass, and it rolls
        Phenotype ph = Body.preset("paddler", Genome.FIXED).phenotype(12);
        BodyState st = new BodyState(ph);
        st.fatShare[1] = 0.2f;
        float[] zero = new float[3], network = new float[32];
        for (int t = 0; t < 200; t++) BodyPhysics.full(ph, st, 0.3f, zero, zero, 1, PreNeuralControl.INSTANCE, network, 0, 32);
        float tilt = 1 - Math.abs(st.q[0]);
        assertTrue(tilt > 1e-4f, "fat on one side should turn the body: " + tilt);
        // and the fat paddle is heavier to move: its joint follows its muscle more slowly
        BodyState lean = new BodyState(ph), fatty = new BodyState(ph);
        fatty.fatShare[1] = fatty.fatShare[2] = 0.3f;
        network[Genome.FIXED] = 1;
        for (int t = 0; t < 120; t++) {
            BodyPhysics.full(ph, lean, 0.3f, zero, zero, 1, PreNeuralControl.INSTANCE, network, 0, 32);
            BodyPhysics.full(ph, fatty, 0.3f, zero, zero, 1, PreNeuralControl.INSTANCE, network, 0, 32);
        }
        assertTrue(Math.abs(fatty.angle[1] - ph.relaxed[1]) < Math.abs(lean.angle[1] - ph.relaxed[1]), "fat slows the muscle");
    }

    /**
     * The report: a mixed population (asexual and sexual founders, half and half) over an hour of game time,
     * reported every 5 minutes: living by reproduction mode, species, births by splitting and fertilisation. Printed; run
     * with {@code ./gradlew perfTest}.
     */
    @Test
    @Tag("perf")
    void reproductionModesAndSpeciesOverTime() {
        // crowding alone holds the numbers (deaths, not a cap that would hand every free place to the fastest splitter)
        Population.Rules rules = new Population.Rules(4, 1_000_000, Genome.Limits.DEFAULT, Population.Control.DENSITY, 24, 2, 20000,
                Population.Rules.DEFAULT_COMPATIBILITY);
        OrganismsTest.Tank tank = new OrganismsTest.Tank(40, 0.3);
        Population p = new Population(42);
        for (int k = 0; k < 80; k++) {
            p.spawn(4 + (k * 7.31) % 40, 4 + (k * 3.7) % 40, 4 + (k * 5.3) % 40, k / 80.0, "blob", k % 2 == 0);
        }
        StringBuilder report = new StringBuilder("reproduction modes and species (minutes: asexual only / eggs / sperm / hermaphrodite"
                + " | gametes in water | species | births by splitting / fertilisation | largest species' share | tick ms):\n");
        long spent = 0;
        int ticks = 20 * 60 * 60, every = 20 * 60 * 5;
        System.out.print(report);
        report.setLength(0);
        for (int t = 1; t <= ticks; t++) {
            long s = System.nanoTime();
            p.tick(tank, rules);
            spent += System.nanoTime() - s;
            if (t % every == 0) {
                Census.Entry e = p.census().latest();
                report.append(String.format(java.util.Locale.ROOT, "  %4d min: %4d / %4d / %4d / %4d | %5d | %3d species | %6d / %6d | %3.0f%% | %.3f ms%n",
                        t / 1200, e.asexual(), e.eggs(), e.sperm(), e.hermaphrodite(), e.eggsInWater() + e.spermInWater(), e.species(),
                        e.splitBirths(), e.sexualBirths(), 100 * e.largestShare(), spent / 1e6 / every));
                spent = 0;
                System.out.print(report);
                System.out.flush();
                report.setLength(0);
            }
        }
        long[] g = p.gameteStats();
        report.append(String.format(java.util.Locale.ROOT, "  fusions %d, incompatible encounters %d, gametes lost %d%n", g[0], g[1], g[2]));
        System.out.println(report);
        assertFalse(p.census().history().isEmpty());
    }

    /** Tick cost with gametes in the water: sexual blob populations of 10, 100, 1000. Run with {@code ./gradlew perfTest}. */
    @Test
    @Tag("perf")
    void tickCostWithGametes() {
        StringBuilder report = new StringBuilder("tick cost with broadcast spawning (no world):\n");
        for (int n : new int[]{10, 100, 1000}) {
            OrganismsTest.Tank tank = new OrganismsTest.Tank(64, 0.33);
            Population p = new Population(n);
            for (int k = 0; k < n; k++) p.spawn(2 + (k * 7.31) % 60, 2 + (k * 3.77) % 60, 2 + (k * 5.13) % 60, k / (double) n, "blob", true);
            // a cap well above the population (spawning stops at the cap, as splitting does)
            Population.Rules rules = new Population.Rules(4, n * 4, Genome.Limits.DEFAULT);
            for (int t = 0; t < 400; t++) p.tick(tank, rules);
            long sum = 0, worst = 0, gametes = 0;
            int ticks = 2000;
            for (int t = 0; t < ticks; t++) {
                long s = System.nanoTime();
                p.tick(tank, rules);
                long e = System.nanoTime() - s;
                sum += e;
                worst = Math.max(worst, e);
                gametes += p.gameteCount();
            }
            int living = 0;
            for (int i = 0; i < p.count(); i++) if (!p.dead(i)) living++;
            report.append(String.format(java.util.Locale.ROOT, "  %5d founders (%d living at the end), %6.0f gametes in the water on average: %.4f ms/tick mean, %.3f ms worst; %d fusions%n",
                    n, living, gametes / (double) ticks, sum / 1e6 / ticks, worst / 1e6, p.gameteStats()[0]));
        }
        System.out.println(report);
    }
}
