package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.common.world.WaterSolver.Census;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The water chemistry solver: saturation, conservation, hypoxia, producers, the API, saving. */
class WaterSolverTest {
    /** A world of cells given by census templates; anything unlisted is dry rock. */
    static final class Tank implements WaterSolver.World {
        final Map<Long, Census> cells = new HashMap<>();
        /** A rotating current about this cell column (blocks a tick at one cell out), if non-zero. */
        double swirl;
        int centreX, centreZ;
        int fertilised;

        Census add(int cx, int cy, int cz, double depth) {
            Census c = new Census();
            c.volume = 64;
            c.depth = depth;
            c.temperature = 15;
            c.transfer = 2.4;
            cells.put(WaterSolver.key(cx, cy, cz), c);
            return c;
        }

        /** Opens the faces between listed cells; a listed cell's other faces stay closed (or as set). */
        void connect() {
            for (var e : cells.entrySet()) {
                for (int d = 0; d < 6; d++) {
                    if (cells.containsKey(WaterSolver.neighbour(e.getKey(), d))) e.getValue().faces[d] = 16;
                }
            }
        }

        @Override
        public boolean census(long cell, Census out) {
            Census c = cells.get(cell);
            if (c == null) return true; // rock: no water
            out.volume = c.volume;
            out.surface = c.surface;
            out.light = c.light;
            out.produce = c.produce;
            out.demand = c.demand;
            out.plants = c.plants;
            out.floor = c.floor;
            System.arraycopy(c.faces, 0, out.faces, 0, 6);
            out.depth = c.depth;
            out.temperature = c.temperature;
            out.salinity = c.salinity;
            out.transfer = c.transfer;
            out.pco2 = c.pco2;
            out.alkalinity = c.alkalinity;
            out.metres = c.metres;
            out.ventCo2 = c.ventCo2;
            out.ventAcid = c.ventAcid;
            out.carbonateFloor = c.carbonateFloor;
            out.calcifiers = c.calcifiers;
            return true;
        }

        @Override
        public boolean loaded(long cell) {
            return true;
        }

        @Override
        public void current(long cell, double depth, long time, float[] out) {
            out[0] = (float) (-(WaterSolver.cz(cell) - centreZ) * swirl);
            out[1] = 0;
            out[2] = (float) ((WaterSolver.cx(cell) - centreX) * swirl);
        }

        @Override
        public void fertilise(long cell, int chances) {
            fertilised += chances;
        }
    }

    private static final double DAY = WaterSolver.DAY;

    @Test
    void saturationFollowsWeiss() {
        assertEquals(14.6, WaterSolver.saturation(0, 0), 0.1);
        assertEquals(9.09, WaterSolver.saturation(20, 0), 0.1);
        assertEquals(7.4, WaterSolver.saturation(20, 35), 0.1);
        assertEquals(6.2, WaterSolver.saturation(30, 35), 0.15);
        double last = Double.MAX_VALUE;
        for (int t = 0; t <= 35; t += 5) {
            double s = WaterSolver.saturation(t, 0);
            assertTrue(s < last, "colder water holds more oxygen");
            assertTrue(WaterSolver.saturation(t, 35) < s, "salt water holds less");
            last = s;
        }
    }

