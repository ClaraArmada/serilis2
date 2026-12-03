package net.github.claraworlddom.serilis.common.world.temperature;

import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;

/**
 * The environment's temperature at a place and moment, pure (no game classes): air and water, built on the climate
 * model's annual mean for a column ({@link ClimateModel#temperature}) and the sun's yearly and daily course (as
 * {@code common/sky/Sky} has it: day 0 is the northern spring equinox, noon at longitude 0 at tick 6000).
 * <ul>
 *     <li><b>Seasons</b>: the sun's declination drives a seasonal forcing, larger towards the poles; the surface answers
 *     it as a first-order system with a time constant (its heat capacity over the rate it exchanges heat with the air),
 *     so its swing is the forcing's divided by sqrt(1 + (ωτ)²) and lags it by atan(ωτ)/ω. Land (with the air over it):
 *     about 28 days, so the warmest time is about a month after midsummer; inland and dry places swing more than
 *     maritime ones (continentality from the climate's humidity). Open sea: a mixed layer of 75 m, about 145 days,
 *     so the sea swings about a third as much as the forcing and lags it by over two months. Lakes and ponds: their own
 *     depth (to 8 m: lakes stratify), answering the air over the land (so a second stage after the land's), so shallow
 *     water follows the air within days and a lake a fortnight behind it.</li>
 *     <li><b>The day</b>: a swing peaking three hours after local noon, larger in dry places (deserts 15-16 °C from
 *     night to day, humid places about 5), scaled by how high the noon sun stands (none in the polar night), damped
 *     by cloud and rain; over the sea only half a degree.</li>
 *     <li><b>Altitude</b>: above the ground, the climate's own lapse rate ({@link ClimateModel#LAPSE_RATE}), so the air
 *     over a valley is as cold at a height as a summit at that height.</li>
 *     <li><b>Underground</b>: the ground damps the yearly and daily waves (e-folding over sqrt(κP/π), about 3.2 m for a
 *     year and 17 cm for a day in rock with κ = 1e-6 m²/s) and delays them; deeper, the geothermal gradient (30 °C a
 *     kilometre). Caves are at about the annual mean.</li>
 *     <li><b>Water</b>: the surface water as above, never below its freezing point while liquid (fresh 0 °C, sea water
 *     -1.9 °C); below the mixed layer it tends to the deep water's temperature over a thermocline: lakes towards the
 *     4 °C of fresh water's densest (or their coldest winter surface, in warm lakes), the deep sea to 2 °C (colder
 *     under polar seas). Depths in metres are blocks at vertical scale 4 and scale with it.</li>
 * </ul>
 * The climate's annual mean already includes latitude, the sea's moderation, altitude and the period's offset
 * ({@code Period.temperatureOffset}).
 */
public final class TemperatureModel {
    private TemperatureModel() {
    }

    public static final double DAY_TICKS = 24000;
    /** Freezing points (°C): fresh water, sea water of 35 ‰. */
    public static final double FRESH_FREEZING = 0, SEA_FREEZING = -1.9;
    /** Earth's axial tilt, which the seasonal forcing is calibrated at. */
    static final double REFERENCE_TILT = Math.toRadians(23.44);
    /** Seasonal forcing (°C, half the range) at the pole for full continentality; it falls as |sin latitude|^1.5. */
    static final double SEASON_POLE = 25;
    /** Time constants (days): land with the air over it; water per metre of mixed depth (ρc over a 25 W/m²/K exchange). */
    static final double LAND_TAU = 28, DAYS_PER_METRE = 1.94;
    /** Mixed-layer depths (m): the open sea's, a lake's summer surface layer; thermocline scales below them (m). */
    static final double SEA_MIX = 75, LAKE_MIX = 8, SEA_THERMOCLINE = 250, LAKE_THERMOCLINE = 6;
    /** Deep water (°C): the deep sea, fresh water at its densest. */
    static final double DEEP_SEA = 2, DENSEST_FRESH = 3.98;
    /** The day's swing peaks this long after local noon (radians of hour angle: three hours). */
    static final double DAY_PEAK = Math.PI / 4;
    /** Half the day's range (°C): humid land, plus this much more for dry land; over the sea. */
    static final double DAY_HUMID = 2.5, DAY_DRY = 6, DAY_SEA = 0.5;
    /** Cloud and rain take this share of the day's swing away. */
    static final double CLOUD_DAMPING = 0.7;
    /** Thermal diffusivity of rock and soil (m²/s), geothermal gradient (°C per m). */
    static final double DIFFUSIVITY = 1e-6, GEOTHERMAL = 0.03;
    /** Water this deep or less (m) heats and cools through the day as fast as the forcing's half-depth. */
    static final double DAY_WATER_DEPTH = 0.5;
    /** The orbit's eccentricity and perihelion (as {@code Sky}). */
    static final double ECCENTRICITY = 0.0167, PERIHELION = Math.toRadians(282.94);

