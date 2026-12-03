package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.PriorityQueue;
import java.util.function.DoubleBinaryOperator;

/**
 * Water on a finite map, worked out once per world on a coarse grid and applied per column: which low ground is
 * ocean, where lakes stand and at what level, and where rivers run.
 * <ol>
 *     <li><b>Ocean</b> is only low ground connected to a large body of below-sea-level cells. Smaller or isolated basins
 *     are inland: they can lie below sea level without flooding (land deeper than the ocean).</li>
 *     <li>A <b>priority flood</b> (Barnes, Lehman &amp; Mulla 2014) spreads inland from the ocean in order of height, so
 *     every land cell gets a downhill path to the sea and every depression is filled to its spill height.</li>
 *     <li><b>Lakes</b> fill depressions. In wet climates they rise to the spill height (which can be far above sea level)
 *     and overflow into a river; in dry ones they stay lower and keep their water (endorheic basins, which may sit
 *     below sea level), and their outflow river disappears. Strongly evaporating basins become dry playas.</li>
 *     <li><b>Rivers</b> follow the routed flow: cells with enough (rain-weighted) upstream area become curved reaches,
 *     with separate oxbow pools beside selected gentle cutoffs. Small enclosed ponds use a finer bounded flood.</li>
 *     <li><b>Paleo-lakes</b>: large basins at high latitudes once held a higher, ice-dammed lake. Its bed is left as a
 *     wide flat plain with a steepening old shoreline, and its outburst floods scoured broad shallow channels
 *     downstream (like the Channeled Scablands).</li>
 * </ol>
 * Immutable after construction and thread-safe.
 */
public final class Hydrology {
    /** Target size of a routing cell in blocks (grown for huge maps to bound the grid size). */
    static final double CELL_SIZE = 128;
    static final int MAX_CELLS = 1 << 19;
    /** A connected body of below-sea cells this large (fraction of the map, or at least {@link #OCEAN_MIN_CELLS}) is ocean. */
    static final double OCEAN_MIN_FRACTION = 0.004;
    static final int OCEAN_MIN_CELLS = 48;
    /** A depression must be at least this deep (blocks) to hold a lake. */
    static final double LAKE_MIN_DEPTH = 1.5;
    /** Over this much ocean weight (fraction of nearby ocean cells) past the shoreline, the sea floor shelves up. */
    static final double SHELF_WEIGHT = 0.25;
    /** Shoreline displacement, in grid cells, and the scale of its noise, in grid cells. */
    static final double SHORE_WARP = 0.35, SHORE_WARP_SCALE = 1.5;
    /** Most a levee raises the ground beside a river. */
    static final double MAX_LEVEE = 3;
    /** Basins shallower than this (spill height minus floor) are breached by their river rather than holding a lake. */
    static final double BASIN_MIN_DEPTH = 40;
    /** Humidity range over which a basin goes from dry to filled to its spill height. */
    static final double ARID_HUMIDITY = 0.18, FULL_HUMIDITY = 0.55;
    /** Water a lake cell evaporates in a fully dry climate, in units of one cell's rain. */
    static final double EVAPORATION = 6;
    /** Upstream area (in rain-weighted cells) needed to form a river. */
    static final double RIVER_THRESHOLD = 40;
    static final double MIN_WIDTH = 4, MAX_WIDTH = 40;
    static final double VALLEY_FACTOR = 3, VALLEY_EXTRA = 24, MAX_VALLEY = 150;
    static final double DEPTH = 3;
    /** Maximum sideways bend displacement; courses are traced before any columns are generated. */
    static final double MEANDER = 60;
    // paleo-lakes and outburst floods
    static final int PALEO_MIN_CELLS = 10;
    static final double PALEO_MIN_LATITUDE = 38;
    static final double PALEO_RISE = 18;
    static final int PALEO_MAX_RADIUS = 14;
    static final int FLOOD_LENGTH = 45;
    static final double FLOOD_HALF_WIDTH = 140, FLOOD_DEPTH = 14;
    /** Cells searched around a column for segments (must cover the widest valley plus cell jitter). */
    static final int SEARCH = 4;
    /** Rise of river valley banks per block away from the channel. */
    static final double BANK_SLOPE = 0.7;

    private final WorldShape shape;
    private final int seaLevel;
    private final int width, height;
    private final double cellX, cellZ;
    private final double minX, minZ;
    private final boolean wrapX;
    private final double[] terrain;   // coarse base terrain per cell
    private final double[] surface;   // filled (drainable) surface per cell; lake level for lake cells
    private final int[] downstream;   // next cell downstream, -1 for ocean / outlets
    private final float[] flow;
    private final boolean[] ocean;
    private final double[] lakeLevel; // NaN where no lake stands
    private final double[] lakeFloor; // lowest terrain of the cell's basin (NaN outside basins)
    private final double[] paleoLevel; // NaN outside paleo-lake areas
    private final float[] flood;      // outburst flood strength along channels, 0..1
    private final float[] pointX, pointZ;
    private final TerrainNoise noise;
    private final RiverCourse[] courses, oxbows;
    private final SmallLakeGrid[] smallLakes;
    private final double[] playa;
    private final float[] mouthErodibility;
    private final DoubleBinaryOperator localHeight;
    private final DoubleBinaryOperator humidity;
    private final LossyCache<RiverCourse> refined = new LossyCache<>(1024, this::refine);
    private final LossyCache<RegionalDrainage> tributaries = new LossyCache<>(256, this::catchment);
    /** Headwater streams of cells without a routed river (revision 3+), and each cell's water before them. */
    private final boolean localStreams;
    private final float[] rain;
    // Set-associative: a direct-mapped slot shared by two active tiles would rebuild both on every other lookup.
    private final LossyCache<LocalDrainage> localTiles = new LossyCache<>(1024, (x, unused, z) -> localTile(x, z), 8);
    private final LossyCache<double[]> localSinks = new LossyCache<>(2048, (x, unused, z) -> localSinkLevels(x, z), 8);

    /** A column after hydrology: its (possibly carved) height and water surface ({@code Double.NEGATIVE_INFINITY} if dry). */
    public record Column(double height, double waterLevel) {
    }

    /**
     * @param baseHeight base terrain height at (x, z), used for routing
     * @param humidity   moisture 0..1 at (x, z), deciding how full basins are
     */
    public Hydrology(WorldShape shape, int seaLevel, DoubleBinaryOperator baseHeight, DoubleBinaryOperator humidity, long seed) {
        this(shape, seaLevel, baseHeight, humidity, seed, (x, z) -> 0.5);
    }

    public Hydrology(WorldShape shape, int seaLevel, DoubleBinaryOperator baseHeight, DoubleBinaryOperator humidity,
                     long seed, DoubleBinaryOperator erodibility) {
        this(shape, seaLevel, baseHeight, humidity, seed, erodibility, baseHeight);
    }

