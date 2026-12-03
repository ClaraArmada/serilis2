package net.github.claraworlddom.serilis.common.sky;

/**
 * The sky of a planet like Earth, pure (no game classes): where the sun and moon stand for an observer at a latitude
 * and longitude and a time, how the stars are turned, the moon's phase, and eclipses.
 * <ul>
 *     <li><b>Time</b>: the game's day (24000 ticks) is a mean solar day; noon at longitude 0 falls at tick 6000 of each
 *     day, as in vanilla, so the clock everyone shares is longitude 0's and every other longitude has its own local
 *     time. The year has {@link Params#yearDays} days; day 0 is the northern spring equinox.</li>
 *     <li><b>The sun</b>: the planet's orbit (eccentricity 0.0167, perihelion as Earth's), solved with Kepler's
 *     equation, tilted by the axis (23.44°): seasons, day length by latitude, polar day and night, the equation of
 *     time.</li>
 *     <li><b>The moon</b>: a mean orbit (sidereal and anomalistic months, its 5.1° inclination, the nodes regressing
 *     every 18.6 years, the perigee advancing every 8.85) with the largest perturbations (the equation of centre,
 *     evection, variation), and seen from the observer's place on the surface (parallax, about a degree), so eclipses
 *     are local. Phases follow from where it stands against the sun.</li>
 *     <li><b>Scale</b>: distances and diameters scale with the planet (radius in blocks, a block a metre): on an
 *     Earth-sized planet they are the real ones, on a smaller one everything shrinks together, so the sun and moon
 *     look as large as from Earth. {@link Params#bodyScale} magnifies both (eclipses follow what is drawn).</li>
 *     <li><b>Deep time</b> ({@link Params#epochYears} years ago): the moon was closer (its orbit recedes about 3.8 cm a
 *     year; its month follows by Kepler's third law), and the equinoxes precess every 25,772 years.</li>
 * </ul>
 * Positions are unit vectors in the game's axes at the observer: x east, y up, z south.
 */
public final class Sky {
    private Sky() {
    }

    public static final double DAY_TICKS = 24000, NOON_TICK = 6000;
    /** Earth's radius, the astronomical unit, the sun's and moon's radii, the moon's mean distance today (metres). */
    static final double EARTH_RADIUS = 6_371_000, AU = 1.495978707e11, SUN_RADIUS = 6.957e8, MOON_RADIUS = 1_737_400, MOON_DISTANCE = 384_400_000;
    /** The moon's recession (metres a year), its synodic month, eccentricity, inclination; precession of the equinoxes (years). */
    static final double RECESSION = 0.0382, SYNODIC_MONTH = 29.530589, MOON_E = 0.0549, MOON_INCLINATION = Math.toRadians(5.145), PRECESSION_YEARS = 25_772;
    static final double NODE_YEARS = 18.613, APSIDES_YEARS = 8.85, ANOMALISTIC_MONTH = 27.554550;
    static final double EARTH_E = 0.0167, PERIHELION = Math.toRadians(282.94);

    /**
     * A planet's sky.
     *
     * @param seed         what makes each world's moon (its surface, where its orbit starts)
     * @param planetRadius blocks (metres)
     * @param yearDays     game days a year
     * @param epochYears   years before the present
     * @param axialTilt    degrees
     * @param bodyScale    how much larger the sun and moon look than they would (1: true size)
     */
    public record Params(long seed, double planetRadius, double yearDays, double epochYears, double axialTilt, double bodyScale) {
        public static final Params EARTH = new Params(0, EARTH_RADIUS, 365.2422, 0, 23.44, 1);

        /** The moon's mean distance (metres, before scaling) at this epoch. */
        public double moonDistance() {
            return MOON_DISTANCE - RECESSION * epochYears;
        }

        /** Its synodic month (days) at this epoch: the sidereal month by Kepler's third law, then against the year. */
        public double synodicMonth() {
            double sidereal = 1 / (1 / SYNODIC_MONTH + 1 / 365.2422) * Math.pow(moonDistance() / MOON_DISTANCE, 1.5);
            return 1 / (1 / sidereal - 1 / yearDays);
        }

        public double siderealMonth() {
            return 1 / (1 / synodicMonth() + 1 / yearDays);
        }

        /** Size scale: planet radius over Earth's. */
        public double scale() {
            return planetRadius / EARTH_RADIUS;
        }
    }

