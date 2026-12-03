package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bodies for early animals (3 December 2026): hydrostatic muscles, tissue and skeletons, repeated units, glide and
 * radial symmetry, parts that appear after birth, and the Ediacaran body plans built from them.
 */
class EarlyAnimalsTest {
    private static final float[] ZERO = new float[3];

    /** A control exciting every muscle (the core's too) by a wave travelling from the core outwards. */
    record Wave(int ramp, int relax, int period, int lag) implements MuscleControl {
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
            int t = (int) network[0];
            for (int j = 0; j < body.n; j++) {
                int phase = Math.floorMod(t - body.depth[j] * lag, period);
                state.excitation[j] = phase < period / 2 ? 1 : 0;
            }
        }
    }

    /** Steps a body as the population does (full physics, contacts, move) under a wave; returns its path length and end. */
    private static double[] crawl(Phenotype ph, BodyState st, Habitat h, double[] at, float s, float sink, MuscleControl control, int ticks) {
        float[] slip = {0, -sink, 0}, network = new float[1];
        for (int t = 0; t < ticks; t++) {
            network[0] = t;
            BodyPhysics.full(ph, st, s, ZERO, slip, 1, control, network, 0, 1);
            BodyPhysics.collide(ph, st, s, at[0], at[1], at[2], ZERO, slip, h);
            at[0] += slip[0] + st.velocity[0] + st.push[0];
            at[1] += slip[1] + st.velocity[1] + st.push[1];
            at[2] += slip[2] + st.velocity[2] + st.push[2];
        }
        return at;
    }

    private static Phenotype plan(String name) {
        return Body.preset(name, Genome.FIXED).phenotype(12);
    }

    /** Each joint's anchor sits on its parent's attachment point (body frame, units of size). */
    private static void assertAttached(Phenotype ph, BodyState st, String what) {
        for (int p = 1; p < ph.n; p++) {
            int par = ph.parent[p];
            for (int r = 0; r < 3; r++) {
                float viaParent = st.position[par * 3 + r], viaChild = st.position[p * 3 + r];
                for (int c = 0; c < 3; c++) {
                    viaParent += st.rotation[par * 9 + r * 3 + c] * ph.attach[p * 3 + c] * st.dim[par * 3 + c];
                    viaChild += st.rotation[p * 9 + r * 3 + c] * ph.anchor[p * 3 + c] * st.dim[p * 3 + c];
                }
                assertEquals(viaParent, viaChild, 1e-4, what + ": part " + p + " came off its parent");
            }
        }
    }

    // ---------------------------------------------------------------- body plans

    @Test
    void ediacaranPlansAreExpressible() {
        Phenotype frond = plan("frond");
        assertTrue(frond.n >= 8, "holdfast, stalk segments and their blades: " + frond.n);
        int blades = 0;
        for (int p = 0; p < frond.n; p++) if (frond.units[p] > 1) blades++;
        assertTrue(blades >= 4, "blades of repeated branches: " + blades);
        Phenotype dickinsonia = plan("dickinsonia");
        assertEquals(1, dickinsonia.n);
        assertEquals(32, dickinsonia.units[0]);
        assertTrue(dickinsonia.unitGlide[0] > 0, "offset isomers: glide");
        assertTrue(dickinsonia.half[1] < 0.2f * dickinsonia.half[0] && dickinsonia.half[1] < 0.2f * dickinsonia.half[2], "flat");
        Phenotype tri = plan("tribrachidium");
        assertEquals(4, tri.n, "a disc and three arms");
        assertEvenlyRound(tri, 3);
        Phenotype cloudina = plan("cloudina");
        assertEquals(6, cloudina.n);
        // (an outer skeleton is a shell over the part since format -12)
        for (int p = 0; p < cloudina.n; p++) assertTrue(cloudina.cover(p, Integument.OUTER, Integument.SHELL) > 0.5f, "a mineral tube");
        Phenotype cup = plan("namacalathus");
        assertEquals(3, cup.n);
        assertTrue(cup.armour(2) > 0.5f, "a mineralised cup protects");
        Phenotype medusa = plan("medusa"), medusa4 = plan("medusa4");
        assertEquals(9, medusa.n);
        assertEquals(5, medusa4.n);
        assertEvenlyRound(medusa, 8);
        assertEvenlyRound(medusa4, 4);
        assertTrue(medusa.living() < 0.2f, "a jelly is mostly water: living share " + medusa.living());
        Phenotype crawler = plan("crawler");
        for (int p = 0; p < crawler.n; p++) assertTrue(crawler.hydro[p] > 0, "hydrostatic segments");
    }

    /** The children of the core sit evenly round it ({@code count} of them, 360/count degrees apart). */
    private static void assertEvenlyRound(Phenotype ph, int count) {
        BodyState st = new BodyState(ph);
        double[] angles = new double[count];
        int k = 0;
        for (int p = 1; p < ph.n && k < count; p++) {
            if (ph.parent[p] != 0) continue;
            angles[k++] = Math.atan2(st.position[p * 3 + 2] - st.position[2], st.position[p * 3] - st.position[0]);
        }
        assertEquals(count, k);
        java.util.Arrays.sort(angles);
        for (int i = 0; i < count; i++) {
            double step = (i + 1 < count ? angles[i + 1] : angles[0] + 2 * Math.PI) - angles[i];
            assertEquals(2 * Math.PI / count, step, 0.15, "evenly round: " + java.util.Arrays.toString(angles));
        }
    }

    @Test
    void ediacaranPlansAreStableInThePhysics() {
        for (String name : new String[]{"frond", "dickinsonia", "tribrachidium", "cloudina", "namacalathus", "medusa", "medusa4", "crawler"}) {
            Phenotype ph = plan(name);
            for (float s : new float[]{0.15f, 0.4f, 0.8f}) {
                BodyState st = new BodyState(ph);
                double[] at = {5.5, 1.5, 5.5};
                double lowest = Double.MAX_VALUE;
                Wave wave = new Wave(60, 160, 800, 40);
                for (int k = 0; k < 8; k++) {
                    crawl(ph, st, new CollisionTest.Floor(), at, s, 0.004f, wave, 50);
                    for (int r = 0; r < 3; r++) {
                        assertTrue(Double.isFinite(at[r]) && Math.abs(st.velocity[r]) < 0.2f, name + " at size " + s + " blew up: " + java.util.Arrays.toString(at));
                    }
                    if (k > 3) lowest = Math.min(lowest, CollisionTest.lowest(ph, st, s, at[1]));
                    assertAttached(ph, st, name);
                }
                // (resting on the floor, not sunk into it; thin parts may sit a hair low between sample points)
                assertTrue(lowest > -0.06, name + " at size " + s + " sank into the floor, to " + lowest);
                assertTrue(at[1] < 3, name + " at size " + s + " flew off: " + at[1]);
            }
        }
    }

    // ---------------------------------------------------------------- symmetry, sizes, thin parts, tunnelling

    @Test
    void mirroredAndRadialSubtreesMoveSymmetrically() {
        // the same drive to every copy: mirror images stay mirror images, radial copies stay evenly round
        Phenotype paddler = plan("paddler");
        BodyState ps = new BodyState(paddler);
        Wave wave = new Wave(30, 90, 300, 0);
        float[] network = new float[1];
        for (int t = 0; t < 900; t++) {
            network[0] = t;
            BodyPhysics.full(paddler, ps, 0.3f, ZERO, ZERO, 1, wave, network, 0, 1);
        }
        // in the body frame (the core's): x and y equal, z opposite, about the core
        float[] rel = new float[6];
        for (int k = 0; k < 2; k++) for (int r = 0; r < 3; r++) rel[k * 3 + r] = ps.position[(1 + k) * 3 + r] - ps.position[r];
        assertEquals(rel[0], rel[3], 1e-4);
        assertEquals(rel[1], rel[4], 1e-4);
        assertEquals(rel[2], -rel[5], 1e-4);
        Phenotype medusa = plan("medusa");
        BodyState ms = new BodyState(medusa);
        for (int t = 0; t < 900; t++) {
            network[0] = t;
            BodyPhysics.full(medusa, ms, 0.3f, ZERO, ZERO, 1, wave, network, 0, 1);
        }
        float first = -1;
        for (int p = 1; p < medusa.n; p++) {
            float dx = ms.position[p * 3] - ms.position[0], dy = ms.position[p * 3 + 1] - ms.position[1], dz = ms.position[p * 3 + 2] - ms.position[2];
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (first < 0) first = d;
            // (radial copies sit on the core's square outline, so their distances differ a little with the angle)
            assertEquals(first, d, first * 0.3, "flap " + p);
        }
        for (int p = 2; p < medusa.n; p++) assertEquals(ms.angle[1], ms.angle[p], 1e-5, "every flap rows alike");
    }

    @Test
    void tinyHugeAndVeryThinBodiesStayStable() {
        float[][] nodes = {Body.node(0.5f, 0.4f, 0.5f, 1, 0, 0, Innovations.BODY_ROOT), Body.node(0.6f, 0.03f, 0.6f, 1, 0, 0, 9001)};
        float[][] connections = {Body.connection(0, 1, 0, 0, 0, 0, 0, 0, 1, 1, 1, -0.5f, 0.8f, Body.Drive.RHYTHM, 0, 9002)};
        Phenotype fins = Body.of(nodes, connections).phenotype(12);
        for (Phenotype ph : new Phenotype[]{fins, plan("radial"), plan("worm"), plan("medusa")}) {
            for (float s : new float[]{0.02f, 0.05f, 0.8f, 1.5f}) {
                BodyState st = new BodyState(ph);
                double[] at = {5.5, 2.5, 5.5};
                crawl(ph, st, new CollisionTest.Floor(), at, s, 0.005f, new Wave(20, 40, 120, 10), 800);
                for (int r = 0; r < 3; r++) assertTrue(Double.isFinite(at[r]) && Math.abs(st.velocity[r]) < 0.5f, "size " + s + ": " + java.util.Arrays.toString(at));
                assertTrue(CollisionTest.lowest(ph, st, s, at[1]) > -0.08, "size " + s + " sank into the floor");
                assertAttached(ph, st, "size " + s);
            }
        }
    }

    /** Water above a floor at y = 0, with one block standing on it at (4, 0, 5). */
    static final class Bump implements Habitat {
        @Override
        public Medium medium(int x, int y, int z) {
            return y < 0 || x == 4 && y == 0 && z == 5 ? Medium.SOLID : Medium.WATER;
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
    void longPartsDontSinkThroughABlockBetweenTheirCorners() {
        // a single long, thin part (about 4 blocks) lowered flat onto a lone block under a quarter of its length: the
        // block lies between its corners and the centres of its faces, where the old samples would miss it
        float[][] nodes = {Body.node(1, 0.06f, 0.06f, 1, 0, 0, Innovations.BODY_ROOT)};
        nodes[0][Body.UNITS] = 8;
        Phenotype rod = Body.of(nodes, new float[0][]).phenotype(12);
        BodyState st = new BodyState(rod);
        float s = 0.6f;
        float length = 2 * rod.half[0] * s;
        assertTrue(length > 3, "a long rod: " + length);
        double[] at = {4.5 + length / 4, 2.5, 5.5};
        crawl(rod, st, new Bump(), at, s, 0.01f, new Wave(60, 160, 800, 0), 600);
        // (resting on the block and tipped down to the floor beyond it: its centre well up; sunk through, it would lie
        // flat on the floor, its centre a few hundredths up)
        assertTrue(at[1] > 0.3, "the rod should rest on the block, not sink through to the floor: centre at " + at[1]);
    }

    // ---------------------------------------------------------------- hydrostatic muscles

    @Test
    void stretchingKeepsVolumeAndChangesShape() {
        Phenotype ph = plan("crawler");
        BodyState st = new BodyState(ph);
        float before = st.volume(2, 0.3f), length = st.extent(2, 0, 0.3f), thick = st.extent(2, 1, 0.3f);
        float[] network = new float[1];
        Wave on = new Wave(10, 10, 100000, 0);
        for (int t = 0; t < 200; t++) BodyPhysics.full(ph, st, 0.3f, ZERO, ZERO, 1, on, network, 0, 1);
        assertTrue(st.stretch[2] > 1.3f, "circular muscle excited: longer " + st.stretch[2]);
        assertEquals(before, st.volume(2, 0.3f), before * 1e-4, "at constant volume");
        assertTrue(st.extent(2, 0, 0.3f) > length * 1.3f && st.extent(2, 1, 0.3f) < thick * 0.9f, "longer and thinner");
        assertAttached(ph, st, "stretched");
        // a longitudinal muscle does the opposite
        float[][] nodes = {Body.node(0.5f, 0.3f, 0.35f, 3, 0, 0, Innovations.BODY_ROOT)};
        nodes[0][Body.HYDRO] = -1;
        Phenotype shortening = Body.of(nodes, new float[][]{Body.connection(0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, Body.Drive.RHYTHM, 0, 9003)}).phenotype(12);
        BodyState ss = new BodyState(shortening);
        for (int t = 0; t < 200; t++) BodyPhysics.full(shortening, ss, 0.3f, ZERO, ZERO, 1, on, network, 0, 1);
        assertTrue(ss.stretch[1] < 0.85f, "shorter and thicker: " + ss.stretch[1]);
        // costs energy as muscles do
        BodyState idle = new BodyState(ph);
        float active = BodyPhysics.full(ph, st, 0.3f, ZERO, ZERO, 1, on, network, 0, 1);
        float rest = BodyPhysics.full(ph, idle, 0.3f, ZERO, ZERO, 1, new Wave(10, 10, 100000, 100000), network, 0, 1);
        assertTrue(active > rest + 1e-7f, "stretching costs: " + active + " vs " + rest);
    }

    @Test
    void aPeristalticWaveCrawlsAWormAlongTheFloor() {
        // segments lengthen and thin as the wave passes, then shorten and thicken and grip: the worm creeps on
        Wave wave = new Wave(10, 10, 120, 30);
        Phenotype crawler = plan("crawler");
        double[] on = crawl(crawler, new BodyState(crawler), new CollisionTest.Floor(), new double[]{20.5, 0.4, 20.5}, 0.4f, 0.005f, wave, 4000);
        double crawled = Math.hypot(on[0] - 20.5, on[2] - 20.5);
        // the same wave with no floor to grip: it hardly gets anywhere (stretching at constant volume pushes no water)
        OrganismsTest.Tank open = new OrganismsTest.Tank(1000, 0) {
            @Override
            public Medium medium(int x, int y, int z) {
                return Medium.WATER;
            }

            @Override
            public void current(double x, double y, double z, long time, float[] out) {
                out[0] = out[1] = out[2] = 0;
            }
        };
        double[] swum = crawl(crawler, new BodyState(crawler), open, new double[]{20.5, 30.4, 20.5}, 0.4f, 0, wave, 4000);
        double swam = Math.hypot(swum[0] - 20.5, swum[2] - 20.5);
        // and a worm without hydrostatic muscles under the same wave (its joints straight): nothing
        float[][] nodes = {Body.node(0.5f, 0.3f, 0.35f, 5, 0, 0, Innovations.BODY_ROOT)};
        Phenotype plain = Body.of(nodes, new float[][]{Body.connection(0, 0, 0, 0, 0, 0, 0, 0, 0.95f, 0, 0, 0, 0, Body.Drive.RHYTHM, 0, 9004)}).phenotype(12);
        double[] still = crawl(plain, new BodyState(plain), new CollisionTest.Floor(), new double[]{20.5, 0.4, 20.5}, 0.4f, 0.005f, wave, 4000);
        double idle = Math.hypot(still[0] - 20.5, still[2] - 20.5);
        System.out.printf(java.util.Locale.ROOT, "peristalsis, 4000 ticks: on the floor %.3f blocks, in open water %.3f, without hydrostatic muscles %.3f%n",
                crawled, swam, idle);
        assertTrue(crawled > 0.5, "the wave should crawl the worm along: " + crawled);
        assertTrue(crawled > 4 * swam, "anchoring on the floor is what moves it: " + crawled + " vs " + swam);
        assertTrue(idle < 0.05, "no hydrostatic muscles, no crawling: " + idle);
    }

    // ---------------------------------------------------------------- cilia

    @Test
    void ciliaFailWithSizeColdCurrentsAndRoughFloors() {
        assertTrue(Population.ciliaSize(0.1f) > 0.95f && Population.ciliaSize(0.15f) > 0.85f);
        assertTrue(Population.ciliaSize(0.4f) < 0.35f && Population.ciliaSize(0.8f) < 0.06f);
        for (float s = 0.05f; s < 1; s += 0.05f) assertTrue(Population.ciliaSize(s + 0.05f) < Population.ciliaSize(s));
        assertEquals(1, Population.ciliaTemperature(15), 1e-6);
        assertTrue(Population.ciliaTemperature(0) < 0.75f && Population.ciliaTemperature(4) < Population.ciliaTemperature(15)
                && Population.ciliaTemperature(25) > 1);
        assertTrue(Population.ciliaCurrent(0.005f, 0, 0) > 0.99f && Population.ciliaCurrent(0.08f, 0, 0) < 0.51f);
    }

    @Test
    void musclesBeatCiliaForBigBodies() {
        // speed per unit of energy: cilia at full beat (founder genes) against the paddler rowing with pre-neural muscles
        Phenotype ph = plan("paddler");
        double[] ratio = new double[2];
        float[] sizes = {0.12f, 0.8f};
        for (int k = 0; k < 2; k++) {
            float s = sizes[k];
            float cilia = (float) (Population.SWIM * 0.4 / (0.5 + s) * Population.ciliaSize(s) * ph.ciliated());
            float ciliaCost = Population.SWIM_COST * s * s / 0.5f;
            BodyState st = new BodyState(ph);
            float[] network = new float[1], pos = new float[3];
            float cost = 0;
            Wave stroke = new Wave(PreNeuralControl.RAMP, PreNeuralControl.RELAX, 800, 0);
            for (int t = 0; t < 8000; t++) {
                network[0] = t;
                cost += BodyPhysics.full(ph, st, s, ZERO, ZERO, 1, stroke, network, 0, 1);
                for (int r = 0; r < 3; r++) pos[r] += st.velocity[r];
            }
            float muscle = (float) Math.sqrt(pos[0] * pos[0] + pos[1] * pos[1] + pos[2] * pos[2]) / 8000, muscleCost = cost / 8000;
            ratio[k] = (muscle / muscleCost) / (cilia / ciliaCost);
            System.out.printf(java.util.Locale.ROOT, "size %.2f: cilia %.5f blocks/tick for %.6f, muscles %.6f for %.6f: muscles / cilia per energy %.3f%n",
                    s, cilia, ciliaCost, muscle, muscleCost, ratio[k]);
        }
        assertTrue(ratio[0] < 1, "small bodies: cilia are the better deal");
        assertTrue(ratio[1] > 1, "big bodies: muscles are the better deal");
    }

    // ---------------------------------------------------------------- tissue and skeletons

    @Test
    void jellyIsCheapNearlyNeutralWeakAndSpringsBack() {
        Population p = new Population(1);
        int blob = p.add(5, 5, 5, 0.3f, 1, 0, Genome.founder(0.3), false);
        Genome jelly = Genome.founder(0.3, "medusa");
        int medusa = p.add(5, 5, 5, 0.3f, 1, 0, jelly, false);
        assertTrue(p.capacityOf(medusa) < 0.5f * p.capacityOf(blob), "watery tissue holds little energy");
        // nearly neutral: it sinks far slower than ordinary tissue of the same regulation
        jelly.traits[Genome.Trait.BUOYANCY.ordinal()] = 0;
        Genome plain = Genome.founder(0.3, "radial");
        plain.traits[Genome.Trait.BUOYANCY.ordinal()] = 0;
        int disc = p.add(5, 5, 5, 0.3f, 1, 0, plain, false);
        assertTrue(Math.abs(p.buoyancySpeed(medusa)) < 0.3f * Math.abs(p.buoyancySpeed(disc)),
                "jelly " + p.buoyancySpeed(medusa) + " vs tissue " + p.buoyancySpeed(disc));
        // the same flap rowing, watery or not: the jelly's stroke is weaker and cheaper
        Phenotype wet = plan("medusa");
        float[][] dryNodes = {Body.node(0.5f, 0.3f, 0.5f, 1, 0, 0.15f, Innovations.BODY_ROOT), Body.node(0.3f, 0.03f, 0.15f, 1, 0.02f, 0.2f, 9005)};
        Phenotype solid = Body.of(dryNodes, new float[][]{Body.connection(0, 1, 0, 0, -0.5f, 0, 0, 0, 1, 8, 1, -0.3f, 0.6f, Body.Drive.RHYTHM, 0, 9006)}).phenotype(12);
        float[] costs = new float[2], reach = new float[2]; // (reach: the fastest stroke, radians a tick)
        Wave stroke = new Wave(60, 160, 800, 0);
        for (int k = 0; k < 2; k++) {
            Phenotype ph = k == 0 ? wet : solid;
            BodyState st = new BodyState(ph);
            float[] network = new float[1];
            for (int t = 0; t < 400; t++) {
                network[0] = t;
                costs[k] += BodyPhysics.full(ph, st, 0.3f, ZERO, ZERO, 1, stroke, network, 0, 1);
                reach[k] = Math.max(reach[k], Math.abs(st.angleSpeed[1]));
            }
        }
        assertTrue(costs[0] < costs[1], "jelly rows cheaper: " + costs[0] + " vs " + costs[1]);
        assertTrue(reach[0] < reach[1], "and weaker: " + reach[0] + " vs " + reach[1]);
    }

    /** A holdfast on the floor with a stalk standing up from it, soft or mineralised; how far the stalk bends in a current. */
    private static float bendInCurrent(float mineral) {
        float[] holdfast = Body.node(0.5f, 0.15f, 0.5f, 1, 0, 0, Innovations.BODY_ROOT), stalk = Body.node(0.6f, 0.06f, 0.06f, 1, 0, 0, 9007);
        holdfast[Body.MINERAL] = 1; // (heavy: it stays put)
        stalk[Body.MINERAL] = mineral;
        stalk[Body.FREE_BONE] = 1; // (no joint limit: what holds it up is its stiffness)
        Phenotype ph = Body.of(new float[][]{holdfast, stalk},
                // (hinged across the current, about the stalk's z)
                new float[][]{Body.connection(0, 1, 2, 0, 0, 0, 0, 0, 2.5f, 0, 1, 0, 0, Body.Drive.RHYTHM, 0, 9008)}).phenotype(12);
        BodyState st = new BodyState(ph);
        float s = 0.6f;
        float[] current = {0.03f, 0, 0}, slip = {0, -0.08f, 0}, network = new float[1];
        double[] at = {5.5, 0.3, 5.5};
        CollisionTest.Floor floor = new CollisionTest.Floor();
        for (int t = 0; t < 1500; t++) {
            BodyPhysics.full(ph, st, s, current, slip, 1, new Wave(60, 160, 100000, 100000), network, 0, 1);
            BodyPhysics.collide(ph, st, s, at[0], at[1], at[2], current, slip, floor);
            for (int r = 0; r < 3; r++) at[r] += current[r] + slip[r] + st.velocity[r] + st.push[r];
        }
        // (friction holds it against most of the current: 45 blocks of water pass by; holding fast is attachment's job)
        assertTrue(Math.abs(at[0] - 5.5) < 15, "held on the floor by its heavy holdfast: " + at[0]);
        return Math.abs(st.sag[1]);
    }

    @Test
    void skeletonsHoldTallPartsUpInACurrent() {
        float soft = bendInCurrent(0), hard = bendInCurrent(1);
        System.out.printf(java.util.Locale.ROOT, "a tall stalk in a current of 0.03: soft bends %.3f rad, mineralised %.3f%n", soft, hard);
        assertTrue(soft > 0.3f, "a soft stalk bends over: " + soft);
        assertTrue(hard < soft / 5, "a mineralised one stands: " + hard + " vs " + soft);
    }

    @Test
    void mineralSinksCostsAndProtects() {
        Population p = new Population(2);
        Genome shell = Genome.founder(0.3, "cloudina"), soft = Genome.founder(0.3, "worm");
        shell.traits[Genome.Trait.BUOYANCY.ordinal()] = soft.traits[Genome.Trait.BUOYANCY.ordinal()] = 1; // (regulating as light as it can)
        int a = p.add(5, 5, 5, 0.3f, 1, 0, shell, false), b = p.add(5, 5, 5, 0.3f, 1, 0, soft, false);
        assertTrue(p.buoyancySpeed(a) < -0.01f, "a shell sinks whatever it regulates: " + p.buoyancySpeed(a));
        assertTrue(p.buoyancySpeed(b) > 0, "soft tissue can be held up");
        Phenotype tube = shell.body().phenotype(12);
        assertTrue(tube.mineralVolume() > 0.1f && tube.armour(0) > 0.5f);
        assertEquals(0, soft.body().phenotype(12).armour(0));
        // an outer skeleton covers the cilia and holds the part's shape
        assertTrue(tube.ciliated() < 0.6f * soft.body().phenotype(12).ciliated(), "shells cover cilia");
    }

    @Test
    void bonesMeetingAtAJointStopIt() {
        // two mineralised parts: articulated, the joint stops near its muscle's range; as free bones it doesn't
        for (int free = 0; free < 2; free++) {
            float[] a = Body.node(0.5f, 0.3f, 0.3f, 1, 0, 0, Innovations.BODY_ROOT), b = Body.node(0.5f, 0.2f, 0.2f, 1, 0, 0, 9009);
            a[Body.MINERAL] = b[Body.MINERAL] = 1;
            b[Body.FREE_BONE] = free;
            Phenotype ph = Body.of(new float[][]{a, b},
                    new float[][]{Body.connection(0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0.3f, Body.Drive.RHYTHM, 0, 9010)}).phenotype(12);
            BodyState st = new BodyState(ph);
            float[] network = new float[1];
            float most = 0;
            for (int t = 0; t < 50; t++) {
                st.angleSpeed[1] += 0.2f; // knocked hard, again and again
                BodyPhysics.full(ph, st, 0.3f, ZERO, ZERO, 1, new Wave(60, 160, 100000, 100000), network, 0, 1);
                most = Math.max(most, st.angle[1]);
            }
            if (free == 0) {
                assertTrue(ph.articulation[1] > 0.9f);
                assertTrue(most <= 0.3f + BodyPhysics.JOINT_PLAY + 1e-5f, "articulated bones stop the joint: " + most);
            } else {
                assertEquals(0, ph.articulation[1]);
                assertTrue(most > 0.6f, "free bones don't: " + most);
            }
        }
    }

    // ---------------------------------------------------------------- units, growth, parts appearing

    @Test
    void unitsSetLengthAndGrowWithTheOrganism() {
        float[][] one = {Body.node(0.05f, 0.1f, 0.3f, 1, 0, 0, Innovations.BODY_ROOT), Body.node(0.05f, 0.1f, 0.1f, 1, 0, 0, 9011)};
        float[][] many = {one[0].clone(), one[1].clone()};
        many[1][Body.UNITS] = 10;
        float[][] c = {Body.connection(0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, Body.Drive.RHYTHM, 0, 9012)};
        Phenotype short_ = Body.of(one, c).phenotype(12), long_ = Body.of(many, c).phenotype(12);
        float ratio = (long_.half[3] / long_.half[4]) / (short_.half[3] / short_.half[4]);
        assertEquals(10, ratio, 0.01, "10 units: 10 times the length for the same section");
        // growing by adding units: a newborn has some of them, the rest come with size, and cost energy
        many[1][Body.UNIT_GROWTH] = 1;
        Phenotype growing = Body.of(many, c).phenotype(12);
        BodyState st = new BodyState(growing);
        assertEquals(1, st.unitsNow(1), "a newborn's chain starts with one unit");
        float cost = BodyPhysics.develop(growing, st, new float[1], 0, 1, 4, 0.3f, 0, 0.5f);
        assertEquals(5, st.unitsNow(1), "half grown: half the units");
        assertTrue(cost > 0, "new units cost energy");
        BodyPhysics.develop(growing, st, new float[1], 0, 1, 4, 0.3f, 0, 0.25f);
        assertEquals(5, st.unitsNow(1), "units aren't taken back");
        BodyPhysics.develop(growing, st, new float[1], 0, 1, 4, 0.3f, 0, 1);
        assertEquals(10, st.unitsNow(1));
        BodyPhysics.pose(growing, st);
        assertAttached(growing, st, "grown");
    }

    @Test
    void radialCountsThreeFourAndEightAndGlideShiftsTheMirrorImage() {
        for (int count : new int[]{3, 4, 8}) {
            float[][] nodes = {Body.node(0.5f, 0.15f, 0.5f, 1, 0, 0, Innovations.BODY_ROOT), Body.node(0.3f, 0.03f, 0.1f, 1, 0, 0, 9013)};
            Phenotype ph = Body.of(nodes, new float[][]{Body.connection(0, 1, 0, 0, 0, 0, 0, 0, 1, count, 1, 0, 0.4f, Body.Drive.RHYTHM, 0, 9014)}).phenotype(12);
            assertEquals(1 + count, ph.n);
            assertEvenlyRound(ph, count);
        }
        float[][] nodes = {Body.node(0.6f, 0.3f, 0.3f, 1, 0, 0, Innovations.BODY_ROOT), Body.node(0.2f, 0.05f, 0.1f, 1, 0, 0, 9015)};
        float[] glide = Body.connection(0, 1, 4, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, Body.Drive.RHYTHM, 0, 9016);
        glide[Body.GLIDE] = 0.5f;
        Phenotype ph = Body.of(nodes, new float[][]{glide}).phenotype(12);
        assertEquals(3, ph.n);
        assertEquals(-ph.attach[3 * 1 + 2], ph.attach[3 * 2 + 2], 1e-6, "mirrored across the body");
        assertEquals(0.5f * ph.half[0], ph.attach[3 * 2] - ph.attach[3 * 1], 1e-5, "and shifted along it by half its half length");
    }

    @Test
    void partsCanAppearAfterBirth() {
        // a part with no size until its network node switches on: nothing at birth, grown later, stable throughout
        float[][] nodes = {Body.node(0.5f, 0.3f, 0.5f, 1, 0, 0, Innovations.BODY_ROOT), Body.node(0.4f, 0.05f, 0.2f, 1, 0, 0, 9017)};
        nodes[1][Body.SIZE_NODE] = 0;
        nodes[1][Body.SIZE_MIN] = 0;
        Phenotype ph = Body.of(nodes, new float[][]{Body.connection(0, 1, 0, 0, 0, 0, 0, 0, 1, 2, 1, 0, 0.4f, Body.Drive.RHYTHM, 0, 9018)}).phenotype(12);
        BodyState st = new BodyState(ph);
        assertTrue(BodyPhysics.volume(ph, st, 1) < 1e-5f, "absent at birth");
        double[] at = {5.5, 1, 5.5};
        float[] network = {0};
        crawl(ph, st, new CollisionTest.Floor(), at, 0.3f, 0.005f, new Wave(60, 160, 800, 0), 300);
        network[0] = 1;
        float cost = 0;
        for (int t = 0; t < 40; t++) cost += BodyPhysics.develop(ph, st, network, 0, 1, 100, 0.3f, 0);
        assertTrue(st.scale[1] > 0.8f, "grown once its node is on: " + st.scale[1]);
        assertTrue(cost > 0);
        crawl(ph, st, new CollisionTest.Floor(), at, 0.3f, 0.005f, new Wave(60, 160, 800, 0), 300);
        for (int r = 0; r < 3; r++) assertTrue(Double.isFinite(at[r]));
        assertAttached(ph, st, "grown part");
    }

    @Test
    void surfaceVolumeAndFloorContactAreExposed() {
        Phenotype ph = plan("tribrachidium");
        BodyState st = new BodyState(ph);
        float s = 0.4f;
        double[] at = {5.5, 0.5, 5.5};
        crawl(ph, st, new CollisionTest.Floor(), at, s, 0.01f, new Wave(60, 160, 100000, 100000), 400);
        float contact = 0;
        for (int p = 0; p < ph.n; p++) {
            assertTrue(st.surfaceArea(p, s) > 0 && st.volume(p, s) > 0);
            contact += st.floorContact(p);
        }
        float underside = st.extent(0, 0, s) * st.extent(0, 2, s);
        assertTrue(contact > 0.5f * underside, "resting on the floor, its underside touches it: " + contact + " of " + underside);
        assertTrue(st.touched[0], "the disc touches something");
    }

    // ---------------------------------------------------------------- saving

    @Test
    void bodiesSavedInFormatNineLoadUnchanged() {
        for (String name : new String[]{"worm", "paddler", "radial"}) {
            Genome g = Genome.founder(0.3, name);
            float[] today = g.encode();
            // (a genome saved in format -9 also had the network before the oxygen, touch and attach nodes)
            float[] old = toFormatNine(LifeTest.oldNetwork(g, -9), g);
            Genome back = Genome.decode(old, Genome.Limits.DEFAULT);
            assertNotNull(back);
            assertEquals(g.body(), back.body(), name + ": the body reads back with the new genes at their defaults");
            assertArrayEquals(today, back.encode(), name);
            // and it moves exactly as it did
            Phenotype a = g.body().phenotype(12), b = back.body().phenotype(12);
            BodyState sa = new BodyState(a), sb = new BodyState(b);
            float[] network = new float[32];
            for (int t = 0; t < 300; t++) {
                network[Genome.FIXED] = (t / 100) % 2;
                BodyPhysics.full(a, sa, 0.3f, ZERO, ZERO, 1, PreNeuralControl.INSTANCE, network, 0, 32);
                BodyPhysics.full(b, sb, 0.3f, ZERO, ZERO, 1, PreNeuralControl.INSTANCE, network, 0, 32);
            }
            assertArrayEquals(sa.save(), sb.save());
        }
    }

    /** Today's encoding of {@code g} rewritten in format -9 (body nodes of 12 fields, connections of 23). */
    static float[] toFormatNine(float[] today, Genome g) {
        int traits = (int) today[1], bodyAt = 2 + traits + 2 + (int) today[2 + traits] * 2 + (int) today[3 + traits] * 5;
        Body body = g.body().mapNetworkNodes(LifeTest.BACK); // (drive nodes in the network of then)
        java.util.List<Float> out = new java.util.ArrayList<>();
        for (int k = 0; k < bodyAt; k++) out.add(today[k]);
        out.set(0, -9f);
        out.add((float) body.nodeCount());
        out.add((float) body.connectionCount());
        for (int n = 0; n < body.nodeCount(); n++) for (int f = 0; f < Body.V9_NODE_FIELDS; f++) out.add(body.node(n, f));
        for (int c = 0; c < body.connectionCount(); c++) for (int f = 0; f < Body.V9_CONNECTION_FIELDS; f++) out.add(body.connection(c, f));
        // (the input's body is in the layout of -10 and -11: see LifeTest.oldNetwork)
        for (int k = bodyAt + SkinAndSkeletonTest.encodeV11(body).length; k < today.length; k++) out.add(today[k]);
        float[] in = new float[out.size()];
        for (int k = 0; k < in.length; k++) in[k] = out.get(k);
        return in;
    }
}
