package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An audit of bodies and movement (3 December 2026): walls, floors, the surface, currents at coasts, the simplified
 * model's averages, and conservation in the body physics.
 */
class BodyAuditTest {
    private static final float[] ZERO = new float[3];

    /** A tank of water with air above {@code surface} (solid outside 0..size), a chosen current, no food. */
    static class Pool extends OrganismsTest.Tank {
        final int surface;
        final float[] flow;

        Pool(int size, int surface, float... flow) {
            super(size, 0);
            this.surface = surface;
            this.flow = flow.length == 3 ? flow : new float[3];
        }

        @Override
        public Medium medium(int x, int y, int z) {
            if (x < 0 || y < 0 || z < 0 || x >= size || z >= size || y >= size + 4) return Medium.SOLID;
            return y >= surface ? Medium.AIR : Medium.WATER;
        }

        @Override
        public void current(double x, double y, double z, long time, float[] out) {
            System.arraycopy(flow, 0, out, 0, 3);
        }
    }

    @Test
    void aBounceTurnsBackOnlyWhatPointsIntoTheFace() {
        // crossing upwards (into the cell above): a heading pointing up is turned down, one pointing down is kept
        assertEquals(-0.5f, Population.reflect(0.5f, true));
        assertEquals(-0.5f, Population.reflect(-0.5f, true));
        assertEquals(0.5f, Population.reflect(-0.5f, false));
        assertEquals(0.5f, Population.reflect(0.5f, false));
        // a body's velocity: an approach comes back at 0.3, a body already leaving keeps going
        assertEquals(-0.3f, Population.bounce(1, true), 1e-6);
        assertEquals(-1f, Population.bounce(-1, true), 1e-6);
        assertEquals(0.3f, Population.bounce(-1, false), 1e-6);
    }

    /**
     * Share of the time blobs spend within half a block of the down-current wall, sinking a little, swimming with
     * random headings against a weak current.
     */
    static double wallShare(long seed) {
        Pool pool = new Pool(6, 6, 0.006f, 0, 0);
        Population p = new Population(seed);
        Genome g = Genome.founder(0.3);
        g.traits[Genome.Trait.BUOYANCY.ordinal()] = -0.3f;
        g.traits[Genome.Trait.CILIA_POWER.ordinal()] = 1;
        g.traits[Genome.Trait.METABOLISM.ordinal()] = 0.2f;
        g.traits[Genome.Trait.REPAIR.ordinal()] = 1;
        for (int k = 0; k < 100; k++) p.add(0.5 + (k * 0.37) % 5, 1 + (k * 0.53) % 4, 0.5 + (k * 0.71) % 5, 0.2f, Population.capacity(0.2f), 0, g, false);
        Population.Rules rules = new Population.Rules(4, 1000, Genome.Limits.DEFAULT);
        long near = 0, all = 0;
        for (int t = 0; t < 3000; t++) {
            p.tick(pool, rules);
            if (t < 500) continue;
            for (int i = 0; i < p.count(); i++) {
                if (p.dead(i)) continue;
                all++;
                if (p.x(i) > 5.5) near++;
            }
        }
        return near / (double) all;
    }

    @Test
    void swimmersDontHugTheWall() {
        // a twelfth of the pool lies within half a block of the wall. Before the fix a bounce flipped the heading
        // whichever way it pointed, so every other bounce turned a blob swimming away back into the wall (measured when
        // fixed: 12.7% of the time there before, 12.0% after; a small effect: what piles organisms on coasts is the
        // current, below). Slower cilia since then leave them a little more at the mercy of the current
        double share = wallShare(7);
        System.out.println("blobs within half a block of the wall: " + share);
        assertTrue(share < 0.2, "share of time at the wall " + share);
    }

    @Test
    void floatersRestAtTheSurfaceInsteadOfBobbingOutAndDrying() {
        Pool pool = new Pool(6, 4);
        Population p = new Population(3);
        Genome g = Genome.founder(0.6);
        g.traits[Genome.Trait.BUOYANCY.ordinal()] = 1; // strongly buoyant: it rises to the surface
        g.traits[Genome.Trait.CILIA_POWER.ordinal()] = 0; // (and drifts: no swimming down again)
        g.traits[Genome.Trait.REPAIR.ordinal()] = 1;
        p.add(3, 1, 3, 0.2f, Population.capacity(0.2f), 0, g, false);
        Population.Rules rules = new Population.Rules(4, 10, Genome.Limits.DEFAULT);
        int dryTicks = 0;
        for (int t = 0; t < 3000; t++) {
            p.tick(pool, rules);
            for (int i = 0; i < p.count(); i++) if (p.outOfWater(i)) dryTicks++;
        }
        assertTrue(p.count() >= 1);
        for (int i = 0; i < p.count(); i++) assertFalse(p.dead(i));
        assertTrue(p.y(0) > 3.8 && p.y(0) < 4, "at the surface: " + p.y(0));
        assertEquals(0, dryTicks, "ticks spent out of the water");
        assertEquals(0, p.strandedDeaths());
    }

