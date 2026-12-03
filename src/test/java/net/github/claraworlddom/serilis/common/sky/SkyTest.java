package net.github.claraworlddom.serilis.common.sky;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The sun, the moon, the stars, eclipses, and vanilla's sun curve. */
class SkyTest {
    static final Sky.Params EARTH = Sky.Params.EARTH;

    static double altitude(Sky.State s) {
        return Math.toDegrees(s.sunAltitude());
    }

    @Test
    void theSunFollowsLatitudeSeasonAndLongitude() {
        double year = EARTH.yearDays();
        // equinox noon on the equator: overhead (within the equation of time and a day's change of declination)
        assertEquals(90, altitude(Sky.at(EARTH, Sky.NOON_TICK, 0, 0)), 3);
        // June solstice noon at 51.5 N: 90 - 51.5 + 23.44
        double june = Math.round(year / 4) * Sky.DAY_TICKS; // (a whole day: tick 6000 of it is noon at longitude 0)
        double h = 0;
        for (int t = -600; t <= 600; t += 20) h = Math.max(h, altitude(Sky.at(EARTH, june + Sky.NOON_TICK + t, 51.5, 0)));
        assertEquals(61.9, h, 1.5);
        // 90 degrees east, the shared noon is that place's evening: the sun near the horizon at the equinox
        assertEquals(0, altitude(Sky.at(EARTH, Sky.NOON_TICK, 0, 90)), 3);
        // and that place's own noon comes a quarter day earlier on the shared clock
        assertEquals(90, altitude(Sky.at(EARTH, Sky.NOON_TICK - 6000, 0, 90)), 3);
        // polar night: at 80 N in December the sun never rises
        double december = Math.round(year * 3 / 4) * Sky.DAY_TICKS;
        for (int t = 0; t < 24000; t += 500) assertTrue(altitude(Sky.at(EARTH, december + t, 80, 0)) < 0);
        // and polar day in June
        for (int t = 0; t < 24000; t += 500) assertTrue(altitude(Sky.at(EARTH, june + t, 80, 0)) > 0);
        // it rises in the east (morning: x > 0) and sets in the west
        assertTrue(Sky.at(EARTH, 1000, 0, 0).sun()[0] > 0.5);
        assertTrue(Sky.at(EARTH, 11000, 0, 0).sun()[0] < -0.5);
    }

    @Test
    void vanillasClockIsInvertedExactly() {
        for (double deg = -89; deg <= 89; deg += 7) {
            for (boolean afternoon : new boolean[]{false, true}) {
                double t = Sky.apparentTime(Math.toRadians(deg), afternoon);
                assertEquals(deg, Math.toDegrees(Sky.vanillaAltitude(t)), 1e-6, "altitude " + deg + " " + afternoon);
                assertEquals(afternoon, t > Sky.NOON_TICK && t < Sky.NOON_TICK + 12000, "the right side of noon: " + t);
            }
        }
    }

    @Test
    void theMoonHasPhasesItsMonthAndRealSize() {
        // full moon to full moon: the synodic month
        double last = -1, previousIllumination = 0;
        boolean rising = false;
        java.util.List<Double> fulls = new java.util.ArrayList<>();
        for (double day = 0; day < 120; day += 0.05) {
            double k = Sky.at(EARTH, day * Sky.DAY_TICKS, 0, 0).moonIllumination();
            if (rising && k < previousIllumination && previousIllumination > 0.97 && (fulls.isEmpty() || day - fulls.getLast() > 10)) fulls.add(day);
            rising = k > previousIllumination;
            previousIllumination = k;
        }
        assertTrue(fulls.size() >= 3);
        for (int i = 1; i < fulls.size(); i++) assertEquals(29.53, fulls.get(i) - fulls.get(i - 1), 1.0);
        // sizes: about half a degree each; the same on a small planet (everything scales together)
        Sky.State s = Sky.at(EARTH, 0, 0, 0);
        assertEquals(0.267, Math.toDegrees(s.sunRadius()), 0.01);
        assertEquals(0.26, Math.toDegrees(s.moonRadius()), 0.03);
        Sky.Params small = new Sky.Params(0, 20_000, 365.2422, 0, 23.44, 1);
        assertEquals(s.sunRadius(), Sky.at(small, 0, 0, 0).sunRadius(), 1e-4);
        // 560 million years ago the moon was nearer: larger, with a shorter month
        Sky.Params ediacaran = new Sky.Params(0, Sky.EARTH_RADIUS, 365.2422, 560e6, 23.44, 1);
        assertTrue(ediacaran.moonDistance() < EARTH.moonDistance() * 0.96);
        assertTrue(ediacaran.synodicMonth() < EARTH.synodicMonth() * 0.95);
    }

