package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CollisionTest {
    /** Water above a stone floor at y = 0 (and a stone block at 10..11 on each axis, for burying), no current. */
    static final class Floor implements Habitat {
        boolean block;

        @Override
        public Medium medium(int x, int y, int z) {
            if (y < 0) return Medium.SOLID;
            if (block && x == 10 && y == 0 && z == 10) return Medium.SOLID;
            return Medium.WATER;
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

    private record Drive(float level) implements MuscleControl {
        @Override
        public int minRampTicks() {
            return 30;
        }

        @Override
        public int minRelaxTicks() {
            return 150;
        }

        @Override
        public void excite(Phenotype body, BodyState state, float[] network, int offset, int nodes) {
            for (int j = 1; j < body.n; j++) state.excitation[j] = network[0] * level;
        }
    }

    /** The lowest point of any part's box (world y), for a body centred at {@code y}. */
    static double lowest(Phenotype ph, BodyState st, float s, double y) {
        float[] q = BodyPhysics.matrix(st.q, new float[9]), w = new float[9];
        double low = Double.MAX_VALUE;
        for (int p = 0; p < ph.n; p++) {
            Phenotype.mul(q, 0, st.rotation, p * 9, w, 0);
            float oy = (q[3] * st.position[p * 3] + q[4] * st.position[p * 3 + 1] + q[5] * st.position[p * 3 + 2]) * s;
            float reach = (Math.abs(w[3]) * ph.half[p * 3] + Math.abs(w[4]) * ph.half[p * 3 + 1] + Math.abs(w[5]) * ph.half[p * 3 + 2]) * s;
            low = Math.min(low, y + oy - reach);
        }
        return low;
    }

    /** Steps a body as the population does (full physics, contacts, move); returns {x, y, z, muscle cost}. */
    static double[] run(Phenotype ph, BodyState st, Habitat h, double[] at, float s, float sink, MuscleControl control, int ticks, int half) {
        float[] zero = new float[3], slip = {0, -sink, 0}, network = new float[1];
        double cost = 0;
        for (int t = 0; t < ticks; t++) {
            network[0] = half <= 0 ? 0 : (t / half) % 2 == 0 ? 1 : 0;
            cost += BodyPhysics.full(ph, st, s, zero, slip, 1, control, network, 0, 1);
            BodyPhysics.collide(ph, st, s, at[0], at[1], at[2], zero, slip, h);
            at[0] += slip[0] + st.velocity[0] + st.push[0];
            at[1] += slip[1] + st.velocity[1] + st.push[1];
            at[2] += slip[2] + st.velocity[2] + st.push[2];
        }
        return new double[]{at[0], at[1], at[2], cost};
    }

    @Test
    void partsSettleOnTheFloorWithoutSinkingIn() {
        for (String plan : new String[]{"paddler", "radial", "worm"}) {
            Phenotype ph = Body.preset(plan, Genome.FIXED).phenotype(12);
            BodyState st = new BodyState(ph);
            double[] at = {5.5, 2.0, 5.5};
            Floor floor = new Floor();
            double lowestSeen = Double.MAX_VALUE;
            for (int k = 0; k < 40; k++) {
                run(ph, st, floor, at, 0.4f, 0.01f, new Drive(0), 50, 0);
                if (k > 10) lowestSeen = Math.min(lowestSeen, lowest(ph, st, 0.4f, at[1]));
            }
            assertTrue(lowestSeen > -0.03, plan + ": a part sank into the floor, to " + lowestSeen);
            assertTrue(lowestSeen < 0.2, plan + ": it should have come down to the floor, lowest " + lowestSeen);
        }
    }

    @Test
    void contactMakesNoMotionOfItsOwnButMusclesCanPushOff() {
        Phenotype ph = Body.preset("radial", Genome.FIXED).phenotype(12);
        Floor floor = new Floor();
        // still muscles, resting on the floor: nothing moves it sideways
        BodyState still = new BodyState(ph);
        double[] at = {5.5, 0.5, 5.5};
        run(ph, still, floor, at, 0.4f, 0.01f, new Drive(0), 400, 0);
        double[] start = at.clone();
        run(ph, still, floor, at, 0.4f, 0.01f, new Drive(0), 2000, 0);
        double drift = Math.hypot(at[0] - start[0], at[2] - start[2]);
        assertTrue(drift < 0.02, "contact alone moved it " + drift + " blocks");
        // the arms beating against the floor: it moves, and the muscles pay
        BodyState beating = new BodyState(ph);
        double[] at2 = {5.5, 0.5, 5.5};
        run(ph, beating, floor, at2, 0.4f, 0.01f, new Drive(1), 400, 200);
        double[] start2 = at2.clone();
        double[] end = run(ph, beating, floor, at2, 0.4f, 0.01f, new Drive(1), 2000, 200);
        assertTrue(end[3] > 0, "pushing off costs muscle energy");
        double moved = Math.abs(at2[1] - start2[1]) + Math.hypot(at2[0] - start2[0], at2[2] - start2[2]);
        assertTrue(moved > drift, "beating arms against the floor should move it more than lying still (" + moved + " vs " + drift + ")");
    }

    @Test
    void aPartInsideABlockIsPushedOut() {
        Phenotype ph = Body.preset("paddler", Genome.FIXED).phenotype(12);
        BodyState st = new BodyState(ph);
        Floor floor = new Floor();
        // a block placed right where the body is
        floor.block = true;
        double[] at = {10.5, 0.5, 10.5};
        run(ph, st, floor, at, 0.4f, 0, new Drive(0), 60, 0);
        float[] q = BodyPhysics.matrix(st.q, new float[9]);
        for (int p = 0; p < ph.n; p++) {
            double px = at[0] + (q[0] * st.position[p * 3] + q[1] * st.position[p * 3 + 1] + q[2] * st.position[p * 3 + 2]) * 0.4;
            double py = at[1] + (q[3] * st.position[p * 3] + q[4] * st.position[p * 3 + 1] + q[5] * st.position[p * 3 + 2]) * 0.4;
            double pz = at[2] + (q[6] * st.position[p * 3] + q[7] * st.position[p * 3 + 1] + q[8] * st.position[p * 3 + 2]) * 0.4;
            assertNotSame(Habitat.Medium.SOLID, floor.medium((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz)),
                    "part " + p + " still inside a block at " + px + " " + py + " " + pz);
        }
    }

    @Test
    void savedBodiesResumeExactly() {
        Phenotype ph = Body.preset("worm", Genome.FIXED).phenotype(12);
        BodyState a = new BodyState(ph);
        float[] zero = new float[3], network = new float[32];
        for (int t = 0; t < 300; t++) {
            network[Genome.FIXED] = (t / 100) % 2;
            BodyPhysics.full(ph, a, 0.3f, zero, zero, 1, PreNeuralControl.INSTANCE, network, 0, 32);
        }
        BodyState b = new BodyState(ph);
        assertTrue(b.load(a.save()));
        assertArrayEquals(a.save(), b.save());
        for (int t = 300; t < 400; t++) {
            network[Genome.FIXED] = (t / 100) % 2;
            BodyPhysics.full(ph, a, 0.3f, zero, zero, 1, PreNeuralControl.INSTANCE, network, 0, 32);
            BodyPhysics.full(ph, b, 0.3f, zero, zero, 1, PreNeuralControl.INSTANCE, network, 0, 32);
        }
        assertArrayEquals(a.save(), b.save(), "a restored body should carry on exactly as the original");
        assertArrayEquals(a.position, b.position);
        assertFalse(new BodyState(Body.preset("paddler", Genome.FIXED).phenotype(12)).load(a.save()), "a state for another body");
        // the rest of an organism's motion
        Population p = new Population(1);
        int i = p.spawn(1, 1, 1, 0.2, "worm");
        // diet, waste, spawn timer, current, then the switch outcomes (count, then id and level each): here the sex switch, female
        // ... and last the stomach's quality
        // ... then the stomach's quality, the gut's phase, the stomach's eversion and the cancer burden
        float[] motion = {0.4f, 0.01f, 30, 0.002f, 0, -0.001f, 1, Innovations.SEX_SWITCH, 1, 0.8f, 1, 0.5f, 0.2f};
        p.restoreMotion(i, motion);
        assertArrayEquals(motion, p.motion(i));
        assertTrue(p.female(i));
    }
}
