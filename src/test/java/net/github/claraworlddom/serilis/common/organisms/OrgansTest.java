package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Digestive openings, the eversible stomach, autotomy and regrowth, cancer and its defences. */
class OrgansTest {
    private static Genome with(Genome g, Object... traitValues) {
        float[] t = g.traits.clone();
        for (int k = 0; k < traitValues.length; k += 2) t[((Genome.Trait) traitValues[k]).ordinal()] = ((Number) traitValues[k + 1]).floatValue();
        return new Genome(t, g.nodes, g.bias, g.from, g.to, g.weight, g.threshold, g.nodeId, g.linkId, g.body, g.switches, g.openings, g.organs);
    }

    private static Genome withOpenings(Genome g, Openings o) {
        return new Genome(g.traits, g.nodes, g.bias, g.from, g.to, g.weight, g.threshold, g.nodeId, g.linkId, g.body, g.switches, o, g.organs);
    }

    /** A genome whose network adds a link (from, to, weight). */
    static Genome link(Genome g, int from, int to, float weight) {
        short[] f = java.util.Arrays.copyOf(g.from, g.links() + 1), t = java.util.Arrays.copyOf(g.to, g.links() + 1);
        float[] w = java.util.Arrays.copyOf(g.weight, g.links() + 1), th = java.util.Arrays.copyOf(g.threshold, g.links() + 1);
        int[] ids = java.util.Arrays.copyOf(g.linkId, g.links() + 1);
        f[g.links()] = (short) from;
        t[g.links()] = (short) to;
        w[g.links()] = weight;
        ids[g.links()] = 99_000 + from * 64 + to;
        return new Genome(g.traits, g.nodes, g.bias, f, t, w, th, g.nodeId, ids, g.body, g.switches, g.openings, g.organs);
    }

    /** A tank that remembers where waste was released. */
    static class Recording extends OrganismsTest.Tank {
        double lastX = Double.NaN, lastY, lastZ;

        Recording(int size, double food) {
            super(size, food);
        }

        @Override
        public void excrete(int x, int y, int z, float amount) {
            super.excrete(x, y, z, amount);
            lastX = x;
            lastY = y;
            lastZ = z;
        }
    }

    private static final Population.Rules ONE = new Population.Rules(4, 1, Genome.Limits.DEFAULT);

    @Test
    void aBlindGutFeedsInBatchesAThroughGutContinuously() {
        Recording rich = new Recording(16, 1.0);
        Genome blind = Genome.founder(0.3);
        assertFalse(blind.openings().throughGut());
        assertTrue(blind.openings().canEat());
        Population p = new Population(1);
        p.add(8, 8, 8, 0.15f, Population.capacity(0.15f) * 0.3f, 0, blind, false);
        boolean[] seen = new boolean[3];
        for (int t = 0; t < 4000; t++) {
            p.tick(rich, ONE);
            seen[p.gutPhase(0)] = true;
        }
        assertTrue(seen[Population.FEEDING] && seen[Population.DIGESTING] && seen[Population.EXPELLING], "a blind gut cycles: " + java.util.Arrays.toString(seen));
        assertTrue(rich.excreted > 0);
        // a through-gut: a mouth on top, an anus underneath; always feeding, waste out of the anus
        Openings through = new Openings(new float[]{7001, Openings.MOUTH, 0, 2, 0, 0, 7002, Openings.ANUS, 0, 3, 0, 0});
        assertTrue(through.throughGut());
        Recording rich2 = new Recording(16, 1.0);
        Population q = new Population(2);
        // (it needs an intestine joining the stomach to the anus)
        Genome throughGenome = withOpenings(blind, through).withOrgans(Organs.FOUNDER.with(new float[]{7004, Organs.INTESTINE, 0, 0.15f, 1, 0}));
        assertTrue(throughGenome.anatomy(12).throughGut());
        assertFalse(withOpenings(blind, through).anatomy(12).throughGut(), "without an intestine the anus isn't connected");
        q.add(8.5, 8.5, 8.5, 0.15f, Population.capacity(0.15f) * 0.3f, 0, throughGenome, false);
        for (int t = 0; t < 2000; t++) {
            q.tick(rich2, ONE);
            assertEquals(Population.FEEDING, q.gutPhase(0));
        }
        assertTrue(rich2.excreted > 0);
        double[] anus = new double[3];
        q.openingPosition(0, 1, anus, 0);
        assertTrue(anus[1] < q.y(0), "the anus is underneath");
        // no mouth: no eating
        Population r = new Population(3);
        r.add(8, 8, 8, 0.15f, Population.capacity(0.15f) * 0.3f, 0, withOpenings(blind, new Openings(new float[]{7003, Openings.ANUS, 0, 3, 0, 0})), false);
        for (int t = 0; t < 400; t++) r.tick(new OrganismsTest.Tank(16, 1.0), ONE);
        assertEquals(0, r.gut(0), 1e-6, "nothing comes in without a mouth");
    }

