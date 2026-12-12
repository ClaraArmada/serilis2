package net.github.claraworlddom.serilis.common.world.weather;

import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.github.claraworlddom.serilis.common.world.temperature.TemperatureModel;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The planet's moving atmosphere, pure Java (no game classes): one coarse grid over the whole map, a single column per
 * cell, stepped every {@link #STEP_TICKS} ticks. Each step goes from one immutable {@link State} to the next, so the
 * server can step it on a worker thread and read the last state meanwhile.
 * <ul>
 *     <li><b>Grid</b>: cells of about 256 blocks (at least 32 around the planet, at most 256: larger planets get larger
 *     cells, so the cost and memory are capped near 33,000 cells), wrapping east-west with the world. The poles are
 *     walls: nothing crosses them (air reaching a pole turns along it).</li>
 *     <li><b>State per cell</b>: water vapour and cloud water (column millimetres, as precipitable water), a temperature
 *     anomaly (°C over the temperature model's) and a pressure anomaly (hPa).</li>
 *     <li><b>Wind</b>: the climate's wind ({@link ClimateModel#wind}: circulation bands, swirls, terrain) plus a
 *     pressure-driven part: air flows from high to low pressure, turned by the planet's rotation (Coriolis: to the
 *     right in the north) against surface friction, so it circles lows anticlockwise in the north (cyclones).</li>
 *     <li><b>Transport</b>: vapour, cloud water, the anomalies and pressure move with the wind (a conservative
 *     finite-volume scheme, MUSCL with a minmod limiter, split by direction), so moisture is conserved apart from
 *     evaporation and the precipitation reaching the ground.</li>
 *     <li><b>Surface temperature</b>: the temperature model at the cell's mean surface ({@link TemperatureModel#air}:
 *     latitude, altitude, sea, season, day and night) plus the anomaly. Saturation follows Clausius-Clapeyron, about
 *     7% more water per degree.</li>
 *     <li><b>Evaporation</b> towards saturation, fastest over the sea, slow over dry land.</li>
 *     <li><b>Lifting</b>: air pushed up a slope, converging into a low, or overturning in convection cools and holds
 *     less water; air sinking down the lee side warms and dries. Air carried onto high ground is colder anyway (the
 *     lapse rate), so mountains wring rain out of the air crossing them and leave rain shadows behind them.</li>
 *     <li><b>Condensation</b> into cloud above 80% of the (lifted) saturation, evaporation of cloud below it, both
 *     releasing or taking latent heat.</li>
 *     <li><b>Precipitation</b> by autoconversion (Kessler 1969: cloud water beyond a threshold rains out at a rate,
 *     faster in convection); part of it evaporates on the way down through dry air (virga).</li>
 *     <li><b>Pressure</b>: relaxes towards a thermal balance (warm air: lower pressure, land heated in the afternoon: a
 *     thermal low); new lows form now and then in the storm tracks (35-65°) and, weaker, in the tropics, deepen over
 *     half a day and then move and fill with the air around them. (Their formation is seeded at random, not grown
 *     from baroclinic instability: a first approximation.)</li>
 *     <li><b>Fronts</b>: the pressure-driven wind carries the climate's temperature gradient, so a low pulls warm air
 *     poleward ahead of it and cold air behind it.</li>
 *     <li><b>Convection</b>: warm, humid air (heated land in the afternoon most) is unstable: extra lifting, taller
 *     clouds, heavier showers, and thunder where heavy showers come out of strongly unstable air.</li>
 * </ul>
 * Cloud base is the lifting condensation level, about 125 m per degree of dew-point depression, converted to blocks
 * with the climate's lapse rate ({@link #BLOCKS_PER_AIR_METRE}); cloud tops follow the cloud water and convection.
 */
public final class Atmosphere {
    /** Ticks between steps. */
    public static final int STEP_TICKS = 100;
    /** Grid sizing: target and smallest cell (blocks), cells around the planet. */
    static final double TARGET_CELL = 256, MIN_CELL = 128;
    static final int MIN_NX = 32, MAX_NX = 256, MIN_NZ = 8, MAX_NZ = 256;
    /**
     * Blocks per metre of real air: the climate's lapse rate (°C a block) is the real atmosphere's 6.5 °C/km, so a
     * block of altitude stands for about 5.4 m of air.
     */
    public static final double BLOCKS_PER_AIR_METRE = 0.0065 / ClimateModel.LAPSE_RATE;
    /** Lifting condensation level: metres per degree of dew-point depression (Espy's rule). */
    static final double LCL_METRES_PER_DEGREE = 125;