    public Hydrology(WorldShape shape, int seaLevel, DoubleBinaryOperator baseHeight, DoubleBinaryOperator humidity,
                     long seed, DoubleBinaryOperator erodibility, DoubleBinaryOperator detailedHeight) {
        this(shape, seaLevel, baseHeight, humidity, seed, erodibility, detailedHeight, false);
    }

    /** @param localStreams whether cells without a routed river get their own headwater streams ({@link LocalDrainage}) */
    public Hydrology(WorldShape shape, int seaLevel, DoubleBinaryOperator baseHeight, DoubleBinaryOperator humidity,
                     long seed, DoubleBinaryOperator erodibility, DoubleBinaryOperator detailedHeight, boolean localStreams) {
        if (!shape.bounded()) throw new IllegalArgumentException("hydrology needs a bounded map");
        this.localStreams = localStreams;
        this.shape = shape;
        this.localHeight = baseHeight;
        this.humidity = humidity;
        this.seaLevel = seaLevel;
        // Bound global startup independently of circumference; local reach windows are refined lazily below.
        double size = Math.max(CELL_SIZE, shape.width() / 256.0);
        while ((shape.width() / size) * (shape.height() / size) > MAX_CELLS) size *= 2;
        this.width = Math.max(2, (int) Math.ceil(shape.width() / size));
        this.height = Math.max(2, (int) Math.ceil(shape.height() / size));
        this.cellX = shape.width() / (double) width;
        this.cellZ = shape.height() / (double) height;
        this.minX = -shape.width() / 2.0;
        this.minZ = -shape.height() / 2.0;
        this.wrapX = shape.projection() != WorldShape.Projection.FLAT; // the sphere wraps east-west
        this.noise = new TerrainNoise(seed);

        int n = width * height;
        pointX = new float[n];
        pointZ = new float[n];
        terrain = new double[n];
        for (int z = 0; z < height; z++) {
            for (int x = 0; x < width; x++) {
                int i = z * width + x;
                long h = noise.hash(x, 0, z, 41);
                pointX[i] = (float) (minX + (x + 0.2 + 0.6 * TerrainNoise.unit(h)) * cellX);
                pointZ[i] = (float) (minZ + (z + 0.2 + 0.6 * TerrainNoise.unit(TerrainNoise.mix(h))) * cellZ);
                terrain[i] = baseHeight.applyAsDouble(pointX[i], pointZ[i]);
            }
        }

        ocean = findOcean();
        surface = new double[n];
        downstream = new int[n];
        int[] order = priorityFlood();

        // rain per cell follows the latitude belts
        rain = new float[n];
        for (int i = 0; i < n; i++) {
            double latitude = Math.abs(shape.latitude(pointX[i], pointZ[i]));
            rain[i] = (float) Math.max(0.15, ClimateModel.latitudeWetness(latitude));
        }
        // flow ignoring lakes, to know how much water reaches each basin
        float[] openFlow = accumulate(order, rain, null, null);

        lakeLevel = new double[n];
        playa = new double[n];
        Arrays.fill(playa, Double.NaN);
        lakeFloor = new double[n];
        Arrays.fill(lakeLevel, Double.NaN);
        Arrays.fill(lakeFloor, Double.NaN);
        int[] basin = new int[n];
        boolean[] endorheic = findLakes(humidity, openFlow, basin);
        // final flow: a basin that doesn't fill up keeps the water flowing into it
        flow = accumulate(order, rain, basin, endorheic);

        paleoLevel = new double[n];
        Arrays.fill(paleoLevel, Double.NaN);
        flood = new float[n];
        findPaleoLakes(basin);
        courses = new RiverCourse[n];
        oxbows = new RiverCourse[n];
        mouthErodibility = new float[n];
        for (int i = 0; i < n; i++) {
            int j = downstream[i];
            if (isRiver(i) && j >= 0 && (ocean[j] || riverSurface(i) < seaLevel + 12))
                mouthErodibility[i] = (float) Math.clamp(erodibility.applyAsDouble(pointX[i], pointZ[i]), 0, 1);
        }
        traceCourses();
        smallLakes = new SmallLakeGrid[n];
        int[] near = new int[8];
        for (int i = 0; i < n; i++) {
            if (ocean[i] || !Double.isNaN(lakeLevel[i])) continue;
            int count = neighbours(i, near);
            boolean minimum = count == 8;
            for (int k = 0; k < count; k++) minimum &= terrain[i] < terrain[near[k]];
            if (minimum) smallLakes[i] = new SmallLakeGrid(minX + i % width * cellX, minZ + i / width * cellZ,
                    cellX, cellZ, detailedHeight, humidity.applyAsDouble(pointX[i], pointZ[i]), (x, z) -> {
                        GridSample g = gridSample(x, z);
                        double[] channel = carveChannels(x, z, shores(g, paleoPlain(g, detailedHeight.applyAsDouble(x, z))));
                        return Math.max(channel[0], channel[1]);
                    });
        }
    }

    // ---------------------------------------------------------------- construction steps

    private float[] accumulate(int[] order, float[] rain, int[] basin, boolean[] endorheic) {
        float[] result = rain.clone();
        for (int k = order.length - 1; k >= 0; k--) {
            int i = order[k];
            if (downstream[i] < 0) continue;
            if (basin != null && basin[i] >= 0 && endorheic[basin[i]]) continue;
            result[downstream[i]] += result[i];
        }
        return result;
    }

    private boolean[] findOcean() {
        int n = width * height;
        boolean[] result = new boolean[n];
        int[] component = new int[n];
        Arrays.fill(component, -1);
        int minSize = Math.max(OCEAN_MIN_CELLS, (int) (n * OCEAN_MIN_FRACTION));
        int[] neighbours = new int[8];
        int largest = -1, largestSize = 0;
        java.util.List<int[]> components = new java.util.ArrayList<>();
        for (int start = 0; start < n; start++) {
            if (component[start] >= 0 || terrain[start] >= seaLevel - 1) continue;
            int id = components.size();
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            java.util.List<Integer> members = new java.util.ArrayList<>();
            queue.add(start);
            component[start] = id;
            while (!queue.isEmpty()) {
                int i = queue.poll();
                members.add(i);
                int count = neighbours(i, neighbours);
                for (int k = 0; k < count; k++) {
                    int j = neighbours[k];
                    if (component[j] < 0 && terrain[j] < seaLevel - 1) {
                        component[j] = id;
                        queue.add(j);
                    }
                }
            }
            components.add(members.stream().mapToInt(Integer::intValue).toArray());
            if (members.size() > largestSize) {
                largestSize = members.size();
                largest = id;
            }
        }
        for (int id = 0; id < components.size(); id++) {
            if (components.get(id).length >= minSize || id == largest) {
                for (int i : components.get(id)) result[i] = true;
            }
        }
        return result;
    }

