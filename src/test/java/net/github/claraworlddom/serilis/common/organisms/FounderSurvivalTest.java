package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * The founder viability report: fresh founder populations of each kind in a tank whose floor carries microbial mats
 * that are eaten out and grow back, twenty minutes of game time. Printed; run with {@code ./gradlew perfTest}.
 */
class FounderSurvivalTest {
    /** A 24-block tank; mats on the floor rows (y 0..1), a stock per column that is eaten and regrows. */
    static final class Mats extends OrganismsTest.Tank {
        static final float STOCK = 40, REGROW = 0.004f;
        final float[] stock;
        long lastGrow;

        Mats(int size) {
            super(size, 1.0);
            stock = new float[size * size];
            java.util.Arrays.fill(stock, STOCK);
        }

        private int column(int x, int z) {
            return x < 0 || z < 0 || x >= size || z >= size ? -1 : x * size + z;
        }

        void grow(long time) {
            if (time == lastGrow) return;
            float g = REGROW * (time - lastGrow);
            lastGrow = time;
            for (int k = 0; k < stock.length; k++) stock[k] = Math.min(STOCK, stock[k] + g);
        }

        @Override
        public float food(int x, int y, int z, float[] efficiency) {
            int c = column(x, z);
            return y <= 1 && c >= 0 && stock[c] > 0.01f ? efficiency[Habitat.Food.MAT.ordinal()] : 0;
        }

        @Override
        public float food(int x, int y, int z) {
            int c = column(x, z);
            return y <= 1 && c >= 0 && stock[c] > 0.01f ? 1 : 0;
        }

        @Override
        public float eat(int x, int y, int z, float amount, float[] efficiency) {
            return eat(x, y, z, amount);
        }

        @Override
        public float eat(int x, int y, int z, float amount) {
            int c = column(x, z);
            if (y > 1 || c < 0) return 0;
            float got = Math.min(amount, stock[c]);
            stock[c] -= got;
            return got;
        }

        @Override
        public Food lastFood() {
            return Food.MAT;
        }
    }

    record Cohort(String name, String body, boolean sexual, boolean predator) {}

    static final Cohort[] COHORTS = {
            new Cohort("blob", "blob", false, false), new Cohort("sexual blob", "blob", true, false), new Cohort("predator blob", "blob", false, true),
            new Cohort("worm", "worm", false, false), new Cohort("paddler", "paddler", false, false), new Cohort("radial", "radial", false, false)};

    /** One cohort: 60 founders; returns the report line (founders alive and population at 1, 5, 10, 20 minutes). */
    static String run(Cohort c, long seed) {
        Mats tank = new Mats(24);
        Population.Rules rules = new Population.Rules(4, 4000, Genome.Limits.DEFAULT, Population.Control.BOTH, 24, 2, 20000,
                Population.Rules.DEFAULT_COMPATIBILITY);
        Population p = new Population(seed);
        int founders = 60;
        for (int k = 0; k < founders; k++) p.spawn(1 + (k * 7.31) % 22, 0.5 + (k * 1.7) % 6, 1 + (k * 5.3) % 22, k / 60.0, c.body(), c.sexual(), c.predator());
        long lastFounder = p.id(founders - 1);
        StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "  %-14s", c.name()));
        int[] marks = {1, 5, 10, 20};
        int m = 0;
        for (int t = 1; t <= 20 * 1200; t++) {
            tank.grow(p.time());
            p.tick(tank, rules);
            if (m < marks.length && t == marks[m] * 1200) {
                int alive = 0, living = 0;
                for (int i = 0; i < p.count(); i++) {
                    if (p.dead(i)) continue;
                    living++;
                    if (p.id(i) <= lastFounder) alive++;
                }
                line.append(String.format(Locale.ROOT, " | %2d/%d %5d", alive, founders, living));
                m++;
            }
        }
        line.append(String.format(Locale.ROOT, " | births %d deaths %d cancer %d%s", p.births(), p.deaths(), p.cancerDeaths(), extra(p)));
        return line.toString();
    }

    /** Cause-of-death counters beyond the common ones (filled in as the model grows). */
    static String extra(Population p) {
        long[] d = p.damageDeaths();
        return String.format(Locale.ROOT, " | damage deaths: tissue %d, stomach %d, network %d; parts lost %d", d[0], d[1], d[2], d[3]);
    }

    @Test
    @Tag("perf")
    void foundersSurvive() {
        System.out.println("founder survival (founders alive / 60, then all living, at 1 | 5 | 10 | 20 minutes):");
        for (Cohort c : COHORTS) {
            System.out.println(run(c, 11));
            System.out.flush();
        }
    }
}