    // moisture (column mm), rates per game day
    /** Saturated column water (mm) at 15 °C, and its growth per degree (Clausius-Clapeyron, ~6.5%). */
    static final double SATURATED_15 = 45, CLAUSIUS = 0.065;
    /** Condensation starts at this share of saturation (cloud forms in part of a cell before all of it is saturated). */
    static final double CONDENSE_AT = 0.8;
    static final double CONDENSE_DAYS = 0.02, CLOUD_EVAPORATION_DAYS = 0.05;
    /** Evaporation towards saturation, per day, over open water. */
    static final double EVAPORATION = 0.35;
    /** Autoconversion threshold (mm of cloud water) and rate (per day). */
    static final double RAIN_THRESHOLD = 0.3, AUTOCONVERSION = 24;
    /** °C of column warming per mm condensed (latent heat spread through the column). */
    static final double LATENT = 0.12;

    // temperature and pressure
    static final double ANOMALY_DAYS = 2, PRESSURE_DAYS = 3;
    /** hPa of pressure fall per °C of warm anomaly. */
    static final double THERMAL_PRESSURE = 0.8;
    /** Pressure-driven wind: m/s per hPa per 256 blocks with no rotation; rotation strength (f/r at the pole). */
    static final double PRESSURE_WIND = 10, ROTATION = 2;
    /** Lows: one per this many square blocks in the storm tracks; their life (days); deepening time (days). */
    static final double LOW_AREA = 3000.0 * 3000.0, LOW_DAYS = 3, DEEPEN_DAYS = 0.5;
    /** A storm-track low's mean radius (blocks), as drawn on a grid fine enough for it. */
    static final double LOW_RADIUS = 1150;

    /** Tunable parameters: wind's speed in blocks per tick per m/s, how often lows form, switches for tests. */
    public record Params(double windScale, double stormRate, boolean physics, boolean lows) {
        /** 0.15 blocks a second per m/s: an 8 m/s breeze moves weather 1.2 blocks a second, 1,400 blocks a game day. */
        public static final Params DEFAULT = new Params(0.15 / 20, 1, true, true);
    }

    // ---------------------------------------------------------------- grid

    /**
     * The cells: {@code nx} by {@code nz} of {@code cellX} by {@code cellZ} blocks, the first starting at
     * ({@code x0}, {@code z0}); wrapping east-west and/or north-south (unbounded flat maps repeat both ways).
     */
    public record Grid(int nx, int nz, double cellX, double cellZ, double x0, double z0, boolean wrapX, boolean wrapZ) {
        public static Grid forShape(WorldShape shape) {
            double extentX, extentZ;
            boolean wrapX, wrapZ;
            if (shape.bounded()) {
                extentX = shape.width();
                extentZ = shape.height();
                wrapX = shape.wrapsX();
                wrapZ = false;
            } else {
                // unbounded flat maps: the climate's bands repeat north-south; the weather repeats both ways
                extentX = extentZ = WorldShape.UNBOUNDED_CLIMATE_PERIOD;
                wrapX = wrapZ = true;
            }
            int nx = (int) Math.clamp(Math.round(extentX / TARGET_CELL), MIN_NX, MAX_NX);
            double cellX = Math.max(extentX / nx, Math.min(MIN_CELL, extentX / MIN_NX));
            nx = Math.max(1, (int) Math.round(extentX / cellX));
            cellX = extentX / nx;
            int nz = (int) Math.clamp(Math.round(extentZ / cellX), MIN_NZ, MAX_NZ);
            double cellZ = extentZ / nz;
            return new Grid(nx, nz, cellX, cellZ, -extentX / 2, -extentZ / 2, wrapX, wrapZ);
        }

        public int cells() {
            return nx * nz;
        }

        public int ix(int i) {
            return wrapX ? Math.floorMod(i, nx) : Math.clamp(i, 0, nx - 1);
        }

        public int iz(int i) {
            return wrapZ ? Math.floorMod(i, nz) : Math.clamp(i, 0, nz - 1);
        }

        /** The cell containing a block position. */
        public int cellAt(double x, double z) {
            return iz((int) Math.floor((z - z0) / cellZ)) * nx + ix((int) Math.floor((x - x0) / cellX));
        }

        public double centreX(int ix) {
            return x0 + (ix + 0.5) * cellX;
        }

        public double centreZ(int iz) {
            return z0 + (iz + 0.5) * cellZ;
        }

        /** A field's value at a block position, interpolated between cell centres. */
        public double sample(float[] field, double x, double z) {
            double fx = (x - x0) / cellX - 0.5, fz = (z - z0) / cellZ - 0.5;
            int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
            double ax = fx - ix, az = fz - iz;
            int x1 = ix(ix), x2 = ix(ix + 1), z1 = iz(iz) * nx, z2 = iz(iz + 1) * nx;
            double top = field[z1 + x1] + (field[z1 + x2] - field[z1 + x1]) * ax;
            double bottom = field[z2 + x1] + (field[z2 + x2] - field[z2 + x1]) * ax;
            return top + (bottom - top) * az;
        }

        /** Shortest east-west offset (blocks) from a to b, across the seam where the grid wraps. */
        double dx(double a, double b) {
            double d = b - a, period = nx * cellX;
            if (wrapX) d -= period * Math.rint(d / period);
            return d;
        }

