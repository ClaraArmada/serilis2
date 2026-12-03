package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Damage and repair instead of an age limit; organs in the body's space; the tract; nutrient delivery; hearts. */
class DamageTest {
    private static Genome with(Genome g, Object... traitValues) {
        float[] t = g.traits.clone();
        for (int k = 0; k < traitValues.length; k += 2) t[((Genome.Trait) traitValues[k]).ordinal()] = ((Number) traitValues[k + 1]).floatValue();
        return new Genome(t, g.nodes, g.bias, g.from, g.to, g.weight, g.threshold, g.nodeId, g.linkId, g.body, g.switches, g.openings, g.organs);
    }

    private static Genome withBody(Genome g, Body b) {
        return new Genome(g.traits, g.nodes, g.bias, g.from, g.to, g.weight, g.threshold, g.nodeId, g.linkId, b, g.switches, g.openings, g.organs);
    }

    private static final Population.Rules ONE = new Population.Rules(4, 1, Genome.Limits.DEFAULT);

    @Test
    void ageNoLongerKillsDamageDoes() {
        OrganismsTest.Tank rich = new OrganismsTest.Tank(16, 1.0);
        Population p = new Population(1);
        // (full grown and repairing nothing, so neither growth nor repair blurs the test)
        Genome still = with(Genome.founder(0.3), Genome.Trait.REPAIR, 0f, Genome.Trait.MAX_SIZE, 0.15f);
        p.add(8, 8, 8, 0.15f, Population.capacity(0.15f) * 0.8f, 1_000_000, still, false);
        for (int t = 0; t < 400; t++) p.tick(rich, ONE);
        assertFalse(p.dead(0), "a very old organism lives on: age is only shown");
        // a ruined network kills
        p.damage(0)[p.damage(0).length - 1] = 0.999f;
        for (int t = 0; t < 400 && !p.dead(0); t++) p.tick(rich, ONE);
        assertTrue(p.dead(0));
        assertEquals(1, p.damageDeaths()[2], "a network death");
        // and the core's tissue failing kills too
        Population q = new Population(2);
        q.add(8, 8, 8, 0.15f, Population.capacity(0.15f) * 0.8f, 0, still, false);
        q.damage(0)[0] = 1;
        for (int t = 0; t < 8 && !q.dead(0); t++) q.tick(rich, ONE);
        assertTrue(q.dead(0));
        assertEquals(1, q.damageDeaths()[0]);
    }

    @Test
    void repairHoldsDamageBackAtACost() {
        OrganismsTest.Tank rich = new OrganismsTest.Tank(16, 1.0);
        float[] tissue = new float[2], network = new float[2];
        for (int k = 0; k < 2; k++) {
            Population p = new Population(3);
            p.add(8, 8, 8, 0.2f, Population.capacity(0.2f) * 0.9f, 0, with(Genome.founder(0.3), Genome.Trait.REPAIR, k == 0 ? 0f : 1f,
                    Genome.Trait.MAX_SIZE, 0.2f), false);
            for (int t = 0; t < 6000; t++) p.tick(rich, ONE);
            tissue[k] = p.damage(0)[0];
            network[k] = p.damage(0)[p.damage(0).length - 1];
            assertEquals(p.damageLevel(0), p.node(0, Genome.IN_DAMAGE), 0.01f, "the network senses its damage");
        }
        assertTrue(tissue[1] < 0.5f * tissue[0], "repair keeps tissue damage down: " + java.util.Arrays.toString(tissue));
        assertTrue(network[1] < network[0], "and slows the network's drift: " + java.util.Arrays.toString(network));
        // the cost: with no food, a repairing body runs down faster
        OrganismsTest.Tank empty = new OrganismsTest.Tank(16, 0);
        float[] left = new float[2];
        for (int k = 0; k < 2; k++) {
            Population p = new Population(4);
            p.add(8, 8, 8, 0.2f, Population.capacity(0.2f) * 0.9f, 0, with(Genome.founder(0.3), Genome.Trait.REPAIR, k == 0 ? 0f : 1f), false);
            for (int t = 0; t < 3000; t++) p.tick(empty, ONE);
            left[k] = p.energy(0);
        }
        assertTrue(left[1] < left[0], "repair costs energy: " + java.util.Arrays.toString(left));
    }