    /**
     * The planet: days a year, axial tilt (degrees), and the world's vertical scale (relief multiplier; at 4 a block
     * of depth is a metre).
     */
    public record Settings(double yearDays, double axialTilt, double verticalScale) {
        public static final Settings EARTH = new Settings(365.2422, 23.44, 4);

        public double blocksPerMetre() {
            return verticalScale / 4;
        }
    }

    /**
     * What the climate gives a column: its annual mean air temperature at the surface (°C), latitude and longitude
     * (degrees), humidity (0..1), whether its surface is open sea, and the surface's height (the first block above
     * the ground or water).
     */
    public record Column(double annualMean, double latitude, double longitude, double humidity, boolean sea, double surfaceY) {
    }

    /** The air's temperature and its parts (°C): annual mean, season, day, altitude (lapse or underground). */
    public record Air(double mean, double season, double day, double altitude, double total) {
    }

    /**
     * Water's temperature and its parts (°C): the surface water's temperature before freezing caps it ({@code surface}:
     * below the freezing point means ice forms), its annual mean, season and day parts, the deep water's temperature,
     * the freezing point, and the temperature at the depth asked ({@code total}, never below freezing).
     */
    public record Water(double surface, double mean, double season, double day, double deep, double freezing, double total) {
        public boolean freezes() {
            return surface < freezing;
        }
    }

    // ---------------------------------------------------------------- the sun

    /** The sun's declination (radians) {@code days} after the northern spring equinox. */
    public static double declination(Settings s, double days) {
        double meanLongitude = 2 * Math.PI * days / s.yearDays();
        double anomaly = meanLongitude - PERIHELION;
        double longitude = meanLongitude + 2 * ECCENTRICITY * Math.sin(anomaly);
        return Math.asin(Math.sin(Math.toRadians(s.axialTilt())) * Math.sin(longitude));
    }

    /** The local mean sun's hour angle (radians, 0 at noon, positive in the afternoon). */
    public static double hourAngle(double days, double longitude) {
        double h = 2 * Math.PI * (days - 0.25) + Math.toRadians(longitude);
        h = (h + Math.PI) % (2 * Math.PI);
        if (h < 0) h += 2 * Math.PI;
        return h - Math.PI;
    }

    // ---------------------------------------------------------------- the parts

    /** Seasonal forcing (°C at the solstices' declination on Earth) at a latitude: signed, positive north. */
    static double forcing(double latitude) {
        double s = Math.sin(Math.toRadians(latitude));
        return SEASON_POLE * Math.signum(s) * Math.pow(Math.abs(s), 1.5);
    }

    /**
     * The seasonal part (°C) for a surface answering with time constant {@code tau} (days) at continentality {@code k},
     * through a second first-order stage {@code tau2} (a lake answering the air over the land; 0: none), delayed a
     * further {@code extraLag} days (underground).
     */
    static double season(Settings s, double latitude, double days, double k, double tau, double tau2, double extraLag) {
        double omega = 2 * Math.PI / s.yearDays(), wt = omega * tau, wt2 = omega * tau2;
        double gain = 1 / Math.sqrt((1 + wt * wt) * (1 + wt2 * wt2)), lag = (Math.atan(wt) + Math.atan(wt2)) / omega;
        return k * gain * forcing(latitude) * Math.sin(declination(s, days - lag - extraLag)) / Math.sin(REFERENCE_TILT);
    }

    /** The largest seasonal swing (°C, half the range) for that surface. */
    static double seasonAmplitude(Settings s, double latitude, double k, double tau, double tau2) {
        double omega = 2 * Math.PI / s.yearDays(), wt = omega * tau, wt2 = omega * tau2;
        return k / Math.sqrt((1 + wt * wt) * (1 + wt2 * wt2)) * Math.abs(forcing(latitude)) * Math.sin(Math.toRadians(s.axialTilt())) / Math.sin(REFERENCE_TILT);
    }

    /** Continentality of land, 0.4 (wet, maritime) .. 1 (dry, inland). */
    static double continentality(double humidity) {
        return Math.clamp(0.4 + 0.7 * (1 - humidity), 0.4, 1);
    }

    /** Half the day's range over land (°C) before the sun's height and cloud. */
    static double landDayAmplitude(double humidity) {
        return DAY_HUMID + DAY_DRY * Math.clamp(1 - humidity, 0, 1);
    }