        double dz(double a, double b) {
            double d = b - a, period = nz * cellZ;
            if (wrapZ) d -= period * Math.rint(d / period);
            return d;
        }
    }

    // ---------------------------------------------------------------- the surface (static)

    /** What the atmosphere stands on at one place: from the climate model and the terrain. */
    public record SurfaceSample(double height, double sea, double annualMean, double humidity, double latitude, double longitude,
                                double windX, double windZ) {
    }

    /** Samples the surface for a cell centred at a block position. */
    @FunctionalInterface
    public interface Sampler {
        SurfaceSample sample(double x, double z, double cellX, double cellZ);
    }

    /** Per cell: mean ground above sea level (blocks, 0 over the sea), water share, climate, background wind. */
    public static final class Surface {
        final float[] height, sea, annualMean, humidity, latitude, windX, windZ, surfaceY, seaLevelTemperature;
        final TemperatureModel.Column[] columns;

        Surface(Grid grid, int seaLevel, SurfaceSample[] samples) {
            int n = grid.cells();
            height = new float[n];
            sea = new float[n];
            annualMean = new float[n];
            humidity = new float[n];
            latitude = new float[n];
            windX = new float[n];
            windZ = new float[n];
            surfaceY = new float[n];
            seaLevelTemperature = new float[n];
            columns = new TemperatureModel.Column[n];
            for (int i = 0; i < n; i++) {
                SurfaceSample s = samples[i];
                height[i] = (float) Math.max(0, s.height());
                sea[i] = (float) Math.clamp(s.sea(), 0, 1);
                annualMean[i] = (float) s.annualMean();
                humidity[i] = (float) s.humidity();
                latitude[i] = (float) s.latitude();
                windX[i] = (float) s.windX();
                windZ[i] = (float) s.windZ();
                surfaceY[i] = seaLevel + height[i];
                seaLevelTemperature[i] = (float) (s.annualMean() + ClimateModel.LAPSE_RATE * height[i]);
                columns[i] = new TemperatureModel.Column(s.annualMean(), s.latitude(), s.longitude(), s.humidity(), sea[i] > 0.5, surfaceY[i]);
            }
        }

        public static Surface build(Grid grid, int seaLevel, Sampler sampler) {
            SurfaceSample[] samples = new SurfaceSample[grid.cells()];
            for (int z = 0; z < grid.nz(); z++)
                for (int x = 0; x < grid.nx(); x++)
                    samples[z * grid.nx() + x] = sampler.sample(grid.centreX(x), grid.centreZ(z), grid.cellX(), grid.cellZ());
            return new Surface(grid, seaLevel, samples);
        }

        public static Surface of(Grid grid, int seaLevel, SurfaceSample[] samples) {
            return new Surface(grid, seaLevel, samples);
        }
    }

    /**
     * A surface sampler on the climate model: mean height and water share from 3×3 samples of the base terrain,
     * the climate's annual mean, humidity and wind at the centre.
     */
    public static Sampler climateSampler(ClimateModel climate, int seaLevel) {
        WorldShape shape = climate.terrain().shape();
        return (x, z, cellX, cellZ) -> {
            double sum = 0, water = 0;
            for (int j = -1; j <= 1; j++) {
                for (int i = -1; i <= 1; i++) {
                    double h = climate.terrain().baseHeight(x + i * cellX / 3, z + j * cellZ / 3);
                    if (h < seaLevel - 1) water++;
                    sum += Math.max(h, seaLevel - 1);
                }
            }
            double height = sum / 9 - (seaLevel - 1);
            ClimateModel.Wind w = climate.wind(x, z);
            double longitude = shape.projection() == WorldShape.Projection.FLAT && !shape.bounded()
                    ? ((x / WorldShape.UNBOUNDED_CLIMATE_PERIOD * 360) % 360 + 540) % 360 - 180
                    : ((x / Math.max(1, shape.width()) * 360) % 360 + 540) % 360 - 180;
            return new SurfaceSample(height, water / 9, climate.temperature(x, z, seaLevel - 1 + Math.max(0, height)), climate.humidity(x, z),
                    shape.latitude(x, z), longitude, w.x(), w.z());
        };
    }

    // ---------------------------------------------------------------- state

    /** A low forming: where it is (blocks), how much deeper it will get (hPa), its radius (blocks), its age (days). */
    public record Low(double x, double z, double depth, double radius, double age) {
    }

    /** The atmosphere at one moment (immutable once made). */
    public static final class State {
        /** Persistent: vapour and cloud water (mm), temperature anomaly (°C), pressure anomaly (hPa). */
        public final float[] q, c, t, p;
        /**
         * Derived: rain reaching the ground (mm/h), cloud cover (0..1), cloud base and top (block y), wind (m/s, x east,
         * z south), lifting (°C of extra cooling), instability (0..1), surface temperature (°C), the height where
         * precipitation turns to snow (block y), thunderstorm strength (0..1), relative humidity (0..1).
         */
        public final float[] rain, cover, base, top, windX, windZ, lift, instability, surfaceT, snowY, storm, rh;
        public final List<Low> lows;
        /** Steps taken and the clock (ticks) this state is for. */
        public final long step;
        public final double ticks;
        /** This step's evaporation and the precipitation that reached the ground, summed over cells (mm). */
        public final double evaporated, precipitated;

