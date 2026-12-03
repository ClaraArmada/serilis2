package net.github.claraworlddom.serilis.common.world.temperature;

import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The environmental temperature model: seasons by hemisphere, the sea's lag and damping, lapse rate, thermocline, freezing. */
class TemperatureModelTest {
    static final TemperatureModel.Settings EARTH = TemperatureModel.Settings.EARTH;
    static final double YEAR = EARTH.yearDays();

    static TemperatureModel.Column land(double latitude, double humidity) {
        return new TemperatureModel.Column(10, latitude, 0, humidity, false, 100);
    }

    static TemperatureModel.Column sea(double latitude) {
        return new TemperatureModel.Column(10, latitude, 0, 0.8, true, 63);
    }

    /** Ticks at {@code day} of the year, at local solar hour {@code hour} at longitude 0. */
    static double ticks(double day, double hour) {
        return (Math.floor(day) + (hour - 6) / 24.0) * TemperatureModel.DAY_TICKS;
    }

    static double airSeason(TemperatureModel.Column c, double day) {
        return TemperatureModel.air(EARTH, c, ticks(day, 12), c.surfaceY(), 0).season();
    }

    /** The day of the year the seasonal part peaks, and its peak. */
    static double[] peak(java.util.function.DoubleUnaryOperator f) {
        double best = Double.NEGATIVE_INFINITY, when = 0;
        for (int d = 0; d < 366; d++) {
            double v = f.applyAsDouble(d);
            if (v > best) {
                best = v;
                when = d;
            }
        }
        return new double[]{when, best};
    }

    @Test
    void seasonsAreOppositeInTheTwoHemispheres() {
        double julyEnd = 120, januaryEnd = 120 + YEAR / 2;
        assertTrue(airSeason(land(50, 0.5), julyEnd) > 5, "northern summer warm");
        assertTrue(airSeason(land(-50, 0.5), julyEnd) < -5, "southern winter cold");
        assertTrue(airSeason(land(50, 0.5), januaryEnd) < -5, "northern winter cold");
        assertTrue(airSeason(land(-50, 0.5), januaryEnd) > 5, "southern summer warm");
        // tiny at the equator, largest towards the poles, larger inland (dry) than on wet coasts
        assertTrue(Math.abs(airSeason(land(2, 0.5), julyEnd)) < 1.5);
        assertTrue(airSeason(land(70, 0.5), julyEnd) > airSeason(land(40, 0.5), julyEnd));
        assertTrue(airSeason(land(50, 0.1), julyEnd) > airSeason(land(50, 0.9), julyEnd) * 1.4);
    }

    @Test
    void landPeaksAboutAMonthAfterMidsummer() {
        double solstice = YEAR / 4;
        double[] p = peak(d -> airSeason(land(50, 0.5), d));
        assertTrue(p[0] > solstice + 15 && p[0] < solstice + 40, "land's warmest day " + p[0]);
    }

    @Test
    void theSeaLagsAndSwingsLess() {
        double[] l = peak(d -> airSeason(land(45, 0.0), d)); // full continentality: the same forcing as the sea
        double[] s = peak(d -> airSeason(sea(45), d));
        assertTrue(s[0] - l[0] > 30, "the sea peaks " + (s[0] - l[0]) + " days after the land");
        assertTrue(s[1] < 0.5 * l[1], "sea swing " + s[1] + " vs land " + l[1]);
        assertTrue(s[1] > 3 && s[1] < 8, "mid-latitude sea swing " + s[1]);
        // the water's surface at sea does the same as the air over it
        TemperatureModel.Column c = sea(45);
        double[] w = peak(d -> TemperatureModel.water(EARTH, c, ticks(d, 12), 62, 62, -400, true, 0).season());
        assertEquals(s[0], w[0], 2);
    }