    /** The day's part (°C) for a half-range {@code amplitude}: scaled by the noon sun's height, peaking after noon. */
    static double day(Settings s, Column c, double days, double amplitude) {
        double phi = Math.toRadians(c.latitude());
        double sun = Math.max(0, Math.cos(phi - declination(s, days))); // sine of the noon sun's altitude
        return amplitude * sun * Math.cos(hourAngle(days, c.longitude()) - DAY_PEAK);
    }

    // ---------------------------------------------------------------- air

    /** The air (or ground, below the surface) at height {@code y} of a column, {@code ticks} into the shared clock. */
    public static Air air(Settings s, Column c, double ticks, double y, double cloud) {
        double days = ticks / DAY_TICKS;
        double season, dayAmplitude;
        double clear = 1 - CLOUD_DAMPING * Math.clamp(cloud, 0, 1);
        double depth = c.surfaceY() - y; // blocks below the surface (> 0: in the ground, a cave, under water)
        double metres = Math.max(0, depth) / s.blocksPerMetre();
        // underground: the waves are damped and delayed (damping depth sqrt(κP/π))
        double yearDepth = Math.sqrt(DIFFUSIVITY * s.yearDays() * 86400 / Math.PI), dayDepth = Math.sqrt(DIFFUSIVITY * 86400 / Math.PI);
        double extraLag = metres / yearDepth / (2 * Math.PI / s.yearDays());
        if (c.sea()) {
            season = season(s, c.latitude(), days, 1, DAYS_PER_METRE * SEA_MIX, 0, extraLag);
            dayAmplitude = DAY_SEA;
        } else {
            season = season(s, c.latitude(), days, continentality(c.humidity()), LAND_TAU, 0, extraLag);
            dayAmplitude = landDayAmplitude(c.humidity());
        }
        double day = day(s, c, days, dayAmplitude * clear);
        double altitude;
        if (depth <= 0) {
            altitude = -ClimateModel.LAPSE_RATE * -depth;
        } else {
            season *= Math.exp(-metres / yearDepth);
            day *= Math.exp(-metres / dayDepth);
            altitude = GEOTHERMAL * metres;
        }
        return new Air(c.annualMean(), season, day, altitude, c.annualMean() + season + day + altitude);
    }

    // ---------------------------------------------------------------- water

    /**
     * Water at height {@code y} under a water surface whose top water block is at {@code top}, over a floor at
     * {@code floor} (the first block under the water); {@code salt}: sea water.
     */
    public static Water water(Settings s, Column c, double ticks, double y, double top, double floor, boolean salt, double cloud) {
        double days = ticks / DAY_TICKS;
        double bpm = s.blocksPerMetre();
        double bodyMetres = Math.max(0.3, (top - floor) / bpm);
        double mix = Math.min(bodyMetres, salt ? SEA_MIX : LAKE_MIX);
        // the open sea answers the sun's forcing itself (the air over it follows it); a lake or pond answers the air over
        // the land around it, itself a month behind the sun
        double tau = DAYS_PER_METRE * mix, tau2 = c.sea() ? 0 : LAND_TAU;
        double k = c.sea() ? 1 : continentality(c.humidity());
        double season = season(s, c.latitude(), days, k, tau, tau2, 0);
        double clear = 1 - CLOUD_DAMPING * Math.clamp(cloud, 0, 1);
        double dayForcing = landDayAmplitude(c.humidity()) * clear;
        double day = day(s, c, days, dayForcing / (1 + mix / DAY_WATER_DEPTH));
        double mean = c.annualMean();
        double surface = mean + season + day;
        double freezing = salt ? SEA_FREEZING : FRESH_FREEZING;
        double surfaceLiquid = Math.max(freezing, surface);
        double deep = salt ? Math.clamp(mean, -1.5, DEEP_SEA)
                : Math.max(DENSEST_FRESH, mean - seasonAmplitude(s, c.latitude(), k, tau, tau2));
        double depthBlocks = Math.max(0, top - y), mixBlocks = mix * bpm;
        double t;
        if (depthBlocks <= mixBlocks) t = surfaceLiquid;
        else {
            double scale = (salt ? SEA_THERMOCLINE : LAKE_THERMOCLINE) * bpm;
            t = deep + (surfaceLiquid - deep) * Math.exp(-(depthBlocks - mixBlocks) / scale);
        }
        return new Water(surface, mean, season, day, deep, freezing, Math.max(freezing, t));
    }

    /** Freezing point of water (°C). */
    public static double freezing(boolean salt) {
        return salt ? SEA_FREEZING : FRESH_FREEZING;
    }
}
