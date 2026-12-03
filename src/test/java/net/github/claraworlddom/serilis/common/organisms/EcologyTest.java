package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Food trade-offs, predation, buoyancy regulation, the mutation floor, and genomes from the last layout. */
class EcologyTest {
    private static Genome with(Genome g, Object... traitValues) {
        float[] t = g.traits.clone();
        for (int k = 0; k < traitValues.length; k += 2) t[((Genome.Trait) traitValues[k]).ordinal()] = ((Number) traitValues[k + 1]).floatValue();
        return new Genome(t, g.nodes, g.bias, g.from, g.to, g.weight, g.threshold, g.nodeId, g.linkId, g.body, g.switches, g.openings, g.organs);
    }

    /** A tank whose food is of one kind in the half x < split, another beyond (unlimited, everywhere on the floor row y = 0). */
    static class Patches extends OrganismsTest.Tank {
        final Habitat.Food left, right;
        final int split;
        Habitat.Food last = Habitat.Food.PLANT;

        Patches(int size, Habitat.Food left, Habitat.Food right) {
            super(size, 1.0);
            this.left = left;
            this.right = right;
            this.split = size / 2;
        }

        Habitat.Food kind(int x) {
            return x < split ? left : right;
        }

        @Override
        public float food(int x, int y, int z, float[] efficiency) {
            return y <= 1 ? efficiency[kind(x).ordinal()] : 0;
        }

        @Override
        public float food(int x, int y, int z) {
            return y <= 1 ? 1 : 0;
        }

        @Override
        public float eat(int x, int y, int z, float amount, float[] efficiency) {
            if (y > 1) return 0;
            last = kind(x);
            return amount;
        }

        @Override
        public Food lastFood() {
            return last;
        }
    }

    @Test
    void digestionIsATradeOff() {
        float[] founder = Genome.founder(0.3).efficiency();
        for (int k = 0; k < 4; k++) assertEquals(0.95 * Math.sqrt(0.5), founder[k], 1e-5, "a generalist digests everything middlingly");
        assertEquals(0, founder[Habitat.Food.PREY.ordinal()], "founders can't digest prey");
        Genome matSpecialist = with(Genome.founder(0.3), Genome.Trait.DIET_MAT, 1f, Genome.Trait.DIET_PLANT, 0.05f, Genome.Trait.DIET_FLOATING, 0.05f,
                Genome.Trait.DIET_DETRITUS, 0.05f);
        float[] e = matSpecialist.efficiency();
        assertEquals(0.95f, e[0], 1e-5, "a specialist digests its food fully");
        assertTrue(e[3] < 0.35f, "and the rest poorly: " + e[3]);
        // fed only on mats, the specialist gains more than the generalist
        float[] gained = new float[2];
        Genome[] genomes = {matSpecialist, Genome.founder(0.3)};
        for (int k = 0; k < 2; k++) {
            Patches mats = new Patches(16, Habitat.Food.MAT, Habitat.Food.MAT);
            Population p = new Population(3);
            p.add(8, 0.5, 8, 0.15f, Population.capacity(0.15f) * 0.3f, 0, genomes[k], false);
            float before = p.energy(0);
            for (int t = 0; t < 600; t++) p.tick(mats, new Population.Rules(4, 1, Genome.Limits.DEFAULT));
            gained[k] = p.energy(0) - before;
        }
        assertTrue(gained[0] > gained[1] * 1.2f, "specialist " + gained[0] + " vs generalist " + gained[1]);
    }