    @Test
    void growthDilutesDamage() {
        OrganismsTest.Tank rich = new OrganismsTest.Tank(16, 1.0);
        Population p = new Population(5);
        p.add(8, 8, 8, 0.08f, Population.capacity(0.08f) * 0.9f, 0, with(Genome.founder(0.3), Genome.Trait.REPAIR, 0f), false);
        p.damage(0)[0] = 0.5f;
        float before = p.size(0);
        for (int t = 0; t < 1200; t++) p.tick(rich, new Population.Rules(4, 1, Genome.Limits.DEFAULT));
        assertTrue(p.size(0) > before * 1.5f, "it should have grown");
        assertTrue(p.damage(0)[0] < 0.3f, "new tissue dilutes the old damage: " + p.damage(0)[0]);
    }

    @Test
    void organsTakeRoomFromMuscles() {
        Genome g = Genome.founder(0.3);
        Organs.Anatomy a = g.anatomy(12);
        assertEquals(0.7f, a.muscleShare(0), 1e-5);
        Genome big = g.withOrgans(new Organs(new float[]{Innovations.FOUNDER_STOMACH, Organs.STOMACH, 0, 0.7f, 1, 0}));
        assertEquals(0.3f, big.anatomy(12).muscleShare(0), 1e-5);
        // overfull: squeezed to 85%
        Genome over = g.withOrgans(Organs.FOUNDER.with(new float[]{7100, Organs.HEART, 0, 0.8f, 1, 0.5f}));
        Organs.Anatomy o = over.anatomy(12);
        assertEquals(0.15f, o.muscleShare(0), 1e-5);
        assertEquals(0.85f, o.volume(0) + o.volume(1), 1e-4, "the organs share what room there is");
        // a jointed founder's stomach spreads over joined parts to hold 30% of the body
        Organs.Anatomy worm = Genome.founder(0.3, "worm").anatomy(12);
        float stomach = worm.volume(worm.chambers()[0]);
        assertEquals(0.3f, stomach, 0.02f);
        // a bigger stomach costs cilia: the organism swims slower
        OrganismsTest.Tank still = new OrganismsTest.Tank(64, 0);
        double[] moved = new double[2];
        Genome[] genomes = {with(g, Genome.Trait.BUOYANCY, 0.5f), with(big, Genome.Trait.BUOYANCY, 0.5f)};
        for (int k = 0; k < 2; k++) {
            Population p = new Population(6);
            p.add(32, 32, 32, 0.15f, Population.capacity(0.15f) * 0.9f, 0, genomes[k], false);
            for (int t = 0; t < 8; t++) p.tick(still, ONE);
            double x = p.x(0), y = p.y(0), z = p.z(0);
            for (int t = 0; t < 40; t++) p.tick(still, ONE);
            moved[k] = Math.sqrt(Math.pow(p.x(0) - x, 2) + Math.pow(p.y(0) - y, 2) + Math.pow(p.z(0) - z, 2));
        }
        assertTrue(moved[1] < moved[0], "less muscle, slower: " + java.util.Arrays.toString(moved));
    }