    @Test
    void shallowWaterFollowsTheAirFasterThanDeepWater() {
        TemperatureModel.Column c = land(50, 0.5);
        double[] pond = peak(d -> TemperatureModel.water(EARTH, c, ticks(d, 12), 99, 99, 98, false, 0).season());
        double[] lake = peak(d -> TemperatureModel.water(EARTH, c, ticks(d, 12), 99, 99, 59, false, 0).season());
        double[] air = peak(d -> airSeason(c, d));
        assertTrue(Math.abs(pond[0] - air[0]) <= 3, "a pond follows the air");
        assertTrue(lake[0] > pond[0] + 5, "a lake lags");
        assertTrue(pond[1] > lake[1]);
    }

    @Test
    void theDaySwingsMoreInDryPlacesAndPeaksInTheAfternoon() {
        TemperatureModel.Column dry = land(25, 0.1), wet = land(25, 0.9);
        double day = YEAR / 4;
        double dryRange = TemperatureModel.air(EARTH, dry, ticks(day, 15), 100, 0).day() - TemperatureModel.air(EARTH, dry, ticks(day, 3), 100, 0).day();
        double wetRange = TemperatureModel.air(EARTH, wet, ticks(day, 15), 100, 0).day() - TemperatureModel.air(EARTH, wet, ticks(day, 3), 100, 0).day();
        assertTrue(dryRange > 12 && dryRange < 18, "a desert's day " + dryRange);
        assertTrue(wetRange > 4 && wetRange < 8, "a humid day " + wetRange);
        double cloudy = TemperatureModel.air(EARTH, dry, ticks(day, 15), 100, 1).day();
        assertTrue(cloudy < 0.4 * TemperatureModel.air(EARTH, dry, ticks(day, 15), 100, 0).day(), "cloud damps the day");
        double[] when = peak(h -> TemperatureModel.air(EARTH, dry, ticks(day, h / 15.0), 100, 0).day()); // a 24-hour scan in 1/15 h
        assertEquals(15, when[0] / 15.0, 0.2);
        // the polar night has no day swing
        assertEquals(0, TemperatureModel.air(EARTH, land(80, 0.5), ticks(YEAR * 0.75, 15), 100, 0).day(), 1e-9);
    }

    @Test
    void airCoolsWithHeightAtTheClimateLapseRate() {
        TemperatureModel.Column c = land(45, 0.5);
        double t = ticks(30, 10);
        double low = TemperatureModel.air(EARTH, c, t, 100, 0).total(), high = TemperatureModel.air(EARTH, c, t, 300, 0).total();
        assertEquals(200 * ClimateModel.LAPSE_RATE, low - high, 1e-9);
    }

    @Test
    void theGroundDampsTheSeasonsAndWarmsWithDepth() {
        TemperatureModel.Column c = land(55, 0.3);
        double day = YEAR / 4 + 30;
        TemperatureModel.Air surface = TemperatureModel.air(EARTH, c, ticks(day, 15), 100, 0);
        TemperatureModel.Air cave = TemperatureModel.air(EARTH, c, ticks(day, 15), 90, 0);
        TemperatureModel.Air deep = TemperatureModel.air(EARTH, c, ticks(day, 15), -900, 0);
        assertTrue(Math.abs(cave.season()) < 0.1 * Math.abs(surface.season()), "a cave 10 m down barely feels the seasons");
        assertEquals(0, cave.day(), 1e-6);
        assertEquals(c.annualMean() + 0.03 * 1000, deep.total(), 0.01, "geothermal gradient");
    }