    /** Fills depressions and routes every cell downhill to the ocean; returns cells in processing order. */
    private int[] priorityFlood() {
        int n = width * height;
        Arrays.fill(downstream, -1);
        boolean[] done = new boolean[n];
        int[] order = new int[n];
        int processed = 0;
        PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        boolean anyOcean = false;
        for (int i = 0; i < n; i++) {
            if (ocean[i]) {
                anyOcean = true;
                surface[i] = seaLevel - 1;
                done[i] = true;
                open.add(new double[]{surface[i], i});
            }
        }
        if (!anyOcean) {
            // a world without ocean drains off the map edges
            for (int i = 0; i < n; i++) {
                int x = i % width, z = i / width;
                if (z == 0 || z == height - 1 || (!wrapX && (x == 0 || x == width - 1))) {
                    surface[i] = terrain[i];
                    done[i] = true;
                    open.add(new double[]{surface[i], i});
                }
            }
        }
        int[] neighbours = new int[8];
        while (!open.isEmpty()) {
            int i = (int) open.poll()[1];
            order[processed++] = i;
            int count = neighbours(i, neighbours);
            for (int k = 0; k < count; k++) {
                int j = neighbours[k];
                if (done[j]) continue;
                done[j] = true;
                // depressions are filled with a tiny gradient so water always has a way out
                surface[j] = Math.max(terrain[j], surface[i] + 1e-3);
                downstream[j] = ocean[j] ? -1 : i;
                open.add(new double[]{surface[j], j});
            }
        }
        return Arrays.copyOf(order, processed);
    }

    /**
     * Groups filled depressions into basins and decides how full each is; returns, per basin, whether it is endorheic
     * (doesn't overflow). {@code basin} receives each cell's basin index (-1 outside basins).
     */
    private boolean[] findLakes(DoubleBinaryOperator humidity, float[] openFlow, int[] basin) {
        int n = width * height;
        Arrays.fill(basin, -1);
        int[] neighbours = new int[8];
        java.util.List<Boolean> endorheic = new java.util.ArrayList<>();
        for (int start = 0; start < n; start++) {
            if (basin[start] >= 0 || ocean[start] || surface[start] - terrain[start] < LAKE_MIN_DEPTH) continue;
            int id = endorheic.size();
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            java.util.List<Integer> members = new java.util.ArrayList<>();
            queue.add(start);
            basin[start] = id;
            double spill = Double.MAX_VALUE, floor = Double.MAX_VALUE, inflow = 0;
            int deepest = start;
            while (!queue.isEmpty()) {
                int i = queue.poll();
                members.add(i);
                spill = Math.min(spill, surface[i]);
                inflow = Math.max(inflow, openFlow[i]); // the basin's exit cell carries everything that reaches it
                if (terrain[i] < floor) {
                    floor = terrain[i];
                    deepest = i;
                }
                int count = neighbours(i, neighbours);
                for (int k = 0; k < count; k++) {
                    int j = neighbours[k];
                    if (basin[j] < 0 && !ocean[j] && surface[j] - terrain[j] >= LAKE_MIN_DEPTH) {
                        basin[j] = id;
                        queue.add(j);
                    }
                }
            }
            // water balance: the lake fills to its spill height and overflows when inflow beats evaporation from its
            // surface; otherwise it settles lower and keeps its water (closed basin)
            double dryness = 1 - Math.clamp((humidity.applyAsDouble(pointX[deepest], pointZ[deepest]) - ARID_HUMIDITY)
                    / (FULL_HUMIDITY - ARID_HUMIDITY), 0, 1);
            double evaporation = members.size() * EVAPORATION * dryness;
            double wetness = evaporation <= 0 ? 1 : Math.min(1, inflow / evaporation);
            double level = floor + (spill - floor) * Math.sqrt(wetness);
            boolean closed = wetness < 1;
            endorheic.add(closed);
            // shallow depressions are breached: their river cuts through the rim instead of filling a lake
            boolean breached = spill - floor < BASIN_MIN_DEPTH;
            if (breached) closed = false;
            endorheic.set(id, closed);
            // Strongly evaporating closed basins leave an exposed playa rather than a permanent shallow lake.
            boolean dryPlaya = !breached && closed && dryness > 0.8 && wetness < 0.25;
            for (int i : members) {
                lakeFloor[i] = floor;
                if (dryPlaya) playa[i] = floor;
                if (!breached && !dryPlaya && wetness > 0.08 && level - floor >= LAKE_MIN_DEPTH) {
                    lakeLevel[i] = level;
                    surface[i] = level;
                }
            }
        }
        boolean[] result = new boolean[endorheic.size()];
        for (int i = 0; i < result.length; i++) result[i] = endorheic.get(i);
        return result;
    }

    /** Paleo-lakes in large high-latitude basins, and the outburst flood channels below them. */
    private void findPaleoLakes(int[] basin) {
        int n = width * height;
        int basins = 0;
        for (int b : basin) basins = Math.max(basins, b + 1);
        int[] size = new int[basins];
        int[] outlet = new int[basins];
        Arrays.fill(outlet, -1);
        double[] spill = new double[basins];
        Arrays.fill(spill, Double.MAX_VALUE);
        for (int i = 0; i < n; i++) {
            if (basin[i] < 0) continue;
            size[basin[i]]++;
            int d = downstream[i];
            // the outlet is the basin cell whose downstream neighbour lies outside the basin
            if (d >= 0 && basin[d] != basin[i]) outlet[basin[i]] = d;
        }
        int[] neighbours = new int[8];
        for (int b = 0; b < basins; b++) {
            if (size[b] < PALEO_MIN_CELLS) continue;
            // pick the basin's lowest cell as its centre
            int centre = -1;
            for (int i = 0; i < n; i++) if (basin[i] == b && (centre < 0 || terrain[i] < terrain[centre])) centre = i;
            if (Math.abs(shape.latitude(pointX[centre], pointZ[centre])) < PALEO_MIN_LATITUDE) continue;
            double level = maxSurface(basin, b) + PALEO_RISE;
            // the paleo-lake spreads over connected low ground up to its level, within a radius
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            queue.add(centre);
            paleoLevel[centre] = level;
            int cx = centre % width, cz = centre / width;
            while (!queue.isEmpty()) {
                int i = queue.poll();
                int count = neighbours(i, neighbours);
                for (int k = 0; k < count; k++) {
                    int j = neighbours[k];
                    if (!Double.isNaN(paleoLevel[j]) || ocean[j] || terrain[j] >= level) continue;
                    int dx = Math.abs(j % width - cx), dz = Math.abs(j / width - cz);
                    if (wrapX) dx = Math.min(dx, width - dx);
                    if (Math.max(dx, dz) > PALEO_MAX_RADIUS) continue;
                    paleoLevel[j] = level;
                    queue.add(j);
                }
            }
            // outburst floods down the outlet path
            int i = outlet[b];
            for (int step = 0; i >= 0 && step < FLOOD_LENGTH && !ocean[i]; step++) {
                flood[i] = Math.max(flood[i], (float) (1 - 0.7 * step / (double) FLOOD_LENGTH));
                i = downstream[i];
            }
        }
    }

