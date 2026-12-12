package net.github.claraworlddom.serilis.common.world.weather;

import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.github.claraworlddom.serilis.common.world.temperature.TemperatureModel;
import org.junit.jupiter.api.Test;

import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.*;

/** The planetary atmosphere grid: transport across the seam, moisture accounting, thresholds, rain shadows, sizing. */
class AtmosphereTest {
    static final int SEA_LEVEL = 63;
    static final Atmosphere.Params QUIET = new Atmosphere.Params(Atmosphere.Params.DEFAULT.windScale(), 0, true, false);

    /** A 64×32 grid of 256-block cells, wrapping east-west, with each cell's surface from {@code cell}. */
    static Atmosphere planet(IntFunction<Atmosphere.SurfaceSample> cell, Atmosphere.Params params) {
        Atmosphere.Grid grid = new Atmosphere.Grid(64, 32, 256, 256, -8192, -4096, true, false);
        Atmosphere.SurfaceSample[] samples = new Atmosphere.SurfaceSample[grid.cells()];
        for (int i = 0; i < samples.length; i++) samples[i] = cell.apply(i);
        return new Atmosphere(grid, Atmosphere.Surface.of(grid, SEA_LEVEL, samples), TemperatureModel.Settings.EARTH, 42, params);
    }

    static Atmosphere.SurfaceSample flat(double sea, double windX, double windZ, double latitude) {
        return new Atmosphere.SurfaceSample(0, sea, 15, 0.5, latitude, 0, windX, windZ);
    }

