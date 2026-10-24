package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.List;

/**
 * Turns the terrain into 16x16x16 sections. This is the unit generation works in: nothing here knows how sections
 * are stored or how tall the world is, so the same code can fill column-stored chunks today and individually loaded
 * cubes later.
 * <p>
 * Each column is described by a {@link ColumnProfile} (rock layers from {@link Geology}, water, and surface feature
 * caps), which is the single source of truth for what it contains; block placement, heightmaps, base-height queries
 * and previews all go through it. Pure Java and thread-safe.
 */
public final class TerrainSections {
    public static final int SIZE = 16;

    /**
     * Kinds of material. A material in a column is a packed int: the kind plus a variant (which rock, soil or sand,
     * see {@link #with}); kinds without variants use {@link #id()}.
     */
    public enum Material {
        AIR(false), WATER(false), ROCK(true), GRAVEL(true), SOIL(true), SAND(true), SNOW(true), ICE(true),
        PACKED_ICE(true), FIRN(true), LOOSE_ROCK(true), BOULDER(true);

        static final int KIND_BITS = 4;
        private static final Material[] VALUES = values();

        private final boolean solid;

        Material(boolean solid) {
            this.solid = solid;
        }

        public boolean solid() {
            return solid;
        }

        /** This kind with variant 0. */
        public int id() {
            return ordinal();
        }

        /** This kind with a variant (rock, soil or sand index; loose rocks and boulders also carry a facing, see SurfaceFeatures). */
        public int with(int variant) {
            return ordinal() | variant << KIND_BITS;
        }

        public static Material kind(int id) {
            return VALUES[id & ((1 << KIND_BITS) - 1)];
        }

        public static int variant(int id) {
            return id >>> KIND_BITS;
        }
    }

    /** Returned by {@link #uniformMaterial} for a section that has to be filled block by block. */
    public static final int MIXED = -1;

    /**
     * The columns under one section's 16x16 footprint (shared by every section stacked at that x/z), with summary
     * values for classifying whole sections quickly.
     *
     * @param highestTop   highest top (ground, water or a loose rock) among on-map columns
     * @param lowestWater  lowest water surface among on-map columns ({@link TectonicTerrain#NO_WATER} if any is dry)
     * @param capBottom    lowest y touched by a surface feature cap (MAX_VALUE if none)
     * @param capTop       highest y touched by a surface feature cap (MIN_VALUE if none)
     */
    public record Footprint(int sectionX, int sectionZ, ColumnProfile[] columns, boolean allOnMap, boolean anyOnMap,
                            int lowestStone, int highestStone, int highestTop, int lowestWater, int capBottom, int capTop) {
        public ColumnProfile column(int localX, int localZ) {
            return columns[localX * SIZE + localZ];
        }
    }

    private final TectonicTerrain terrain;
    private final ClimateModel climate;
    private final Geology geology;
    private final TerrainNoise soilNoise;
    /** How far (blocks) humidity lookups for the ground are displaced, to bend soil boundaries. */
    private static final double HUMIDITY_WARP = 120;
    private final LossyCache<double[]> humidityGrid = new LossyCache<>(1 << 14, (i, unused, j) -> new double[]{cellHumidity(i * 4.0, j * 4.0)});
    private final int seaLevel;
    private final LossyCache<Footprint> footprints = new LossyCache<>(1 << 10, (x, unused, z) -> computeFootprint(x, z));

    public TerrainSections(TectonicTerrain terrain, ClimateModel climate, int seaLevel) {
        this.terrain = terrain;
        this.climate = climate;
        this.seaLevel = seaLevel;
        this.geology = new Geology(terrain, seaLevel);
        this.soilNoise = new TerrainNoise(terrain.seed() ^ 0x3C6EF372FE94F82BL);
    }

    public TectonicTerrain terrain() {
        return terrain;
    }

    public ClimateModel climate() {
        return climate;
    }

    public Geology geology() {
        return geology;
    }

    // ---------------------------------------------------------------- columns

    /** The full profile of one column (terrain, rock, water and surface features). */
    public ColumnProfile column(int x, int z) {
        int[] c = terrain.columnAt(x, z);
        double slope = Math.max(Math.abs(terrain.heightAt(x + 1, z) - terrain.heightAt(x - 1, z)),
                Math.abs(terrain.heightAt(x, z + 1) - terrain.heightAt(x, z - 1))) / 2.0;
        return profile(x, z, c[0], c[1], slope, terrain.shape().contains(x, z), SurfaceFeatures.ALL);
    }