    @Test
    void transportMovesButNeverCreates() {
        Tank tank = new Tank();
        // a closed 4x4x3 basin: mixing, a swirling current and sinking snow, but no sources, sinks or air
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) for (int y = 0; y < 3; y++) {
            Census c = tank.add(x, y, z, 2 + (2 - y) * 4);
            if (y == 0) c.floor = 16;
        }
        tank.connect();
        tank.swirl = 0.02;
        tank.centreX = 2;
        tank.centreZ = 2;
        WaterSolver solver = new WaterSolver(tank, 1000);
        solver.processes = false;
        Random random = new Random(7);
        for (long k : tank.cells.keySet()) solver.materialise(k);
        for (long k : tank.cells.keySet()) solver.set(k, random.nextDouble() * 12, random.nextDouble(), random.nextDouble() * 2);
        for (long k : tank.cells.keySet()) solver.setCarbon(k, 1800 + random.nextDouble() * 400, 2100 + random.nextDouble() * 300);
        double[] before = solver.totals();
        for (int t = 1; t <= 200_000; t++) solver.tick(t);
        double[] after = solver.totals();
        assertEquals(before[0], after[0], 1e-9 * before[0], "oxygen");
        assertEquals(before[2], after[2], 1e-9 * before[2], "dissolved organic matter");
        assertEquals(before[5], after[5], 1e-9 * before[5], "dissolved inorganic carbon");
        assertEquals(before[6], after[6], 1e-9 * before[6], "alkalinity");
        assertEquals(before[1] + before[3], after[1] + after[3], 1e-9 * (before[1] + before[3]), "food in the water and on the floor");
        assertTrue(after[3] > 0, "some snow settled");
        // and it evened out (mixing works), then went to sleep
        double min = Double.MAX_VALUE, max = 0;
        for (long k : tank.cells.keySet()) {
            min = Math.min(min, solver.oxygenMgL(k));
            max = Math.max(max, solver.oxygenMgL(k));
        }
        assertTrue(max - min < 1, "mixed: " + min + ".." + max);
        assertEquals(48, solver.size(), "a closed basin asks for no neighbours");
    }

    @Test
    void sleepingAndWakingConserves() {
        Tank tank = new Tank();
        for (int x = 0; x < 6; x++) tank.add(x, 0, 0, 20).demand = 1; // (a consumer, so not dropped as background; processes are off)
        tank.connect();
        WaterSolver solver = new WaterSolver(tank, 100);
        solver.processes = false;
        for (long k : tank.cells.keySet()) solver.materialise(k);
        long t = 0;
        for (; t < 200_000 && solver.awakeCount() > 0; t++) solver.tick(t);
        assertEquals(0, solver.awakeCount(), "settled water sleeps");
        double before = solver.totals()[0];
        // a sink at one end wakes it, and what it takes is all that goes
        long end = WaterSolver.key(0, 0, 0);
        double taken = 0;
        for (int k = 0; k < 50; k++) taken += solver.breathe(end, 5);
        for (int k = 0; k < 20_000; k++) solver.tick(++t);
        assertTrue(solver.awakeCount() > 0 || solver.oxygenMgL(WaterSolver.key(5, 0, 0)) < solver.saturationOf(WaterSolver.key(5, 0, 0)), "the far end felt it");
        assertEquals(before - taken, solver.totals()[0], 1e-6);
    }

    /** A column of cells from the surface down to a floor, walled in at the sides. */
    private static Tank column(int cells, double demandAtBottom, double produceAtTop) {
        Tank tank = new Tank();
        for (int k = 0; k < cells; k++) {
            Census c = tank.add(0, cells - 1 - k, 0, 2 + 4 * k);
            c.light = WaterSolver.lightFactor(15 - (2 + 4 * k));
            if (k == 0) {
                c.surface = 16;
                c.produce = produceAtTop;
                c.plants = produceAtTop > 0 ? 16 : 0;
            }
            if (k == cells - 1) {
                c.floor = 16;
                c.demand = demandAtBottom;
            }
        }
        tank.connect();
        return tank;
    }

    private static double bottomOxygen(Tank tank, int cells, double days) {
        WaterSolver solver = new WaterSolver(tank, 1000);
        for (long k : tank.cells.keySet()) solver.materialise(k);
        solver.advance((long) (days * DAY));
        return solver.oxygen(WaterSolver.key(0, 0, 0));
    }

    @Test
    void stagnantDeepWaterGoesHypoxic() {
        // four mouldy piles of detritus (27 g of oxygen a day) on the floor of a walled pit 26 blocks deep
        double deep = bottomOxygen(column(7, 27, 0), 7, 60);
        assertTrue(deep < 0.3, "the deep pit is hypoxic: " + deep);
        // the same piles in the wind-mixed shallows (8 blocks deep)
        double shallow = bottomOxygen(column(2, 27, 0), 2, 60);
        assertTrue(shallow > 0.8, "the mixed shallows stay oxygenated: " + shallow);
    }

    @Test
    void producersOxygenateAndTheAirPullsBack() {
        // a walled pool 4 deep, its floor covered by stromatolites (16 x 5 g a day in bright light)
        Tank lit = column(1, 0, 80);
        WaterSolver solver = new WaterSolver(lit, 10);
        long k = WaterSolver.key(0, 0, 0);
        solver.materialise(k);
        solver.advance((long) (5 * DAY));
        assertTrue(solver.oxygen(k) > 1.05, "a producer bed supersaturates: " + solver.oxygen(k));
        assertTrue(solver.oxygen(k) < 2, "but the air pulls it back: " + solver.oxygen(k));
        assertTrue(solver.production(k) > 0);
        // the same pool with rotting detritus instead has less than one with nothing in it (whose plankton make a little)
        WaterSolver bare = new WaterSolver(column(1, 0, 0), 10);
        bare.materialise(k);
        bare.advance((long) (5 * DAY));
        Tank rotting = column(1, 40, 0);
        WaterSolver other = new WaterSolver(rotting, 10);
        other.materialise(k);
        other.advance((long) (5 * DAY));
        assertTrue(other.oxygen(k) < bare.oxygen(k) - 0.05, "detritus draws it down: " + other.oxygen(k) + " against " + bare.oxygen(k));
        // covered (no air), it runs out
        rotting.cells.get(k).surface = 0;
        rotting.cells.get(k).light = 0;
        WaterSolver covered = new WaterSolver(rotting, 10);
        covered.materialise(k);
        covered.advance((long) (40 * DAY));
        assertTrue(covered.oxygen(k) < 0.1, "a covered rotting pool goes anoxic: " + covered.oxygen(k));
    }

    @Test
    void openWaterStaysBackground() {
        // one open-water surface cell among background water: it must not spread for no reason
        Tank tank = new Tank();
        Census c = tank.add(0, 10, 0, 1.5);
        c.surface = 16;
        c.light = WaterSolver.lightFactor(13.5);
        for (int d = 0; d < 6; d++) if (d != WaterSolver.UP) c.faces[d] = 16;
        WaterSolver solver = new WaterSolver(tank, 100);
        long k = WaterSolver.key(0, 10, 0);
        solver.materialise(k);
        for (int t = 1; t <= 5 * DAY; t++) solver.tick(t);
        assertEquals(0, solver.counters()[1], "asked for no neighbours (oxygen " + solver.oxygen(k) + ", food " + solver.food(k, 0)
                + " vs " + WaterSolver.profileFood(1.5) + ", DOM " + solver.dom(k, 0) + " vs " + WaterSolver.profileDom(1.5) + ")");
        assertFalse(solver.awake(k), "and it settled");
    }

    @Test
    void nutrientStoresSurviveReloadAndEachCanLimitGrowth() {
        Tank tank = column(1, 0, 0);
        WaterSolver initial = new WaterSolver(tank, 10);
        long k = WaterSolver.key(0, 0, 0);
        initial.materialise(k);
        float[] values = initial.savedValues();
        for (int j = 0; j < 3; j++) {
            float[] limited = values.clone();
            limited[7+j] = 0;
            limited[1] = 0.01f;
            WaterSolver restored = new WaterSolver(tank, 10);
            restored.load(initial.savedKeys(), limited);
            assertEquals(0, restored.nutrients(k)[j], 1e-8);
            restored.set(k, 8, 0.01, WaterSolver.REFRACTORY);
            restored.advance((long) DAY);
            assertTrue(restored.food(k, 0) < 0.02);
        }
        WaterSolver old = new WaterSolver(tank, 10);
        old.load(initial.savedKeys(), java.util.Arrays.copyOf(values, 7), 7);
        assertTrue(old.nutrients(k)[0] > 0);
        assertEquals(values[4], old.savedValues()[4], 1e-5);
    }

    @Test
    void planktonGrowsInTheLightAndFeedsTheFloor() {
        assertTrue(WaterSolver.profileFood(2) > 0.1, "lit water carries plankton: " + WaterSolver.profileFood(2));
        assertTrue(WaterSolver.profileFood(40) < WaterSolver.profileFood(2) * 0.2, "deep water only marine snow");
        Tank tank = column(1, 0, 0);
        WaterSolver solver = new WaterSolver(tank, 10);
        long k = WaterSolver.key(0, 0, 0);
        solver.materialise(k);
        double food = solver.food(k, 0);
        assertTrue(solver.filter(k, 0, 64, 1) > 0.9 * food * 64, "filtering all the water takes nearly all the food");
        assertTrue(solver.food(k, 0) < 0.1 * food);
        solver.advance((long) (6 * DAY));
        assertTrue(solver.food(k, 0) > 0.5 * food, "it grows back: " + solver.food(k, 0));
        assertTrue(solver.sediment(k) > 0, "and snow settles on the floor");
    }

    @Test
    void apiTakesOnlyWhatIsThere() {
        Tank tank = column(1, 0, 0);
        WaterSolver solver = new WaterSolver(tank, 10);
        long k = WaterSolver.key(0, 0, 0);
        solver.materialise(k);
        double total = solver.oxygenMgL(k) * 64;
        assertEquals(3, solver.breathe(k, 3), 1e-9);
        assertEquals(total - 3, solver.breathe(k, 1e6), 1e-6, "no more than there is");
        assertEquals(0, solver.oxygen(k), 1e-9);
        double labile = solver.labile(k, 0);
        assertEquals(labile * 64, solver.absorb(k, 0, 1e6), 1e-6, "only the labile part can be absorbed");
        assertEquals(WaterSolver.REFRACTORY, solver.dom(k, 0), 1e-9);
        solver.addDom(k, 10);
        assertEquals(10, solver.absorb(k, 0, 100), 1e-6);
        // background water: what is taken shows once the cell is materialised
        long other = WaterSolver.key(5, 5, 5);
        tank.add(5, 5, 5, 30);
        assertEquals(1, solver.breathe(other, 1), 1e-9);
        assertFalse(solver.has(other));
        solver.tick(1);
        assertTrue(solver.has(other));
        assertEquals(1 - 1.0 / 64 / solver.saturationOf(other), solver.oxygen(other), 1e-4);
    }

    @Test
    void plantsTakeUpDomAndSpread() {
        Tank tank = column(1, 0, 40);
        WaterSolver solver = new WaterSolver(tank, 10);
        long k = WaterSolver.key(0, 0, 0);
        solver.materialise(k);
        solver.addDom(k, 40);
        solver.advance((long) DAY);
        assertTrue(tank.fertilised >= 2, "rot feeds plants: " + tank.fertilised);
    }

    @Test
    void savedStateComesBack() {
        Tank tank = column(3, 10, 30);
        WaterSolver solver = new WaterSolver(tank, 10);
        for (long k : tank.cells.keySet()) solver.materialise(k);
        solver.advance((long) DAY);
        WaterSolver loaded = new WaterSolver(tank, 10);
        loaded.load(solver.savedKeys(), solver.savedValues());
        assertEquals(solver.size(), loaded.size());
        for (long k : tank.cells.keySet()) {
            assertEquals(solver.oxygenMgL(k), loaded.oxygenMgL(k), 1e-5);
            assertEquals(solver.food(k, 0), loaded.food(k, 0), 1e-6);
            assertEquals(solver.dom(k, 0), loaded.dom(k, 0), 1e-6);
            assertEquals(solver.sediment(k), loaded.sediment(k), 1e-4);
            assertEquals(solver.dic(k), loaded.dic(k), 1e-3);
            assertEquals(solver.alkalinity(k), loaded.alkalinity(k), 1e-3);
        }
        // counted again once ticked, then carries on
        for (int t = 1; t < 200; t++) loaded.tick(t);
        assertEquals(solver.saturationOf(WaterSolver.key(0, 0, 0)), loaded.saturationOf(WaterSolver.key(0, 0, 0)), 1e-6);
    }

    /** A tank from a set of water blocks (packed by {@link #block}), offset against the cell grid. */
    static Tank blocks(Set<Long> water, int ox, int oy, int oz) {
        Tank tank = new Tank();
        int[][] off = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (long b : water) {
            int x = (int) (b >> 20) - 512, y = (int) (b >> 10 & 1023) - 512, z = (int) (b & 1023) - 512;
            int cx = Math.floorDiv(x + ox, 4), cy = Math.floorDiv(y + oy, 4), cz = Math.floorDiv(z + oz, 4);
            Census c = tank.cells.get(WaterSolver.key(cx, cy, cz));
            if (c == null) {
                c = tank.add(cx, cy, cz, 0);
                c.volume = 0;
                c.light = 0.95;
            }
            c.volume++;
            if (!water.contains(block(x, y - 1, z))) c.floor++;
            if (!water.contains(block(x, y + 1, z))) c.surface++;
            for (int d = 0; d < 6; d++) {
                int nx = x + off[d][0], ny = y + off[d][1], nz = z + off[d][2];
                if (water.contains(block(nx, ny, nz)) && (Math.floorDiv(nx + ox, 4) != cx || Math.floorDiv(ny + oy, 4) != cy || Math.floorDiv(nz + oz, 4) != cz)) c.faces[d]++;
            }
        }
        return tank;
    }

    static long block(int x, int y, int z) {
        return (long) (x + 512) << 20 | (long) (y + 512) << 10 | (z + 512);
    }

    /**
     * A pool that doesn't line up with the cells (slivers of a few blocks beside whole cells) in a current: the water a
     * current carries out of a whole cell used to overfill or drain a sliver many times over, and the oxygen it then
     * reported blew up (to NaN within minutes, which suffocated every organism in it).
     */
    @Test
    void slivers() {
        Set<Long> water = new HashSet<>();
        for (int x = 1; x <= 12; x++) for (int z = 1; z <= 12; z++) for (int y = 2; y <= 7; y++) water.add(block(x, y, z));
        for (int ox = 0; ox < 3; ox++) for (int oy = 0; oy < 4; oy++) for (double swirl : new double[]{0.03, 0.1}) for (boolean ahead : new boolean[]{false, true}) {
            Tank tank = blocks(water, ox, oy, 0);
            tank.swirl = swirl;
            tank.centreX = 2;
            tank.centreZ = 2;
            WaterSolver solver = new WaterSolver(tank, 1000);
            for (long k : tank.cells.keySet()) solver.materialise(k);
            if (ahead) solver.advance(4 * (long) DAY);
            else for (int t = 1; t <= DAY; t++) solver.tick(t);
            for (long k : tank.cells.keySet()) {
                double o = solver.oxygen(k);
                assertTrue(o >= 0 && o < 1.6, "offset " + ox + "," + oy + ", current " + swirl + (ahead ? ", run ahead" : "") + ": oxygen " + o);
            }
        }
    }

    // ---------------------------------------------------------------- carbonate chemistry (3 December 2026)

    private static double[] state(WaterSolver solver, long k) {
        double[] st = new double[Carbonate.STATE];
        assertTrue(solver.carbonate(k, st));
        return st;
    }

    @Test
    void carbonateChemistryMatchesTheOcean() {
        double[] k = new double[Carbonate.CONSTANTS], bg = new double[2], st = new double[Carbonate.STATE];
        // today's warm surface sea: pH ~8.2, aragonite ~4, calcite ~6 (GLODAP tropics)
        Carbonate.constants(25, 35, 0, k);
        Carbonate.background(k, 280, Carbonate.SEA_ALKALINITY, 0, bg);
        Carbonate.state(bg[0], bg[1], k, st);
        System.out.printf(java.util.Locale.ROOT, "25 °C surface sea: DIC %.0f, pH %.2f, Ω calcite %.2f, aragonite %.2f, pCO2 %.0f%n", bg[0], st[0], st[1], st[2], st[3]);
        assertEquals(8.17, st[Carbonate.PH], 0.05);
        assertEquals(4.2, st[Carbonate.OMEGA_ARAGONITE], 0.4);
        assertEquals(6.4, st[Carbonate.OMEGA_CALCITE], 0.6);
        assertEquals(280, st[Carbonate.PCO2], 1);
        assertTrue(bg[0] > 1850 && bg[0] < 2050, "DIC " + bg[0]);
        // cold deep water: undersaturated (the saturation horizons: aragonite near 1 km, calcite near 2.7 km)
        Carbonate.constants(2, 35, 2000, k);
        Carbonate.background(k, 280, Carbonate.SEA_ALKALINITY, 2000, bg);
        Carbonate.state(bg[0], bg[1], k, st);
        assertTrue(st[Carbonate.OMEGA_ARAGONITE] < 1, "deep water dissolves aragonite: " + st[Carbonate.OMEGA_ARAGONITE]);
        Carbonate.constants(2, 35, 4000, k);
        Carbonate.background(k, 280, Carbonate.SEA_ALKALINITY, 4000, bg);
        Carbonate.state(bg[0], bg[1], k, st);
        assertTrue(st[Carbonate.OMEGA_CALCITE] < 1, "and abyssal water calcite: " + st[Carbonate.OMEGA_CALCITE]);
        // the same water at the surface is saturated: it is the pressure and the respired CO2
        Carbonate.constants(2, 35, 0, k);
        Carbonate.background(k, 280, Carbonate.SEA_ALKALINITY, 0, bg);
        Carbonate.state(bg[0], bg[1], k, st);
        assertTrue(st[Carbonate.OMEGA_ARAGONITE] > 1.5, "cold surface water is still saturated: " + st[Carbonate.OMEGA_ARAGONITE]);
        // the Early Ediacaran: ten times the CO2, but a more alkaline sea: lower pH, yet more supersaturated
        Carbonate.constants(25, 35, 0, k);
        Carbonate.background(k, 3000, 7000, 0, bg);
        Carbonate.state(bg[0], bg[1], k, st);
        assertTrue(st[Carbonate.PH] < 7.8 && st[Carbonate.OMEGA_ARAGONITE] > 4.5, "Ediacaran: pH " + st[0] + ", Ω aragonite " + st[2]);
        // hydrogen() solves the alkalinity balance
        Carbonate.constants(15, 35, 0, k);
        double h = Carbonate.hydrogen(2000, 2200, k[Carbonate.K1], k[Carbonate.K2]);
        double alk = Carbonate.co2(2000, h, k[Carbonate.K1], k[Carbonate.K2]) * (k[Carbonate.K1] / h + 2 * k[Carbonate.K1] * k[Carbonate.K2] / (h * h));
        assertEquals(2200, alk, 1e-6);
    }

    @Test
    void coldDeepWaterInTheFieldIsUndersaturated() {
        Tank tank = new Tank();
        Census deep = tank.add(0, 0, 0, 1500);
        deep.temperature = 2;
        deep.salinity = 35;
        Census shallow = tank.add(10, 0, 0, 2);
        shallow.temperature = 25;
        shallow.salinity = 35;
        WaterSolver solver = new WaterSolver(tank, 10);
        long d = WaterSolver.key(0, 0, 0), s = WaterSolver.key(10, 0, 0);
        solver.materialise(d);
        solver.materialise(s);
        assertTrue(state(solver, d)[Carbonate.OMEGA_ARAGONITE] < 1, "1.5 km down, 2 °C: corrosive to aragonite");
        assertTrue(state(solver, s)[Carbonate.OMEGA_ARAGONITE] > 3, "warm surface water: supersaturated");
    }

    /** A closed, dark, still cell of sea water (no air) with these producers and consumers (g of oxygen a day). */
    private static double[] closed(double produce, double demand, double days) {
        Tank tank = new Tank();
        Census c = tank.add(0, 0, 0, 2);
        c.salinity = 35;
        c.produce = produce;
        c.demand = demand;
        WaterSolver solver = new WaterSolver(tank, 10);
        long k = WaterSolver.key(0, 0, 0);
        solver.materialise(k);
        double[] before = state(solver, k);
        solver.advance((long) (days * DAY));
        double[] after = state(solver, k);
        return new double[]{before[Carbonate.PH], after[Carbonate.PH], after[Carbonate.OMEGA_ARAGONITE]};
    }

    @Test
    void respirationLowersPhAndPhotosynthesisRaisesIt() {
        double[] respiring = closed(0, 60, 5), photosynthesising = closed(120, 0, 5);
        System.out.printf(java.util.Locale.ROOT, "pH %.2f -> respiring %.2f, photosynthesising %.2f%n", respiring[0], respiring[1], photosynthesising[1]);
        assertTrue(respiring[1] < respiring[0] - 0.1, "respiration's CO2 lowers the pH: " + respiring[1]);
        assertTrue(photosynthesising[1] > photosynthesising[0] + 0.1, "photosynthesis raises it: " + photosynthesising[1]);
        // organisms breathing (the API) add their CO2 too
        Tank tank = new Tank();
        tank.add(0, 0, 0, 2).salinity = 35;
        WaterSolver solver = new WaterSolver(tank, 10);
        long k = WaterSolver.key(0, 0, 0);
        solver.materialise(k);
        double dic = solver.dic(k);
        solver.breathe(k, 10);
        assertEquals(dic + 10 * Carbonate.C_PER_O2 / 64, solver.dic(k), 1e-6, "breathing out CO2");
    }

    @Test
    void ventsAcidifyAndLimestoneBuffers() {
        // a closed cell over a vent's CO2 and acid, with a bare floor and with a limestone one
        double[] bare = vented(0), limestone = vented(16);
        System.out.printf(java.util.Locale.ROOT, "vented 10 days: bare floor pH %.2f Ω calcite %.2f; limestone floor pH %.2f Ω calcite %.2f%n",
                bare[0], bare[1], limestone[0], limestone[1]);
        assertTrue(bare[1] < 1, "vent water dissolves carbonate: " + bare[1]);
        assertTrue(limestone[0] > bare[0] + 0.1 && limestone[1] > bare[1], "a limestone floor buffers it");
        // shells laid on the floor dissolve in that water, and are kept in saturated water
        Tank tank = new Tank();
        Census c = tank.add(0, 0, 0, 2);
        c.salinity = 35;
        c.ventCo2 = 2000;
        c.ventAcid = 400;
        Census still = tank.add(5, 0, 0, 2);
        still.salinity = 35;
        WaterSolver solver = new WaterSolver(tank, 10);
        long k = WaterSolver.key(0, 0, 0), s = WaterSolver.key(5, 0, 0);
        solver.materialise(k);
        solver.materialise(s);
        solver.addLooseCarbonate(k, 5);
        solver.addLooseCarbonate(s, 5);
        solver.advance((long) (10 * DAY));
        assertTrue(solver.looseCarbonate(k) < 2.5, "shells dissolve in corrosive water: " + solver.looseCarbonate(k));
        assertEquals(5, solver.looseCarbonate(s), 1e-9, "and are kept in saturated water");
    }

    private static double[] vented(double limestone) {
        Tank tank = new Tank();
        Census c = tank.add(0, 0, 0, 2);
        c.salinity = 35;
        c.ventCo2 = 1000;
        c.ventAcid = 200;
        c.floor = 16;
        c.carbonateFloor = limestone;
        WaterSolver solver = new WaterSolver(tank, 10);
        long k = WaterSolver.key(0, 0, 0);
        solver.materialise(k);
        solver.advance((long) (10 * DAY));
        double[] st = state(solver, k);
        return new double[]{st[Carbonate.PH], st[Carbonate.OMEGA_CALCITE]};
    }

    @Test
    void theAirPullsCarbonBack() {
        // CO2-rich water at an open surface degasses towards the air's (more slowly than oxygen: the buffer)
        Tank tank = new Tank();
        Census c = tank.add(0, 0, 0, 2);
        c.salinity = 35;
        c.surface = 16;
        WaterSolver solver = new WaterSolver(tank, 10);
        long k = WaterSolver.key(0, 0, 0);
        solver.materialise(k);
        double equilibrium = solver.dic(k);
        solver.setCarbon(k, equilibrium + 200, solver.alkalinity(k));
        double low = state(solver, k)[Carbonate.PH];
        solver.advance((long) (5 * DAY));
        double mid = solver.dic(k);
        solver.advance((long) (300 * DAY));
        assertTrue(mid < equilibrium + 200 && mid > equilibrium + 20, "degassing takes weeks: " + (mid - equilibrium));
        assertEquals(equilibrium, solver.dic(k), 30, "and gets there (near enough to sleep)");
        assertTrue(state(solver, k)[Carbonate.PH] > low + 0.1);
    }

    @Test
    void oldSavesLoadWithBackgroundCarbon() {
        Tank tank = column(2, 0, 0);
        WaterSolver solver = new WaterSolver(tank, 10);
        for (long k : tank.cells.keySet()) solver.materialise(k);
        // a format-1 save: four values a cell
        float[] all = solver.savedValues(), old = new float[all.length / WaterSolver.SAVED * 4];
        for (int c = 0; c < old.length / 4; c++) System.arraycopy(all, c * WaterSolver.SAVED, old, c * 4, 4);
        WaterSolver loaded = new WaterSolver(tank, 10);
        loaded.load(solver.savedKeys(), old, 4);
        for (int t = 1; t <= 400; t++) loaded.tick(t);
        for (long k : tank.cells.keySet()) assertEquals(solver.dic(k), loaded.dic(k), 30, "background carbon after the census");
    }

    @Test
    void costOfARealisticField() {
        // a loaded sea 160 x 160 blocks, 32 deep (40 x 40 x 8 cells = 12,800), producers on a tenth of the floor cells,
        // detritus on another tenth; 5,000 organisms breathing and filtering every 4 ticks
        Tank tank = new Tank();
        Random random = new Random(3);
        for (int x = 0; x < 40; x++) for (int z = 0; z < 40; z++) for (int y = 0; y < 8; y++) {
            Census c = tank.add(x, y, z, 2 + (7 - y) * 4);
            c.light = WaterSolver.lightFactor(15 - c.depth);
            if (y == 7) c.surface = 16;
            if (y == 0) {
                c.floor = 16;
                double r = random.nextDouble();
                if (r < 0.1) c.produce = 40;
                else if (r < 0.2) c.demand = 20;
            }
        }
        tank.connect();
        tank.swirl = 0.0015;
        tank.centreX = 20;
        tank.centreZ = 20;
        WaterSolver solver = new WaterSolver(tank, 20000);
        for (long k : tank.cells.keySet()) solver.materialise(k);
        double[] ox = new double[5000], oy = new double[5000], oz = new double[5000];
        for (int k = 0; k < ox.length; k++) {
            ox[k] = random.nextDouble() * 160;
            oy[k] = random.nextDouble() * 32;
            oz[k] = random.nextDouble() * 160;
        }
        double[] fresh = measure(solver, ox, oy, oz, 1, 4000);
        int awakeFresh = solver.awakeCount();
        solver.advance(3 * (long) DAY);
        double[] settled = measure(solver, ox, oy, oz, 4001 + 3 * (long) DAY, 4000);
        System.out.printf(java.util.Locale.ROOT, "water chemistry: %d cells; fresh (%d awake): solver %.3f ms/tick, organisms' calls %.3f ms/tick; "
                        + "after 3 days (%d awake): solver %.3f ms/tick, calls %.3f ms/tick (1,250 organisms x 2 calls a tick)%n",
                solver.size(), awakeFresh, fresh[0], fresh[1], solver.awakeCount(), settled[0], settled[1]);
        double spent = fresh[0];
        int ticks = 1;
        assertTrue(spent < 5, "affordable");
    }

    /** {solver ms a tick, organisms' calls ms a tick} over some ticks. */
    private static double[] measure(WaterSolver solver, double[] ox, double[] oy, double[] oz, long from, int ticks) {
        long spent = 0, apiSpent = 0;
        for (long t = from; t < from + ticks; t++) {
            long s = System.nanoTime();
            solver.tick(t);
            spent += System.nanoTime() - s;
            s = System.nanoTime();
            for (int k = (int) (t & 3); k < ox.length; k += 4) {
                long c = WaterSolver.cellOf((int) ox[k], (int) oy[k], (int) oz[k]);
                solver.breathe(c, 0.002);
                solver.filter(c, 0, 0.05, 0.5);
            }
            apiSpent += System.nanoTime() - s;
        }
        return new double[]{spent / 1e6 / ticks, apiSpent / 1e6 / ticks};
    }
}