    @Test
    void engulfingTakesSmallerOrganismsItTouches() {
        OrganismsTest.Tank still = new OrganismsTest.Tank(16, 0);
        Population.Rules rules = new Population.Rules(4, 10, Genome.Limits.DEFAULT);
        Population p = new Population(5);
        int predator = p.add(8, 8, 8, 0.4f, Population.capacity(0.4f) * 0.5f, 0, Genome.founder(0.1, "blob", false, true), false);
        p.add(8.2, 8, 8, 0.12f, Population.capacity(0.12f) * 0.8f, 0, Genome.founder(0.6), false); // small, touching
        p.add(8, 8.25, 8, 0.35f, Population.capacity(0.35f) * 0.8f, 0, Genome.founder(0.6), false); // too big to engulf
        for (int t = 0; t < 200 && p.engulfed() == 0; t++) p.tick(still, rules);
        assertEquals(1, p.engulfed(), "the small one should be engulfed");
        assertTrue(p.gut(0) > 0, "into the predator's stomach");
        int living = 0;
        for (int i = 0; i < p.count(); i++) if (!p.dead(i)) living++;
        assertEquals(2, living, "the big one is left");
        // an organism that doesn't engulf (no link to the engulf output) never does
        Population q = new Population(6);
        q.add(8, 8, 8, 0.4f, Population.capacity(0.4f) * 0.5f, 0, Genome.founder(0.1), false);
        q.add(8.2, 8, 8, 0.12f, Population.capacity(0.12f) * 0.8f, 0, Genome.founder(0.6), false);
        for (int t = 0; t < 400; t++) q.tick(still, rules);
        assertEquals(0, q.engulfed());
    }

    @Test
    void organismsRegulateTheirBuoyancyAtACost() {
        OrganismsTest.Tank deep = new OrganismsTest.Tank(200, 0);
        Population.Rules rules = new Population.Rules(4, 1, Genome.Limits.DEFAULT);
        double[] rise = new double[3];
        float[] settings = {-1, 0, 1};
        for (int k = 0; k < 3; k++) {
            Genome g = with(Genome.founder(0.3), Genome.Trait.BUOYANCY, settings[k], Genome.Trait.CILIA_POWER, 0f);
            Population p = new Population(7);
            p.add(100, 100, 100, 0.2f, Population.capacity(0.2f) * 0.5f, 0, g, false);
            for (int t = 0; t < 400; t++) p.tick(deep, rules);
            rise[k] = p.y(0) - 100;
        }
        assertTrue(rise[0] < rise[1] && rise[1] < 0 && rise[2] > 0, "heavy sinks, lean tissue sinks slowly, regulated light rises: " + java.util.Arrays.toString(rise));
    }

    @Test
    void organismsPressedOnTheFloorSpreadOut() {
        // sinking organisms land on the floor at many heights within the bottom block, not on one plane
        OrganismsTest.Tank tank = new OrganismsTest.Tank(16, 0);
        Population p = new Population(8);
        for (int k = 0; k < 40; k++) p.add(2 + k * 0.3, 3, 4 + (k % 5), 0.15f, Population.capacity(0.15f) * 0.9f, 0,
                with(Genome.founder(0.3), Genome.Trait.BUOYANCY, -1f), false);
        for (int t = 0; t < 600; t++) p.tick(tank, new Population.Rules(4, 1, Genome.Limits.DEFAULT));
        java.util.Set<Long> heights = new java.util.HashSet<>();
        for (int i = 0; i < p.count(); i++) if (!p.dead(i) && p.y(i) < 1) heights.add(Math.round(p.y(i) * 100));
        assertTrue(heights.size() > 10, "floor dwellers should be at varied heights, not one plane: " + heights.size());
    }

    @Test
    void mutationNeverStopsByDefault() {
        Genome frozen = with(Genome.founder(0.3), Genome.Trait.MUTATION_RATE, 0f);
        java.util.random.RandomGenerator random = java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(1);
        int changed = 0;
        for (int k = 0; k < 400; k++) if (frozen.mutate(random, Genome.Limits.DEFAULT) != frozen) changed++;
        assertTrue(changed > 20, "a genome at rate 0 should still mutate at the floor: " + changed + " of 400");
        assertTrue(Genome.Limits.DEFAULT.minMutationRate() > 0);
    }

