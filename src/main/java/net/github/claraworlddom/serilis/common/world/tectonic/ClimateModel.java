package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape.Vec;

/**
 * A rough, static climate derived from the terrain: temperature, humidity and wind. Hydrology takes its humidity, and from
 * generator revision 13 its wind and humidity shape wind-blown landforms ({@link AeolianLandforms}).
 * <p>
 * Wind and humidity are constant over {@link #CELL_SIZE}-block cells (groups of chunks); temperature is computed per
 * column because it depends strongly on altitude. Map directions: +x is east, -z is north. Pure Java, thread-safe.
 */
public final class ClimateModel {
    /** Wind and humidity cells: 8x8 chunks. */
    public static final int CELL_SIZE = 128;

    // temperature, degrees Celsius
    static final double EQUATOR_TEMPERATURE = 27;
    static final double POLE_TEMPERATURE = -27;
    /** Cooling per block above sea level (relief is exaggerated, so this is steeper than real air). */
    public static final double LAPSE_RATE = 0.035;
    static final double OCEAN_TEMPERATURE = 12;
    static final double OCEAN_MODERATION = 0.2;

    // wind, metres per second
    static final double BASE_WIND = 8;
    static final double SWIRL_STRENGTH = 4;
    static final double SWIRL_SCALE = 3000;

    // humidity
    static final int UPWIND_STEPS = 10;
    static final double UPWIND_STEP = 700;
    /** Moisture kept per step over land (the rest rains out). */
    static final double LAND_DRYING = 0.93;
    /** Blocks of climb over which air loses ~63% of its moisture (orographic rain). */
    static final double OROGRAPHIC_SCALE = 320;

    private static final int SALT_TEMPERATURE = 21, SALT_SWIRL = 22, SALT_HUMIDITY = 23;

    public record Wind(double x, double z) {
        public double speed() {
            return Math.sqrt(x * x + z * z);
        }

        /** Compass bearing the wind blows towards, in degrees (0 = north, 90 = east). */
        public double bearing() {
            return (Math.toDegrees(Math.atan2(x, -z)) + 360) % 360;
        }
    }

    /** Everything at one column. */
    public record Climate(double temperature, double humidity, Wind wind) {
    }

    private final TectonicTerrain terrain;
    private final WorldShape shape;
    private final int seaLevel;
    private final TerrainNoise noise;
    private final LossyCache<Wind> winds;
    private final LossyCache<Double> humidities;
    /** The period's global offset ({@link Period#temperatureOffset}): 0 except in the Early Ediacaran. */
    private final double temperatureOffset;

    public ClimateModel(TectonicTerrain terrain, int seaLevel) {
        this(terrain, seaLevel, 1 << 12, 1);
    }

    /** Preview-only cache sizing. Values and climate equations are identical to the ordinary model. */
    public ClimateModel(TectonicTerrain terrain, int seaLevel, int cacheCells) {
        this(terrain, seaLevel, cacheCells, 4);
    }

    private ClimateModel(TectonicTerrain terrain, int seaLevel, int cacheCells, int ways) {
        this.terrain = terrain;
        this.shape = terrain.shape();
        this.seaLevel = seaLevel;
        this.noise = new TerrainNoise(terrain.seed() ^ 0x5DEECE66DL);
        this.temperatureOffset = terrain.period().temperatureOffset();
        // the ordinary model shares the terrain's own caches (the values are pure functions of the cell), so the
        // generator, hydrology and wind-shaped landforms work each cell out once
        ClimateModel shared = cacheCells == 1 << 12 && ways == 1 ? terrain.sharedClimate(seaLevel) : null;
        winds = shared != null ? shared.winds : new LossyCache<>(cacheCells, (x, unused, z) -> computeWind(x, z), ways);
        humidities = shared != null ? shared.humidities : new LossyCache<>(cacheCells, (x, unused, z) -> computeHumidity(x, z), ways);
    }

    public TectonicTerrain terrain() {
        return terrain;
    }