    /**
     * The sky at a moment and place.
     *
     * @param sun, moon       directions (x east, y up, z south), topocentric
     * @param sunRadius, moonRadius apparent angular radii (radians, magnified by the body scale)
     * @param moonIllumination share of the moon's disc lit (0 new .. 1 full)
     * @param sunVisible      share of the sun's disc not covered by the moon (1: no eclipse)
     * @param umbra           share of the moon's disc in the planet's umbra (a lunar eclipse; 0 none)
     * @param penumbra        share of it in the penumbra
     * @param equatorialToLocal row-major 3×3: equatorial (of date, x to the equinox, z to the celestial pole) to local
     * @param sunHourAngle    the sun's local hour angle (radians, 0 at noon, positive in the afternoon)
     */
    public record State(double[] sun, double[] moon, double sunRadius, double moonRadius, double moonIllumination, double sunVisible,
                        double umbra, double penumbra, double[] equatorialToLocal, double sunHourAngle) {
        public double sunAltitude() {
            return Math.asin(Math.clamp(sun[1], -1, 1));
        }

        public double moonAltitude() {
            return Math.asin(Math.clamp(moon[1], -1, 1));
        }
    }

    /** The sky for an observer at a latitude and longitude (degrees, east positive) after {@code ticks} of the shared clock. */
    public static State at(Params p, double ticks, double latitude, double longitude) {
        double days = ticks / DAY_TICKS, k = p.scale(), year = p.yearDays();
        double eps = Math.toRadians(p.axialTilt());
        double phi = Math.toRadians(Math.clamp(latitude, -90, 90));
        // the sun: mean anomaly (day 0 at the spring equinox), Kepler's equation, true longitude
        double meanLongitude = 2 * Math.PI * days / year; // 0 at the equinox
        double meanAnomaly = meanLongitude - PERIHELION;
        double eccentric = kepler(meanAnomaly, EARTH_E);
        double trueAnomaly = 2 * Math.atan2(Math.sqrt(1 + EARTH_E) * Math.sin(eccentric / 2), Math.sqrt(1 - EARTH_E) * Math.cos(eccentric / 2));
        double sunLongitude = trueAnomaly + PERIHELION, sunDistance = AU * (1 - EARTH_E * Math.cos(eccentric)) * k;
        double[] sunGeo = scale(ecliptic(sunLongitude, 0, eps), sunDistance);
        // local sidereal angle: the mean sun's right ascension plus the local mean solar hour angle
        double hourAngleMean = 2 * Math.PI * (days - NOON_TICK / DAY_TICKS) + Math.toRadians(longitude);
        double lst = meanLongitude + hourAngleMean;
        // the moon (seeded starting point of its orbit, nodes and perigee)
        java.util.random.RandomGenerator r = new java.util.SplittableRandom(p.seed() ^ 0x6D6F6F6E5EEDL);
        double l0 = r.nextDouble() * 2 * Math.PI, node0 = r.nextDouble() * 2 * Math.PI, perigee0 = r.nextDouble() * 2 * Math.PI;
        double moonMean = l0 + 2 * Math.PI * days / p.siderealMonth();
        double node = node0 - 2 * Math.PI * days / (NODE_YEARS * year);
        double perigee = perigee0 + 2 * Math.PI * days / (APSIDES_YEARS * year);
        double mm = moonMean - perigee, elong = moonMean - meanLongitude;
        double moonLongitude = moonMean + Math.toRadians(6.289) * Math.sin(mm) + Math.toRadians(1.274) * Math.sin(2 * elong - mm)
                + Math.toRadians(0.658) * Math.sin(2 * elong);
        double moonLatitude = MOON_INCLINATION * Math.sin(moonMean - node);
        double moonDist = p.moonDistance() * (1 - MOON_E * Math.cos(mm)) * k;
        double[] moonGeo = scale(ecliptic(moonLongitude, moonLatitude, eps), moonDist);
        // the observer, on the surface
        double radius = p.planetRadius();
        double[] observer = {radius * Math.cos(phi) * Math.cos(lst), radius * Math.cos(phi) * Math.sin(lst), radius * Math.sin(phi)};
        double[] sunTopo = minus(sunGeo, observer), moonTopo = minus(moonGeo, observer);
        double[] m = equatorialToLocal(phi, lst);
        double[] sun = normalise(apply(m, sunTopo)), moon = normalise(apply(m, moonTopo));
        double scale = p.bodyScale();
        double sunRadius = Math.asin(SUN_RADIUS * k / length(sunTopo)) * scale, moonRadius = Math.asin(MOON_RADIUS * k / length(moonTopo)) * scale;
        // phase: from the angle between sun and moon seen from the planet's centre
        double elongation = angle(sunGeo, moonGeo);
        double illumination = (1 - Math.cos(elongation)) / 2;
        // a solar eclipse: the moon's disc over the sun's
        double separation = angle(sunTopo, moonTopo);
        double sunVisible = 1 - overlap(sunRadius, moonRadius, separation) / (Math.PI * sunRadius * sunRadius);
        // a lunar eclipse: the moon in the planet's shadow (umbra and penumbra at the moon's distance, as seen from the
        // centre, enlarged 2% for the atmosphere as is usual)
        double moonParallax = Math.asin(radius / moonDist), sunParallax = Math.asin(radius / sunDistance);
        double sunGeoRadius = Math.asin(SUN_RADIUS * k / sunDistance) * scale, moonGeoRadius = Math.asin(MOON_RADIUS * k / moonDist) * scale;
        double umbraRadius = 1.02 * (moonParallax - sunGeoRadius + sunParallax), penumbraRadius = 1.02 * (moonParallax + sunGeoRadius + sunParallax);
        double fromShadow = Math.PI - elongation;
        double moonArea = Math.PI * moonGeoRadius * moonGeoRadius;
        double umbra = umbraRadius > 0 ? overlap(umbraRadius, moonGeoRadius, fromShadow) / moonArea : 0;
        double penumbra = overlap(penumbraRadius, moonGeoRadius, fromShadow) / moonArea;
        double sunHourAngle = wrap(lst - Math.atan2(sunGeo[1], sunGeo[0]));
        return new State(sun, moon, sunRadius, moonRadius, illumination, Math.clamp(sunVisible, 0, 1), Math.clamp(umbra, 0, 1),
                Math.clamp(penumbra, 0, 1), m, sunHourAngle);
    }