    /** A basin: a round lake of radius 60 round the origin, shelving to 20 blocks deep. */
    private static double lakeDepth(double x, double z) {
        return Math.clamp((60 - Math.hypot(x, z)) * 0.5, 0, 20);
    }

    /** Share of passive tracers within 6 blocks of the shore after drifting at the surface for a while. */
    private static double coastShare(Currents.Column column) {
        Currents c = new Currents(12345);
        RandomGenerator r = RandomGeneratorFactory.of("L64X128MixRandom").create(1);
        int n = 1000;
        double[] x = new double[n], z = new double[n];
        for (int k = 0; k < n; k++) {
            do {
                x[k] = r.nextDouble() * 120 - 60;
                z[k] = r.nextDouble() * 120 - 60;
            } while (Math.hypot(x[k], z[k]) >= 59);
        }
        float[] v = new float[3];
        for (int step = 0; step < 2000; step++) {
            for (int k = 0; k < n; k++) {
                c.at(x[k], z[k], 0, step * 4L, v, column);
                double nx = x[k] + v[0] * 4, nz = z[k] + v[2] * 4;
                // drifting into the shore stops them there (as a bounce does organisms)
                if (lakeDepth(nx, nz) > 0) {
                    x[k] = nx;
                    z[k] = nz;
                }
            }
        }
        int coast = 0;
        for (int k = 0; k < n; k++) if (Math.hypot(x[k], z[k]) > 54) coast++;
        return coast / (double) n;
    }

    @Test
    void currentsRunAlongCoastsInsteadOfPilingDriftersAgainstThem() {
        // the coastal band holds about a fifth of the lake's area; tracers spread evenly at first
        double before = coastShare(null), after = coastShare(BodyAuditTest::lakeDepth);
        System.out.println("tracers within 6 blocks of the shore: currents blind to the coast " + before + ", following it " + after);
        assertTrue(before > 0.5, "currents that ignore the coast should pile drifters on the shore: " + before);
        assertTrue(after < 0.3, "currents that follow the coast should leave drifters spread out: " + after);
        // no flow into the shore: at the waterline the current runs along it
        Currents c = new Currents(12345);
        float[] v = new float[3];
        double into = 0, along = 0;
        for (int a = 0; a < 72; a++) {
            double angle = a * Math.PI / 36, x = Math.cos(angle) * 59.5, z = Math.sin(angle) * 59.5;
            c.at(x, z, 0, 0, v, BodyAuditTest::lakeDepth);
            double normal = v[0] * Math.cos(angle) + v[2] * Math.sin(angle), tangent = -v[0] * Math.sin(angle) + v[2] * Math.cos(angle);
            into += Math.abs(normal);
            along += Math.abs(tangent);
        }
        assertTrue(into < 0.25 * along, "at the waterline the flow should run along the shore: into it " + into + ", along it " + along);
    }

    @Test
    void verticalDriftFadesAtTheSurfaceAndFloor() {
        Currents c = new Currents(99);
        float[] v = new float[3];
        double strongest = 0;
        for (int k = 0; k < 50; k++) {
            double x = k * 37.0, z = k * 11.0;
            c.at(x, z, 0, 0, v, (a, b) -> 20);
            assertEquals(0, v[1], 1e-7, "no upwelling through the surface");
            c.at(x, z, 20, 0, v, (a, b) -> 20);
            assertEquals(0, v[1], 1e-7, "no downwelling into the floor");
            c.at(x, z, 10, 0, v, (a, b) -> 20);
            strongest = Math.max(strongest, Math.abs(v[1]));
        }
        assertTrue(strongest > 1e-4, "mid-water still up- and downwells");
    }

    /** Water with a floor at y = 0 and a wall at x = 8 (solid for x >= 8). */
    static final class Corner implements Habitat {
        @Override
        public Medium medium(int x, int y, int z) {
            return x >= 8 || y < 0 ? Medium.SOLID : Medium.WATER;
        }

        @Override
        public float food(int x, int y, int z) {
            return 0;
        }

        @Override
        public float eat(int x, int y, int z, float amount) {
            return 0;
        }

        @Override
        public void current(double x, double y, double z, long time, float[] out) {
            out[0] = out[1] = out[2] = 0;
        }

        @Override
        public void deposit(int x, int y, int z, float size) {
        }
    }