    @Test
    void theTractMustBeConnected() {
        Genome g = Genome.founder(0.3);
        assertTrue(g.anatomy(12).feeds());
        assertEquals(1, g.anatomy(12).chambers().length);
        // a second chamber joins the first
        Genome two = g.withOrgans(Organs.FOUNDER.with(new float[]{7200, Organs.STOMACH, 0, 0.15f, 1, 0}));
        assertEquals(2, two.anatomy(12).chambers().length);
        // an intestine with no anus to reach is no through-gut; one with is
        assertFalse(g.withOrgans(Organs.FOUNDER.with(new float[]{7201, Organs.INTESTINE, 0, 0.15f, 1, 0})).anatomy(12).throughGut());
        // no stomach behind the mouth (only a heart): it can't feed
        Genome heartOnly = g.withOrgans(new Organs(new float[]{7202, Organs.HEART, 0, 0.05f, 1, 0.5f}));
        assertFalse(heartOnly.anatomy(12).feeds());
        assertSame(Organs.FOUNDER, Organs.decode(heartOnly.organs().encode(), 0), "a saved set without any stomach falls back to the founder's");
        OrganismsTest.Tank rich = new OrganismsTest.Tank(16, 1.0);
        Population p = new Population(7);
        p.add(8, 8, 8, 0.15f, Population.capacity(0.15f) * 0.5f, 0, heartOnly, false);
        for (int t = 0; t < 400; t++) p.tick(rich, ONE);
        assertEquals(0, p.gut(0), 1e-6, "nothing comes in");
    }

    @Test
    void aSecondChamberDigestsWhatTheFirstMissed() {
        OrganismsTest.Tank empty = new OrganismsTest.Tank(16, 0);
        Genome one = with(Genome.founder(0.3), Genome.Trait.CILIA_POWER, 0f, Genome.Trait.REPAIR, 0f);
        Genome two = one.withOrgans(Organs.FOUNDER.with(new float[]{7300, Organs.STOMACH, 0, 0.15f, 1, 0}));
        float[] gained = new float[2];
        Genome[] genomes = {one, two};
        for (int k = 0; k < 2; k++) {
            Population p = new Population(8);
            float cap = Population.capacity(0.2f);
            p.add(8, 8, 8, 0.2f, cap * 0.1f, 0, genomes[k], false);
            p.gut[0] = cap * 0.3f;
            p.gutQuality[0] = 0.5f;
            for (int t = 0; t < 4000; t++) p.tick(empty, ONE);
            gained[k] = p.energy(0);
        }
        assertTrue(gained[1] > gained[0] + 0.05f * Population.capacity(0.2f) * 0.3f, "the second chamber gets more out: " + java.util.Arrays.toString(gained));
    }

    @Test
    void nutrientsReachBigBodiesOnlyWithAHeartFlatOnesWithout() {
        OrganismsTest.Tank rich = new OrganismsTest.Tank(32, 1.0);
        // (a body this big would die of cancer within the test without full tumour suppression)
        Genome big = with(Genome.founder(0.3), Genome.Trait.MAX_SIZE, 0.8f, Genome.Trait.SUPPRESSION, 1f);
        Genome hearted = big.withOrgans(Organs.FOUNDER.with(new float[]{7400, Organs.HEART, 0, 0.06f, 1, 0.8f}));
        Genome flat = withBody(big, new Body(Body.node(0.5f, 0.05f, 0.5f, 1, 0, 0, Innovations.BODY_ROOT), new float[0]));
        float[] supply = new float[3];
        Genome[] genomes = {big, hearted, flat};
        for (int k = 0; k < 3; k++) {
            Population p = new Population(9);
            p.add(16, 16, 16, 0.7f, Population.capacity(0.7f) * 0.9f, 0, genomes[k], false);
            for (int t = 0; t < 8; t++) p.tick(rich, ONE);
            supply[k] = p.supply(0)[0];
        }
        assertTrue(supply[0] < 0.6f, "a thick big body is beyond diffusion: " + java.util.Arrays.toString(supply));
        assertEquals(1, supply[1], 1e-4, "a heart reaches it");
        assertEquals(1, supply[2], 1e-4, "a flat one needs none");
        // short supply wears it
        Population p = new Population(10);
        p.add(16, 16, 16, 0.7f, Population.capacity(0.7f) * 0.9f, 0, with(big, Genome.Trait.REPAIR, 0f), false);
        Population q = new Population(10);
        q.add(16, 16, 16, 0.7f, Population.capacity(0.7f) * 0.9f, 0, with(hearted, Genome.Trait.REPAIR, 0f), false);
        for (int t = 0; t < 2000; t++) {
            p.tick(rich, ONE);
            q.tick(rich, ONE);
        }
        assertFalse(p.dead(0) || q.dead(0), "died: " + p.dead(0) + java.util.Arrays.toString(p.damageDeaths()) + " " + p.energy(0) + " / " + q.dead(0) + java.util.Arrays.toString(q.damageDeaths()) + " " + q.energy(0) + " " + q.burden(0) + " " + q.cancerDeaths());
        assertTrue(p.damage(0)[0] > 2 * q.damage(0)[0], "starved tissue: " + p.damage(0)[0] + " vs " + q.damage(0)[0]);
        // a faster heart wears faster
        Organs.Anatomy a = hearted.anatomy(12);
        assertEquals(Organs.HEART, a.type(1));
    }