        State(int n, List<Low> lows, long step, double ticks, double evaporated, double precipitated) {
            q = new float[n];
            c = new float[n];
            t = new float[n];
            p = new float[n];
            rain = new float[n];
            cover = new float[n];
            base = new float[n];
            top = new float[n];
            windX = new float[n];
            windZ = new float[n];
            lift = new float[n];
            instability = new float[n];
            surfaceT = new float[n];
            snowY = new float[n];
            storm = new float[n];
            rh = new float[n];
            this.lows = List.copyOf(lows);
            this.step = step;
            this.ticks = ticks;
            this.evaporated = evaporated;
            this.precipitated = precipitated;
        }

        /** A copy with the same derived fields (for edits by commands). */
        public State copy() {
            State s = new State(q.length, lows, step, ticks, evaporated, precipitated);
            for (float[][] pair : new float[][][]{{q, s.q}, {c, s.c}, {t, s.t}, {p, s.p}, {rain, s.rain}, {cover, s.cover}, {base, s.base},
                    {top, s.top}, {windX, s.windX}, {windZ, s.windZ}, {lift, s.lift}, {instability, s.instability}, {surfaceT, s.surfaceT},
                    {snowY, s.snowY}, {storm, s.storm}, {rh, s.rh}})
                System.arraycopy(pair[0], 0, pair[1], 0, pair[0].length);
            return s;
        }

        public State withLows(List<Low> more) {
            List<Low> all = new ArrayList<>(lows);
            all.addAll(more);
            return new State(copy(), all, evaporated, precipitated);
        }

        private State(State from, List<Low> lows, double evaporated, double precipitated) {
            q = from.q;
            c = from.c;
            t = from.t;
            p = from.p;
            rain = from.rain;
            cover = from.cover;
            base = from.base;
            top = from.top;
            windX = from.windX;
            windZ = from.windZ;
            lift = from.lift;
            instability = from.instability;
            surfaceT = from.surfaceT;
            snowY = from.snowY;
            storm = from.storm;
            rh = from.rh;
            this.lows = List.copyOf(lows);
            step = from.step;
            ticks = from.ticks;
            this.evaporated = evaporated;
            this.precipitated = precipitated;
        }

        /** Total water in the air: vapour and cloud (mm summed over cells). */
        public double totalWater() {
            double sum = 0;
            for (int i = 0; i < q.length; i++) sum += q[i] + c[i];
            return sum;
        }
    }

    // ---------------------------------------------------------------- the model

    public final Grid grid;
    public final Surface surface;
    private final TemperatureModel.Settings settings;
    private final long seed;
    private final Params params;

    public Atmosphere(Grid grid, Surface surface, TemperatureModel.Settings settings, long seed, Params params) {
        this.grid = grid;
        this.surface = surface;
        this.settings = settings;
        this.seed = seed;
        this.params = params;
    }

    public Params params() {
        return params;
    }

    /** The same atmosphere with other parameters (config changes). */
    public Atmosphere withParams(Params other) {
        return new Atmosphere(grid, surface, settings, seed, other);
    }

    /** An empty state to fill with saved fields (the derived ones come with the next step). */
    public State restored(List<Low> lows, long step, double ticks) {
        return new State(grid.cells(), lows, step, ticks, 0, 0);
    }

    /** Saturated column water (mm) at a surface temperature (°C). */
    public static double saturation(double celsius) {
        return Math.max(0.5, SATURATED_15 * Math.exp(CLAUSIUS * (Math.clamp(celsius, -60, 50) - 15)));
    }

    /** The air at a cell's surface (°C) and its day part, before the anomaly. */
    private TemperatureModel.Air air(int i, double ticks, double cloud) {
        return TemperatureModel.air(settings, surface.columns[i], ticks, surface.surfaceY[i], cloud);
    }

    /** A fresh atmosphere: humidity from the climate, no clouds or anomalies, lows as many as there would be. */
    public State initial(double ticks) {
        int n = grid.cells();
        State s = new State(n, List.of(), 0, ticks, 0, 0);
        for (int i = 0; i < n; i++) {
            double ts = air(i, ticks, 0.3).total();
            s.q[i] = (float) ((0.35 + 0.45 * surface.humidity[i]) * saturation(ts));
            s.surfaceT[i] = (float) ts;
            s.cover[i] = 0.3f;
        }
        if (params.lows) {
            SplittableRandom random = new SplittableRandom(seed ^ 0x51A7E5L);
            List<Low> lows = seedLows(random, LOW_DAYS);
            for (Low low : lows) deepen(s.p, low, low.depth);
        }
        return s;
    }

