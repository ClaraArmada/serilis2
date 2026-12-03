package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

class OrganismsTest {
    /** A box of water (0..size on each axis) with food in a fraction of its cells, unlimited. */
    static class Tank implements Habitat {
        final int size;
        final double foodFraction;
        int deposited;
        /** Full body physics (true) or the simplified model (false) for jointed organisms. */
        boolean detail = true;

        @Override
        public boolean detailed(double x, double y, double z) {
            return detail;
        }

        Tank(int size, double foodFraction) {
            this.size = size;
            this.foodFraction = foodFraction;
        }

        @Override
        public Medium medium(int x, int y, int z) {
            return x < 0 || y < 0 || z < 0 || x >= size || y >= size || z >= size ? Medium.SOLID : Medium.WATER;
        }

        private boolean hasFood(int x, int y, int z) {
            long h = (x * 73856093L) ^ (y * 19349663L) ^ (z * 83492791L);
            h ^= h >>> 17;
            return ((h & 1023) / 1024.0) < foodFraction;
        }

        @Override
        public float food(int x, int y, int z) {
            return hasFood(x, y, z) ? 1 : 0;
        }

        @Override
        public float eat(int x, int y, int z, float amount) {
            return hasFood(x, y, z) ? amount : 0;
        }

        @Override
        public void current(double x, double y, double z, long time, float[] out) {
            out[0] = 0.002f;
            out[1] = 0;
            out[2] = -0.001f;
        }

        @Override
        public void deposit(int x, int y, int z, float s) {
            deposited++;
        }

        double excreted;

        @Override
        public void excrete(int x, int y, int z, float amount) {
            excreted += amount;
        }
    }

    @Test
    void mutationKeepsNetworksWithinTheirCaps() {
        RandomGenerator random = RandomGeneratorFactory.of("L64X128MixRandom").create(3);
        Genome.Limits limits = new Genome.Limits(16, 20, 0.0, 0.5);
        Genome g = Genome.founder(0.5);
        for (int k = 0; k < 20000; k++) {
            g = g.mutate(random, limits);
            // (a node cap below the fixed nodes is raised to them)
            assertTrue(g.nodes() <= limits.maxNodes() && g.links() <= 20, "caps exceeded: " + g.nodes() + " nodes, " + g.links() + " links");
            double rate = g.trait(Genome.Trait.MUTATION_RATE);
            assertTrue(rate >= 0 && rate <= 0.5);
            for (int l = 0; l < g.links(); l++) assertTrue(g.to[l] >= Genome.INPUTS && g.to[l] < g.nodes() && g.from[l] < g.nodes());
        }
        Genome back = Genome.decode(g.encode(), limits);
        assertNotNull(back);
        assertArrayEquals(g.encode(), back.encode());
        // a lowered cap trims a saved genome
        Genome trimmed = Genome.decode(g.encode(), new Genome.Limits(Genome.FIXED, 3, 0, 0.1));
        assertTrue(trimmed.nodes() == Genome.FIXED && trimmed.links() <= 3);
    }

    @Test
    void mutationRateStaysWithinUserBounds() {
        RandomGenerator random = RandomGeneratorFactory.of("L64X128MixRandom").create(5);
        Genome.Limits limits = new Genome.Limits(24, 64, 0.02, 0.06);
        Genome g = Genome.founder(0.1);
        for (int k = 0; k < 5000; k++) {
            g = g.mutate(random, limits);
            double rate = g.trait(Genome.Trait.MUTATION_RATE);
            if (rate != Genome.Trait.MUTATION_RATE.initial) assertTrue(rate >= 0.02 - 1e-6 && rate <= 0.06 + 1e-6, "rate " + rate);
        }
    }