    /**
     * Precession: catalogue (J2000) directions turned to the equator of {@code years} ago (about the ecliptic pole),
     * row-major 3×3, to multiply before {@link State#equatorialToLocal}.
     */
    public static double[] precession(double years, double axialTilt) {
        double a = -2 * Math.PI * years / PRECESSION_YEARS, eps = Math.toRadians(axialTilt);
        // into ecliptic coordinates, turn about its pole, back
        double[] toEcliptic = {1, 0, 0, 0, Math.cos(eps), Math.sin(eps), 0, -Math.sin(eps), Math.cos(eps)};
        double[] turn = {Math.cos(a), -Math.sin(a), 0, Math.sin(a), Math.cos(a), 0, 0, 0, 1};
        return multiply(transpose(toEcliptic), multiply(turn, toEcliptic));
    }

    // ---------------------------------------------------------------- vanilla's sun curve

    /** Vanilla's sun-angle ease (the day timeline's cubic Bézier). */
    static final double X1 = 0.362, Y1 = 0.241, X2 = 0.638, Y2 = 0.759;

    /**
     * The time of day (ticks, 0..24000) at which vanilla's sun stands as high as the real one: so vanilla's sky colour,
     * light, stars and sunrise glow, which all follow its clock, follow the real sun instead. {@code altitude} in
     * radians; {@code afternoon} picks the side of noon.
     */
    public static double apparentTime(double altitude, boolean afternoon) {
        double fromNoon = 90 - Math.toDegrees(Math.clamp(altitude, -Math.PI / 2, Math.PI / 2)); // 0..180
        double angle = afternoon ? fromNoon : 360 - fromNoon;
        double progress = angle / 360, s = solve(progress);
        double timeProgress = bezier(s, X1, X2);
        return (NOON_TICK + timeProgress * DAY_TICKS) % DAY_TICKS;
    }

    /** The real sun's altitude as vanilla's clock would place it (for checking {@link #apparentTime}). */
    static double vanillaAltitude(double timeOfDay) {
        double timeProgress = ((timeOfDay - NOON_TICK) % DAY_TICKS + DAY_TICKS) % DAY_TICKS / DAY_TICKS;
        double lo = 0, hi = 1;
        for (int k = 0; k < 60; k++) {
            double mid = (lo + hi) / 2;
            if (bezier(mid, X1, X2) < timeProgress) lo = mid;
            else hi = mid;
        }
        double angle = 360 * bezier(lo, Y1, Y2);
        return Math.toRadians(90 - Math.min(angle, 360 - angle));
    }