    private double maxSurface(int[] basin, int b) {
        double max = -Double.MAX_VALUE;
        for (int i = 0; i < basin.length; i++) if (basin[i] == b) max = Math.max(max, surface[i]);
        return max;
    }

    private int neighbours(int i, int[] out) {
        int x = i % width, z = i / width, count = 0;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0) continue;
                int nz = z + dz;
                if (nz < 0 || nz >= height) continue;
                int nx = x + dx;
                if (nx < 0 || nx >= width) {
                    if (!wrapX) continue;
                    nx = Math.floorMod(nx, width);
                }
                out[count++] = nz * width + nx;
            }
        }
        return count;
    }

    // ---------------------------------------------------------------- per column

    private boolean isRiver(int i) {
        return flow[i] >= RIVER_THRESHOLD && downstream[i] >= 0;
    }

    /** A river's water surface at a cell: its routed (filled) level, kept a little below the ground there. */
    private double riverSurface(int i) {
        if (!Double.isNaN(lakeLevel[i])) return lakeLevel[i];
        return ocean[i] ? seaLevel - 1 : Math.min(surface[i], terrain[i] - 2);
    }

    private void traceCourses() {
        int[] upstream = new int[flow.length];
        Arrays.fill(upstream, -1);
        for (int i = 0; i < flow.length; i++) {
            int j = downstream[i];
            if (isRiver(i) && (upstream[j] < 0 || flow[i] > flow[upstream[j]])) upstream[j] = i;
        }
        for (int i = 0; i < flow.length; i++) {
            if (!isRiver(i)) continue;
            int j = downstream[i];
            double ax = pointX[i], az = pointZ[i], bx = wrapX ? unwrap(pointX[j], ax) : pointX[j], bz = pointZ[j];
            double length = Math.hypot(bx - ax, bz - az);
            double[] a = courseTangent(i, upstream, bx - ax, bz - az);
            double[] b = courseTangent(j, upstream, bx - ax, bz - az);
            double drop = Math.abs(riverSurface(i) - riverSurface(j));
            double gentle = 1 - smooth(drop / Math.max(1, length * 0.12));
            long hash = noise.hash(i % width, 0, i / width, 43);
            double amplitude = Math.min(MEANDER, length * 0.38) * gentle * (0.65 + 0.35 * TerrainNoise.unit(hash));
            // A cutoff has a straighter active reach and a separate abandoned loop on its floodplain.
            boolean cutoff = gentle > 0.85 && length > 50 && TerrainNoise.unit(TerrainNoise.mix(hash)) < 0.12
                    && Double.isNaN(lakeLevel[i]) && Double.isNaN(lakeLevel[j]) && !ocean[j];
            courses[i] = RiverCourse.trace(ax, az, bx, bz, a[0], a[1], b[0], b[1], cutoff ? amplitude * 0.15 : amplitude,
                    TerrainNoise.unit(hash) * 2 * Math.PI);
            if (cutoff) oxbows[i] = RiverCourse.oxbow(ax, az, bx, bz, 12 + channelHalfWidth(i) * 1.5,
                    (hash & 1) == 0 ? -1 : 1, TerrainNoise.unit(TerrainNoise.mix(hash + 1)) * 2 * Math.PI);
        }
    }

    /** Shared coarse outlets bound each lazy local window. Neighbouring windows use exactly the same endpoints. */
    private RiverCourse refine(int reach, int window, int unused) {
        int count = refinementWindows(reach);
        double[] a = courses[reach].point(window / (double) count);
        double[] b = courses[reach].point((window + 1.0) / count);
        double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
        double tx = (b[0] - a[0]) / length, tz = (b[1] - a[1]) / length;
        double mx = (a[0] + b[0]) / 2, mz = (a[1] + b[1]) / 2;
        double left = localHeight.applyAsDouble(mx - tz * 96, mz + tx * 96);
        double right = localHeight.applyAsDouble(mx + tz * 96, mz - tx * 96);
        double bend = Math.clamp((left - right) * 0.4, -48, 48);
        return RiverCourse.trace(a[0], a[1], b[0], b[1], tx, tz, tx, tz, bend, Math.PI / 2);
    }

    private int refinementWindows(int reach) {
        int j = downstream[reach];
        double bx = wrapX ? unwrap(pointX[j], pointX[reach]) : pointX[j];
        return Math.max(1, (int) Math.ceil(Math.hypot(bx - pointX[reach], pointZ[j] - pointZ[reach]) / 1024));
    }

    private RegionalDrainage catchment(int reach, int window, int unused) {
        int count = refinementWindows(reach), j = downstream[reach];
        RiverCourse trunk = count == 1 ? courses[reach] : refined.get(reach, window, 0);
        double[] centre = trunk.point(0.5);
        return RegionalDrainage.build(trunk, TerrainNoise.lerp(window / (double) count, riverSurface(reach), riverSurface(j)),
                TerrainNoise.lerp((window + 1.0) / count, riverSurface(reach), riverSurface(j)), localHeight,
                humidity.applyAsDouble(centre[0], centre[1]), noise.hash(reach, window, 0, 942));
    }

    private Column sideChannels(int reach, double x, double z, double height) {
        RiverCourse.Hit coarse = courses[reach].nearest(x, z, 340);
        if (coarse == null || coarse.distance() > 340) return new Column(height, Double.NEGATIVE_INFINITY);
        int count = refinementWindows(reach), at = Math.min(count - 1, (int) (coarse.t() * count));
        double carved = height, water = Double.NEGATIVE_INFINITY;
        for (int w = Math.max(0, at - 1); w <= Math.min(count - 1, at + 1); w++) {
            Column c = tributaries.get(reach, w, 0).carve(x, z, height);
            carved = Math.min(carved, c.height()); water = Math.max(water, c.waterLevel());
        }
        return new Column(carved, water);
    }

    private RiverCourse.Hit nearestCourse(int i, double x, double z, double reach) {
        RiverCourse.Hit coarse = courses[i].nearest(x, z, reach + 64);
        if (coarse == null || Math.max(cellX, cellZ) <= 1024) return coarse;
        int count = refinementWindows(i), at = Math.min(count - 1, (int) (coarse.t() * count));
        RiverCourse.Hit best = null;
        for (int w = Math.max(0, at - 1); w <= Math.min(count - 1, at + 1); w++) {
            RiverCourse.Hit local = refined.get(i, w, 0).nearest(x, z, reach);
            if (local != null && (best == null || local.distance() < best.distance()))
                best = new RiverCourse.Hit(local.distance(), (w + local.t()) / count);
        }
        return best;
    }

    // ---------------------------------------------------------------- local headwater streams (revision 3+)

    /** Whether a cell gets local streams: land without a routed river, lake, playa or sea. */
    private boolean localEligible(int i) {
        return !ocean[i] && Double.isNaN(lakeLevel[i]) && Double.isNaN(playa[i]) && !isRiver(i) && downstream[i] >= 0;
    }

    private long localSeed(int cx, int cz) {
        return noise.hash(cx, 0, cz, 77);
    }

    /** Water level before local streams at each sub-cell centre of a cell (NaN where dry). */
    private double[] localSinkLevels(int cx, int cz) {
        int n = LocalDrainage.SIDE * LocalDrainage.SIDE;
        double[] levels = new double[n];
        double x0 = minX + cx * cellX, z0 = minZ + cz * cellZ;
        long seed = localSeed(cx, cz);
        for (int i = 0; i < n; i++) {
            double[] p = LocalDrainage.point(seed, i, x0, z0, cellX, cellZ);
            Column c = column(p[0], p[1], localHeight.applyAsDouble(p[0], p[1]), false);
            levels[i] = Double.isInfinite(c.waterLevel()) ? Double.NaN : c.waterLevel();
        }
        return levels;
    }

    private boolean localHasWater(int cx, int cz) {
        for (double level : localSinks.get(cx, 0, cz)) if (!Double.isNaN(level)) return true;
        return false;
    }

    /** A position in the map's own x range (tiles near the seam work in an unwrapped frame). */
    private double canonical(double x) {
        double w = shape.width();
        return x - Math.floor((x - minX) / w) * w;
    }

    /**
     * The shared point where cell {@code i}'s water crosses into its neighbour {@code j}, in {@code i}'s frame: where
     * the line between their routing points crosses the shared edge (kept off the corners), or the shared corner for
     * diagonal neighbours. Both cells compute it from the same two points, so the stream is continuous.
     */
    private double[] outletPoint(int i, int j) {
        int ix = i % width, iz = i / width, jx = j % width, jz = j / width;
        int dx = jx - ix, dz = jz - iz;
        if (wrapX && Math.abs(dx) > 1) dx = -Integer.signum(dx);
        double x0 = minX + ix * cellX, z0 = minZ + iz * cellZ;
        double ax = pointX[i], az = pointZ[i], bx = wrapX ? unwrap(pointX[j], ax) : pointX[j], bz = pointZ[j];
        double ex = x0 + (dx > 0 ? cellX : 0), ez = z0 + (dz > 0 ? cellZ : 0);
        if (dx != 0 && dz != 0) return new double[]{ex, ez};
        if (dx != 0) {
            double t = (ex - ax) / (bx - ax);
            return new double[]{ex, Math.clamp(az + t * (bz - az), z0 + 0.15 * cellZ, z0 + 0.85 * cellZ)};
        }
        double t = (ez - az) / (bz - az);
        return new double[]{Math.clamp(ax + t * (bx - ax), x0 + 0.15 * cellX, x0 + 0.85 * cellX), ez};
    }

    private LocalDrainage localTile(int cx, int cz) {
        int i = cz * width + cx;
        if (!localEligible(i)) return LocalDrainage.NONE;
        double x0 = minX + cx * cellX, z0 = minZ + cz * cellZ, centreX = x0 + cellX / 2;
        int j = downstream[i];
        LocalDrainage.Port outlet;
        if (localEligible(j)) {
            double[] at = outletPoint(i, j);
            outlet = new LocalDrainage.Port(at[0], at[1], portLevel(at[0], at[1]), 0);
        } else {
            // the next cell holds a river, lake or sea: run on to it
            double tx = wrapX ? unwrap(pointX[j], centreX) : pointX[j], tz = pointZ[j], level;
            if (isRiver(j)) {
                RiverCourse.Hit hit = courses[j].nearest(wrapX ? unwrap(centreX, pointX[j]) : centreX, z0 + cellZ / 2, Double.MAX_VALUE);
                double t = hit == null ? 0 : hit.t();
                double[] at = courses[j].point(t);
                tx = wrapX ? unwrap(at[0], centreX) : at[0];
                tz = at[1];
                level = TerrainNoise.lerp(t, riverSurface(j), riverSurface(downstream[j]));
            } else if (!Double.isNaN(lakeLevel[j])) {
                level = lakeLevel[j];
            } else if (ocean[j]) {
                level = seaLevel - 1;
            } else {
                level = portLevel(tx, tz);
            }
            outlet = new LocalDrainage.Port(tx, tz, level, 0);
        }
        java.util.List<LocalDrainage.Port> inflows = new java.util.ArrayList<>();
        int[] near = new int[8];
        int count = neighbours(i, near);
        double cellArea = cellX * cellZ;
        for (int q = 0; q < count; q++) {
            int k = near[q];
            if (downstream[k] != i || !localEligible(k) || localHasWater(k % width, k / width)) continue;
            double[] at = outletPoint(k, i);
            double px = wrapX ? unwrap(at[0], centreX) : at[0];
            inflows.add(new LocalDrainage.Port(px, at[1], portLevel(at[0], at[1]), flow[k] * cellArea));
        }
        boolean wet = humidity.applyAsDouble(pointX[i], pointZ[i]) > 0.22;
        return LocalDrainage.build(x0, z0, cellX, cellZ, (x, z) -> localHeight.applyAsDouble(wrapX ? canonical(x) : x, z),
                localSinks.get(cx, 0, cz), outlet, inflows, rain[i], wet, localSeed(cx, cz));
    }

    /** Level of a stream at a shared outlet: the same for both cells, a little below the ground there. */
    private double portLevel(double x, double z) {
        return localHeight.applyAsDouble(wrapX ? canonical(x) : x, z) - 1.5;
    }

    /** Local streams of the cell around a column and its neighbours (streams run on into the next cell). */
    private Column localChannels(double x, double z, double height) {
        int cx = (int) Math.floor((x - minX) / cellX), cz = (int) Math.floor((z - minZ) / cellZ);
        double carved = height, water = Double.NEGATIVE_INFINITY;
        for (int dz = -1; dz <= 1; dz++) {
            int gz = cz + dz;
            if (gz < 0 || gz >= this.height) continue;
            for (int dx = -1; dx <= 1; dx++) {
                int gx = cx + dx;
                if (gx < 0 || gx >= width) {
                    if (!wrapX) continue;
                    gx = Math.floorMod(gx, width);
                }
                LocalDrainage tile = localTiles.get(gx, 0, gz);
                if (tile == LocalDrainage.NONE) continue;
                double qx = wrapX ? unwrap(x, minX + (gx + 0.5) * cellX) : x;
                Column c = tile.carve(qx, z, height);
                carved = Math.min(carved, c.height());
                water = Math.max(water, c.waterLevel());
            }
        }
        return new Column(carved, water);
    }

    /** Diagnostics: number of stream branches in a cell's local drainage (0 where it has none). */
    public int localStreamBranches(double x, double z) {
        if (!localStreams) return 0;
        int cx = Math.floorMod((int) Math.floor((x - minX) / cellX), width), cz = (int) Math.floor((z - minZ) / cellZ);
        return cz < 0 || cz >= height ? 0 : localTiles.get(cx, 0, cz).branchCount();
    }


    public int routingCells() { return width * height; }
    public double routingCellSize() { return Math.max(cellX, cellZ); }

    private double[] courseTangent(int i, int[] upstream, double fallbackX, double fallbackZ) {
        int a = upstream[i], b = downstream[i];
        double dx = fallbackX, dz = fallbackZ;
        if (b >= 0) {
            double ax = a >= 0 ? (wrapX ? unwrap(pointX[a], pointX[i]) : pointX[a]) : pointX[i];
            double bx = wrapX ? unwrap(pointX[b], pointX[i]) : pointX[b];
            dx = bx - ax;
            dz = pointZ[b] - (a >= 0 ? pointZ[a] : pointZ[i]);
        }
        double length = Math.hypot(dx, dz);
        return length > 0 ? new double[]{dx / length, dz / length} : new double[]{0, 0};
    }

    private double channelHalfWidth(int i) {
        return Math.clamp(MIN_WIDTH + 2.2 * Math.sqrt(flow[i] / RIVER_THRESHOLD), MIN_WIDTH, MAX_WIDTH) / 2;
    }

    /** Applies paleo-lake plains, river and flood carving, and sea/lake/river water to a column. */
    public Column column(double x, double z, double terrainHeight) {
        return column(x, z, terrainHeight, true);
    }

    /**
     * @param withLocalStreams whether to include headwater streams (revision 3+); coarse samplers such as distant
     *                         terrain leave them out, since they are only a few blocks wide
     */
    public Column column(double x, double z, double terrainHeight, boolean withLocalStreams) {
        GridSample g = gridSample(x, z);
        double height = shores(g, paleoPlain(g, terrainHeight));
        double[] carved = carveChannels(x, z, height);
        height = carved[0];
        double water = carved[1];
        if (localStreams && withLocalStreams) {
            Column local = localChannels(x, z, height);
            height = local.height();
            water = Math.max(water, local.waterLevel());
        }

        // sea and lakes: low ground on the water side of their shorelines (the 0.5 contour of the cell weights)
        if (height < seaLevel - 1 && g.oceanWeight >= 0.5) water = Math.max(water, seaLevel - 1);
        if (lakeWet(g) && height < g.lakeLevel) water = Math.max(water, g.lakeLevel);
        double pond = smallLakeLevel(x, z);
        if (!Double.isNaN(pond) && height < pond) water = Math.max(water, pond);
        if (g.playaWeight > 0 && !Double.isNaN(g.playaFloor) && height > g.playaFloor && height < g.playaFloor + 12) {
            height = TerrainNoise.lerp(smooth(g.playaWeight), height, g.playaFloor + 0.15 * (height - g.playaFloor));
        }
        return new Column(height, water > height ? water : Double.NEGATIVE_INFINITY);
    }

    private double smallLakeLevel(double x, double z) {
        int cx = (int) Math.floor((x - minX) / cellX), cz = (int) Math.floor((z - minZ) / cellZ);
        if (cz < 0 || cz >= height || (!wrapX && (cx < 0 || cx >= width))) return Double.NaN;
        int canonical = wrapX ? Math.floorMod(cx, width) : cx;
        SmallLakeGrid lake = smallLakes[cz * width + canonical];
        if (lake == null) return Double.NaN;
        return lake.level(wrapX ? unwrap(x, minX + (canonical + 0.5) * cellX) : x, z);
    }

    /** Surface classification shared by sediment and evaporite features. */
    public enum WaterBody { SEA, LAKE, RIVER, PLAYA, LAND }

    public WaterBody waterBody(double x, double z, boolean wet, double ground) {
        GridSample g = gridSample(x, z);
        if (wet) {
            if (g.oceanWeight >= 0.5) return WaterBody.SEA;
            return lakeWet(g) || !Double.isNaN(smallLakeLevel(x, z)) ? WaterBody.LAKE : WaterBody.RIVER;
        }
        return g.playaWeight >= 0.5 && ground < g.playaFloor + 8 ? WaterBody.PLAYA : WaterBody.LAND;
    }

    /** How much of a column's surroundings is ocean, 0..1 (0.5 on the shoreline). */
    public double oceanWeight(double x, double z) {
        return gridSample(x, z).oceanWeight;
    }

    private static boolean lakeWet(GridSample g) {
        return !Double.isNaN(g.lakeLevel) && g.lakeWeight >= 0.5 && g.surface >= g.lakeLevel - 0.5;
    }

    /**
     * Water edges are decided on the coarse grid, so finer terrain just outside can lie below the water surface,
     * which would leave a wall of water in mid-air. Instead, low ground on the dry side rises smoothly to the water
     * level across the half-cell before the edge: a natural shore.
     */
    private double shores(GridSample g, double h) {
        // both sides of every water edge ramp towards the water level, so there is no step at the edge itself
        if (h < seaLevel - 1 && g.oceanWeight > 0) {
            if (g.oceanWeight >= 0.5) {
                // sea floor shelving up to the shoreline
                if (g.oceanWeight < 0.5 + SHELF_WEIGHT) {
                    h = Math.max(h, TerrainNoise.lerp(smooth((g.oceanWeight - 0.5) / SHELF_WEIGHT), seaLevel - 2, h));
                }
            } else {
                // the dry side rises to a beach just above the sea
                h = TerrainNoise.lerp(smooth(g.oceanWeight / 0.5), h, seaLevel);
            }
        }
        if (!Double.isNaN(g.lakeLevel) && h < g.lakeLevel && g.surface >= g.lakeLevel - 0.5) {
            if (lakeWet(g)) {
                // lake bed shelving up to the shoreline
                if (g.lakeWeight < 0.75) h = Math.max(h, TerrainNoise.lerp(smooth((g.lakeWeight - 0.5) / 0.25), g.lakeLevel - 1, h));
            } else if (g.lakeWeight > 0) {
                // the dry side rises to just above the lake
                h = TerrainNoise.lerp(smooth(g.lakeWeight / 0.5), h, g.lakeLevel + 1);
            }
        }
        return h;
    }

    /**
     * Bilinear lookups over the four cell centres around a column.
     *
     * @param paleoLevel the paleo-lake level, averaged over the paleo-lake cells (NaN if none)
     * @param plainBase  weighted sum of what paleo-lake plains flatten towards in each cell (today's lake level, else
     *                   the basin floor), over {@code plainBaseWeight} of the cells' weight; the rest is the ground
     *                   itself. Weighted rather than picked, so the plain doesn't step along grid lines.
     */
    private record GridSample(double oceanWeight, double lakeLevel, double lakeWeight, double surface,
                              double paleoWeight, double paleoLevel, double plainBase, double plainBaseWeight,
                              double playaWeight, double playaFloor) {
    }

    private GridSample gridSample(double x, double z) {
        // look up from a noise-displaced position, so shorelines don't trace the grid's straight lines
        WorldShape.Vec p = shape.surfacePoint(x, z);
        double cell = Math.min(cellX, cellZ);
        x += SHORE_WARP * cell * noise.fbm(p, SHORE_WARP_SCALE * cell, 3, 46);
        z += SHORE_WARP * cell * noise.fbm(p, SHORE_WARP_SCALE * cell, 3, 47);
        double gx = (x - minX) / cellX - 0.5, gz = (z - minZ) / cellZ - 0.5;
        int x0 = (int) Math.floor(gx), z0 = (int) Math.floor(gz);
        double fx = gx - x0, fz = gz - z0;
        double ocean = 0, surface = 0, paleo = 0, paleoLevel = 0, plainBase = 0, plainBaseWeight = 0, weightSum = 0;
        double lake = Double.NaN;
        double playaWeight = 0, playaFloor = 0;
        for (int dz = 0; dz <= 1; dz++) {
            for (int dx = 0; dx <= 1; dx++) {
                int cx = x0 + dx, cz = Math.clamp(z0 + dz, 0, height - 1);
                cx = wrapX ? Math.floorMod(cx, width) : Math.clamp(cx, 0, width - 1);
                int i = cz * width + cx;
                double w = (dx == 0 ? 1 - fx : fx) * (dz == 0 ? 1 - fz : fz);
                weightSum += w;
                if (this.ocean[i]) ocean += w;
                if (!Double.isNaN(playa[i])) {
                    playaWeight += w;
                    playaFloor += w * playa[i];
                }
                surface += w * this.surface[i];
                if (!Double.isNaN(lakeLevel[i]) && (Double.isNaN(lake) || lakeLevel[i] > lake)) lake = lakeLevel[i];
                if (!Double.isNaN(this.paleoLevel[i])) {
                    paleo += w;
                    paleoLevel += w * this.paleoLevel[i];
                }
                double base = !Double.isNaN(lakeLevel[i]) ? lakeLevel[i] : lakeFloor[i];
                if (!Double.isNaN(base)) {
                    plainBase += w * base;
                    plainBaseWeight += w;
                }
            }
        }
        double lakeWeight = 0;
        if (!Double.isNaN(lake)) {
            // how much of the surroundings belong to this lake (cells at its level)
            for (int dz = 0; dz <= 1; dz++) {
                for (int dx = 0; dx <= 1; dx++) {
                    int cx = x0 + dx, cz = Math.clamp(z0 + dz, 0, height - 1);
                    cx = wrapX ? Math.floorMod(cx, width) : Math.clamp(cx, 0, width - 1);
                    int i = cz * width + cx;
                    double w = (dx == 0 ? 1 - fx : fx) * (dz == 0 ? 1 - fz : fz);
                    if (!Double.isNaN(lakeLevel[i]) && lakeLevel[i] >= lake - 0.5) lakeWeight += w;
                }
            }
            lakeWeight /= weightSum;
        }
        return new GridSample(ocean / weightSum, lake, lakeWeight, surface / weightSum, paleo / weightSum,
                paleo > 0 ? paleoLevel / paleo : Double.NaN, plainBase / weightSum, plainBaseWeight / weightSum,
                playaWeight / weightSum, playaWeight > 0 ? playaFloor / playaWeight : Double.NaN);
    }

    /**
     * Old lake beds: ground below a paleo-lake's level is compressed towards the basin floor (or today's lake), leaving
     * a wide flat plain that steepens towards the old shoreline. Continuous, and never applied to today's water.
     */
    private double paleoPlain(GridSample g, double h) {
        if (g.paleoWeight <= 0 || Double.isNaN(g.paleoLevel) || h >= g.paleoLevel) return h;
        double base = g.plainBase + (1 - g.plainBaseWeight) * h;
        if (h <= base) return h;
        double t = (h - base) / (g.paleoLevel - base);
        double keep = 0.35 + 0.65 * t * t * t;
        double flattened = base + (h - base) * keep;
        double blend = g.paleoWeight * g.paleoWeight * (3 - 2 * g.paleoWeight);
        return TerrainNoise.lerp(blend, h, flattened);
    }

    /** River valleys (with water in the channel) and outburst flood scours; returns {height, riverWater}. */
    private double[] carveChannels(double x, double z, double terrainHeight) {
        WorldShape.Vec p = wrapX ? shape.surfacePoint(x, z) : new WorldShape.Vec(x, 0, z);
        double qx = x, qz = z;
        int cx = (int) Math.floor((qx - minX) / cellX), cz = (int) Math.floor((qz - minZ) / cellZ);
        double carved = terrainHeight;
        double water = Double.NEGATIVE_INFINITY;
        double levee = Double.NEGATIVE_INFINITY;
        boolean inChannel = false;
        for (int dz = -SEARCH; dz <= SEARCH; dz++) {
            int gz = cz + dz;
            if (gz < 0 || gz >= height) continue;
            for (int dx = -SEARCH; dx <= SEARCH; dx++) {
                int gx = cx + dx;
                if (gx < 0 || gx >= width) {
                    if (!wrapX) continue;
                    gx = Math.floorMod(gx, width);
                }
                int i = gz * width + gx;
                boolean river = isRiver(i);
                if (!river && flood[i] <= 0) continue;
                int j = downstream[i];
                if (j < 0) continue;
                double ax = pointX[i], az = pointZ[i], bx = pointX[j], bz = pointZ[j];
                if (wrapX) {
                    ax = unwrap(ax, qx);
                    bx = unwrap(bx, ax);
                }
                double sx = bx - ax, sz = bz - az;
                double lengthSq = sx * sx + sz * sz;
                double t = lengthSq > 0 ? Math.clamp(((qx - ax) * sx + (qz - az) * sz) / lengthSq, 0, 1) : 0;
                double px = ax + t * sx - qx, pz = az + t * sz - qz;
                double distance = Math.sqrt(px * px + pz * pz);
                double level = Math.max(TerrainNoise.lerp(t, surface[i], surface[j]), seaLevel - 1);

                if (river) {
                    // Translate the query to the course's unwrapped coordinate frame at the planet seam.
                    double courseX = wrapX ? unwrap(qx, pointX[i]) : qx;
                    if (!ocean[i] && !ocean[j] && Double.isNaN(lakeLevel[i]) && Double.isNaN(lakeLevel[j])) {
                        Column side = sideChannels(i, courseX, qz, terrainHeight);
                        carved = Math.min(carved, side.height()); water = Math.max(water, side.waterLevel());
                        if (side.waterLevel() > side.height()) inChannel = true;
                    }
                    double reach = MAX_WIDTH + 24 + Math.max(MAX_VALLEY,
                            (terrainHeight - Math.min(riverSurface(i), riverSurface(j))) / 0.22);
                    RiverCourse.Hit hit = nearestCourse(i, courseX, qz, reach);
                    if (hit == null && flood[i] <= 0) continue;
                    if (hit != null) {
                        distance = hit.distance();
                        t = hit.t();
                        double halfWidth = TerrainNoise.lerp(t, channelHalfWidth(i), isRiver(j) ? channelHalfWidth(j) : channelHalfWidth(i));
                        double riverLevel = TerrainNoise.lerp(t, riverSurface(i), riverSurface(j));
                        // Routing samples precede fine erosion. A coarse head must not paint a deep rectangular
                        // water ribbon over a lower, already-eroded valley. Cut a channel below the local ground.
                        riverLevel = Math.min(riverLevel, terrainHeight - 0.5);
                        // Soft low-gradient mouths flare into shallow banks. Resistant outlets keep cutbanks/cliffs.
                        double mouth = mouthErodibility[i] * Math.clamp((seaLevel + 12 - riverLevel) / 12, 0, 1);
                        halfWidth *= 1 + mouth * (0.3 + 0.7 * t);
                        double bankSlope = BANK_SLOPE * (1 - 0.65 * mouth);
                        double reachDepth = terrainHeight - riverLevel;
                        double bank = distance - halfWidth;
                        double shore = TerrainNoise.lerp(mouth, 0.5 + bank * bankSlope,
                                -DEPTH + bank * bankSlope);
                        if (distance < halfWidth + Math.max(0, reachDepth) / bankSlope + 1) {
                            double profile = distance <= halfWidth ? riverLevel - DEPTH
                                    : riverLevel + shore;
                            carved = Math.min(carved, profile);
                            if (profile < riverLevel && riverLevel > water) water = riverLevel;
                        }
                        if (distance <= halfWidth || (mouth > 0 && riverLevel + shore < riverLevel)) {
                            inChannel = true;
                        } else {
                            levee = Math.max(levee, riverLevel + 1 - (distance - halfWidth) - 4 * mouth);
                        }
                    }
                    if (oxbows[i] != null) {
                        RiverCourse.Hit pool = oxbows[i].nearest(courseX, qz, 24);
                        double poolWidth = Math.min(5, channelHalfWidth(i) * 0.7);
                        if (pool != null && pool.distance() < poolWidth + 12) {
                            double poolLevel = (riverSurface(i) + riverSurface(j)) / 2;
                            double bed = pool.distance() <= poolWidth ? poolLevel - 2
                                    : poolLevel + 0.5 + (pool.distance() - poolWidth) * BANK_SLOPE;
                            carved = Math.min(carved, bed);
                            if (pool.distance() <= poolWidth) {
                                water = Math.max(water, poolLevel);
                                inChannel = true;
                            }
                        }
                    }
                }
                double strength = TerrainNoise.lerp(t, flood[i], flood[j]);
                if (strength > 0) {
                    // a broad flat-floored scour with braided bars, a little above the river
                    double halfWidth = FLOOD_HALF_WIDTH * (0.5 + 0.5 * strength);
                    double banks = 70;
                    if (distance < halfWidth + banks) {
                        double braid = noise.fbm(p, 60, 2, 45) * 0.5 + 0.5;
                        double floor = level + 2 + FLOOD_DEPTH * strength * 0.35 * braid;
                        double depth = FLOOD_DEPTH * strength;
                        double profile = distance <= halfWidth ? Math.max(floor, terrainHeight - depth)
                                : TerrainNoise.lerp(smooth((distance - halfWidth) / banks), Math.max(floor, terrainHeight - depth), terrainHeight);
                        carved = Math.min(carved, profile);
                    }
                }
            }
        }
        // levees never fill a channel (this one or a neighbouring river's)
        if (!inChannel && levee > carved) carved += Math.min(levee - carved, MAX_LEVEE);
        return new double[]{carved, water};
    }

    private static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private double unwrap(double value, double reference) {
        double w = shape.width();
        while (value - reference > w / 2) value -= w;
        while (reference - value > w / 2) value += w;
        return value;
    }

    // ---------------------------------------------------------------- diagnostics

    public int riverCells() {
        int count = 0;
        for (int i = 0; i < flow.length; i++) if (isRiver(i)) count++;
        return count;
    }

    public int lakeCells() {
        int count = 0;
        for (double level : lakeLevel) if (!Double.isNaN(level)) count++;
        return count;
    }

    /** Lake cells whose level is above / below sea level, and dry basin cells below sea level. */
    public int[] lakeStats() {
        int above = 0, below = 0, dryBelow = 0;
        for (int i = 0; i < lakeLevel.length; i++) {
            if (!Double.isNaN(lakeLevel[i])) {
                if (lakeLevel[i] > seaLevel - 1) above++;
                else below++;
            } else if (!ocean[i] && terrain[i] < seaLevel - 1) {
                dryBelow++;
            }
        }
        return new int[]{above, below, dryBelow};
    }

    public int paleoCells() {
        int count = 0;
        for (double level : paleoLevel) if (!Double.isNaN(level)) count++;
        return count;
    }

    /** Debug/preview access: traced river chords as {ax, az, bx, bz, flow}. */
    public float[][] segments() {
        int count = riverCells() * RiverCourse.STEPS;
        float[][] out = new float[count][];
        int k = 0;
        for (int i = 0; i < flow.length; i++) {
            if (!isRiver(i)) continue;
            RiverCourse c = courses[i];
            for (int j = 0; j < c.x.length - 1; j++) {
                out[k++] = new float[]{(float) c.x[j], (float) c.z[j], (float) c.x[j + 1], (float) c.z[j + 1], flow[i]};
            }
        }
        return out;
    }
}