    /** A profile for a column whose height and water are already known (e.g. a preview sample: taken as flat). */
    public ColumnProfile profile(double x, double z, int height, int waterLevel) {
        return profile(x, z, height, waterLevel, 0, true, SurfaceFeatures.ALL);
    }

    private ColumnProfile profile(double x, double z, int height, int waterLevel, double slope, boolean onMap,
                                  List<SurfaceFeatures.Feature> features) {
        ColumnProfile profile = new ColumnProfile(height, waterLevel, onMap, onMap ? geology.column(x, z, height) : null);
        if (onMap && !features.isEmpty()) {
            double temperature = climate.temperature(x, z, profile.topNonAirY());
            SurfaceFeatures.Column column = surfaceColumn(x, z, profile, temperature, slope);
            for (SurfaceFeatures.Feature feature : features) feature.apply(column);
        }
        return profile;
    }

    private SurfaceFeatures.Column surfaceColumn(double x, double z, ColumnProfile profile, double temperature, double slope) {
        Hydrology water = terrain.hydrology();
        double ocean = water != null ? water.oceanWeight(x, z) : isSea(profile) ? 1 : 0;
        return new SurfaceFeatures.Column(profile, (int) Math.floor(x), (int) Math.floor(z), temperature, humidity(x, z),
                slope, isSea(profile), ocean, seaLevel, terrain.verticalScale());
    }

    /** Humidity for the ground: {@link #cellHumidity} on a 4-block grid, interpolated (cheap, and every path agrees). */
    double humidity(double x, double z) {
        double gx = x / 4, gz = z / 4;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
        double fx = gx - i, fz = gz - j;
        double a = humidityGrid.get(i, 0, j)[0], b = humidityGrid.get(i + 1, 0, j)[0];
        double c = humidityGrid.get(i, 0, j + 1)[0], d = humidityGrid.get(i + 1, 0, j + 1)[0];
        return TerrainNoise.lerp(fz, TerrainNoise.lerp(fx, a, b), TerrainNoise.lerp(fx, c, d));
    }

    /**
     * Humidity interpolated between climate cell centres (Catmull-Rom, so contours don't kink at cell edges), looked up
     * at a warped position with a little local variation: soil boundaries that follow humidity wind about instead of
     * tracing straight, angled contours.
     */
    private double cellHumidity(double x, double z) {
        double cell = ClimateModel.CELL_SIZE;
        var p = terrain.shape().surfacePoint(x, z);
        double wx = x + HUMIDITY_WARP * soilNoise.fbm(p, 320, 3, 2), wz = z + HUMIDITY_WARP * soilNoise.fbm(p, 320, 3, 3);
        double gx = wx / cell - 0.5, gz = wz / cell - 0.5;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
        double fx = gx - i, fz = gz - j;
        double[] rows = new double[4];
        for (int b = 0; b < 4; b++) {
            double zc = (j + b - 0.5) * cell;
            rows[b] = catmullRom(fx, climate.humidity((i - 0.5) * cell, zc), climate.humidity((i + 0.5) * cell, zc),
                    climate.humidity((i + 1.5) * cell, zc), climate.humidity((i + 2.5) * cell, zc));
        }
        double local = 0.08 * soilNoise.fbm(p, 120, 3, 1);
        return Math.clamp(catmullRom(fz, rows[0], rows[1], rows[2], rows[3]) + local, 0, 1);
    }

    /** Catmull-Rom spline through four evenly spaced values, at t in 0..1 between the middle two. */
    private static double catmullRom(double t, double p0, double p1, double p2, double p3) {
        return p1 + 0.5 * t * (p2 - p0 + t * (2 * p0 - 5 * p1 + 4 * p2 - p3 + t * (3 * (p1 - p2) + p3 - p0)));
    }

    private boolean isSea(ColumnProfile profile) {
        return profile.waterLevel() == seaLevel - 1 && profile.hasWater();
    }

    // ---------------------------------------------------------------- sections

    public Footprint footprint(int sectionX, int sectionZ) {
        return footprints.get(sectionX, 0, sectionZ);
    }