    @Test
    void openingsMutateAndSurviveSaving() {
        java.util.random.RandomGenerator random = java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(9);
        Genome.Limits limits = new Genome.Limits(32, 64, 0.1, 0.25, 8);
        Innovations innovations = new Innovations();
        Genome g = Genome.founder(0.3, "worm");
        boolean throughGut = false, backToBlind = false;
        for (int k = 0; k < 20000; k++) {
            g = g.mutate(random, limits, innovations);
            Openings o = g.openings();
            assertTrue(o.count() >= 1 && o.count() <= Openings.MAX);
            for (int j = 0; j < o.count(); j++) assertTrue(o.node(j) < g.body().nodeCount());
            if (o.throughGut()) throughGut = true;
            else if (throughGut) backToBlind = true;
            if (k % 2000 == 0) assertArrayEquals(g.encode(), Genome.decode(g.encode(), limits, innovations).encode());
        }
        assertTrue(throughGut && backToBlind, "openings should split into a through-gut and merge back");
    }

    @Test
    void aStomachEvertsAndDigestsOutside() {
        Genome g = link(with(Genome.founder(0.3), Genome.Trait.EVERSIBLE, 1f), Genome.IN_ONE, Genome.OUT_EVERT, 1);
        OrganismsTest.Tank rich = new OrganismsTest.Tank(16, 1.0);
        Population p = new Population(4);
        p.add(8, 8, 8, 0.2f, Population.capacity(0.2f) * 0.4f, 0, g, false);
        for (int t = 0; t < 60; t++) p.tick(rich, ONE);
        assertTrue(p.eversion(0) > 0 && p.eversion(0) < 1, "extending takes time: " + p.eversion(0));
        float before = p.energy(0);
        for (int t = 0; t < 400; t++) p.tick(rich, ONE);
        assertEquals(1, p.eversion(0), 1e-6);
        assertNotNull(p.stomachAt(0));
        assertTrue(p.energy(0) > before, "external digestion feeds it");
        assertEquals(0, p.gut(0), 1e-6, "nothing goes in through the mouth while the stomach is out");
        // it can't push the stomach into rock
        Population q = new Population(5);
        // the mouth faces the floor, right on it (neutrally buoyant and still, so it stays there)
        q.add(8, 0.12, 8, 0.2f, Population.capacity(0.2f) * 0.4f, 0, with(g, Genome.Trait.BUOYANCY, 0.5f, Genome.Trait.CILIA_POWER, 0f), false);
        for (int t = 0; t < 400; t++) q.tick(rich, ONE);
        assertTrue(q.eversion(0) < 1, "blocked by the floor: " + q.eversion(0));
    }

    @Test
    void autotomyDropsAPartAndRegrowthBringsItBack() {
        OrganismsTest.Tank still = new OrganismsTest.Tank(16, 0);
        // (no mutation: the prey's halves keep its body, whatever the random sequence; 3 December 2026)
        Population.Rules rules = new Population.Rules(4, 10, new Genome.Limits(Genome.FIXED + 4, 64, 0, 0.25, Genome.Limits.DEFAULT_PARTS));
        Genome prey = with(Genome.founder(0.6, "paddler"), Genome.Trait.AUTOTOMY, 1f, Genome.Trait.REGROWTH, 1f, Genome.Trait.MUTATION_RATE, 0f);
        Population p = new Population(6);
        p.add(8, 8, 8, 0.6f, Population.capacity(0.6f) * 0.6f, 0, Genome.founder(0.1, "blob", false, true), false);
        p.add(8.3, 8, 8, 0.25f, Population.capacity(0.25f) * 0.8f, 0, prey, false);
        for (int t = 0; t < 400 && p.autotomies() == 0; t++) p.tick(still, rules);
        assertEquals(1, p.autotomies(), "the prey should drop a paddle");
        assertEquals(0, p.engulfed(), "and escape");
        BodyState b = p.body(1);
        int dropped = b.scale[1] < 0.5f ? 1 : 2;
        assertTrue(b.scale[dropped] < 0.5f && b.condition[dropped] > 0.5f);
        // the predator leaves; it grows back
        p.kill(8, 8, 8, 0.05);
        for (int t = 0; t < 4000; t++) p.tick(still, rules);
        assertTrue(p.body(p.count() - 1).scale[dropped] > 0.8f, "regrown: " + p.body(p.count() - 1).scale[dropped]);
        // without regrowth it stays a stub
        BodyState stub = new BodyState(prey.body().phenotype(12));
        stub.scale[1] = 0.05f;
        for (int t = 0; t < 1000; t++) BodyPhysics.develop(stub.body, stub, new float[32], 0, 32, 4, 0.25f, 0);
        assertEquals(0.05f, stub.scale[1], 1e-6);
    }

