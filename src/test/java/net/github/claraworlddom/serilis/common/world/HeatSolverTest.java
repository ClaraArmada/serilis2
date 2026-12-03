package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.common.world.HeatSolver.Cell;
import net.github.claraworlddom.serilis.common.world.HeatSolver.Kind;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The shared heat field's solver: conservation, stability, latent heat, what melt freezes into. */
class HeatSolverTest {
    /** A world of cells given by a map; anything unlisted is the default cell. */
    static final class Grid implements HeatSolver.Surroundings, HeatSolver.Listener {
        final Map<Long, Cell> cells = new HashMap<>();
        final Cell outside;
        final List<Object[]> frozen = new ArrayList<>();

        Grid(Cell outside) {
            this.outside = outside;
        }

        void put(int x, int y, int z, Cell c) {
            cells.put(HeatSolver.key(x, y, z), c);
        }

        @Override
        public Cell describe(long key) {
            return cells.getOrDefault(key, outside);
        }

        @Override
        public void solidified(long key, MagmaComposition c, HeatSolver.Product product, boolean wet) {
            frozen.add(new Object[]{key, c, product, wet});
            cells.put(key, Cell.of(Kind.ROCK, 0));
        }
    }

    @Test
    void anInsulatedGroupKeepsItsHeat() {
        for (int budget : new int[]{50_000, 37}) {
            Grid grid = new Grid(Cell.of(Kind.INSULATOR, 0));
            Random random = new Random(3);
            List<Long> keys = new ArrayList<>();
            for (int x = 0; x < 6; x++) for (int y = 0; y < 6; y++) for (int z = 0; z < 6; z++) {
                // mostly even (so those cells fall asleep at once), with a few hot and cold spots that wake them later
                float t = random.nextFloat() < 0.05f ? (random.nextBoolean() ? 90 : -90) : 10;
                grid.put(x, y, z, Cell.of(Kind.CONDUCTOR, t));
                keys.add(HeatSolver.key(x, y, z));
            }
            HeatSolver solver = new HeatSolver(grid, grid, HeatSolver.EXCHANGE, budget);
            for (long k : keys) solver.wake(k);
            double start = solver.totalHeat(keys);
            int slept = 0;
            for (int t = 0; t < 30_000; t++) {
                solver.tick();
                if (solver.active() < keys.size()) slept++;
                if (t == 20_000) {
                    solver.wake(keys.get(100)); // wake a settled group again
                    solver.invalidate(keys.get(7)); // looked at again: keeps its heat
                }
            }
            assertTrue(slept > 100, "parts of the group should sleep and wake again");
            assertEquals(start, solver.totalHeat(keys), Math.abs(start) * 1e-9 + 1e-6, "heat is conserved (budget " + budget + ")");
            // and it evens out
            double mean = start / keys.size();
            for (long k : keys) assertEquals(mean, solver.temperature(k), 0.5);
        }
    }

    @Test
    void strongSourcesNeitherOvershootNorOscillate() {
        for (double exchange : new double[]{HeatSolver.EXCHANGE, 0.6}) {
            Grid grid = new Grid(Cell.of(Kind.INSULATOR, 0));
            grid.put(-1, 0, 0, Cell.of(Kind.LAVA, 1150));
            for (int x = 0; x < 20; x++) grid.put(x, 0, 0, Cell.of(Kind.CONDUCTOR, 0));
            HeatSolver solver = new HeatSolver(grid, grid, exchange, 50_000);
            for (int x = 0; x < 20; x++) solver.wake(HeatSolver.key(x, 0, 0));
            double[] last = new double[20];
            for (int t = 0; t < 40_000; t++) {
                solver.tick();
                for (int x = 0; x < 20; x++) {
                    double now = solver.temperature(HeatSolver.key(x, 0, 0));
                    assertTrue(now <= 1150 + 1e-6 && now >= -1e-6, "overshoot at " + x + ": " + now);
                    // (a cell asleep with a residual flow below the sleep threshold lags by a hair, and gives it back
                    // when woken: bounded at a thousandth of a degree)
                    assertTrue(now >= last[x] - 1e-3, "oscillation at " + x + " (exchange " + exchange + "): " + last[x] + " -> " + now);
                    last[x] = now;
                }
            }
            if (exchange > 0.5) assertTrue(solver.substeps() > 1 || solver.active() == 0, "a strong exchange is cut into sub-steps");
            assertEquals(1150, last[19], 5, "it reaches the source's temperature");
        }
    }

    @Test
    void subStepsKeepAStepStable() {
        // six faces at exchange 0.6 would pass 3.6x a block's heat in one step: sub-steps must hold it
        Grid grid = new Grid(Cell.of(Kind.HEATER, 100));
        grid.put(0, 0, 0, Cell.of(Kind.CONDUCTOR, -100));
        HeatSolver solver = new HeatSolver(grid, grid, 0.6, 50_000);
        long key = HeatSolver.key(0, 0, 0);
        solver.wake(key);
        solver.tick();
        assertTrue(solver.substeps() >= 4);
        double t = solver.temperature(key);
        assertTrue(t <= 100 && t > -100, "one step lands between, not past the heaters: " + t);
    }