    @Test
    void thermoclineTendsTowardsDeepWater() {
        // a 40 m deep lake at 50 °N: warm on top in summer, near 4 °C at the bottom; in winter the bottom stays at 4
        TemperatureModel.Column c = new TemperatureModel.Column(8, 50, 0, 0.4, false, 100);
        double summer = YEAR / 4 + 40, winter = YEAR * 0.75 + 40;
        TemperatureModel.Water top = TemperatureModel.water(EARTH, c, ticks(summer, 12), 99, 99, 59, false, 0);
        TemperatureModel.Water bottom = TemperatureModel.water(EARTH, c, ticks(summer, 12), 61, 99, 59, false, 0);
        assertTrue(top.total() > 15, "summer surface " + top.total());
        assertTrue(bottom.total() > 3.9 && bottom.total() < 6, "summer bottom " + bottom.total());
        TemperatureModel.Water winterTop = TemperatureModel.water(EARTH, c, ticks(winter, 12), 99, 99, 59, false, 0);
        TemperatureModel.Water winterBottom = TemperatureModel.water(EARTH, c, ticks(winter, 12), 61, 99, 59, false, 0);
        assertTrue(winterTop.freezes(), "the lake freezes over in winter: " + winterTop.surface());
        assertEquals(0, winterTop.total(), 1e-9, "water under the ice is at 0");
        assertTrue(winterBottom.total() > 3.5 && winterBottom.total() <= 4.1, "winter bottom " + winterBottom.total());
        // the deep sea: about 2 °C under a warm surface; colder under polar seas
        TemperatureModel.Water abyss = TemperatureModel.water(EARTH, new TemperatureModel.Column(26, 5, 0, 0.8, true, 63), ticks(10, 12), -1500, 62, -2000, true, 0);
        assertEquals(2, abyss.total(), 0.3);
        TemperatureModel.Water polarAbyss = TemperatureModel.water(EARTH, new TemperatureModel.Column(-8, 70, 0, 0.8, true, 63), ticks(10, 12), -1500, 62, -2000, true, 0);
        assertTrue(polarAbyss.total() < 0);
    }

    @Test
    void seaWaterFreezesAtMinusOnePointNine() {
        TemperatureModel.Column c = new TemperatureModel.Column(-6, 72, 0, 0.6, true, 63);
        double winter = YEAR * 0.75 + 60;
        TemperatureModel.Water w = TemperatureModel.water(EARTH, c, ticks(winter, 12), 62, 62, 0, true, 0);
        assertEquals(-1.9, w.freezing(), 1e-9);
        assertTrue(w.freezes());
        assertEquals(-1.9, w.total(), 1e-9, "liquid sea water is never colder than its freezing point");
        // the same water at -1 °C: fresh water would be ice, sea water is not
        TemperatureModel.Column mild = new TemperatureModel.Column(-1, 0, 0, 0.6, true, 63);
        TemperatureModel.Water salt = TemperatureModel.water(new TemperatureModel.Settings(YEAR, 0, 4), mild, ticks(0, 0), 62, 62, 0, true, 0);
        TemperatureModel.Water fresh = TemperatureModel.water(new TemperatureModel.Settings(YEAR, 0, 4), mild, ticks(0, 0), 62, 62, 0, false, 0);
        assertFalse(salt.freezes());
        assertTrue(fresh.freezes());
    }

    @Test
    void noTiltNoSeasons() {
        TemperatureModel.Settings flat = new TemperatureModel.Settings(YEAR, 0, 4);
        for (int d = 0; d < 365; d += 30) assertEquals(0, TemperatureModel.air(flat, land(60, 0.3), ticks(d, 12), 100, 0).season(), 1e-9);
    }

    @Test
    void organismsGrowByTheirCardinalTemperatures() {
        for (Organism o : Organism.values()) {
            OrganismTemperature.Cardinal c = OrganismTemperature.of(o);
            assertEquals(1, OrganismTemperature.growth(o, c.optimum()), 1e-9, o.name());
            assertEquals(0, OrganismTemperature.growth(o, c.min()), 1e-9);
            assertEquals(0, OrganismTemperature.growth(o, c.max()), 1e-9);
            double mid = OrganismTemperature.growth(o, (c.min() + c.optimum()) / 2);
            assertTrue(mid > 0 && mid < 1);
        }
        assertTrue(OrganismTemperature.dormant(Organism.SEAGRASS, 1), "seagrass rests in winter water");
        assertTrue(OrganismTemperature.lethal(Organism.KELP, 24), "kelp dies in a marine heatwave");
        assertTrue(OrganismTemperature.lethal(Organism.SARGASSUM, 8), "sargassum dies in cold water");
        assertFalse(OrganismTemperature.lethal(Organism.MICROBIAL_CRUST, 60), "a microbial crust takes the heat");
        assertFalse(OrganismTemperature.lethal(Organism.MOSS, -30), "moss survives frost");
    }