    /** {@code steps} steps from {@code from} (for spin-up and fast-forwarding). */
    public State run(State from, int steps) {
        State s = from;
        for (int k = 0; k < steps; k++) s = step(s, STEP_TICKS);
        return s;
    }

    // ---------------------------------------------------------------- one step

    /** The state {@code dtTicks} after {@code prev}. */
    public State step(State prev, int dtTicks) {
        return step(prev, dtTicks, prev.ticks + dtTicks);
    }

    /**
     * The state {@code dtTicks} after {@code prev}, the shared clock (for the sun: seasons, day and night) then at
     * {@code clock} (it can jump: sleeping, commands).
     */
    public State step(State prev, int dtTicks, double clock) {
        int nx = grid.nx, nz = grid.nz, n = grid.cells();
        double ticks = clock, dtDays = dtTicks / TemperatureModel.DAY_TICKS;
        SplittableRandom random = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + prev.step);

        // 1. the wind: background plus pressure-driven, turned by rotation; surface temperature and the day's heating
        float[] ux = new float[n], uz = new float[n], px = new float[n], pz = new float[n], ts = new float[n], day = new float[n];
        for (int z = 0; z < nz; z++) {
            for (int x = 0; x < nx; x++) {
                int i = z * nx + x;
                TemperatureModel.Air a = air(i, ticks, prev.cover[i]);
                ts[i] = (float) (a.total() + prev.t[i]);
                day[i] = (float) a.day();
                // pressure gradient, hPa per 256 blocks (one-sided at walls)
                double gx = gradient(prev.p, x, z, true) * 256, gzSouth = gradient(prev.p, x, z, false) * 256;
                double fx = -gx, fn = gzSouth; // towards low pressure: east and north components
                double r = ROTATION * Math.sin(Math.toRadians(surface.latitude[i]));
                double theta = Math.atan(r), cos = Math.cos(theta), sin = Math.sin(theta), k = PRESSURE_WIND / Math.sqrt(1 + r * r);
                double ue = k * (fx * cos + fn * sin), un = k * (-fx * sin + fn * cos); // turned clockwise in the north
                px[i] = (float) ue;
                pz[i] = (float) -un;
                ux[i] = surface.windX[i] + px[i];
                uz[i] = surface.windZ[i] + pz[i];
            }
        }

        State next = new State(n, List.of(), prev.step + 1, ticks, 0, 0);
        System.arraycopy(prev.q, 0, next.q, 0, n);
        System.arraycopy(prev.c, 0, next.c, 0, n);
        System.arraycopy(prev.t, 0, next.t, 0, n);
        System.arraycopy(prev.p, 0, next.p, 0, n);

        // 2. transport
        advect(new float[][]{next.q, next.c}, new float[][]{next.t, next.p}, ux, uz, dtTicks);

