package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static net.github.claraworlddom.serilis.common.organisms.LifeTest.Pool;
import static net.github.claraworlddom.serilis.common.organisms.LifeTest.add;
import static net.github.claraworlddom.serilis.common.organisms.LifeTest.lone;
import static net.github.claraworlddom.serilis.common.organisms.LifeTest.run;
import static net.github.claraworlddom.serilis.common.organisms.LifeTest.traits;
import static net.github.claraworlddom.serilis.common.organisms.LifeTest.withLinks;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fixes of 3 December 2026: floaters don't climb out of the water over a shore's edge diagonally (leaving it takes the
 * waves, or a body on the floor reaching over the edge); one-part bodies lie on the floor and touch it; a jointed body
 * under the simplified model crawls on the floor as it did under full physics.
 */
class ShoreAndFloorTest {
    /** A pool with a beach level with the water's top from x = 10 on (as the beach GameTest), a current towards it. */
    static Pool shore(float current, float waves) {
        Pool pool = LifeTest.beach();
        pool.current = current;
        pool.waves = waves;
        return pool;
    }

    @Test
    void floatersPressedAgainstAShoreStayInTheWater() {
        long[] out = new long[2], thrown = new long[2], climbed = new long[2];
        for (int c = 0; c < 2; c++) {
            Pool pool = shore(0.01f, c == 0 ? 0 : 0.25f);
            Population p = new Population(31);
            Genome floater = traits(lone(Genome.founder(0.5)), Genome.Trait.BUOYANCY, 1);
            for (int k = 0; k < 30; k++) add(p, floater, 8.6 + (k % 2) * 0.7, 7.5, 2 + k * 0.4, 0.15f);
            run(p, pool, 6000);
            for (int i = 0; i < p.count(); i++) if (!p.dead(i) && p.outOfWater(i)) out[c]++;
            thrown[c] = p.lifeStats()[2];
            climbed[c] = p.climbedOut();
        }
        System.out.printf(Locale.ROOT, "shore: 30 floaters pushed against a beach for 5 minutes: calm %d out of the water (%d climbed out); waves 0.25 %d out "
                + "(%d thrown up, %d climbed out)%n", out[0], climbed[0], out[1], thrown[1], climbed[1]);
        assertEquals(0, climbed[0], "the current and buoyancy don't lift floaters out over the edge");
        assertEquals(0, out[0], "in calm water they all stay in it");
        assertEquals(0, climbed[1], "nor with waves: those that leave are thrown");
        assertTrue(thrown[1] > 0 && out[1] <= thrown[1], "waves throw a few up the beach");
    }

    @Test
    void bodiesOnTheFloorOfTheShallowsDontClimbABlocksStep() {
        // shallows one block deep beside a beach level with the water (a block above the floor), the current towards
        // it: neither a big blob nor a big worm lying on the floor gets out (a body must reach over the edge with its
        // centre, which a block's step is too high for: out of the water is the waves' doing)
        long[] climbed = new long[2];
        for (int c = 0; c < 2; c++) {
            Pool pool = shore(0.01f, 0);
            pool.waterTop = 1;
            Population p = new Population(32);
            for (int k = 0; k < 10; k++) p.add(8.5, 0.3, 2 + k, 0.7f, Population.capacity(0.7f) * 0.8f, 0, Genome.founder(0.4, c == 0 ? "worm" : "blob", false, false),
                    false);
            run(p, pool, 3000);
            climbed[c] = p.climbedOut();
        }
        System.out.printf(Locale.ROOT, "shore: out over a one-block bank in 2.5 minutes, 10 big worms %d, 10 big blobs %d%n", climbed[0], climbed[1]);
        assertEquals(0, climbed[1], "a blob can't climb a block's step");
        assertEquals(0, climbed[0], "nor a worm lying on the floor");
    }

    @Test
    void onePartBodiesLieOnTheFloorAndTouchIt() {
        for (String plan : new String[]{"blob", "dickinsonia"}) {
            Pool pool = new Pool();
            Population p = new Population(33);
            // settles where it lands: touch drives attach
            Genome g = withLinks(lone(Genome.founder(0.4, plan, false, false)), new float[]{Genome.IN_TOUCH, Genome.OUT_ATTACH, 1, 0});
            int i = add(p, g, 8.5, 0.4, 8.5, 0.15f);
            run(p, pool, 400);
            float rest = g.body().phenotype(12).half[1] * p.size(i);
            System.out.printf(Locale.ROOT, "floor: %s lies at %.3f (half height %.3f), contact %.4f blocks², held %s%n", plan, p.y(i), rest, p.contactArea[i], p.attached(i));
            assertEquals(rest, p.y(i), 0.03, plan + " lies on the floor at its own half height");
            assertTrue(p.contactArea[i] > 0, plan + " touches the floor");
            assertTrue(p.attached(i), plan + " settles: its touch sensor reads the floor");
        }
    }

    @Test
    void crawlingCarriesOverToTheSimplifiedModel() {
        for (String plan : new String[]{"worm", "crawler"}) {
            double[] speed = new double[3];
            for (int mode = 0; mode < 3; mode++) {
                boolean[] detail = {mode != 1};
                Pool pool = new Pool() {
                    @Override
                    public boolean detailed(double x, double y, double z) {
                        return detail[0];
                    }
                };
                pool.size = 64;
                pool.waterTop = 4;
                Population p = new Population(5);
                for (int k = 0; k < 10; k++) p.spawn(10 + k * 4, 0.3, 32, 0.2, plan);
                run(p, pool, 2000);
                if (mode == 2) detail[0] = false; // measured under full physics, then simplified
                double path = 0;
                int n = 0;
                double[] px = new double[p.count()], pz = new double[p.count()];
                for (int i = 0; i < p.count(); i++) {
                    px[i] = p.x(i);
                    pz[i] = p.z(i);
                }
                for (int t = 0; t < 2000; t++) {
                    p.tick(pool, LifeTest.RULES);
                    for (int i = 0; i < px.length; i++) {
                        if (p.dead(i)) continue;
                        path += Math.hypot(p.x(i) - px[i], p.z(i) - pz[i]);
                        n++;
                        px[i] = p.x(i);
                        pz[i] = p.z(i);
                    }
                }
                speed[mode] = path / n;
            }
            System.out.printf(Locale.ROOT, "crawl on the floor (blocks/tick): %s full physics %.5f, simplified %.5f, full then simplified %.5f%n", plan, speed[0], speed[1],
                    speed[2]);
            assertEquals(1, speed[2] / speed[0], 0.5, plan + ": measured under full physics, its crawl carries over");
            assertEquals(1, speed[1] / speed[0], 0.5, plan + ": the plan's crawl stands in until then");
        }
    }
}