    @Test
    void localFrontIsSharedAcrossPlayersAndFollowsTheForecast() {
        var grid = Atmosphere.Grid.forShape(new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 40_000_000, 2));
        assertTrue(LocalWeather.needed(grid));
        var samples = new Atmosphere.SurfaceSample[grid.cells()];
        java.util.Arrays.fill(samples, flat(1, 8, 0, 40));
        var model = new Atmosphere(grid, Atmosphere.Surface.of(grid, SEA_LEVEL, samples), TemperatureModel.Settings.EARTH, 42, QUIET);
        var state = model.initial(0);
        java.util.Arrays.fill(state.cover, 0.7f);
        java.util.Arrays.fill(state.rh, 0.9f);
        java.util.Arrays.fill(state.rain, 2f);
        var local = new LocalWeather();
        var windows = java.util.List.of(new LocalWeather.Window(0,0), new LocalWeather.Window(4,0));
        local.update(model,state,windows,42);
        var first = local.snapshot(model,state,0,0,0);
        var second = local.snapshot(model,state,4,0,0);
        assertEquals(first.cover()[first.index(1,1)],second.cover()[second.index(1,1)]);
        assertEquals(local.at(384,384).rain(),first.rain()[first.index(1,1)],1e-5);
        assertNotEquals(first.cover()[0],first.cover()[100],1e-5);
        assertNotNull(WeatherSnapshot.decode(first.encode()));
        var outside = local.at(2176,128);
        local.seed(state.step,128,128,900,20,1);
        local.update(model,state,windows,42);
        assertEquals(20,local.at(128,128).rain());
        assertEquals(1,local.at(128,128).storm());
        assertEquals(outside,local.at(2176,128));
        var before = local.at(128,128);
        local.update(model,model.run(state,1),windows,42);
        assertNotEquals(before,local.at(128,128));
        local.update(model,state,java.util.List.of(),42);
        assertNull(local.at(128,128));
    }

    @Test
    void advectionConservesAndWrapsAcrossTheSeam() {
        Atmosphere a = planet(i -> flat(1, 10, 0, 45), new Atmosphere.Params(Atmosphere.Params.DEFAULT.windScale(), 0, false, false));
        Atmosphere.State s = a.initial(0);
        java.util.Arrays.fill(s.q, 0);
        java.util.Arrays.fill(s.c, 0);
        // a blob of vapour at the east edge, row 16
        int row = 16;
        for (int x = 58; x < 62; x++) s.q[row * 64 + x] = 10;
        double before = s.totalWater();
        double startX = centroidX(a, s, row);
        int steps = 200;
        s = a.run(s, steps);
        assertEquals(before, s.totalWater(), before * 1e-5, "advection must conserve water");
        double moved = Atmosphere.Params.DEFAULT.windScale() * 10 * Atmosphere.STEP_TICKS * steps;
        double expected = startX + moved;
        double period = 64 * 256;
        expected -= period * Math.floor((expected + 8192) / period);
        double got = centroidX(a, s, row);
        double error = Math.abs(a.grid.dx(expected, got));
        assertTrue(error < 256, "the blob crossed the seam and moved with the wind: expected x " + expected + ", got " + got);
        assertTrue(moved > 1000, "it really travelled across the seam");
    }

    /** The circular mean x of a row's vapour. */
    static double centroidX(Atmosphere a, Atmosphere.State s, int row) {
        double sx = 0, sy = 0, period = a.grid.nx() * a.grid.cellX();
        for (int x = 0; x < a.grid.nx(); x++) {
            double angle = 2 * Math.PI * (a.grid.centreX(x) - a.grid.x0()) / period;
            sx += s.q[row * a.grid.nx() + x] * Math.cos(angle);
            sy += s.q[row * a.grid.nx() + x] * Math.sin(angle);
        }
        return a.grid.x0() + Math.floorMod((long) Math.round((Math.atan2(sy, sx) / (2 * Math.PI)) * period), (long) period);
    }

    @Test
    void waterIsAccountedFor() {
        // sea in the west half, land in the east, westerlies with a bend, lows forming
        Atmosphere a = planet(i -> {
            int x = i % 64, z = i / 64;
            double lat = 70 - z * 140.0 / 31;
            return new Atmosphere.SurfaceSample(x < 32 ? 0 : 100 + 30 * Math.sin(x), x < 32 ? 1 : 0, 20 - Math.abs(lat) * 0.4, 0.5, lat, x * 5.6 - 180,
                    8, 3 * Math.sin(z * 0.3));
        }, Atmosphere.Params.DEFAULT);
        Atmosphere.State s = a.run(a.initial(0), 10);
        double before = s.totalWater(), evaporated = 0, precipitated = 0;
        for (int k = 0; k < 100; k++) {
            s = a.step(s, Atmosphere.STEP_TICKS);
            evaporated += s.evaporated;
            precipitated += s.precipitated;
        }
        double after = s.totalWater();
        int raining = 0, stormy = 0;
        double cover = 0, maxRain = 0, rh = 0;
        for (int i = 0; i < s.q.length; i++) {
            if (s.rain[i] > 0.1) raining++;
            if (s.storm[i] > 0.2) stormy++;
            cover += s.cover[i];
            rh += s.rh[i];
            maxRain = Math.max(maxRain, s.rain[i]);
        }
        long start = System.nanoTime();
        a.run(s, 20);
        System.out.printf("climate: raining %.1f%% of cells, stormy %.1f%%, mean cover %.2f, mean RH %.2f, max rain %.1f mm/h, %d lows forming, %.2f ms a step (%d cells)%n",
                100.0 * raining / s.q.length, 100.0 * stormy / s.q.length, cover / s.q.length, rh / s.q.length, maxRain, s.lows.size(),
                (System.nanoTime() - start) / 20e6, s.q.length);
        assertTrue(precipitated > 0, "it rains somewhere");
        assertTrue(evaporated > 0, "water evaporates somewhere");
        assertEquals(before + evaporated - precipitated, after, 1e-4 * before,
                "water in = water out: before " + before + " + evaporated " + evaporated + " - precipitated " + precipitated + " vs " + after);
    }

    @Test
    void condensationAndRainHaveThresholds() {
        // still, dry land everywhere (little evaporation), no transport
        Atmosphere a = planet(i -> new Atmosphere.SurfaceSample(0, 0, 15, 0, 45, 0, 0, 0), QUIET);
        Atmosphere.State s = a.initial(0);
        Atmosphere.State probe = a.step(s, Atmosphere.STEP_TICKS);
        int below = 10 * 64 + 10, above = 10 * 64 + 20, light = 20 * 64 + 10, heavy = 20 * 64 + 20;
        double ws = Atmosphere.saturation(probe.surfaceT[below]);
        java.util.Arrays.fill(s.c, 0);
        s.q[below] = (float) (0.7 * ws);
        s.q[above] = (float) (1.1 * ws);
        s.q[light] = s.q[heavy] = (float) (0.79 * ws);
        s.c[light] = (float) (0.5 * Atmosphere.RAIN_THRESHOLD);
        s.c[heavy] = 3;
        Atmosphere.State n = a.step(s, Atmosphere.STEP_TICKS);
        assertEquals(0, n.c[below], 1e-6, "below 80% of saturation no cloud forms");
        assertTrue(n.c[above] > 0.05, "supersaturated air condenses: " + n.c[above]);
        assertEquals(0, n.rain[light], 1e-9, "thin cloud doesn't rain");
        assertEquals(0, n.rain[below], 1e-9);
        assertTrue(n.rain[heavy] > 0.5, "thick cloud rains: " + n.rain[heavy] + " mm/h");
        assertTrue(n.cover[heavy] > 0.9 && n.cover[below] < 0.3, "cover follows the cloud water");
        assertTrue(n.top[heavy] > n.base[heavy], "clouds have depth");
    }

    @Test
    void mountainsCastRainShadows() {
        // westerlies from an ocean over a ridge (cells 24-27, 600 blocks up) onto lowland; one latitude
        Atmosphere a = planet(i -> {
            int x = i % 64;
            boolean sea = x < 16 || x >= 56;
            double h = sea ? 0 : x >= 24 && x < 28 ? 600 : x >= 20 && x < 24 ? 150 * (x - 19) : 40;
            return new Atmosphere.SurfaceSample(h, sea ? 1 : 0, 18 - h * 0.035, 0.5, 40, 0, 10, 0);
        }, QUIET);
        Atmosphere.State s = a.run(a.initial(0), 600);
        double windward = 0, lee = 0, qWindward = 0, qLee = 0;
        int samples = 0;
        for (int k = 0; k < 200; k++) {
            s = a.step(s, Atmosphere.STEP_TICKS);
            for (int z = 4; z < 28; z++) {
                for (int x = 20; x < 28; x++) {
                    windward += s.rain[z * 64 + x];
                    qWindward += s.rh[z * 64 + x];
                }
                for (int x = 30; x < 38; x++) {
                    lee += s.rain[z * 64 + x];
                    qLee += s.rh[z * 64 + x];
                }
            }
            samples++;
        }
        assertTrue(windward > 0, "the windward slope gets rain");
        assertTrue(windward > 3 * lee, "the lee is in the rain shadow: windward " + windward / samples + " vs lee " + lee / samples);
        System.out.printf("rain shadow: windward %.3f mm/h, lee %.3f mm/h, relative humidity %.2f vs %.2f%n", windward / samples / 192, lee / samples / 192,
                qWindward / samples / 192, qLee / samples / 192);
        assertTrue(qLee < qWindward, "air past the ridge is drier (relative humidity)");
    }

    @Test
    void gridSizeIsCappedAndCellsGrowWithThePlanet() {
        Atmosphere.Grid small = Atmosphere.Grid.forShape(WorldShape.planet(4096));
        Atmosphere.Grid reference = Atmosphere.Grid.forShape(WorldShape.planet(32768));
        Atmosphere.Grid earth = Atmosphere.Grid.forShape(WorldShape.planet(40_000_000));
        assertEquals(32, small.nx());
        assertEquals(128, small.cellX(), 1e-9);
        assertEquals(128, reference.nx());
        assertEquals(256, reference.cellX(), 1e-9);
        assertTrue(earth.cells() <= 256 * 256, "cells capped: " + earth.cells());
        assertTrue(earth.cellX() > 100_000, "cells grow with the planet");
        assertTrue(earth.wrapX() && !earth.wrapZ());
        Atmosphere.Grid unbounded = Atmosphere.Grid.forShape(WorldShape.UNBOUNDED);
        assertTrue(unbounded.wrapX() && unbounded.wrapZ());
        // positions wrap
        assertEquals(reference.cellAt(-16384 + 10, 0), reference.cellAt(16384 + 10, 0));
    }

    @Test
    void lowsSpinTheRightWay() {
        // a low in the north: the wind round it turns anticlockwise (seen from above: east on its south side)
        Atmosphere a = planet(i -> flat(1, 0, 0, 50), QUIET);
        Atmosphere.State s = a.initial(0);
        int cx = 32, cz = 16;
        for (int z = 0; z < 32; z++)
            for (int x = 0; x < 64; x++) {
                double d2 = ((x - cx) * (x - cx) + (z - cz) * (z - cz)) / 9.0;
                s.p[z * 64 + x] = (float) (-10 * Math.exp(-d2));
            }
        Atmosphere.State n = a.step(s, Atmosphere.STEP_TICKS);
        // south of the centre (larger z): blowing east; north of it: west
        assertTrue(n.windX[(cz + 3) * 64 + cx] > 1, "south side blows east: " + n.windX[(cz + 3) * 64 + cx]);
        assertTrue(n.windX[(cz - 3) * 64 + cx] < -1, "north side blows west: " + n.windX[(cz - 3) * 64 + cx]);
        // and a little inwards (friction): east of the centre the wind has a westward part
        assertTrue(n.windX[cz * 64 + cx + 3] < 0, "air flows in towards the low");
    }

    @Test
    void snapshotsSurviveTheWire() {
        Atmosphere a = planet(i -> flat(i % 3 == 0 ? 1 : 0, 6, -2, 30), Atmosphere.Params.DEFAULT);
        Atmosphere.State s = a.run(a.initial(0), 30);
        float[] f = s.cover;
        WeatherSnapshot snap = new WeatherSnapshot(-3, 2, 4, 3, a.grid.x0(), a.grid.z0(), a.grid.cellX(), a.grid.cellZ(), Atmosphere.STEP_TICKS,
                0.0075, s.step, java.util.Arrays.copyOf(f, 12), java.util.Arrays.copyOf(s.rain, 12), java.util.Arrays.copyOf(s.storm, 12),
                java.util.Arrays.copyOf(s.instability, 12), java.util.Arrays.copyOf(s.base, 12), java.util.Arrays.copyOf(s.top, 12),
                java.util.Arrays.copyOf(s.snowY, 12), java.util.Arrays.copyOf(s.windX, 12), java.util.Arrays.copyOf(s.windZ, 12));
        WeatherSnapshot back = WeatherSnapshot.decode(snap.encode());
        assertNotNull(back);
        assertEquals(snap.ix0(), back.ix0());
        assertEquals(snap.step(), back.step());
        assertEquals(snap.windScale(), back.windScale(), 1e-12);
        for (int i = 0; i < 12; i++) {
            assertEquals(snap.cover()[i], back.cover()[i], 0.003);
            assertEquals(snap.base()[i], back.base()[i], 0.51);
            assertEquals(snap.windX()[i], back.windX()[i], 0.51);
            assertEquals(Math.sqrt(snap.rain()[i]), Math.sqrt(back.rain()[i]), 0.04);
        }
        WeatherSnapshot.Map map = WeatherSnapshot.decodeMap(WeatherSnapshot.encodeMap(a.grid, s));
        assertNotNull(map);
        assertEquals(a.grid.cells(), map.cover().length);
        assertEquals(map.at(a.grid.centreX(5) + a.grid.nx() * a.grid.cellX(), a.grid.centreZ(7)), 7 * a.grid.nx() + 5, "the map wraps east-west");
    }

    /**
     * (4 December 2026) Lows on an Earth-sized planet: as many as its 156 km cells can draw, not one per 3,000 × 3,000
     * blocks (which made ~10^8 of them, gigabytes, and minutes a step); a few hundred, and a step costs milliseconds.
     */
    @Test
    void earthSizedPlanetsHaveDrawableLows() {
        Atmosphere.Grid grid = Atmosphere.Grid.forShape(WorldShape.planet(40_000_000));
        Atmosphere.SurfaceSample[] samples = new Atmosphere.SurfaceSample[grid.cells()];
        for (int i = 0; i < samples.length; i++) {
            double lat = 90 - (i / grid.nx() + 0.5) * 180.0 / grid.nz();
            samples[i] = new Atmosphere.SurfaceSample(0, 1, 15, 0.6, lat, 0, 5, 0);
        }
        Atmosphere a = new Atmosphere(grid, Atmosphere.Surface.of(grid, SEA_LEVEL, samples), TemperatureModel.Settings.EARTH, 42, Atmosphere.Params.DEFAULT);
        long t0 = System.nanoTime();
        Atmosphere.State s = a.initial(0);
        s = a.run(s, 120); // half a day: lows live while they deepen, half a day

        double millis = (System.nanoTime() - t0) / 1e6;
        assertTrue(s.lows.size() > 50 && s.lows.size() < 5000, "lows forming: " + s.lows.size());
        assertTrue(millis < 60_000, "start and 120 steps took " + millis + " ms");
    }

    /** Lows on a default-sized planet form exactly as before (the drawn size never exceeds a storm track low's). */
    @Test
    void defaultPlanetLowsUnchanged() {
        Atmosphere.Grid grid = Atmosphere.Grid.forShape(WorldShape.planet(32768));
        assertTrue(1.2 * Math.max(grid.cellX(), grid.cellZ()) <= Atmosphere.LOW_RADIUS, "cells " + grid.cellX());
    }
}