    @Test
    void theSimplifiedModelDoesntLearnContactsAsSwimming() {
        // a body pressed into a corner by a current and its own sinking: its muscles still. The contacts cancel the
        // current each tick; that must not end up in the averages the simplified model swims with
        Phenotype ph = Body.preset("radial", Genome.FIXED).phenotype(12);
        BodyState st = new BodyState(ph);
        Corner corner = new Corner();
        float[] current = {0.02f, 0, 0}, slip = {0, -0.005f, 0}, network = new float[1];
        double[] at = {7.4, 0.4, 5.5};
        float s = 0.3f;
        for (int t = 0; t < 3000; t++) {
            BodyPhysics.full(ph, st, s, current, slip, 1, PreNeuralControl.INSTANCE, network, 0, 1);
            BodyPhysics.collide(ph, st, s, at[0], at[1], at[2], current, slip, corner);
            at[0] += current[0] + slip[0] + st.velocity[0] + st.push[0];
            at[1] += current[1] + slip[1] + st.velocity[1] + st.push[1];
            at[2] += current[2] + slip[2] + st.velocity[2] + st.push[2];
        }
        assertTrue(at[0] < 8 && at[1] > -0.05, "held by the wall and floor: " + at[0] + " " + at[1]);
        float swim = (float) Math.sqrt(st.averageSwim[0] * st.averageSwim[0] + st.averageSwim[1] * st.averageSwim[1] + st.averageSwim[2] * st.averageSwim[2]) * s;
        assertTrue(swim < 0.001f, "averaged swimming (blocks/tick) learnt from contacts: " + swim);
    }

    @Test
    void dragOnlyTakesEnergyAway() {
        // a jointed body set moving and spinning, muscles still: its kinetic energy only falls
        for (String plan : new String[]{"worm", "paddler", "radial"}) {
            Phenotype ph = Body.preset(plan, Genome.FIXED).phenotype(12);
            BodyState st = new BodyState(ph);
            BodyPhysics.full(ph, st, 0.3f, ZERO, ZERO, 1, PreNeuralControl.INSTANCE, new float[1], 0, 1);
            st.velocity[0] = 0.05f;
            st.velocity[1] = -0.02f;
            st.spin[1] = 0.1f;
            st.spin[2] = -0.05f;
            double last = Double.MAX_VALUE;
            for (int t = 0; t < 200; t++) {
                BodyPhysics.full(ph, st, 0.3f, ZERO, ZERO, 1, PreNeuralControl.INSTANCE, new float[1], 0, 1);
                double e = st.mass * (st.velocity[0] * st.velocity[0] + st.velocity[1] * st.velocity[1] + st.velocity[2] * st.velocity[2])
                        + st.inertia * (st.spin[0] * st.spin[0] + st.spin[1] * st.spin[1] + st.spin[2] * st.spin[2]);
                assertTrue(e <= last * (1 + 1e-4) + 1e-12, plan + ": energy rose at tick " + t + ": " + last + " -> " + e);
                last = e;
            }
        }
    }

    @Test
    void contactsNeverAddEnergy() {
        // bodies thrown at the floor and a wall from many angles: after each contact the kinetic energy is no higher
        RandomGenerator r = RandomGeneratorFactory.of("L64X128MixRandom").create(4);
        Corner corner = new Corner();
        for (String plan : new String[]{"worm", "paddler", "radial"}) {
            Phenotype ph = Body.preset(plan, Genome.FIXED).phenotype(12);
            for (int trial = 0; trial < 40; trial++) {
                BodyState st = new BodyState(ph);
                for (int k = 0; k < 4; k++) st.q[k] = (float) r.nextGaussian();
                float len = (float) Math.sqrt(st.q[0] * st.q[0] + st.q[1] * st.q[1] + st.q[2] * st.q[2] + st.q[3] * st.q[3]);
                for (int k = 0; k < 4; k++) st.q[k] /= len;
                BodyPhysics.full(ph, st, 0.4f, ZERO, ZERO, 1, PreNeuralControl.INSTANCE, new float[1], 0, 1);
                st.velocity[0] = (float) r.nextDouble() * 0.1f;
                st.velocity[1] = -(float) r.nextDouble() * 0.1f;
                st.spin[0] = (float) r.nextGaussian() * 0.1f;
                st.spin[2] = (float) r.nextGaussian() * 0.1f;
                double before = st.mass * (st.velocity[0] * st.velocity[0] + st.velocity[1] * st.velocity[1] + st.velocity[2] * st.velocity[2])
                        + st.inertia * (st.spin[0] * st.spin[0] + st.spin[1] * st.spin[1] + st.spin[2] * st.spin[2]);
                BodyPhysics.collide(ph, st, 0.4f, 7.75, 0.2, 5.5, ZERO, ZERO, corner);
                double after = st.mass * (st.velocity[0] * st.velocity[0] + st.velocity[1] * st.velocity[1] + st.velocity[2] * st.velocity[2])
                        + st.inertia * (st.spin[0] * st.spin[0] + st.spin[1] * st.spin[1] + st.spin[2] * st.spin[2]);
                assertTrue(after <= before * (1 + 1e-4) + 1e-12, plan + " trial " + trial + ": " + before + " -> " + after);
            }
        }
    }
}