    @Test
    void meltLingersWhileItCrystallisesAndFreezesByItsCooling() {
        // in air: slowed between liquidus and solidus by latent heat; fine-grained rock
        MagmaComposition basalt = MagmaComposition.BASALTIC;
        Grid air = new Grid(Cell.of(Kind.AIR, 15));
        air.put(0, 0, 0, new Cell(Kind.MELT, 1300, basalt.ordinal()));
        HeatSolver solver = new HeatSolver(air, air);
        long key = HeatSolver.key(0, 0, 0);
        solver.wake(key);
        double above = Double.NaN, mushy = Double.NaN, last = 1300;
        int ticks = 0;
        while (air.frozen.isEmpty() && ticks < 200_000) {
            solver.tick();
            ticks++;
            if (!air.frozen.isEmpty()) break;
            double t = solver.temperature(key), rate = last - t;
            if (Double.isNaN(above) && t < 1270) above = rate;
            if (Double.isNaN(mushy) && t < 1230) mushy = rate;
            last = t;
        }
        assertFalse(air.frozen.isEmpty(), "it should freeze in air");
        assertTrue(mushy < 0.6 * above, "latent heat slows cooling while it crystallises: " + above + " vs " + mushy);
        assertEquals(HeatSolver.Product.EXTRUSIVE, air.frozen.getFirst()[2]);
        int inAir = ticks;
        // under water: quenched in moments, pillows (obsidian for rhyolite)
        for (MagmaComposition c : new MagmaComposition[]{basalt, MagmaComposition.RHYOLITIC}) {
            Grid water = new Grid(Cell.of(Kind.WATER, 4));
            water.put(0, 0, 0, new Cell(Kind.MELT, c.temperature(3), c.ordinal()));
            HeatSolver s = new HeatSolver(water, water);
            s.wake(key);
            int t = 0;
            while (water.frozen.isEmpty() && t++ < 10_000) s.tick();
            assertTrue(t < inAir / 5, "water cools it far faster than air: " + t + " vs " + inAir);
            assertEquals(c == basalt ? HeatSolver.Product.PILLOW : HeatSolver.Product.OBSIDIAN, water.frozen.getFirst()[2]);
        }
        // buried in rock: very slowly, coarse-grained
        Grid rock = new Grid(Cell.of(Kind.ROCK, 200));
        rock.put(0, 0, 0, new Cell(Kind.MELT, basalt.temperature(3), basalt.ordinal()));
        HeatSolver s = new HeatSolver(rock, rock);
        s.wake(key);
        int t = 0;
        while (rock.frozen.isEmpty() && t++ < 2_000_000) s.tick();
        assertTrue(t > inAir * 5, "rock cools it far more slowly than air: " + t + " vs " + inAir);
        assertEquals(HeatSolver.Product.INTRUSIVE, rock.frozen.getFirst()[2]);
    }

    @Test
    void enthalpyAndTemperatureAgree() {
        Grid grid = new Grid(Cell.of(Kind.INSULATOR, 0));
        grid.put(0, 0, 0, new Cell(Kind.MELT, 1100, MagmaComposition.ANDESITIC.ordinal()));
        HeatSolver solver = new HeatSolver(grid, grid);
        long key = HeatSolver.key(0, 0, 0);
        solver.kindAt(key);
        for (double t = 600; t <= 1400; t += 7) assertEquals(t, solver.temperatureOf(Kind.MELT, key, solver.enthalpy(Kind.MELT, key, t)), 1e-9);
        assertEquals(1100, solver.temperature(key), 1e-9, "met melt starts at the temperature it is described with (its heat step's)");
        assertEquals(HeatSolver.Product.GLASSY, HeatSolver.product(MagmaComposition.BASALTIC, 2, false, false));
        assertEquals(HeatSolver.Product.EXTRUSIVE, HeatSolver.product(MagmaComposition.BASALTIC, 0.01, false, false), "slow but exposed");
    }

    /** The solver alone on the GameTest's slab (14x3x14 conductors between heaters and coolers): cost per tick. */
    @Test
    @org.junit.jupiter.api.Tag("perf")
    void slabCost() {
        Grid grid = new Grid(Cell.of(Kind.AIR, 15));
        for (int x = 1; x <= 14; x++) for (int y = 2; y <= 4; y++) for (int z = 1; z <= 14; z++) grid.put(x, y, z, Cell.of(Kind.CONDUCTOR, 0));
        for (int y = 2; y <= 4; y++) for (int z = 1; z <= 14; z++) {
            grid.put(0, y, z, Cell.of(Kind.HEATER, 100));
            grid.put(15, y, z, Cell.of(Kind.COOLER, -100));
        }
        for (int x = 0; x <= 15; x++) for (int z = 0; z <= 15; z++) grid.put(x, 1, z, Cell.of(Kind.ROCK, 15));
        HeatSolver solver = new HeatSolver(grid, grid);
        for (int x = 1; x <= 14; x++) for (int y = 2; y <= 4; y++) for (int z = 1; z <= 14; z++) solver.wake(HeatSolver.key(x, y, z));
        for (int t = 0; t < 200; t++) solver.tick();
        long sum = 0;
        int ticks = 2000;
        for (int t = 0; t < ticks; t++) {
            solver.tick();
            sum += solver.spentNanos();
        }
        System.out.printf(java.util.Locale.ROOT, "heat solver alone, 588-conductor slab: %.4f ms/tick, %d updated%n", sum / 1e6 / ticks, solver.updated());
    }
}