    @Test
    void cancerGrowsWithCellsAndMutationAndIsHeldBack() {
        OrganismsTest.Tank rich = new OrganismsTest.Tank(32, 1.0);
        float[] burden = new float[4];
        Genome base = with(Genome.founder(0.3), Genome.Trait.IMMUNITY, 0f, Genome.Trait.SUPPRESSION, 0f, Genome.Trait.REPAIR, 1f);
        Genome[] genomes = {
                base,
                with(base, Genome.Trait.MAX_SIZE, 0.6f), // bigger: more cells
                with(base, Genome.Trait.MUTATION_RATE, 0.2f), // more mutation
                with(base, Genome.Trait.SUPPRESSION, 1f)}; // suppressed
        float[] sizes = {0.2f, 0.45f, 0.2f, 0.2f};
        Genome.Limits limits = new Genome.Limits(24, 64, 0.01, 0.25);
        for (int k = 0; k < 4; k++) {
            Population p = new Population(7);
            p.add(16, 16, 16, sizes[k], Population.capacity(sizes[k]) * 0.9f, 0, genomes[k], false);
            for (int t = 0; t < 4000 && !p.dead(0); t++) p.tick(rich, new Population.Rules(4, 1, limits));
            burden[k] = p.burden(0);
        }
        assertTrue(burden[1] > 3 * burden[0], "bigger bodies: " + java.util.Arrays.toString(burden));
        assertTrue(burden[2] > 2 * burden[0], "higher mutation: " + java.util.Arrays.toString(burden));
        assertTrue(burden[3] < 0.3f * burden[0], "suppression: " + java.util.Arrays.toString(burden));
        // a burden of 1 kills (as detritus, like any death)
        Population p = new Population(8);
        p.add(16, 16, 16, 0.2f, Population.capacity(0.2f) * 0.9f, 0, base, false);
        p.burden[0] = 0.999f;
        for (int t = 0; t < 200 && !p.dead(0); t++) p.tick(rich, ONE);
        assertTrue(p.dead(0));
        assertEquals(1, p.cancerDeaths());
        // the network reads it
        Population q = new Population(9);
        q.add(16, 16, 16, 0.2f, Population.capacity(0.2f) * 0.9f, 0, base, false);
        q.burden[0] = 0.4f;
        for (int t = 0; t < 8; t++) q.tick(rich, ONE);
        assertEquals(0.4f, q.node(0, Genome.IN_CANCER), 0.01f);
        // immunity clears it now and then
        Population r = new Population(10);
        r.add(16, 16, 16, 0.2f, Population.capacity(0.2f) * 0.9f, 0, with(base, Genome.Trait.IMMUNITY, 1f), false);
        r.burden[0] = 0.5f;
        for (int t = 0; t < 2000; t++) r.tick(rich, ONE);
        assertTrue(r.burden(0) < 0.3f, "cleared: " + r.burden(0));
    }

    @Test
    void halvesKeepTheBurdenZygotesStartClean() {
        Population p = new Population(11);
        Genome g = Genome.founder(0.3);
        p.add(16, 16, 16, 0.25f, Population.capacity(0.25f), 0, g, false);
        p.burden[0] = 0.3f;
        OrganismsTest.Tank rich = new OrganismsTest.Tank(32, 1.0);
        Population.Rules rules = new Population.Rules(4, 10, Genome.Limits.DEFAULT);
        for (int t = 0; t < 400 && p.count() < 2; t++) p.tick(rich, rules);
        assertEquals(2, p.count(), "it should have split");
        assertTrue(p.burden(1) >= 0.3f && p.burden(0) >= 0.3f, "both halves keep it");
        p.zygote(16, 16, 16, 0.05f, g, g, rich);
        assertEquals(0, p.burden(p.count() - 1), 1e-6);
    }

    @Test
    void genomesFromLastLayoutGainCancerAndEvert() {
        // layout -7: 27 traits, 20 fixed nodes (12 sensors, 8 outputs) + one hidden (index 20), switches after the body
        int oldTraits = 27;
        java.util.List<Float> v = new java.util.ArrayList<>();
        v.add(-7f);
        v.add((float) oldTraits);
        for (int k = 0; k < oldTraits; k++) v.add((float) Genome.Trait.values()[k].initial);
        v.add(21f);
        v.add(2f);
        for (int n = 0; n < 21; n++) {
            v.add(n == 20 ? 0.4f : 0);
            v.add(n < 20 ? (float) n : 31000f);
        }
        // one (6) -> cilia (old 12); hidden (old 20) -> engulf (old 19)
        for (float x : new float[]{6, 12, 0.5f, 0, 1000 + (6 * 20 + 12) * 4, 20, 19, 0.7f, 0.1f, 20002}) v.add(x);
        v.add(1f);
        v.add(0f);
        for (float x : Body.SINGLE.nodes) v.add(x);
        for (float x : Switches.FOUNDER.encode()) v.add(x);
        float[] in = new float[v.size()];
        for (int k = 0; k < in.length; k++) in[k] = v.get(k);
        Genome g = Genome.decode(in, Genome.Limits.DEFAULT, new Innovations());
        assertNotNull(g);
        assertEquals(Genome.FIXED + 1, g.nodes());
        assertEquals(Genome.OUT_CILIA, g.to[0]);
        assertEquals(Genome.FIXED, g.from[1]);
        assertEquals(Genome.OUT_ENGULF, g.to[1]);
        assertEquals(Openings.FOUNDER, g.openings(), "a blind gut by default");
        assertEquals(Genome.Trait.REGROWTH.initial, g.trait(Genome.Trait.REGROWTH), 1e-6);
    }
}