    private static double solve(double progress) {
        double lo = 0, hi = 1;
        for (int k = 0; k < 60; k++) {
            double mid = (lo + hi) / 2;
            if (bezier(mid, Y1, Y2) < progress) lo = mid;
            else hi = mid;
        }
        return lo;
    }

    private static double bezier(double s, double c1, double c2) {
        double u = 1 - s;
        return 3 * u * u * s * c1 + 3 * u * s * s * c2 + s * s * s;
    }

    /**
     * The sun's altitude as the sky should look for it: during a solar eclipse the light falls with the sun's visible
     * share, towards twilight at totality.
     */
    public static double effectiveAltitude(State s) {
        double h = s.sunAltitude();
        if (s.sunVisible() >= 1 || h <= 0) return h;
        double dark = 1 - s.sunVisible();
        dark = dark * dark; // most of the light stays until near totality
        return h - dark * (h + Math.toRadians(8));
    }

    // ---------------------------------------------------------------- geometry

    /** Solves Kepler's equation E - e sin E = M. */
    static double kepler(double m, double e) {
        double ea = m;
        for (int k = 0; k < 8; k++) ea -= (ea - e * Math.sin(ea) - m) / (1 - e * Math.cos(ea));
        return ea;
    }

    /** Ecliptic longitude and latitude to an equatorial unit vector. */
    static double[] ecliptic(double lon, double lat, double eps) {
        double x = Math.cos(lat) * Math.cos(lon), y = Math.cos(lat) * Math.sin(lon), z = Math.sin(lat);
        return new double[]{x, y * Math.cos(eps) - z * Math.sin(eps), y * Math.sin(eps) + z * Math.cos(eps)};
    }

    /** Rows: east, zenith, south, in equatorial coordinates, for latitude {@code phi} and local sidereal angle {@code lst}. */
    static double[] equatorialToLocal(double phi, double lst) {
        double cp = Math.cos(phi), sp = Math.sin(phi), ct = Math.cos(lst), st = Math.sin(lst);
        return new double[]{
                -st, ct, 0,
                cp * ct, cp * st, sp,
                sp * ct, sp * st, -cp};
    }

    /** Area of the overlap of two discs of radii {@code a}, {@code b} with centres {@code d} apart (small angles). */
    static double overlap(double a, double b, double d) {
        if (d >= a + b) return 0;
        if (d <= Math.abs(a - b)) return Math.PI * Math.min(a, b) * Math.min(a, b);
        double alpha = Math.acos(Math.clamp((d * d + a * a - b * b) / (2 * d * a), -1, 1));
        double beta = Math.acos(Math.clamp((d * d + b * b - a * a) / (2 * d * b), -1, 1));
        return a * a * alpha + b * b * beta - 0.5 * Math.sqrt(Math.max(0, (-d + a + b) * (d + a - b) * (d - a + b) * (d + a + b)));
    }

    static double[] apply(double[] m, double[] v) {
        return new double[]{m[0] * v[0] + m[1] * v[1] + m[2] * v[2], m[3] * v[0] + m[4] * v[1] + m[5] * v[2], m[6] * v[0] + m[7] * v[1] + m[8] * v[2]};
    }

    public static double[] multiply(double[] a, double[] b) {
        double[] out = new double[9];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) out[i * 3 + j] += a[i * 3 + k] * b[k * 3 + j];
        return out;
    }

    public static double[] transpose(double[] a) {
        return new double[]{a[0], a[3], a[6], a[1], a[4], a[7], a[2], a[5], a[8]};
    }

    private static double[] scale(double[] v, double s) {
        return new double[]{v[0] * s, v[1] * s, v[2] * s};
    }

    private static double[] minus(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    static double length(double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    static double[] normalise(double[] v) {
        double l = length(v);
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }

    static double angle(double[] a, double[] b) {
        double la = length(a), lb = length(b);
        double c = (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (la * lb);
        // (atan2 of the cross product keeps small angles exact, which eclipses need)
        double cx = a[1] * b[2] - a[2] * b[1], cy = a[2] * b[0] - a[0] * b[2], cz = a[0] * b[1] - a[1] * b[0];
        return Math.atan2(Math.sqrt(cx * cx + cy * cy + cz * cz) / (la * lb), c);
    }

    private static double wrap(double a) {
        a = (a + Math.PI) % (2 * Math.PI);
        if (a < 0) a += 2 * Math.PI;
        return a - Math.PI;
    }
}