    @Test
    void genomesFromLastLayoutGainThePreySensorAndEngulfOutput() {
        // layout -6: 22 traits, 18 fixed nodes (11 sensors, 7 outputs) + one hidden (index 18), switches after the body
        int oldTraits = 22;
        java.util.List<Float> v = new java.util.ArrayList<>();
        v.add(-6f);
        v.add((float) oldTraits);
        for (int k = 0; k < oldTraits; k++) v.add((float) Genome.Trait.values()[k].initial);
        v.add(19f);
        v.add(2f);
        for (int n = 0; n < 19; n++) {
            v.add(n == 18 ? 0.4f : 0);
            v.add(n < 18 ? (float) n : 30000f);
        }
        // one (6) -> cilia (old 11); hidden (old 18) -> sex (old 17)
        for (float x : new float[]{6, 11, 0.5f, 0, 1000 + (6 * 18 + 11) * 4, 18, 17, 0.7f, 0.1f, 20001}) v.add(x);
        v.add(1f);
        v.add(0f);
        for (int k = 0; k < Body.V9_NODE_FIELDS; k++) v.add(Body.SINGLE.nodes[k]); // (a body node as layout -6 had it)
        for (float x : Switches.FOUNDER.encode()) v.add(x);
        float[] in = new float[v.size()];
        for (int k = 0; k < in.length; k++) in[k] = v.get(k);
        Genome g = Genome.decode(in, Genome.Limits.DEFAULT, new Innovations());
        assertNotNull(g);
        assertEquals(Genome.FIXED + 1, g.nodes());
        assertEquals(30000, g.nodeId[Genome.FIXED]);
        assertEquals(Genome.OUT_CILIA, g.to[0]);
        assertEquals(Genome.FIXED, g.from[1]);
        assertEquals(Genome.OUT_SEX, g.to[1]);
        assertEquals(Innovations.fixedLink(Genome.IN_ONE, Genome.OUT_CILIA, 0), g.linkId[0]);
        assertEquals(Switches.FOUNDER, g.switches());
        assertEquals(0, g.trait(Genome.Trait.DIET_PREY), "new diet traits take their defaults");
    }

    /**
     * The report: two food patches side by side (mats on the left, detritus on the right), half asexual and half sexual
     * founders, a few predators; an hour of game time. Does the population split by diet? Printed; run with
     * {@code ./gradlew perfTest}.
     */
    @Test
    @Tag("perf")
    void dietsDivergeAcrossPatches() {
        Patches patches = new Patches(48, Habitat.Food.MAT, Habitat.Food.DETRITUS);
        Population.Rules rules = new Population.Rules(4, 1_000_000, Genome.Limits.DEFAULT, Population.Control.DENSITY, 24, 2, 20000,
                Population.Rules.DEFAULT_COMPATIBILITY);
        Population p = new Population(77);
        for (int k = 0; k < 120; k++) {
            p.spawn(2 + (k * 7.31) % 44, 1 + (k * 1.7) % 8, 2 + (k * 5.3) % 44, k / 120.0, "blob", k % 2 == 0, k % 20 == 0);
        }
        StringBuilder report = new StringBuilder("diets across two patches (minutes: living left / right | mean efficiency on mats left, "
                + "on detritus right | specialists (>0.9 on one food) | engulfed | species | tick ms):\n");
        System.out.print(report);
        report.setLength(0);
        long spent = 0;
        int every = 20 * 60 * 5;
        for (int t = 1; t <= 20 * 60 * 60; t++) {
            long s = System.nanoTime();
            p.tick(patches, rules);
            spent += System.nanoTime() - s;
            if (t % every != 0) continue;
            int left = 0, right = 0, specialists = 0;
            double matLeft = 0, detRight = 0;
            for (int i = 0; i < p.count(); i++) {
                if (p.dead(i)) continue;
                float[] e = p.genome(i).efficiency();
                if (p.x(i) < patches.split) {
                    left++;
                    matLeft += e[Habitat.Food.MAT.ordinal()];
                } else {
                    right++;
                    detRight += e[Habitat.Food.DETRITUS.ordinal()];
                }
                for (float x : e) if (x > 0.9f) {
                    specialists++;
                    break;
                }
            }
            Census.Entry c = p.census().latest();
            report.append(String.format(java.util.Locale.ROOT, "  %3d min: %5d / %5d | %.2f, %.2f | %5d | %5d | %3d | %.3f ms%n", t / 1200, left, right,
                    left == 0 ? 0 : matLeft / left, right == 0 ? 0 : detRight / right, specialists, p.engulfed(), c == null ? 0 : c.species(), spent / 1e6 / every));
            System.out.print(report);
            System.out.flush();
            report.setLength(0);
            spent = 0;
        }
    }
}