    @Test
    void externalDigestionLosesMoreInOpenWater() {
        OrgansTest.Recording rich = new OrgansTest.Recording(32, 1.0);
        Genome g = OrgansTest.link(with(Genome.founder(0.3), Genome.Trait.EVERSIBLE, 1f, Genome.Trait.BUOYANCY, 0.5f, Genome.Trait.CILIA_POWER, 0f),
                Genome.IN_ONE, Genome.OUT_EVERT, 1);
        float[] gained = new float[2];
        double[] lost = new double[2];
        double[] heights = {0.5, 16};
        for (int k = 0; k < 2; k++) {
            OrgansTest.Recording tank = new OrgansTest.Recording(32, 1.0);
            Population p = new Population(11);
            p.add(16, heights[k], 16, 0.2f, Population.capacity(0.2f) * 0.3f, 0, g, false);
            for (int t = 0; t < 200; t++) p.tick(tank, ONE);
            assertEquals(1, p.eversion(0), 1e-6);
            float before = p.energy(0);
            double excreted = tank.excreted;
            for (int t = 0; t < 400; t++) p.tick(tank, ONE);
            gained[k] = p.energy(0) - before;
            lost[k] = tank.excreted - excreted;
        }
        assertTrue(gained[0] > gained[1], "pressed against the floor it keeps more: " + java.util.Arrays.toString(gained));
        assertTrue(lost[1] > lost[0], "and loses less to the water: " + java.util.Arrays.toString(lost));
    }

    @Test
    void genomesWithAnAgeSensorMigrate() {
        // layout -8: today's trait count, 22 fixed nodes (13 sensors, 9 outputs), links age -> split and age -> turn;
        // the old age limit at its maximum and the stomach trait at 0.5
        int traits = Genome.Trait.values().length;
        java.util.List<Float> v = new java.util.ArrayList<>();
        v.add(-8f);
        v.add((float) traits);
        for (int k = 0; k < traits; k++) {
            Genome.Trait t = Genome.Trait.values()[k];
            v.add(t == Genome.Trait.REPAIR ? 96000f : t == Genome.Trait.STRETCH ? 0.5f : (float) t.initial);
        }
        v.add(22f);
        v.add(2f);
        for (int n = 0; n < 22; n++) {
            v.add(0f);
            v.add((float) n);
        }
        // age (2) -> split (old 15), age (2) -> turn (old 14)
        for (float x : new float[]{2, 15, 1f, 0.5f, 1000, 2, 14, 0.8f, 0.2f, 1001}) v.add(x);
        for (float x : Body.SINGLE.encode()) v.add(x);
        for (float x : Switches.FOUNDER.encode()) v.add(x);
        for (float x : Openings.FOUNDER.encode()) v.add(x);
        float[] in = new float[v.size()];
        for (int k = 0; k < in.length; k++) in[k] = v.get(k);
        long[] before = Genome.ageMigration();
        Genome g = Genome.decode(in, Genome.Limits.DEFAULT, new Innovations());
        assertNotNull(g);
        assertEquals(Genome.IN_SIZE, g.from[0], "age read by a maturity output now reads size");
        assertEquals(Genome.OUT_SPLIT, g.to[0]);
        assertEquals(Genome.IN_DAMAGE, g.from[1], "otherwise damage");
        assertEquals(Genome.OUT_TURN, g.to[1]);
        long[] after = Genome.ageMigration();
        assertEquals(1, after[0] - before[0]);
        assertEquals(1, after[1] - before[1]);
        assertEquals(1, after[2] - before[2]);
        assertEquals(1, g.trait(Genome.Trait.REPAIR), 1e-6, "a long age limit becomes a high repair investment");
        assertEquals(0.5, Genome.repairFromAge(24000), 1e-6);
        assertEquals(Genome.Trait.STRETCH.initial, g.trait(Genome.Trait.STRETCH), 1e-6);
        assertEquals(0.5f, g.anatomy(12).firstChamber(), 1e-5, "the old stomach trait becomes the stomach organ");
        // and today's layout saves and loads as is
        assertArrayEquals(g.encode(), Genome.decode(g.encode(), Genome.Limits.DEFAULT, new Innovations()).encode());
    }