    @Test
    void fedOrganismsMultiplyAndStarvedOnesDieIntoDetritus() {
        Tank rich = new Tank(32, 1.0);
        Population fed = new Population(1);
        for (int k = 0; k < 10; k++) fed.spawn(16 + k * 0.3, 16, 16, k / 10.0);
        Population.Rules rules = new Population.Rules(4, 200, Genome.Limits.DEFAULT);
        for (int t = 0; t < 6000; t++) fed.tick(rich, rules);
        assertTrue(fed.births() > 20, "births " + fed.births());
        int living = 0;
        for (int i = 0; i < fed.count(); i++) if (!fed.dead(i)) living++;
        assertTrue(living <= 200 && living > 10, "living " + living);
        for (int i = 0; i < fed.count(); i++) {
            assertTrue(fed.x(i) >= 0 && fed.x(i) < 32 && fed.y(i) >= 0 && fed.y(i) < 32 && fed.z(i) >= 0 && fed.z(i) < 32, "escaped the tank");
        }

        Tank empty = new Tank(32, 0.0);
        Population starved = new Population(2);
        for (int k = 0; k < 20; k++) starved.spawn(10 + k * 0.5, 20, 10, 0.5);
        for (int t = 0; t < 30000 && starved.count() > 0; t++) starved.tick(empty, rules);
        assertEquals(0, starved.count(), "starving organisms should all have died and settled");
        assertEquals(20, starved.deaths());
        // (starving neighbours may scavenge a corpse away before it settles)
        assertTrue(empty.deposited >= 15 && empty.deposited <= 20, "deposited " + empty.deposited);
    }

    /**
     * Food only on the floor (the bottom layer of cells), in a fraction of them; water above. Reachable as in the world
     * ({@code WorldHabitat}): from the cell itself, the one under it and the four beside it.
     */
    static final class Seabed extends Tank {
        Seabed(int size, double fraction) {
            super(size, fraction);
        }

        private boolean floorFood(int x, int y, int z) {
            return y == 0 && super.food(x, y, z) > 0;
        }

        private boolean reach(int x, int y, int z) {
            return floorFood(x, y, z) || floorFood(x, y - 1, z) || floorFood(x + 1, y, z) || floorFood(x - 1, y, z)
                    || floorFood(x, y, z + 1) || floorFood(x, y, z - 1);
        }

        @Override
        public float food(int x, int y, int z) {
            return reach(x, y, z) ? 1 : 0;
        }

        @Override
        public float eat(int x, int y, int z, float amount) {
            return reach(x, y, z) ? amount : 0;
        }
    }

    @Test
    void foundersSurviveAWhileWithoutFoodAndLiveOffASparseSeabed() {
        Population.Rules rules = new Population.Rules(4, 500, Genome.Limits.DEFAULT);
        Population starving = new Population(9);
        for (int k = 0; k < 20; k++) starving.spawn(5 + k, 20, 10, 0.2);
        Tank empty = new Tank(32, 0);
        for (int t = 0; t < 12000; t++) starving.tick(empty, rules); // ten minutes
        assertEquals(0, starving.deaths(), "founders starved within ten minutes");

        Population sinking = new Population(11);
        for (int k = 0; k < 40; k++) sinking.spawn(4 + k * 0.6, 24, 4 + (k % 7) * 3, k / 40.0);
        Seabed seabed = new Seabed(32, 0.15);
        for (int t = 0; t < 48000; t++) sinking.tick(seabed, rules); // forty minutes
        int living = 0;
        for (int i = 0; i < sinking.count(); i++) if (!sinking.dead(i)) living++;
        assertTrue(living > 20, living + " living after forty minutes on a sparse seabed (" + sinking.births() + " births, " + sinking.deaths() + " deaths)");
    }

    @Test
    void crowdingHoldsNumbersWithoutAHardCap() {
        // 16-block tank (8 crowding cells), food everywhere, no hard cap: crowding alone must stop the growth
        Population.Rules rules = new Population.Rules(4, 1_000_000, Genome.Limits.DEFAULT, Population.Control.DENSITY, 8, 2.0);
        Population p = new Population(21);
        for (int k = 0; k < 10; k++) p.spawn(8 + k * 0.3, 8, 8, k / 10.0);
        Tank rich = new Tank(16, 1.0);
        int peak = 0;
        for (int t = 0; t < 12000; t++) {
            p.tick(rich, rules);
            int living = 0;
            for (int i = 0; i < p.count(); i++) if (!p.dead(i)) living++;
            peak = Math.max(peak, living);
        }
        assertTrue(p.births() > 20, "births " + p.births());
        // 8 cells x 8 per cell = 64 at the limit; with unlimited food they settle where the crowding drain matches
        // what they eat (about twice the limit), held there by deaths rather than a cap
        assertTrue(peak <= 8 * 8 * 5 / 2, "peak " + peak + " living: crowding didn't hold them");
        assertTrue(p.deaths() > 20, "crowding killed nobody (" + p.deaths() + " deaths)");
    }

