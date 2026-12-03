package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

class BodyTest {
    private static final float[] ZERO = new float[3];

    /** A test control: every muscle excited by a square wave (on, then off, each {@code half} ticks), with given speeds. */
    private record Square(int ramp, int relax, int half) implements MuscleControl {
        @Override
        public int minRampTicks() {
            return ramp;
        }

        @Override
        public int minRelaxTicks() {
            return relax;
        }

        @Override
        public void excite(Phenotype body, BodyState state, float[] network, int offset, int nodes) {
            float e = network[0];
            for (int j = 1; j < body.n; j++) state.excitation[j] = e;
        }
    }

    private static float distance(BodyState st, float[] start, float[] end) {
        float dx = end[0] - start[0], dy = end[1] - start[1], dz = end[2] - start[2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Runs a body in still water under a control for some ticks; returns how far it went (blocks). */
    private static float swim(Phenotype ph, MuscleControl control, int half, int ticks) {
        BodyState st = new BodyState(ph);
        float[] network = new float[1], pos = new float[3];
        for (int t = 0; t < ticks; t++) {
            network[0] = (t / half) % 2 == 0 ? 1 : 0;
            BodyPhysics.full(ph, st, 0.3f, ZERO, ZERO, 1, control, network, 0, 1);
            for (int k = 0; k < 3; k++) pos[k] += st.velocity[k];
        }
        return distance(st, new float[3], pos);
    }

    @Test
    void bodyGraphsGrowSegmentedBilateralAndRadialBodies() {
        Phenotype worm = Body.preset("worm", Genome.FIXED).phenotype(12), paddler = Body.preset("paddler", Genome.FIXED).phenotype(12),
                radial = Body.preset("radial", Genome.FIXED).phenotype(12);
        assertEquals(5, worm.n, "a node repeating itself to its recursion limit");
        for (int p = 1; p < worm.n; p++) {
            assertEquals(p - 1, worm.parent[p], "segments in a chain");
            assertTrue(worm.half[p * 3] < worm.half[(p - 1) * 3], "segments taper");
        }
        assertEquals(3, paddler.n);
        BodyState ps = new BodyState(paddler);
        // mirror images: the two paddles sit at opposite z, same x and y
        assertEquals(ps.position[3], ps.position[6], 1e-5);
        assertEquals(ps.position[4], ps.position[7], 1e-5);
        assertEquals(ps.position[5], -ps.position[8], 1e-5);
        assertTrue(Math.abs(ps.position[5]) > 0.1);
        assertEquals(6, radial.n, "a disc and five arms");
        BodyState rs = new BodyState(radial);
        // arms evenly round the disc: 72 degrees apart (their distances follow the disc's square outline)
        double[] angles = new double[5];
        for (int p = 1; p < 6; p++) angles[p - 1] = Math.atan2(rs.position[p * 3 + 2] - rs.position[2], rs.position[p * 3] - rs.position[0]);
        for (int p = 1; p < 5; p++) {
            double step = ((angles[p - 1] - angles[p]) % (2 * Math.PI) + 2 * Math.PI) % (2 * Math.PI);
            assertEquals(2 * Math.PI / 5, Math.min(step, 2 * Math.PI - step), 0.12, "arms evenly round the disc");
        }
        for (Phenotype ph : new Phenotype[]{worm, paddler, radial}) {
            float total = 0;
            for (int p = 0; p < ph.n; p++) total += ph.volume[p];
            assertEquals(1, total, 1e-4, "volumes add up to the organism's own");
        }
        // thin parts stay boxes, never planes
        assertTrue(paddler.half[1 * 3 + 2] > 0 && paddler.half[1 * 3 + 2] < paddler.half[1 * 3] / 5, "a thin paddle");
        assertEquals(3, Body.preset("worm", Genome.FIXED).phenotype(3).n, "the part cap");
        assertFalse(Body.SINGLE.phenotype(12).jointed(), "the original body is one part");
    }

    @Test
    void bodiesMutateWithinTheirCapsAndSurviveSaving() {
        RandomGenerator random = RandomGeneratorFactory.of("L64X128MixRandom").create(17);
        // (a floor on the mutation rate: at 0 it would stop mutating for good)
        Genome.Limits limits = new Genome.Limits(24, 64, 0.02, 0.5, 9);
        Genome g = Genome.founder(0.4);
        int jointed = 0;
        for (int k = 0; k < 20000; k++) {
            g = g.mutate(random, limits);
            Body b = g.body();
            assertTrue(b.nodeCount() <= Body.MAX_NODES && b.connectionCount() <= Body.MAX_CONNECTIONS);
            Phenotype ph = b.phenotype(limits.maxParts());
            assertTrue(ph.n >= 1 && ph.n <= 9, "parts " + ph.n);
            for (float h : ph.half) assertTrue(h > 0 && Float.isFinite(h));
            if (ph.jointed()) jointed++;
            if (k % 500 == 0) {
                Genome back = Genome.decode(g.encode(), limits);
                assertNotNull(back);
                assertArrayEquals(g.encode(), back.encode(), "round trip");
                assertEquals(b, back.body());
            }
        }
        assertTrue(jointed > 1000, "jointed bodies should evolve from one-part founders (" + jointed + ")");
        // genomes saved before bodies existed are one part
        float[] encoded = Genome.founder(0.2, "worm").encode();
        encoded[0] = -2;
        int bodyLength = Genome.founder(0.2, "worm").body().encodedLength();
        float[] old = java.util.Arrays.copyOf(encoded, encoded.length - bodyLength);
        assertSame(Body.SINGLE, Genome.decode(old, limits).body());
    }

    @Test
    void aFastPowerStrokeAndSlowRecoveryGiveNetThrust() {
        // the paddler, every muscle driven by the same square wave; only the muscle speeds differ
        Phenotype ph = Body.preset("paddler", Genome.FIXED).phenotype(12);
        float asymmetric = swim(ph, new Square(30, 150, 400), 400, 8000);
        float symmetric = swim(ph, new Square(90, 90, 400), 400, 8000);
        assertTrue(asymmetric > 3 * symmetric && asymmetric > 0.2f,
                "asymmetric strokes went " + asymmetric + " blocks, symmetric ones " + symmetric);
    }

    @Test
    void currentsCarryEveryPartAndStillMusclesAddNothing() {
        // the current (and cilia, buoyancy) carry the body directly; with muscles still the physics adds nothing
        Phenotype ph = Body.preset("radial", Genome.FIXED).phenotype(12);
        BodyState st = new BodyState(ph);
        float[] current = {0.01f, 0, -0.005f}, network = new float[1];
        for (int t = 0; t < 400; t++) BodyPhysics.full(ph, st, 0.3f, current, ZERO, 1, new Square(60, 160, 1000), network, 0, 1);
        // (only what the arms settling under their own weight stirred up, at the start: a few hundred-thousandths)
        for (int k = 0; k < 3; k++) assertEquals(0, st.velocity[k], 1e-4);
        // in a population: drifting with the current exactly, like a one-part organism
        Population p = new Population(3);
        Genome g = Genome.founder(0.5, "radial");
        g.traits[Genome.Trait.CILIA_POWER.ordinal()] = 0;
        p.add(0, 0, 0, 0.3f, Population.capacity(0.3f) * 0.5f, 0, g, false);
        OrganismsTest.Tank drift = new OrganismsTest.Tank(1000, 0) {
            @Override
            public Medium medium(int x, int y, int z) {
                return Medium.WATER;
            }

            @Override
            public void current(double x, double y, double z, long time, float[] out) {
                out[0] = 0.01f;
                out[1] = 0;
                out[2] = -0.005f;
            }
        };
        Population.Rules rules = new Population.Rules(4, 1, Genome.Limits.DEFAULT);
        for (int t = 0; t < 400; t++) p.tick(drift, rules);
        assertEquals(400 * 0.01, p.x(0), 0.1);
        assertEquals(400 * -0.005, p.z(0), 0.1);
    }

    @Test
    void preNeuralMusclesAreSlowAndSignalsCrawlJointByJoint() {
        Phenotype worm = Body.preset("worm", Genome.FIXED).phenotype(12);
        BodyState st = new BodyState(worm);
        float[] network = new float[32];
        network[Genome.FIXED] = 1; // the rhythm node, switched fully on
        int[] reached = new int[worm.n];
        java.util.Arrays.fill(reached, -1);
        float firstAt60 = 0;
        for (int t = 1; t <= 1200; t++) {
            BodyPhysics.full(worm, st, 0.3f, ZERO, ZERO, 1, PreNeuralControl.INSTANCE, network, 0, 32);
            for (int j = 1; j < worm.n; j++) if (reached[j] < 0 && st.activation[j] > 0.3f) reached[j] = t;
            if (t == 20) assertTrue(st.activation[1] < 0.25f, "a muscle contracted within a second: " + st.activation[1]);
            if (t == 120) firstAt60 = st.activation[1];
        }
        assertTrue(firstAt60 < 0.9f, "contraction should still be ramping after 6 s: " + firstAt60);
        for (int j = 2; j < worm.n; j++) {
            assertTrue(reached[j] > reached[j - 1] + 5, "joint " + j + " should follow joint " + (j - 1) + " later: " + java.util.Arrays.toString(reached));
        }
    }

    @Test
    void theSimplifiedModelCarriesOnWithTheMeasuredAverages() {
        // a worm in still water, no cilia: full physics for a while, then simplified
        Population p = new Population(5);
        Genome g = Genome.founder(0.3, "worm");
        g.traits[Genome.Trait.CILIA_POWER.ordinal()] = 0;
        g.traits[Genome.Trait.BUOYANCY.ordinal()] = 0;
        g.traits[Genome.Trait.REPAIR.ordinal()] = 1;
        g.traits[Genome.Trait.METABOLISM.ordinal()] = 0.5f; // (ten minutes without food: a physics test, not a starvation one)
        p.add(0, 0, 0, 0.3f, Population.capacity(0.3f), 0, g, false);
        OrganismsTest.Tank still = new OrganismsTest.Tank(2000, 0) {
            @Override
            public Medium medium(int x, int y, int z) {
                return Medium.WATER;
            }

            @Override
            public void current(double x, double y, double z, long time, float[] out) {
                out[0] = out[1] = out[2] = 0;
            }
        };
        Population.Rules rules = new Population.Rules(4, 1, Genome.Limits.DEFAULT);
        for (int t = 0; t < 4000; t++) p.tick(still, rules);
        double x0 = p.x(0), y0 = p.y(0), z0 = p.z(0);
        for (int t = 0; t < 4000; t++) p.tick(still, rules);
        // horizontal only: buoyancy (fat stored, then burnt, with no food in the tank) moves it up and down
        double full = Math.hypot(p.x(0) - x0, p.z(0) - z0);
        BodyState st = p.body(0);
        float averaged = (float) Math.sqrt(st.averageSwim[0] * st.averageSwim[0] + st.averageSwim[1] * st.averageSwim[1] + st.averageSwim[2] * st.averageSwim[2]) * 0.3f;
        assertTrue(averaged > 0);
        still.detail = false;
        double x1 = p.x(0), y1 = p.y(0), z1 = p.z(0);
        for (int t = 0; t < 4000; t++) p.tick(still, rules);
        double simplified = Math.hypot(p.x(0) - x1, p.z(0) - z1);
        assertEquals(1, p.simplified());
        assertTrue(simplified > 0 && simplified < 4000 * averaged * 1.5 + 0.05, "simplified " + simplified + ", averaged speed " + averaged + ", full " + full);
        // (muscles alone move it only a fraction of a block in this time, so the two agree only roughly)
        assertTrue(simplified > full * 0.1 && simplified < full * 10 + 0.05, "simplified " + simplified + " vs full " + full);
    }

    /** Tick cost of jointed organisms, full and simplified, at 10, 100 and 1000. Run with {@code ./gradlew perfTest}. */
    @Test
    @Tag("perf")
    void tickCost() {
        StringBuilder report = new StringBuilder("jointed organism tick cost (no world):\n");
        for (String plan : new String[]{"worm", "radial"}) {
            for (int mode = 0; mode < 3; mode++) {
                boolean detail = mode < 2;
                BodyPhysics.partCollisions = mode == 0;
                for (int n : new int[]{10, 100, 1000}) {
                    OrganismsTest.Tank tank = new OrganismsTest.Tank(64, 0.33);
                    tank.detail = detail;
                    Population p = new Population(n);
                    for (int k = 0; k < n; k++) p.spawn(2 + (k * 7.31) % 60, 2 + (k * 3.77) % 60, 2 + (k * 5.13) % 60, k / (double) n, plan);
                    Population.Rules rules = new Population.Rules(4, n, Genome.Limits.DEFAULT);
                    for (int t = 0; t < 400; t++) p.tick(tank, rules);
                    long sum = 0, worst = 0;
                    int ticks = 1000;
                    for (int t = 0; t < ticks; t++) {
                        long s = System.nanoTime();
                        p.tick(tank, rules);
                        long e = System.nanoTime() - s;
                        sum += e;
                        worst = Math.max(worst, e);
                    }
                    report.append(String.format(java.util.Locale.ROOT, "  %-6s %-22s %5d organisms (%d parts each): %.4f ms/tick mean, %.3f ms worst%n",
                            plan, mode == 0 ? "full, part collisions" : mode == 1 ? "full, centre only" : "simplified", n, Body.preset(plan, Genome.FIXED).phenotype(12).n, sum / 1e6 / ticks, worst / 1e6));
                }
            }
        }
        BodyPhysics.partCollisions = true;
        System.out.println(report);
    }
}