    @Test
    void organsMutateRecombineAndSave() {
        java.util.random.RandomGenerator random = java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(12);
        Genome.Limits limits = new Genome.Limits(Genome.FIXED + 8, 64, 0.2, 0.25, 8);
        Innovations innovations = new Innovations();
        Genome g = Genome.founder(0.3, "worm");
        boolean[] gained = new boolean[3];
        for (int k = 0; k < 20000; k++) {
            g = g.mutate(random, limits, innovations);
            Organs o = g.organs();
            assertTrue(o.count() >= 1 && o.count() <= Organs.MAX && o.count(Organs.STOMACH) >= 1);
            for (int j = 0; j < o.count(); j++) {
                assertTrue(o.node(j) < g.body().nodeCount());
                gained[o.type(j)] = true;
            }
            if (k % 2000 == 0) assertArrayEquals(g.encode(), Genome.decode(g.encode(), limits, innovations).encode());
        }
        assertTrue(gained[1] && gained[2], "intestines and hearts should evolve");
        Genome child = Genome.cross(g, Genome.founder(0.6, "worm"), random, limits);
        assertTrue(child.organs().count(Organs.STOMACH) >= 1);
        assertTrue(Genome.distance(g, Genome.founder(0.3, "worm")) > 0);
    }

    @Test
    void outOfTheWaterTheyFallAndDryOut() {
        // water up to y 10; a bank of land (solid up to y 12) for x < 8; air above
        OrganismsTest.Tank shore = new OrganismsTest.Tank(16, 1.0) {
            @Override
            public Medium medium(int x, int y, int z) {
                if (x < 0 || z < 0 || x >= 16 || z >= 16 || y < 0) return Medium.SOLID;
                if (x < 8 && y < 12) return Medium.SOLID;
                return y < 10 ? Medium.WATER : Medium.AIR;
            }
        };
        Population p = new Population(13);
        int land = p.add(4.5, 15, 8.5, 0.15f, Population.capacity(0.15f) * 0.9f, 0, Genome.founder(0.3), false);
        int sea = p.add(12.5, 15, 8.5, 0.15f, Population.capacity(0.15f) * 0.9f, 0, Genome.founder(0.4), false);
        long landId = p.id(land), seaId = p.id(sea);
        boolean wasDry = false;
        for (int t = 0; t < 200; t++) {
            p.tick(shore, ONE);
            wasDry |= p.outOfWater(0);
        }
        assertTrue(wasDry, "it can be out of the water");
        int seaIndex = -1, landIndex = -1;
        for (int i = 0; i < p.count(); i++) {
            if (p.id(i) == seaId) seaIndex = i;
            if (p.id(i) == landId) landIndex = i;
        }
        assertTrue(p.y(landIndex) >= 12 && p.y(landIndex) < 12.5, "it fell onto the bank: " + p.y(landIndex));
        assertFalse(p.outOfWater(seaIndex), "the other fell back into the water");
        for (int t = 0; t < 4000 && !p.dead(landIndex); t++) p.tick(shore, ONE);
        assertTrue(p.dead(landIndex), "stranded, it dries out and dies");
        assertEquals(1, p.strandedDeaths());
        assertFalse(p.dead(seaIndex), "in the water it lives");
    }
}