    @Test
    void eclipsesHappenRarely() {
        // twenty years: lunar eclipses (seen from the whole night side) a few a year; solar ones somewhere on the
        // planet about as often, but each is seen only along its track
        int lunar = 0, solarSomewhere = 0, solarHere = 0;
        double year = EARTH.yearDays();
        boolean inLunar = false, inSolar = false, inHere = false;
        for (double day = 0; day < 20 * year; day += 0.02) {
            double t = day * Sky.DAY_TICKS;
            Sky.State centre = Sky.at(EARTH, t, 0, 0);
            boolean l = centre.umbra() > 0;
            if (l && !inLunar) lunar++;
            inLunar = l;
            // a solar eclipse anywhere: the moon near the sun as seen from the centre (checked on a coarse grid of places)
            boolean any = false;
            if (centre.moonIllumination() < 0.01) {
                for (int lat = -80; lat <= 80 && !any; lat += 20) for (int lon = -180; lon < 180 && !any; lon += 30) any = Sky.at(EARTH, t, lat, lon).sunVisible() < 0.95;
            }
            if (any && !inSolar) solarSomewhere++;
            inSolar = any;
            boolean here = Sky.at(EARTH, t, 40, 10).sunVisible() < 0.99;
            if (here && !inHere) solarHere++;
            inHere = here;
        }
        assertTrue(lunar >= 10 && lunar <= 70, "lunar eclipses in 20 years: " + lunar);
        assertTrue(solarSomewhere >= 10, "solar eclipses somewhere: " + solarSomewhere);
        assertTrue(solarHere <= solarSomewhere / 3, "far fewer from one place: " + solarHere + " of " + solarSomewhere);
    }

    @Test
    void theStarsAreRealAndThenSome() {
        List<StarCatalog.Star> stars = StarCatalog.stars(42, 0);
        assertTrue(stars.size() > 6000 && stars.size() < 12000, "about as many as the eye sees: " + stars.size());
        // Sirius first: brightest, at its place
        StarCatalog.Star sirius = stars.getFirst();
        assertEquals(-1.46, sirius.magnitude(), 1e-9);
        assertEquals(-16.716, Math.toDegrees(Math.asin(sirius.z())), 1e-3);
        // the generated ones crowd towards the galactic plane
        int low = 0, high = 0;
        for (StarCatalog.Star s : stars) {
            double b = Math.toDegrees(Math.asin(StarCatalog.Galaxy.latitudeOf(new double[]{s.x(), s.y(), s.z()})));
            if (Math.abs(b) < 15) low++;
            else if (Math.abs(b) > 60) high++;
        }
        // (the band |b| < 15 is 26% of the sky, |b| > 60 is 13%)
        assertTrue(low / 0.26 > 1.5 * high / 0.13, "plane " + low + ", poles " + high);
        // red giants look orange-red, hot stars blue-white
        float[] betelgeuse = StarCatalog.colour(1.85), rigel = StarCatalog.colour(-0.03);
        assertTrue(betelgeuse[0] > betelgeuse[2] && rigel[2] >= rigel[0]);
        // deep time: no real stars, the same number
        List<StarCatalog.Star> ancient = StarCatalog.stars(42, 5e8);
        assertNotEquals(-1.46, ancient.getFirst().magnitude());
        assertEquals(stars.size(), ancient.size(), stars.size() * 0.05);
        // the galactic frame is a rotation
        double[] m = StarCatalog.Galaxy.equatorialToGalactic();
        double[] product = Sky.multiply(m, Sky.transpose(m));
        for (int i = 0; i < 9; i++) assertEquals(i % 4 == 0 ? 1 : 0, product[i], 1e-9);
        // precession turns Polaris away from the pole over 13,000 years
        double[] p = Sky.precession(13_000, 23.44);
        double[] polaris = {stars.get(46).x(), stars.get(46).y(), stars.get(46).z()};
        assertTrue(Sky.apply(p, polaris)[2] < 0.8, "Polaris is no longer the pole star");
    }
}
