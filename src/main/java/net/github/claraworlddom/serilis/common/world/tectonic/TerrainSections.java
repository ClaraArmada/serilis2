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
        PACKED_ICE(true), FIRN(true), LOOSE_ROCK(true), BOULDER(true),
        /** Molten rock (a fluid): variant {@link net.github.claraworlddom.serilis.common.world.geology.MagmaComposition#variant}. */
        MOLTEN(false),
        /** Crystal mush: hot, mostly crystallised magma; variant = composition ordinal. */
        MUSH(true),
        /** Hydrothermal deposit or vent; variant = {@link net.github.claraworlddom.serilis.common.world.geology.Deposit} ordinal. */
        DEPOSIT(true),
        /**
         * A living thing (revision 9+); variant = {@link net.github.claraworlddom.serilis.common.world.geology.Organism}
         * ordinal shifted left one, with the low bit set when it stands in water.
         */
        LIFE(false);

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
                            int lowestStone, int highestStone, int highestTop, int lowestWater, int capBottom, int capTop,
                            int bodyBottom, int bodyTop) {
        public ColumnProfile column(int localX, int localZ) {
            return columns[localX * SIZE + localZ];
        }
    }

    private final TectonicTerrain terrain;
    private final ClimateModel climate;
    private final Geology geology;
    private final SolubleCaves caves;
    /** Magma bodies, aquifers and hydrothermal features (revision 5+), else null. */
    private final Underground underground;
    private final TerrainNoise soilNoise;
    /** How far (blocks) humidity lookups for the ground are displaced, to bend soil boundaries. */
    private static final double HUMIDITY_WARP = 120;
    private final LossyCache<double[]> humidityGrid = new LossyCache<>(1 << 14, (i, unused, j) -> new double[]{cellHumidity(i * 4.0, j * 4.0)});
    private final int seaLevel;
    private final LossyCache<Footprint> footprints = new LossyCache<>(1 << 10, (x, unused, z) -> computeFootprint(x, z));
    private final LossyCache<LandformContext> landforms = new LossyCache<>(1 << 12, this::computeLandform);
    private final LossyCache<int[]> landformHeights = new LossyCache<>(1 << 13, this::computeLandformHeight);

    public TerrainSections(TectonicTerrain terrain, ClimateModel climate, int seaLevel) {
        this(terrain, climate, seaLevel, 0);
    }

    /** A bounded preview working set; zero retains the ordinary generation cache. */
    public TerrainSections(TectonicTerrain terrain, ClimateModel climate, int seaLevel, int caveCacheRegions) {
        this.terrain = terrain;
        this.climate = climate;
        this.seaLevel = seaLevel;
        this.geology = new Geology(terrain, seaLevel);
        this.caves = caveCacheRegions == 0 ? new SolubleCaves(terrain, climate, seaLevel, geology)
                : new SolubleCaves(terrain, climate, seaLevel, geology, caveCacheRegions);
        this.soilNoise = new TerrainNoise(terrain.seed() ^ 0x3C6EF372FE94F82BL);
        this.underground = terrain.volcanism() != null ? new Underground(terrain, geology, climate, seaLevel) : null;
        if (underground != null) underground.humidityAt = this::humidity;
    }

    /** Finds examples of volcanic and underground features (revision 5+). */
    public FeatureFinder finder() {
        return new FeatureFinder(this);
    }

    Underground underground() {
        return underground;
    }

    /**
     * For the running world: how much of the ground at a column lies inside an organism's generation patches (0 outside
     * them, as {@code Biota} places it), or 1 where this terrain places no life (before revision 9). Crusts spread only
     * inside their patches, so what grows keeps to where generation would put it: the moisture's pattern, not the
     * loaded chunks'.
     */
    public double lifePatch(net.github.claraworlddom.serilis.common.world.geology.Organism organism, double x, double z) {
        return underground == null || underground.biota == null ? 1 : underground.biota.patch(organism, x, z);
    }

    /** Diagnostics: aquifers (revision 5+) with their centre within a box. */
    public List<String> listAquifers(double x0, double z0, double x1, double z1) {
        return underground == null ? List.of() : underground.listAquifers(x0, z0, x1, z1);
    }

    /**
     * A hydrothermal vent as the running world sees it: its throat column, where its heat and water enter the throat
     * ({@code sourceY}), what kind it is and its size (1-3).
     */
    public record VentSite(int x, int z, int sourceY, VentKind kind, int size) {
    }

    /** The hydrothermal vents (revision 5+) whose throat lies in a chunk. Builds the throat columns: cache the result. */
    public List<VentSite> ventSites(int chunkX, int chunkZ) {
        if (underground == null) return List.of();
        List<Volcanism.Vent> vents = new java.util.ArrayList<>();
        terrain.volcanism().vents(chunkX * 16 + 8, chunkZ * 16 + 8, 10, vents);
        List<VentSite> sites = new java.util.ArrayList<>();
        for (Volcanism.Vent v : vents) {
            int x = terrain.shape().canonicalX((int) Math.floor(v.x())), z = (int) Math.floor(v.z());
            if (x >> 4 != chunkX || z >> 4 != chunkZ) continue;
            ColumnProfile p = column(x, z);
            if (p.vent() != null) sites.add(new VentSite(x, z, p.ventSourceY(), p.vent(), p.ventSize()));
        }
        return sites;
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
        boolean onMap = terrain.shape().contains(x, z);
        return profile(x, z, c[0], c[1], onMap, SurfaceFeatures.ALL, onMap ? landform(x, z, false) : null);
    }

    /**
     * A profile for a column whose height and water are already known (preview, probe or distant terrain).
     * Uses coarse landform derivatives; exact block generation goes through {@link #column} or {@link #footprint}.
     */
    public ColumnProfile profile(double x, double z, int height, int waterLevel) {
        return profile(x, z, height, waterLevel, 32);
    }

    public ColumnProfile profile(double x, double z, int height, int waterLevel, double spacing) {
        LandformContext context = landform(x, z, spacing);
        return profile(x, z, height, waterLevel, true, SurfaceFeatures.ALL, context);
    }

    /** Fade derivative detail across near/distant sampling levels rather than switching snow rules at one boundary. */
    public LandformContext landform(double x, double z, double spacing) {
        double t = Math.clamp((spacing - 8) / 24, 0, 1);
        if (t == 0) return landform(x, z, false);
        if (t == 1) return landform(x, z, true);
        t = t * t * (3 - 2 * t);
        return LandformContext.lerp(t, landform(x, z, false), landform(x, z, true));
    }

    /** Smooth local shape on an 8-block grid (32 for distant terrain), shared by every surface feature. */
    public LandformContext landform(double x, double z, boolean coarse) {
        WorldShape shape = terrain.shape();
        double step = shape.periodicCell(coarse ? 32 : 8);
        double gx = x / step, gz = z / step;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz), level = coarse ? 1 : 0;
        LandformContext a = landforms.get(shape.wrapCellX(i, step), level, j);
        LandformContext b = landforms.get(shape.wrapCellX(i + 1, step), level, j);
        LandformContext c = landforms.get(shape.wrapCellX(i, step), level, j + 1);
        LandformContext d = landforms.get(shape.wrapCellX(i + 1, step), level, j + 1);
        return LandformContext.lerp(gz - j, LandformContext.lerp(gx - i, a, b), LandformContext.lerp(gx - i, c, d));
    }

    /**
     * The coarse (32-block) landform at the grid point nearest (x, z), without interpolating between four: a quarter
     * of the cost, for maps whose pixels are far wider than the grid (the world creation preview).
     */
    public LandformContext landformNear(double x, double z) {
        WorldShape shape = terrain.shape();
        double step = shape.periodicCell(32);
        return landforms.get(shape.wrapCellX((int) Math.round(x / step), step), 1, (int) Math.round(z / step));
    }

    private LandformContext computeLandform(int i, int level, int j) {
        double step = terrain.shape().periodicCell(level == 0 ? 8 : 32);
        return LandformContext.sample((x, z) -> landformHeights.get(
                        terrain.shape().wrapCellX((int) Math.round(x / step), step), level, (int) Math.round(z / step))[0],
                i * step, j * step, step);
    }

    private int[] computeLandformHeight(int i, int level, int j) {
        double step = terrain.shape().periodicCell(level == 0 ? 8 : 32);
        return level == 0 ? terrain.columnAt(terrain.shape().canonicalX((int) Math.floor(i * step)), (int) Math.floor(j * step))
                : terrain.lodColumnAt(i * step, j * step);
    }

    /**
     * The surface material of a column for maps, cheaply: rock and the surface rules (soils, sand, snow, ice, scree),
     * without the bodies underground, vents, boulders or living things (a map pixel can't show them), and with the
     * slope and curvature taken from the caller's own heights ({@code heights}, sampled {@code step} apart) rather than
     * from exact columns.
     */
    public int mapSurface(double x, double z, int height, int waterLevel, java.util.function.DoubleBinaryOperator heights, double step) {
        if (!terrain.shape().contains((int) Math.floor(x), (int) Math.floor(z))) return Material.AIR.id();
        return mapSurface(x, z, height, waterLevel, LandformContext.sample(heights, x, z, step));
    }

    /** {@link #mapSurface} with a known landform (the world creation preview passes {@link #landform(double, double, double)}). */
    public int mapSurface(double x, double z, int height, int waterLevel, LandformContext landform) {
        if (!terrain.shape().contains((int) Math.floor(x), (int) Math.floor(z))) return Material.AIR.id();
        Strata rock = geology.column(x, z, height);
        ColumnProfile profile = new ColumnProfile(height, waterLevel, true, rock, null, x, z, null);
        if (terrain.barren()) markBarren(profile, x, z);
        Hydrology water = terrain.hydrology();
        boolean sea = water != null ? water.oceanWeight(x, z) >= 0.5 && profile.hasWater() : isSea(profile);
        SurfaceFeatures.Column column = new SurfaceFeatures.Column(profile, (int) Math.floor(x), (int) Math.floor(z),
                climate.temperature(x, z, profile.topNonAirY()), climate.humidity(x, z), landform.slope(), sea,
                water != null ? beachOcean(x, z, water.oceanWeight(x, z)) : sea ? 1 : 0, seaLevel, terrain.verticalScale(), landform);
        if (terrain.variedLand()) markCover(profile, x, z, landform.slope());
        for (SurfaceFeatures.Feature feature : SurfaceFeatures.ALL) applyFeature(feature, column);
        return profile.surfaceMaterial();
    }

    private ColumnProfile profile(double x, double z, int height, int waterLevel, boolean onMap,
                                  List<SurfaceFeatures.Feature> features, LandformContext context) {
        Strata rock = onMap ? geology.column(x, z, height) : null;
        ColumnProfile profile = new ColumnProfile(height, waterLevel, onMap, rock, caves, x, z,
                onMap && underground != null ? underground.column(x, z, height, rock) : null);
        if (terrain.barren()) markBarren(profile, x, z);
        if (onMap && underground != null) underground.surface(x, z, profile, humidity(x, z));
        if (onMap && !profile.surfaceOpening() && !features.isEmpty()) {
            double temperature = climate.temperature(x, z, profile.topNonAirY());
            SurfaceFeatures.Column column = surfaceColumn(x, z, profile, temperature, context);
            if (terrain.variedLand()) markCover(profile, x, z, context.slope());
            for (SurfaceFeatures.Feature feature : features) applyFeature(feature, column);
        }
        if (onMap && underground != null) underground.afterFeatures(x, z, profile);
        return profile;
    }

    private void applyFeature(SurfaceFeatures.Feature feature, SurfaceFeatures.Column column) {
        if (feature == SurfaceFeatures.WATER_BEDS && column.sea()
                && terrain.coasts().platform(column.x(), column.z(), column.profile().height())) return;
        if (feature == SurfaceFeatures.GROUND && !column.profile().hasWater()
                && terrain.glacialDebris(column.x(), column.z(), column.profile().height()) > 0.5) {
            int gravel = Material.GRAVEL.with(column.surfaceRock().ordinal());
            column.profile().cap(column.profile().height(), gravel, gravel);
            // Earlier snow caps remain on top; moraine till replaces the ordinary soil cap.
            return;
        }
        feature.apply(column);
    }

    /**
     * A barren column. Revision 11+ adds the sand-sheet field: without plants nothing held loose sediment, so before
     * land plants rivers spread as wide sheets of braided sand and gravel and wind sorted the sand into sheets and
     * dunes (the Precambrian's sheet-braided sandstones); lowlands get patches of loose sand between gravel lags.
     */
    private void markBarren(ColumnProfile profile, double x, double z) {
        profile.markBarren();
        if (terrain.planetScaleRelief()) profile.sandSheet(soilNoise.fbm(terrain.shape().surfacePoint(x, z), 180, 3, 9));
    }

    /**
     * Revision 13+: ground decided by landform, for the surface rules: bare rock and boulder aprons on inselbergs,
     * kopjes, mesas and buttes; what the wind leaves in dry, windy country; mud on deltaic coasts.
     */
    private void markCover(ColumnProfile profile, double x, double z, double slope) {
        int height = profile.height();
        if (profile.hasWater()) {
            if (terrain.coasts().mudflat(x, z, height)) profile.cover(ColumnProfile.Cover.MUDFLAT);
            return;
        }
        double[] exposure = new double[1];
        // (rock forms only stand on dry ground above the coastal plain; see TectonicTerrain.sampleParts)
        double form = height > seaLevel + 6 ? terrain.landStyle().forms(x, z, exposure) : 0;
        if (form > 0.5) {
            // weigh it by the rocks here, as the height did (the nearest province's: no blending at this scale)
            LandformRecipe recipe = terrain.recipeAt(x, z);
            double rounded = recipe == LandformRecipe.WORN_SHIELD ? 1 : recipe == LandformRecipe.MIXED ? 0.12 : 0;
            double layered = recipe == LandformRecipe.BEDDED_UPLAND || recipe == LandformRecipe.CLASTIC_BASIN ? 1 : 0;
            form = terrain.landStyle().forms(x, z, rounded, layered, exposure);
        }
        if (form > 2 && exposure[0] > 0.75) profile.cover(ColumnProfile.Cover.BARE_ROCK);
        else if (form > 0.5 && exposure[0] > 0.35) profile.cover(ColumnProfile.Cover.BOULDERS);
        else if (terrain.coasts().mudflat(x, z, height)) profile.cover(ColumnProfile.Cover.MUDFLAT);
        else profile.cover(terrain.aeolian().kind(x, z, height, slope));
    }

    /** The ocean weight beaches see: revision 11+ limits it to a physical width (see {@link CoastalLandforms#beachOcean}). */
    private double beachOcean(double x, double z, double ocean) {
        return terrain.planetScaleRelief() ? terrain.coasts().beachOcean(x, z, ocean) : ocean;
    }

    private SurfaceFeatures.Column surfaceColumn(double x, double z, ColumnProfile profile, double temperature,
                                                LandformContext context) {
        Hydrology water = terrain.hydrology();
        double ocean = water != null ? beachOcean(x, z, water.oceanWeight(x, z)) : isSea(profile) ? 1 : 0;
        Hydrology.WaterBody body = water != null ? water.waterBody(x, z, profile.hasWater(), profile.height())
                : isSea(profile) ? Hydrology.WaterBody.SEA : Hydrology.WaterBody.LAND;
        if (body == Hydrology.WaterBody.RIVER && profile.waterLevel() == seaLevel - 1
                && terrain.coasts().platform(x, z, profile.height())) body = Hydrology.WaterBody.SEA;
        return new SurfaceFeatures.Column(profile, (int) Math.floor(x), (int) Math.floor(z), temperature, humidity(x, z),
                context.slope(), body == Hydrology.WaterBody.SEA, ocean, seaLevel, terrain.verticalScale(), context, body,
                terrain.erosionPosition(x, z));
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
        int capBottom = Integer.MAX_VALUE, capTop = Integer.MIN_VALUE, bodyBottom = Integer.MAX_VALUE, bodyTop = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            int lx = i / SIZE, lz = i % SIZE, x = minX + lx, z = minZ + lz;
            int height = raw.heights()[i];
            Strata rock = onMap[i] ? geology.column(x, z, height) : null;
            ColumnProfile profile = new ColumnProfile(height, raw.waterLevels()[i], onMap[i], rock, caves, x, z,
                    onMap[i] && underground != null ? underground.column(x, z, height, rock) : null);
            columns[i] = profile;
            if (terrain.barren()) markBarren(profile, x, z);
            if (!onMap[i]) continue;
            if (underground != null) underground.surface(x, z, profile, humidity(x, z));
            bodyBottom = Math.min(bodyBottom, profile.bodiesBottom());
            bodyTop = Math.max(bodyTop, profile.bodiesTop());
            if (!profile.surfaceOpening() && !valid.isEmpty()) {
                SurfaceFeatures.Column column = surfaceColumn(x, z, profile, temperature[i], landform(x, z, false));
                for (SurfaceFeatures.Feature feature : valid) applyFeature(feature, column);
            }
            if (underground != null) underground.afterFeatures(x, z, profile);
            lowest = Math.min(lowest, profile.height());
            highest = Math.max(highest, profile.height());
            highestTop = Math.max(highestTop, profile.topNonAirY());
            lowestWater = Math.min(lowestWater, profile.waterLevel());
            capBottom = Math.min(capBottom, profile.capBottom());
            capTop = Math.max(capTop, profile.capTop());
        }
        return new Footprint(sectionX, sectionZ, columns, all, any, lowest, highest, highestTop, lowestWater, capBottom, capTop,
                bodyBottom, bodyTop);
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
        if (maxY >= footprint.bodyBottom() && minY <= footprint.bodyTop()) return MIXED; // magma, aquifers, cenotes
        if (footprint.lowestStone() >= maxY) {
            // solid rock: uniform if one layer fills the whole range in every column
            int rock = footprint.columns()[0].strata().uniformRock(minY, maxY);
            if (rock < 0) return MIXED;
            for (ColumnProfile column : footprint.columns()) {
                if (column.strata().uniformRock(minY, maxY) != rock || column.mayHaveCaves(minY, maxY, rock)) return MIXED;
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
