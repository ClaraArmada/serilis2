package net.github.claraworlddom.serilis.common.organisms;

import net.github.claraworlddom.serilis.common.world.geology.Decomposition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Corpses: they last long enough to be eaten, scavengers eat them, and microbes rot them at their rate. */
class CorpseTest {
    /** A tank with no food blocks, a set temperature and oxygen, counting what microbes take and give. */
    static final class Still extends OrganismsTest.Tank {
        float temperature = 20, oxygen = 1;
        double breathed, released;
        int deposits;
        float deposited;

        Still() {
            super(16, 0);
        }

        @Override
        public float temperature(double x, double y, double z) {
            return temperature;
        }

        @Override
        public float oxygen(double x, double y, double z) {
            return oxygen;
        }

        @Override
        public float breathe(double x, double y, double z, float demand) {
            breathed += demand;
            return demand;
        }

        @Override
        public void release(double x, double y, double z, float dom) {
            released += dom;
        }

        @Override
        public void deposit(int x, int y, int z, float s) {
            deposits++;
            deposited += s;
        }
    }

    private static int corpse(Population p, double x, double y, double z, float size, float food) {
        return p.add(x, y, z, size, food, 0, Genome.founder(0.5), true);
    }

    private static int ticksToSettle(Still tank, float size) {
        Population p = new Population(7);
        corpse(p, 8, 0.2, 8, size, Population.capacity(size) * 0.5f);
        Population.Rules rules = new Population.Rules(4, 200, Genome.Limits.DEFAULT);
        for (int t = 1; t <= 200_000; t++) {
            p.tick(tank, rules);
            if (p.count() == 0) return t;
        }
        return -1;
    }

    @Test
    void corpsesLastByTheirSizeTemperatureAndOxygen() {
        Still warm = new Still();
        int small = ticksToSettle(warm, 0.1f), big = ticksToSettle(warm, 0.8f);
        int expectedSmall = Decomposition.corpseLifetime(0.1f), expectedBig = Decomposition.corpseLifetime(0.8f);
        assertEquals(expectedSmall, small, 60, "a small corpse lies a few minutes at 20 °C");
        assertEquals(expectedBig, big, 60, "a big one most of a day");
        assertEquals(2, warm.deposits, "each settles as detritus");
        Still cold = new Still();
        cold.temperature = 0;
        assertEquals(4 * expectedSmall, ticksToSettle(cold, 0.1f), 200, "four times as long at 0 °C");
        Still anoxic = new Still();
        anoxic.oxygen = 0;
        assertEquals(3 * expectedSmall, ticksToSettle(anoxic, 0.1f), 200, "three times as long without oxygen");
        // microbes respire half of what they take (using oxygen) and release half as dissolved organic matter
        assertTrue(warm.breathed > 0 && Math.abs(warm.breathed - warm.released) < 1e-6, "breathed " + warm.breathed + ", released " + warm.released);
    }

    @Test
    void scavengersEatCorpses() {
        Still tank = new Still();
        Population p = new Population(11);
        float food = 50;
        // a corpse with a scavenger beside it (founders digest detritus, so carrion at half that), and the same corpse alone
        corpse(p, 8, 0.2, 8, 0.4f, food);
        p.spawn(8.15, 0.2, 8, 0.3);
        Population alone = new Population(11);
        corpse(alone, 8, 0.2, 8, 0.4f, food);
        Population.Rules rules = new Population.Rules(4, 200, Genome.Limits.DEFAULT);
        for (int t = 0; t < 1200; t++) {
            p.tick(tank, rules);
            alone.tick(new Still(), rules);
        }
        assertTrue(p.scavenged() > 0, "the founder takes bites of the corpse");
        float left = 0;
        for (int i = 0; i < p.count(); i++) if (p.dead(i) && p.size(i) == 0.4f) left = p.energy(i);
        float untouched = alone.energy(0);
        assertTrue(untouched < food && untouched > food * 0.9f, "microbes alone take a little in a minute: " + untouched);
        assertTrue(untouched - left > 0.1f, "the scavenger ate some: " + (untouched - left) + " (" + p.scavenged() + " bites)");
        float[] e = Genome.founder(0.3).efficiency();
        assertEquals(Math.max(e[Habitat.Food.PREY.ordinal()], 0.5f * e[Habitat.Food.DETRITUS.ordinal()]), Population.carrionEfficiency(e), 1e-6);
        assertTrue(Population.carrionEfficiency(e) > 0, "founders can scavenge");
    }

    @Test
    void costOfManyCorpses() {
        Still tank = new Still();
        Population.Rules rules = new Population.Rules(4, 5000, Genome.Limits.DEFAULT);
        Population with = new Population(5), without = new Population(5);
        for (int k = 0; k < 1000; k++) {
            with.spawn(1 + (k % 14), 1 + (k / 14) % 14, 1 + k % 13, 0.3);
            without.spawn(1 + (k % 14), 1 + (k / 14) % 14, 1 + k % 13, 0.3);
        }
        for (int k = 0; k < 2000; k++) corpse(with, 0.5 + (k % 15), 0.2, 0.5 + (k / 15) % 15, 0.3f, Population.capacity(0.3f) * 0.5f);
        long[] spent = new long[2];
        for (int t = 0; t < 600; t++) {
            long s = System.nanoTime();
            with.tick(tank, rules);
            if (t >= 200) spent[0] += System.nanoTime() - s;
            s = System.nanoTime();
            without.tick(tank, rules);
            if (t >= 200) spent[1] += System.nanoTime() - s;
        }
        System.out.printf(java.util.Locale.ROOT, "corpses: 1,000 living with 2,000 corpses %.3f ms/tick, without %.3f ms/tick%n", spent[0] / 400e6, spent[1] / 400e6);
    }

    @Test
    void theCorpseCapSettlesTheExcess() {
        Still tank = new Still();
        Population p = new Population(3);
        p.setMaxCorpses(10);
        for (int k = 0; k < 30; k++) corpse(p, 2 + (k % 10), 0.2, 2 + k / 10, 0.2f, 1);
        p.tick(tank, new Population.Rules(4, 200, Genome.Limits.DEFAULT));
        assertEquals(10, p.count(), "only the cap's worth left");
        assertEquals(20, tank.deposits, "the rest became detritus");
    }
}