    @Test
    void perCallCost() {
        TemperatureModel.Column c = land(45, 0.5);
        double sink = 0;
        for (int k = 0; k < 200_000; k++) sink += TemperatureModel.air(EARTH, c, k * 37.0, 100, 0).total() + TemperatureModel.water(EARTH, c, k * 37.0, 95, 99, 80, false, 0).total();
        long start = System.nanoTime();
        int n = 1_000_000;
        for (int k = 0; k < n; k++) sink += TemperatureModel.air(EARTH, c, k * 37.0, 100, 0).total();
        double airNs = (System.nanoTime() - start) / (double) n;
        start = System.nanoTime();
        for (int k = 0; k < n; k++) sink += TemperatureModel.water(EARTH, c, k * 37.0, 95, 99, 80, false, 0).total();
        double waterNs = (System.nanoTime() - start) / (double) n;
        System.out.printf("temperature model: air %.0f ns/call, water %.0f ns/call (%s)%n", airNs, waterNs, sink > 0 ? "" : " ");
        assertTrue(airNs < 5000 && waterNs < 5000);
    }

    /** On a real planet: what a column costs to read from the climate (once, then cached), and winter frost up north. */
    @Test
    void realClimateColumns() {
        var shape = new net.github.claraworlddom.serilis.common.world.tectonic.WorldShape(
                net.github.claraworlddom.serilis.common.world.tectonic.WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        var terrain = new net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain(1, 63, shape, 4, 1, 1, 9,
                net.github.claraworlddom.serilis.common.world.tectonic.Period.CENOZOIC);
        ClimateModel climate = new ClimateModel(terrain, 63);
        java.util.Random r = new java.util.Random(4);
        int n = 2000;
        double sink = 0;
        long start = System.nanoTime();
        for (int k = 0; k < n; k++) {
            int x = r.nextInt(32768) - 16384, z = r.nextInt(16384) - 8192;
            sink += climate.temperature(x, z, 80) + climate.humidity(x, z) + shape.latitude(x, z);
        }
        double columnUs = (System.nanoTime() - start) / 1000.0 / n;
        // the same columns again: the climate's humidity and wind are cached per 128-block cell
        r = new java.util.Random(4);
        start = System.nanoTime();
        for (int k = 0; k < n; k++) {
            int x = r.nextInt(32768) - 16384, z = r.nextInt(16384) - 8192;
            sink += climate.temperature(x + 1, z + 1, 80) + climate.humidity(x + 1, z + 1) + shape.latitude(x + 1, z + 1);
        }
        double warmUs = (System.nanoTime() - start) / 1000.0 / n;
        r = new java.util.Random(4);
        start = System.nanoTime();
        for (int k = 0; k < n; k++) {
            int x = r.nextInt(32768) - 16384, z = r.nextInt(16384) - 8192;
            sink += climate.temperature(x + 2, z + 2, 80);
        }
        System.out.printf("temperature model: climate temperature alone %.1f us%n", (System.nanoTime() - start) / 1000.0 / n);
        System.out.printf("temperature model: a column from the climate %.1f us in a new climate cell, %.1f us in a known one%n", columnUs, warmUs);
        // 60 °N inland: frost in midwinter afternoons, warmth in high summer
        int z = (int) (-60 / 90.0 * 8192);
        double mean = climate.temperature(1000, z, 120);
        TemperatureModel.Column c = new TemperatureModel.Column(mean, shape.latitude(1000, z), 0, climate.humidity(1000, z), false, 121);
        double winter = TemperatureModel.air(EARTH, c, ticks(YEAR * 0.75 + 26, 15), 121, 0).total();
        double summer = TemperatureModel.air(EARTH, c, ticks(YEAR * 0.25 + 26, 15), 121, 0).total();
        assertTrue(winter < 0 && summer > 5 && summer - winter > 12, "60 N: winter " + winter + ", summer " + summer + " (mean " + mean + ")" + (sink == 0 ? "" : ""));
    }
}