    public Climate climateAt(double x, double z, double surfaceY) {
        return new Climate(temperature(x, z, surfaceY), humidity(x, z), wind(x, z));
    }

    // ---------------------------------------------------------------- temperature

    /** Air temperature in °C at a column whose surface (stone or water) is at {@code surfaceY}. */
    public double temperature(double x, double z, double surfaceY) {
        // fitted to Earth's zonal mean: ~27 °C at the equator, 20 at 30°, 12 at 45°, 2 at 60°, -11 at 75°, -27 at the poles
        double latitude = Math.abs(shape.latitude(x, z)) / 90;
        double t = EQUATOR_TEMPERATURE - (EQUATOR_TEMPERATURE - POLE_TEMPERATURE) * Math.pow(latitude, 1.9);
        double altitude = surfaceY - (seaLevel - 1);
        if (altitude <= 0) {
            t += (OCEAN_TEMPERATURE - t) * OCEAN_MODERATION; // water evens out extremes
        } else {
            t -= altitude * LAPSE_RATE;
        }
        t += 3 * noise.fbm(shape.surfacePoint(x, z), 2500, 2, SALT_TEMPERATURE);
        // (only the Early Ediacaran has an offset; other worlds skip it, so their temperatures stay bit-identical)
        return temperatureOffset == 0 ? t : t + temperatureOffset;
    }

    // ---------------------------------------------------------------- wind

    /** The wind over the cell containing (x, z). */
    public Wind wind(double x, double z) {
        return winds.get(Math.floorDiv((int) Math.floor(x), CELL_SIZE), 0, Math.floorDiv((int) Math.floor(z), CELL_SIZE));
    }

    private Wind computeWind(int cellX, int cellZ) {
        double x = (cellX + 0.5) * CELL_SIZE, z = (cellZ + 0.5) * CELL_SIZE;
        double latitude = shape.latitude(x, z);
        double a = Math.toRadians(Math.abs(latitude));
        // three circulation cells per hemisphere: trade winds (easterly), westerlies, polar easterlies,
        // with calm belts at 0, 30, 60 and 90 degrees
        double band = -Math.sin(6 * a);
        double east = band;
        double poleward = 0.35 * band;
        double towardsNorth = latitude >= 0 ? poleward : -poleward;
        double wx = east * BASE_WIND, wz = -towardsNorth * BASE_WIND;

        // curl noise: swirls from the rotated gradient of a noise field (divergence-free, so no sinks or sources)
        Vec p = shape.surfacePoint(x, z);
        double h = CELL_SIZE * 0.5;
        double dPsiDx = (noise.fbm(shape.surfacePoint(x + h, z), SWIRL_SCALE, 3, SALT_SWIRL) - noise.fbm(shape.surfacePoint(x - h, z), SWIRL_SCALE, 3, SALT_SWIRL)) / (2 * h);
        double dPsiDz = (noise.fbm(shape.surfacePoint(x, z + h), SWIRL_SCALE, 3, SALT_SWIRL) - noise.fbm(shape.surfacePoint(x, z - h), SWIRL_SCALE, 3, SALT_SWIRL)) / (2 * h);
        wx += SWIRL_STRENGTH * SWIRL_SCALE * dPsiDz;
        wz -= SWIRL_STRENGTH * SWIRL_SCALE * dPsiDx;

        // terrain: deflect around rising ground, slow over land, speed up with altitude and over open water
        double step = CELL_SIZE;
        double centre = terrain.baseHeight(x, z);
        double gx = (terrain.baseHeight(x + step, z) - terrain.baseHeight(x - step, z)) / (2 * step);
        double gz = (terrain.baseHeight(x, z + step) - terrain.baseHeight(x, z - step)) / (2 * step);
        double slope = Math.sqrt(gx * gx + gz * gz);
        if (slope > 1e-6) {
            double uphill = (wx * gx + wz * gz) / slope;
            if (uphill > 0) {
                double blocked = uphill * Math.min(1, slope * 4);
                wx -= blocked * gx / slope;
                wz -= blocked * gz / slope;
            }
        }
        double altitude = centre - (seaLevel - 1);
        double factor = altitude <= 0 ? 1.3 : 0.8 * (1 + altitude / 600);
        return new Wind(wx * factor, wz * factor);
    }