        // 3. sources and sinks per column
        double evaporatedTotal = 0, precipitatedTotal = 0;
        double expCondense = 1 - Math.exp(-dtDays / CONDENSE_DAYS), expCloudEvap = 1 - Math.exp(-dtDays / CLOUD_EVAPORATION_DAYS);
        double expAnomaly = Math.exp(-dtDays / ANOMALY_DAYS), expPressure = 1 - Math.exp(-dtDays / PRESSURE_DAYS);
        double expRain = 1 - Math.exp(-dtDays * AUTOCONVERSION);
        double blocksPerStep = params.windScale * dtTicks;
        for (int z = 0; z < nz; z++) {
            for (int x = 0; x < nx; x++) {
                int i = z * nx + x;
                double q = next.q[i], c = next.c[i], t = next.t[i], p = next.p[i];
                // Mixed-layer heat carried across the ocean temperature gradient by the
                // same hemisphere-dependent wind drift used by OceanCirculation.
                if (surface.sea[i] > 0) {
                    double turn = 0.5 * Math.tanh(surface.latitude[i] / 12);
                    double east = 0.003 * (ux[i] - turn * uz[i]);
                    double south = 0.003 * (uz[i] + turn * ux[i]);
                    double heat = -dtTicks * (east * gradient(surface.seaLevelTemperature, x, z, true)
                            + south * gradient(surface.seaLevelTemperature, x, z, false));
                    t += surface.sea[i] * Math.clamp(heat, -0.15, 0.15);
                }
                double surfaceT = ts[i] + (t - prev.t[i]);
                double ws = saturation(surfaceT);
                double sea = surface.sea[i];
                // lifting: up a slope along the wind, convergence, convection
                double slope = (ux[i] * gradient(surface.height, x, z, true) + uz[i] * gradient(surface.height, x, z, false))
                        / Math.max(1, Math.hypot(ux[i], uz[i]));
                double orographic = Math.clamp(slope * grid.cellX * 0.03, -6, 6);
                double divergence = (gradient(ux, x, z, true) + gradient(uz, x, z, false)) * 1000; // m/s per 1000 blocks
                double convergent = Math.clamp(-divergence * 0.15, -4, 6);
                double rh0 = q / ws;
                double warm = Math.clamp((surfaceT - 10) / 15, 0, 1), moist = Math.clamp((rh0 - 0.55) / 0.35, 0, 1);
                double heating = sea > 0.5 ? 0.5 : Math.clamp(0.5 + day[i] / 6, 0, 1);
                double unstable = warm * moist * heating;
                double lift = orographic + convergent + 2.5 * unstable;
                double wsLifted = saturation(surfaceT - lift);
                double evaporated = 0, precipitated = 0;
                if (params.physics) {
                    // evaporation from the surface (sea ice and dry land: less)
                    double wet = sea + (1 - sea) * (0.1 + 0.5 * surface.humidity[i]);
                    if (surfaceT < -2) wet *= 0.3;
                    evaporated = Math.max(0, ws - q) * wet * (1 - Math.exp(-dtDays * EVAPORATION));
                    q += evaporated;
                    // condensation into cloud, or cloud evaporating
                    double threshold = CONDENSE_AT * wsLifted;
                    if (q > threshold) {
                        double d = (q - threshold) * expCondense;
                        q -= d;
                        c += d;
                        t += LATENT * d;
                    } else if (c > 0) {
                        double d = Math.min(c, (threshold - q) * expCloudEvap);
                        q += d;
                        c -= d;
                        t -= LATENT * d;
                    }
                    // autoconversion to rain (convection: faster); some evaporates falling through dry air
                    if (c > RAIN_THRESHOLD) {
                        double fall = (c - RAIN_THRESHOLD) * (1 - Math.exp(-dtDays * AUTOCONVERSION * (1 + 3 * unstable)));
                        c -= fall;
                        double rh = q / wsLifted;
                        double virga = Math.clamp((0.8 - rh) / 0.8, 0, 0.8) * fall;
                        q += virga;
                        t -= LATENT * virga;
                        precipitated = fall - virga;
                    }
                    // temperature anomaly: carried across the climate's gradient by the pressure-driven wind, fading
                    double gradX = gradient(surface.seaLevelTemperature, x, z, true), gradZ = gradient(surface.seaLevelTemperature, x, z, false);
                    t -= (px[i] * gradX + pz[i] * gradZ) * blocksPerStep;
                    t *= expAnomaly;
                    // pressure towards its thermal balance (land heated in the afternoon: a thermal low)
                    double balance = -THERMAL_PRESSURE * (t + (1 - sea) * Math.max(0, day[i]) * 0.5);
                    p += (balance - p) * expPressure;
                }
                next.q[i] = (float) Math.max(0, q);
                next.c[i] = (float) Math.max(0, c);
                next.t[i] = (float) Math.clamp(t, -20, 20);
                next.p[i] = (float) Math.clamp(p, -40, 40);
                evaporatedTotal += evaporated;
                precipitatedTotal += precipitated;
                // derived fields
                double rh = Math.clamp(next.q[i] / wsLifted, 0, 1.2);
                double cloud = next.c[i];
                // cloud water fills the cell; short of it, humid air still has scattered fair-weather cloud in part of the
                // cell (Sundqvist 1989: cover 1 - sqrt((1 - RH) / (1 - RHc)) above a critical humidity, here 0.45)
                double fair = rh > 0.45 ? 1 - Math.sqrt(Math.max(0, 1 - rh) / 0.55) : 0;
                double cover = Math.max(Math.min(1, Math.sqrt(cloud / 0.8)) * (1 - 0.45 * unstable), 0.85 * fair);
                double depression = 20 * (1 - Math.min(1, rh)) + (rh > 0.97 ? 0 : 1.5);
                double base = surface.surfaceY[i] + depression * LCL_METRES_PER_DEGREE * BLOCKS_PER_AIR_METRE;
                double depth = Math.min(12000, 400 + 1800 * Math.pow(cloud, 0.8) + 8000 * unstable * Math.clamp(cloud / 1.5, 0, 1));
                next.rain[i] = (float) (precipitated / (dtDays * 24));
                next.cover[i] = (float) Math.clamp(cover, 0, 1);
                next.base[i] = (float) base;
                next.top[i] = (float) (base + depth * BLOCKS_PER_AIR_METRE);
                next.windX[i] = ux[i];
                next.windZ[i] = uz[i];
                next.lift[i] = (float) lift;
                next.instability[i] = (float) unstable;
                next.surfaceT[i] = (float) surfaceT;
                next.snowY[i] = (float) (surface.surfaceY[i] + (surfaceT - 1) / ClimateModel.LAPSE_RATE);
                // thunderstorms: heavy convective showers (rain over 2 mm/h out of strongly unstable air)
                next.storm[i] = (float) (Math.clamp((next.rain[i] - 2) / 8, 0, 1) * Math.clamp((unstable - 0.3) / 0.4, 0, 1));
                next.rh[i] = (float) Math.min(1, rh);
            }
        }