    private Footprint computeFootprint(int sectionX, int sectionZ) {
        int minX = sectionX * SIZE, minZ = sectionZ * SIZE;
        TectonicTerrain.ChunkColumns raw = terrain.chunkColumns(minX, minZ);
        int n = SIZE * SIZE;

        // summarise the columns first, so only features that can apply here are evaluated per column
        boolean[] onMap = new boolean[n];
        double[] temperature = new double[n];
        double minT = Double.MAX_VALUE, maxT = -Double.MAX_VALUE;
        boolean anyLand = false, anyWater = false, anySea = false, all = true, any = false;
        for (int i = 0; i < n; i++) {
            int x = minX + i / SIZE, z = minZ + i % SIZE;
            onMap[i] = terrain.shape().contains(x, z);
            if (!onMap[i]) {
                all = false;
                continue;
            }
            any = true;
            int h = raw.heights()[i], w = raw.waterLevels()[i];
            boolean water = w > h;
            anyWater |= water;
            anyLand |= !water;
            anySea |= water && w == seaLevel - 1;
            temperature[i] = climate.temperature(x, z, Math.max(h, w));
            minT = Math.min(minT, temperature[i]);
            maxT = Math.max(maxT, temperature[i]);
        }
        List<SurfaceFeatures.Feature> valid = SurfaceFeatures.validFor(new SurfaceFeatures.Summary(minT, maxT, anyLand, anyWater, anySea));

        ColumnProfile[] columns = new ColumnProfile[n];
        int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE, highestTop = Integer.MIN_VALUE, lowestWater = Integer.MAX_VALUE;
        int capBottom = Integer.MAX_VALUE, capTop = Integer.MIN_VALUE;
        int[] ring = raw.ringHeights();
        for (int i = 0; i < n; i++) {
            int lx = i / SIZE, lz = i % SIZE, x = minX + lx, z = minZ + lz;
            int height = raw.heights()[i];
            ColumnProfile profile = new ColumnProfile(height, raw.waterLevels()[i], onMap[i],
                    onMap[i] ? geology.column(x, z, height) : null);
            columns[i] = profile;
            if (!onMap[i]) continue;
            if (!valid.isEmpty()) {
                int c = (lx + 1) * 18 + (lz + 1);
                double slope = Math.max(Math.abs(ring[c + 18] - ring[c - 18]), Math.abs(ring[c + 1] - ring[c - 1])) / 2.0;
                SurfaceFeatures.Column column = surfaceColumn(x, z, profile, temperature[i], slope);
                for (SurfaceFeatures.Feature feature : valid) feature.apply(column);
            }
            lowest = Math.min(lowest, profile.height());
            highest = Math.max(highest, profile.height());
            highestTop = Math.max(highestTop, profile.topNonAirY());
            lowestWater = Math.min(lowestWater, profile.waterLevel());
            capBottom = Math.min(capBottom, profile.capBottom());
            capTop = Math.max(capTop, profile.capTop());
        }
        return new Footprint(sectionX, sectionZ, columns, all, any, lowest, highest, highestTop, lowestWater, capBottom, capTop);
    }

    /**
     * If every block of the section at {@code sectionY} is the same material, that material's packed id (AIR for an
     * empty section); {@link #MIXED} if the section has to be filled block by block.
     */
    public int uniformMaterial(Footprint footprint, int sectionY) {
        int minY = sectionY * SIZE, maxY = minY + SIZE - 1;
        if (!footprint.anyOnMap()) return Material.AIR.id();
        if (footprint.highestTop() < minY) return Material.AIR.id(); // caps never rise above the top; off-map is air too
        if (!footprint.allOnMap()) return MIXED; // part void, part terrain
        if (maxY >= footprint.capBottom() && minY <= footprint.capTop()) return MIXED; // surface features in here
        if (footprint.lowestStone() >= maxY) {
            // solid rock: uniform if one layer fills the whole range in every column
            int rock = footprint.columns()[0].strata().uniformRock(minY, maxY);
            if (rock < 0) return MIXED;
            for (ColumnProfile column : footprint.columns()) {
                if (column.strata().uniformRock(minY, maxY) != rock) return MIXED;
            }
            return Material.ROCK.with(rock);
        }
        if (footprint.highestStone() < minY && footprint.lowestWater() >= maxY) return Material.WATER.id();
        return MIXED;
    }

    /** Packed material at a block of a section, by section-local x/z and world y. */
    public int materialAt(Footprint footprint, int localX, int y, int localZ) {
        return footprint.column(localX, localZ).material(y);
    }
}