    // ---------------------------------------------------------------- humidity

    /** Moisture availability 0..1 over the cell containing (x, z). */
    public double humidity(double x, double z) {
        return humidities.get(Math.floorDiv((int) Math.floor(x), CELL_SIZE), 0, Math.floorDiv((int) Math.floor(z), CELL_SIZE));
    }

    /**
     * Humidity interpolated (bilinearly) between the centres of the four nearest cells: the same values at the cell
     * centres as {@link #humidity}, but without its steps at the 128-block cell edges. For anything whose boundary on
     * the ground should follow moisture rather than the cell grid (land crusts from revision 13, organisms in the
     * running world). Four cached look-ups.
     */
    public double smoothHumidity(double x, double z) {
        double gx = x / CELL_SIZE - 0.5, gz = z / CELL_SIZE - 0.5;
        int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
        double fx = gx - ix, fz = gz - iz;
        double h00 = humidities.get(ix, 0, iz), h10 = humidities.get(ix + 1, 0, iz);
        double h01 = humidities.get(ix, 0, iz + 1), h11 = humidities.get(ix + 1, 0, iz + 1);
        return (h00 + (h10 - h00) * fx) * (1 - fz) + (h01 + (h11 - h01) * fx) * fz;
    }

    private double computeHumidity(int cellX, int cellZ) {
        double x = (cellX + 0.5) * CELL_SIZE, z = (cellZ + 0.5) * CELL_SIZE;
        // walk upwind to where the air came from...
        double[] px = new double[UPWIND_STEPS + 1], pz = new double[UPWIND_STEPS + 1];
        px[0] = x;
        pz[0] = z;
        for (int i = 1; i <= UPWIND_STEPS; i++) {
            Wind w = wind(px[i - 1], pz[i - 1]);
            double speed = Math.max(w.speed(), 0.5);
            px[i] = px[i - 1] - w.x() / speed * UPWIND_STEP;
            pz[i] = pz[i - 1] - w.z() / speed * UPWIND_STEP;
        }
        // ...then carry moisture back downwind: picked up over water, lost over land and on climbs.
        // near the equator, plants re-release rain, so moisture survives much farther inland (rainforests)
        double latitude = Math.abs(shape.latitude(x, z));
        double equatorial = bell(latitude, 0, 13);
        double drying = LAND_DRYING + (1 - LAND_DRYING) * 0.75 * equatorial;
        double moisture = 0.55;
        double previous = terrain.baseHeight(px[UPWIND_STEPS], pz[UPWIND_STEPS]);
        for (int i = UPWIND_STEPS; i >= 0; i--) {
            double height = terrain.baseHeight(px[i], pz[i]);
            if (height < seaLevel - 1) {
                moisture += (1 - moisture) * 0.6;
            } else {
                moisture *= drying;
                double climb = height - Math.max(previous, seaLevel - 1);
                if (climb > 0) moisture *= Math.exp(-climb / OROGRAPHIC_SCALE);
            }
            previous = height;
        }
        double variation = 0.08 * noise.fbm(shape.surfacePoint(x, z), 1800, 2, SALT_HUMIDITY);
        return Math.clamp(moisture * latitudeWetness(latitude) + variation, 0, 1);
    }

    /**
     * How much rain the large-scale circulation brings at a latitude: wet where air rises (the equator, the 50-60
     * degree storm tracks), dry where it sinks (the subtropical desert belts around 20-30 degrees, the poles).
     */
    static double latitudeWetness(double latitude) {
        return 0.85 + 0.45 * bell(latitude, 0, 13) - 0.5 * bell(latitude, 26, 9) + 0.2 * bell(latitude, 57, 12)
                - 0.35 * Math.clamp((latitude - 70) / 20, 0, 1);
    }

    private static double bell(double x, double centre, double width) {
        double d = (x - centre) / width;
        return Math.exp(-d * d);
    }
}