    @Test
    void genomesSavedBeforeTodaysLayoutLoadRemappedAndMarked() {
        // the oldest layout: 11 bare traits (no translucency), 12 fixed nodes and one hidden, links as (from, to, weight, threshold)
        float[] traits = new float[11];
        for (int k = 0; k < 11; k++) traits[k] = (float) Genome.Trait.values()[k].initial;
        traits[Genome.Trait.HUE.ordinal()] = 0.8f;
        // old indices: one = 6, cilia = 7, split = 9, hidden h0 = 12
        float[][] links = {{6, 7, 0.5f, 0}, {0, 9, 1, 0.6f}, {6, 12, 0.3f, 0}, {12, 9, 0.7f, 0.1f}};
        float[] old = new float[11 + 2 + 13 + links.length * 4];
        int p = 0;
        for (float t : traits) old[p++] = t;
        old[p++] = 13;
        old[p++] = links.length;
        for (int n = 0; n < 13; n++) old[p++] = n == 12 ? 0.25f : 0;
        for (float[] l : links) for (float v : l) old[p++] = v;
        Innovations innovations = new Innovations();
        Genome g = Genome.decode(old, Genome.Limits.DEFAULT, innovations);
        assertNotNull(g);
        assertEquals(Genome.FIXED + 1, g.nodes(), "the hidden node moves past today's fixed nodes");
        assertEquals(0.25f, g.bias[Genome.FIXED], 1e-6);
        assertEquals(Genome.IN_ONE, g.from[0]);
        assertEquals(Genome.OUT_CILIA, g.to[0]);
        assertEquals(Genome.OUT_SPLIT, g.to[1]);
        assertEquals(Genome.FIXED, g.to[2]);
        assertEquals(Genome.FIXED, g.from[3]);
        // marked: fixed links get their reserved IDs, the hidden node and its links fresh ones
        assertEquals(Innovations.fixedLink(Genome.IN_ONE, Genome.OUT_CILIA, 0), g.linkId[0]);
        assertTrue(g.nodeId[Genome.FIXED] >= Innovations.FIRST && g.linkId[2] >= Innovations.FIRST);
        double tl = g.trait(Genome.Trait.TRANSLUCENCY);
        assertEquals(Genome.defaultTranslucency(0.8), tl, 1e-6, "a varied default translucency");
        assertTrue(tl >= 0.43 && tl <= 0.67);
        assertNotEquals(Genome.defaultTranslucency(0.8), Genome.defaultTranslucency(0.1), 1e-3, "no variation between lineages");
        assertFalse(g.makesEggs() || g.makesSperm(), "old genomes are asexual");
        // and today's layout round-trips exactly
        assertArrayEquals(g.encode(), Genome.decode(g.encode(), Genome.Limits.DEFAULT, innovations).encode());
    }

    /**
     * Tick cost of the simulation core at 10, 100 and 1000 organisms (a water tank, food in a third of its cells,
     * population held at the count by the cap). Run with {@code ./gradlew perfTest}.
     */
    @Test
    @Tag("perf")
    void tickCost() {
        StringBuilder report = new StringBuilder("organism core tick cost (no world):\n");
        for (int n : new int[]{10, 100, 1000, 10000}) {
            Tank tank = new Tank(64, 0.33);
            Population p = new Population(n);
            for (int k = 0; k < n; k++) p.spawn(2 + (k * 7.31) % 60, 2 + (k * 3.77) % 60, 2 + (k * 5.13) % 60, k / (double) n);
            Population.Rules rules = new Population.Rules(4, n, Genome.Limits.DEFAULT);
            for (int t = 0; t < 400; t++) p.tick(tank, rules);
            long sum = 0, worst = 0;
            int ticks = 2000, counted = 0;
            for (int t = 0; t < ticks; t++) {
                long s = System.nanoTime();
                p.tick(tank, rules);
                long e = System.nanoTime() - s;
                sum += e;
                worst = Math.max(worst, e);
                counted += p.count();
            }
            report.append(String.format(java.util.Locale.ROOT, "  %5d organisms (avg %.0f alive or settling): %.4f ms/tick mean, %.3f ms worst%n",
                    n, counted / (double) ticks, sum / 1e6 / ticks, worst / 1e6));
        }
        System.out.println(report);
    }
}