        // 4. lows: forming ones drift with the wind and deepen; new ones form
        List<Low> lows = new ArrayList<>();
        if (params.lows) {
            for (Low low : prev.lows) {
                double wx = grid.sample(ux, low.x, low.z), wz = grid.sample(uz, low.x, low.z);
                double share = Math.min(1, dtDays / Math.max(1e-9, DEEPEN_DAYS - low.age)) * low.depth;
                double x = low.x + wx * blocksPerStep, z = low.z + wz * blocksPerStep;
                Low moved = new Low(x, z, low.depth - share, low.radius, low.age + dtDays);
                deepen(next.p, moved, share);
                if (moved.age < DEEPEN_DAYS && moved.depth > 0.01) lows.add(moved);
            }
            lows.addAll(seedLows(random, dtDays));
        }
        State done = new State(next, lows, evaporatedTotal, precipitatedTotal);
        return done;
    }

    /** A field's gradient per block at a cell, east (x) or south (z); one-sided at walls. */
    private double gradient(float[] f, int x, int z, boolean east) {
        int nx = grid.nx;
        if (east) {
            int a = grid.ix(x - 1), b = grid.ix(x + 1);
            int span = grid.wrapX ? 2 : b - a;
            return span == 0 ? 0 : (f[z * nx + b] - f[z * nx + a]) / (span * grid.cellX);
        }
        int a = grid.iz(z - 1), b = grid.iz(z + 1);
        int span = grid.wrapZ ? 2 : b - a;
        return span == 0 ? 0 : (f[b * nx + x] - f[a * nx + x]) / (span * grid.cellZ);
    }

    /** Lowers the pressure by {@code amount} hPa at a low's centre, a Gaussian of its radius. */
    private void deepen(float[] p, Low low, double amount) {
        if (amount <= 0) return;
        int reachX = (int) Math.ceil(2.5 * low.radius / grid.cellX), reachZ = (int) Math.ceil(2.5 * low.radius / grid.cellZ);
        int cx = (int) Math.floor((low.x - grid.x0) / grid.cellX), cz = (int) Math.floor((low.z - grid.z0) / grid.cellZ);
        for (int dz = -reachZ; dz <= reachZ; dz++) {
            int zz = cz + dz;
            if (!grid.wrapZ && (zz < 0 || zz >= grid.nz)) continue;
            int iz = grid.iz(zz);
            double ddz = grid.dz(low.z, grid.centreZ(iz));
            for (int dx = -Math.min(reachX, grid.nx / 2); dx <= Math.min(reachX, grid.nx / 2); dx++) {
                int xx = cx + dx;
                if (!grid.wrapX && (xx < 0 || xx >= grid.nx)) continue;
                int ix = grid.ix(xx);
                double ddx = grid.dx(low.x, grid.centreX(ix));
                double d2 = (ddx * ddx + ddz * ddz) / (low.radius * low.radius);
                if (d2 > 6.25) continue;
                p[iz * grid.nx + ix] -= (float) (amount * Math.exp(-d2));
            }
        }
    }

    /** Lows forming in {@code days}: in the storm tracks mostly, a few weaker ones in the tropics. */
    private List<Low> seedLows(SplittableRandom random, double days) {
        List<Low> out = new ArrayList<>();
        double area = grid.nx * grid.cellX * grid.nz * grid.cellZ;
        // (4 December 2026) a low is never drawn smaller than 1.2 cells; on big planets (an Earth-sized one has 156 km
        // cells) that is far bigger than a storm track low, so as many fewer form: one per LOW_AREA scaled by its drawn
        // size. Before, an Earth-sized planet seeded ~10^8 lows (each a full cell wide) every three days: gigabytes of
        // them, minutes per step, and the garbage collector stalling the server. Planets up to ~250,000 blocks round
        // (cells under ~960 blocks) are unchanged.
        double drawn = Math.max(1, 1.2 * Math.max(grid.cellX, grid.cellZ) / LOW_RADIUS);
        double expected = area / (LOW_AREA * drawn * drawn) / LOW_DAYS * days * params.stormRate * 1.2; // 1.2: the largest weight
        int count = poisson(random, expected);
        for (int k = 0; k < count; k++) {
            int i = random.nextInt(grid.cells());
            double lat = Math.abs(surface.latitude[i]);
            double track = Math.exp(-sq((lat - 50) / 14)), tropics = 0.4 * Math.exp(-sq((lat - 10) / 8));
            if (random.nextDouble() * 1.2 > track + tropics) continue;
            boolean tropical = tropics > track;
            double x = grid.centreX(i % grid.nx) + (random.nextDouble() - 0.5) * grid.cellX;
            double z = grid.centreZ(i / grid.nx) + (random.nextDouble() - 0.5) * grid.cellZ;
            double depth = tropical ? 3 + 4 * random.nextDouble() : 4 + 8 * random.nextDouble();
            double radius = Math.max(1.2 * Math.max(grid.cellX, grid.cellZ), tropical ? 500 + 400 * random.nextDouble() : 800 + 700 * random.nextDouble());
            out.add(new Low(x, z, depth, radius, 0));
        }
        return out;
    }

    private static double sq(double v) {
        return v * v;
    }

    private static int poisson(SplittableRandom random, double mean) {
        if (mean <= 0) return 0;
        if (mean > 30) return (int) Math.max(0, Math.round(mean + Math.sqrt(mean) * gaussian(random)));
        double l = Math.exp(-mean), p = 1;
        int k = 0;
        do {
            k++;
            p *= random.nextDouble();
        } while (p > l);
        return k - 1;
    }

    private static double gaussian(SplittableRandom random) {
        return Math.sqrt(-2 * Math.log(Math.max(1e-12, random.nextDouble()))) * Math.cos(2 * Math.PI * random.nextDouble());
    }

    // ---------------------------------------------------------------- transport

    /**
     * Moves the fields with the wind (m/s, converted with {@link Params#windScale}) for {@code dtTicks}: flux form for
     * the conserved ones (water), advective form for the intensive ones (anomalies), split x then z, in substeps that
     * keep every Courant number under 0.45. Walls (the poles, edges of flat maps) pass nothing.
     */
    void advect(float[][] conserved, float[][] intensive, float[] ux, float[] uz, int dtTicks) {
        double maxCourant = 0;
        for (int i = 0; i < ux.length; i++) {
            maxCourant = Math.max(maxCourant, Math.abs(ux[i]) * params.windScale * dtTicks / grid.cellX);
            maxCourant = Math.max(maxCourant, Math.abs(uz[i]) * params.windScale * dtTicks / grid.cellZ);
        }
        int substeps = Math.max(1, (int) Math.ceil(maxCourant / 0.45));
        double dt = (double) dtTicks / substeps;
        int nx = grid.nx, nz = grid.nz;
        double[] line = new double[Math.max(nx, nz)], courant = new double[Math.max(nx, nz) + 1], flux = new double[Math.max(nx, nz) + 1];
        for (int s = 0; s < substeps; s++) {
            for (int z = 0; z < nz; z++) {
                faces(ux, z * nx, 1, nx, grid.wrapX, params.windScale * dt / grid.cellX, courant);
                for (float[] f : conserved) sweep(f, z * nx, 1, nx, grid.wrapX, courant, line, flux, false);
                for (float[] f : intensive) sweep(f, z * nx, 1, nx, grid.wrapX, courant, line, flux, true);
            }
            for (int x = 0; x < nx; x++) {
                faces(uz, x, nx, nz, grid.wrapZ, params.windScale * dt / grid.cellZ, courant);
                for (float[] f : conserved) sweep(f, x, nx, nz, grid.wrapZ, courant, line, flux, false);
                for (float[] f : intensive) sweep(f, x, nx, nz, grid.wrapZ, courant, line, flux, true);
            }
        }
    }

    /** Courant numbers at the faces of one line of cells: face k lies before cell k (face len: after the last). */
    private static void faces(float[] u, int start, int stride, int len, boolean wrap, double scale, double[] courant) {
        for (int k = 0; k <= len; k++) {
            if (!wrap && (k == 0 || k == len)) {
                courant[k] = 0;
                continue;
            }
            int a = Math.floorMod(k - 1, len), b = Math.floorMod(k, len);
            courant[k] = 0.5 * (u[start + a * stride] + u[start + b * stride]) * scale;
        }
    }

    /** One direction's update of one line: MUSCL reconstruction with minmod slopes, upwind fluxes. */
    private static void sweep(float[] f, int start, int stride, int len, boolean wrap, double[] courant, double[] line, double[] flux, boolean intensive) {
        for (int k = 0; k < len; k++) line[k] = f[start + k * stride];
        for (int k = 0; k <= len; k++) {
            double c = courant[k];
            if (c == 0) {
                flux[k] = 0;
                continue;
            }
            int donor = c > 0 ? k - 1 : k;
            if (wrap) donor = Math.floorMod(donor, len);
            double slope = slope(line, donor, len, wrap);
            double face = c > 0 ? line[donor] + 0.5 * (1 - c) * slope : line[donor] - 0.5 * (1 + c) * slope;
            flux[k] = c * face;
        }
        if (wrap) flux[len] = flux[0];
        for (int k = 0; k < len; k++) {
            double v = line[k] - (flux[k + 1] - flux[k]);
            if (intensive) v += line[k] * (courant[k + 1] - courant[k]); // advective form: undo the divergence
            f[start + k * stride] = (float) v;
        }
    }

    private static double slope(double[] line, int k, int len, boolean wrap) {
        int a = k - 1, b = k + 1;
        if (wrap) {
            a = Math.floorMod(a, len);
            b = Math.floorMod(b, len);
        } else if (a < 0 || b >= len) return 0;
        double left = line[k] - line[a], right = line[b] - line[k];
        if (left * right <= 0) return 0;
        return Math.abs(left) < Math.abs(right) ? left : right;
    }
}
