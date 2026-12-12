package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape.Vec;

/**
 * Two-level Voronoi terrain, generated on the planet surface described by a {@link WorldShape}.
 * <ul>
 *     <li><b>Plates</b> are large, strongly warped Voronoi cells drifting along the surface in some direction. Each
 *     carries a <b>continent</b> over part of its area (oceanic plates none, or a small fragment): a noise field of
 *     its own, pulled towards the plate's centre and leading side, so continents don't follow the plate outline. Where
 *     a continent reaches a plate edge the margin is active (ranges, trenches); elsewhere it ends in a passive shelf
 *     inside the plate.</li>
 *     <li><b>Regions</b> are smaller Voronoi cells. A region belongs to the plate under its centre and has a
 *     {@link RegionType} rolled with odds that depend on the crust there; region elevations are blended smoothly.</li>
 *     <li><b>Plate boundaries</b> add a continuous profile across every plate edge, scaled by how head-on the plates
 *     meet: collision ranges, subduction trenches with coastal ranges or island arcs, rifts, and mid-ocean ridges.</li>
 * </ul>
 * Pure Java and thread-safe: every value is derived from the seed, and the caches are lossy.
 */
public final class TectonicTerrain {
    // plates (continents)
    final double PLATE_SPACING;
    /** Each plate is the union of 1..MAX_PLATE_SITES Voronoi sites, giving lobed, non-convex continents. */
    static final int MAX_PLATE_SITES = 4;
    /** How far (in plate spacings) extra sites scatter from the plate centre. */
    static final double PLATE_SITE_SPREAD = 0.45;
    final double PLATE_WARP, PLATE_WARP_SCALE;
    static final double OCEANIC_PLATE_CHANCE = 0.5;
    /** Chance that an oceanic plate still carries a small continental fragment. */
    static final double MICROCONTINENT_CHANCE = 0.2;
    // microplates: small plates wedged between the large ones
    final double MICROPLATE_SPACING;
    /** Fraction of microplate cells that actually hold a microplate. */
    static final double MICROPLATE_CHANCE = 0.35;
    static final double MICROPLATE_OCEANIC_CHANCE = 0.8;
    /** Microplate distances are multiplied by this, which shrinks their cells relative to the large plates. */
    static final double MICROPLATE_WEIGHT = 1.8;
    /** Microplates only form this close to an edge between large plates, so they sit between plates, not inside them. */
    final double MICROPLATE_EDGE_REACH;

    // continents: each plate's own crust field (see crust)
    final double CONTINENT_SCALE, CONTINENT_WARP, CONTINENT_WARP_SCALE;
    /**
     * Crust scores (see {@link #crust}) over which the crust turns from oceanic to continental: the continental slope
     * and shelf. Below {@code -CRUST_MARGIN} it is ocean floor, above {@code +CRUST_MARGIN} continent.
     */
    static final double CRUST_MARGIN = 0.12;
    /** How far from a non-converging edge with ocean floor a continent starts thinning out. */
    final double PASSIVE_EDGE_REACH;

    // regions
    final double REGION_SPACING, REGION_WARP, REGION_WARP_SCALE;
    /**
     * Extra warp of province contacts (where one region's rocks, and so soils, meet the next): without it they are the
     * region cells' smooth polygon edges, meeting at sharp corners.
     */
    static final double CONTACT_WARP = 70, CONTACT_WARP_SCALE = 190;
    /** Neighbouring regions still contribute until they are this much farther away than the nearest one. */
    final double REGION_BLEND;

    // plate boundaries
    /** Closing speed (relative motion along the boundary normal) below which a boundary does nothing. */
    static final double TRANSFORM_THRESHOLD = 0.3;
    /** Closing speed at which boundary features reach full size. */
    static final double FULL_CONVERGENCE = 1.3;
    /** Boundary profiles are ignored beyond this distance from the edge. */
    final double BOUNDARY_REACH;
    /** Boundary profiles fade to zero over this distance before {@link #BOUNDARY_REACH}. */
    final double BOUNDARY_TAPER;
    /** Width over which the boundary views of neighbouring plates are blended across their shared edge. */
    final double PLATE_VIEW_BLEND;
    /** Along-strike variation of boundary features: lateral wander (blocks) and the noise scale it varies over. */
    final double STRIKE_SCALE;
    static final double STRIKE_SHIFT = 140;
    // ocean floor
    static final double SEAMOUNT_CELL = 1000, SEAMOUNT_CHANCE = 0.3;
    // land character (plains, hills, uplands, plateaus)
    final double CHARACTER_SCALE;
    static final double TERRACE_STEP = 22;
    /** Size of the noise that breaks island arcs into separate islands. */
    final double ISLAND_SCALE;
    /** Oceanic regions whose landiness exceeds this become hotspot island clusters. */
    static final double HOTSPOT_LANDINESS = 0.74;

    /** Wavelength of the player-scale detail added to each column after interpolation, in blocks. */
    static final double DETAIL_SCALE = 7;

    /** Spacing (and half-width of the differences) of the lattice the erosion's flow direction is taken from. */
    static final int FLOW_STEP = 64;

    /** Heights are sampled on this grid and interpolated in between. */
    public static final int SAMPLE_STEP = 4;

    private static final int SALT_MICROPLATE = 12, SALT_PLATE = 1, SALT_PLATE_WARP = 2, SALT_REGION = 4, SALT_REGION_WARP = 5,
            SALT_LANDINESS = 7, SALT_HILLS = 8, SALT_MOUNTAINS = 9, SALT_SEABED = 10, SALT_ISLANDS = 11,
            SALT_STRIKE = 13, SALT_FABRIC = 14, SALT_SEAMOUNT = 15, SALT_CHARACTER = 16, SALT_DETAIL = 17,
            SALT_CRUST = 18, SALT_CONTACT = 19, SALT_STRUCTURE = 20, SALT_REGIONAL = 21;

    // structural relief (revision 3+), in reference-world blocks and elevation units
    /** Spacing of fold-belt anticlines, and of basin-and-range fault blocks. */
    static final double FOLD_WAVELENGTH = 120, RANGE_WAVELENGTH = 300;
    /** Anticline crest height, tilted fault-block crest height, and the depth of the flexural foreland basin. */
    static final double FOLD_HEIGHT = 32, RANGE_HEIGHT = 26, FORELAND_DEPTH = 6;
    /** The crest spine keeps this much mountain relief (0..1) continuous along the main divide of a range. */
    static final double SPINE_FLOOR = 0.5;


    private final long seed;
    private final int seaLevel;
    private final WorldShape shape;
    private final double verticalScale;
    private final double erosionStrength;
    private final WorldScales scales;
    private final int generationRevision;
    private final GlacialLandforms glaciers;
    private final double glaciationStrength;
    private final Geology erosionGeology;
    private final CoastalLandforms coasts;
    private final @org.jspecify.annotations.Nullable Volcanism volcanoes;
    private final @org.jspecify.annotations.Nullable LandStyle landStyle;
    private final ClimateModel climate;
    private final @org.jspecify.annotations.Nullable AeolianLandforms aeolian;
    private final LossyCache<Double> resistance = new LossyCache<>(1 << 12, this::computeResistance);
    private final TerrainNoise noise;
    private final ErosionFilter erosion;
    // Four-block samples are shared by height interpolation and surface masks; eviction only costs recomputation.
    private final LossyCache<double[]> erosionSamples = new LossyCache<>(1 << 14,
            (x, unused, z) -> computeErodedParts(x * (double) SAMPLE_STEP, z * (double) SAMPLE_STEP));
    private volatile @org.jspecify.annotations.Nullable Hydrology hydrology;

    /** Water level of a column without river water (sea water below sea level still applies). */
    public static final int NO_WATER = Integer.MIN_VALUE;

    /** Final columns of a 16x16 area: top stone y and river water surface ({@link #NO_WATER} if none). */
    /**
     * @param ringHeights heights of the chunk's columns and a one-column ring around them, 18x18 indexed
     *                    {@code (x + 1) * 18 + (z + 1)} for local x, z in -1..16 (for slopes at the chunk edge)
     */
    public record ChunkColumns(int[] heights, int[] waterLevels, int[] ringHeights) {
    }
    private final LossyCache<Plate> plateCache = new LossyCache<>(1 << 8, this::computePlate);
    private final LossyCache<Plate> microplateCache = new LossyCache<>(1 << 10, this::computeMicroplate);
    private final LossyCache<Region> regionCache = new LossyCache<>(1 << 13, this::computeRegion);
    private final LossyCache<double[]> flowCache = new LossyCache<>(1 << 12, (i, unused, j) -> computeFlow(i, j));
    /** Structural elevation in blocks on an 8-block lattice, for the rock layers that fold with it (revision 3+). */
    private final LossyCache<Double> structureGrid = new LossyCache<>(1 << 12, (i, unused, j) -> computeStructure(i, j));
    static final int STRUCTURE_STEP = 8;

    /**
     * @param verticalScale multiplies large-scale relief (ocean depth, continents, mountains); local roughness grows
     *                      with its square root so tall worlds get bigger landforms rather than just noisier ones
     */
    public TectonicTerrain(long seed, int seaLevel, WorldShape shape, double verticalScale) {
        this(seed, seaLevel, shape, verticalScale, 1);
    }

    /** @param erosionStrength multiplies the erosion filter's gully depth (0 turns it off) */
    public TectonicTerrain(long seed, int seaLevel, WorldShape shape, double verticalScale, double erosionStrength) {
        this(seed, seaLevel, shape, verticalScale, erosionStrength, 1);
    }

    /** Glaciation strength is separable for fixed before/after generation diagnostics. */
    public TectonicTerrain(long seed, int seaLevel, WorldShape shape, double verticalScale, double erosionStrength,
                           double glaciationStrength) {
        this(seed, seaLevel, shape, verticalScale, erosionStrength, glaciationStrength, 1);
    }

    public TectonicTerrain(long seed, int seaLevel, WorldShape shape, double verticalScale, double erosionStrength,
                           double glaciationStrength, int generationRevision) {
        this(seed, seaLevel, shape, verticalScale, erosionStrength, glaciationStrength, generationRevision, false);
    }

    /**
     * @param barren a barren world: Earth before the first animals. No plants, animals or fungi have ever lived, so
     *               nothing they make forms (soil, coal, shell and reef limestone, chalk, siliceous ooze); life is
     *               microbes and simple marine algae. See {@link #barren()}.
     */
    public TectonicTerrain(long seed, int seaLevel, WorldShape shape, double verticalScale, double erosionStrength,
                           double glaciationStrength, int generationRevision, boolean barren) {
        this(seed, seaLevel, shape, verticalScale, erosionStrength, glaciationStrength, generationRevision, Period.fromBiosphere(barren));
    }

    /** @param period the world's geological period (see {@link Period}); the Cenozoic is the modern world */
    public TectonicTerrain(long seed, int seaLevel, WorldShape shape, double verticalScale, double erosionStrength,
                           double glaciationStrength, int generationRevision, Period period) {
        this.period = period;
        this.barren = period.barren();
        if (generationRevision < 0 || generationRevision > LATEST_REVISION) throw new IllegalArgumentException("unsupported generator revision");
        this.generationRevision = generationRevision;
        this.erosionStrength = erosionStrength;
        this.seed = seed;
        this.seaLevel = seaLevel;
        this.shape = shape;
        this.scales = WorldScales.forShape(shape, generationRevision >= 1);
        PLATE_SPACING = scales.planet(6000);
        PLATE_WARP = scales.planet(1100);
        PLATE_WARP_SCALE = scales.planet(2800);
        MICROPLATE_SPACING = scales.planet(2600);
        MICROPLATE_EDGE_REACH = scales.planet(900);
        CONTINENT_SCALE = scales.planet(3400);
        CONTINENT_WARP = scales.planet(1400);
        CONTINENT_WARP_SCALE = scales.planet(2600);
        PASSIVE_EDGE_REACH = scales.planet(1000);
        REGION_SPACING = scales.province(448);
        REGION_WARP = scales.province(100);
        REGION_WARP_SCALE = scales.province(350);
        REGION_BLEND = scales.province(220);
        BOUNDARY_REACH = scales.planet(1500);
        BOUNDARY_TAPER = scales.planet(500);
        PLATE_VIEW_BLEND = scales.planet(300);
        STRIKE_SCALE = scales.planet(1500);
        CHARACTER_SCALE = scales.planet(3200);
        ISLAND_SCALE = scales.planet(240);
        this.verticalScale = verticalScale;
        this.noise = new TerrainNoise(seed);
        this.erosion = new ErosionFilter(seed, shape);
        this.glaciationStrength = Math.clamp(glaciationStrength, 0, 1);
        this.glaciers = new GlacialLandforms(this, seaLevel, (x, z) -> sampleParts(x, z).height());
        this.erosionGeology = new Geology(this, seaLevel);
        this.coasts = new CoastalLandforms(this, erosionGeology, seaLevel);
        this.volcanoes = hasVolcanism() ? new Volcanism(this, seaLevel) : null;
        this.landStyle = variedLand() ? new LandStyle(this) : null;
        // one climate per terrain: every ClimateModel made for it later shares its (pure) caches
        this.climate = new ClimateModel(this, seaLevel);
        this.aeolian = variedLand() ? new AeolianLandforms(this, climate, seaLevel) : null;
    }

    public long seed() {
        return seed;
    }

    public WorldShape shape() {
        return shape;
    }

    public double verticalScale() {
        return verticalScale;
    }

    public WorldScales scales() { return scales; }
    public int generationRevision() { return generationRevision; }

    /** Newest generator revision: 15 is the normal Terran world, 16 the deeper preset (see {@link #deepBasement}). */
    public static final int LATEST_REVISION = 16;
    private final boolean barren;
    private final Period period;

    /**
     * Revisions 3 and 4 shape mountain belts by their structure: a continuous crest spine, foreland fold-and-thrust
     * belts with plunging anticlines, flexural foreland basins and fault-block ranges in continental rifts.
     */
    public boolean structuralRelief() { return generationRevision >= 3; }

    /** Even revisions from 2 (the deeper preset) add folded lower-basement domains below the normal Terran floor. */
    public boolean deepBasement() {
        return generationRevision == 2 || generationRevision == 4 || generationRevision == 6 || generationRevision == 8 || generationRevision == 10
                || generationRevision == 12 || generationRevision == 14 || generationRevision == 16;
    }

    /**
     * Revisions 13 and 14 (4 December 2026) vary the land by region ({@link LandStyle}): coasts by tectonic setting,
     * sediment supply, wave energy and drowning (smooth strands, archipelagos, cliffed, barrier-lagoon and deltaic
     * coasts); smooth worn plains against rough dissected country; inselbergs, kopjes, mesas and buttes where bare
     * rock stands out; and wind-shaped ground in dry, windy places ({@link AeolianLandforms}: dunes by wind regime,
     * yardangs, sand sheets, desert pavement, wind-stripped rock and loess).
     */
    public boolean variedLand() { return generationRevision >= 13; }

    /** The terrain's own climate (its caches are shared with every {@link ClimateModel} made for this terrain). */
    ClimateModel sharedClimate(int seaLevel) {
        ClimateModel shared = climate;
        return shared != null && seaLevel == this.seaLevel ? shared : null;
    }

    LandStyle landStyle() { return landStyle; }

    /** Coast style weights at a point (revision 13+; see {@link LandStyle#coastWeights}), the same sampleParts uses. */
    double[] coastStyleAt(double x, double z) {
        Vec p = shape.surfacePoint(x, z);
        double[] regions = blendedRegions(surfaceWarp(p, REGION_WARP_SCALE, REGION_WARP, 3, SALT_REGION_WARP));
        BoundaryEffect boundary = boundaries(plates(p), p);
        return landStyle.coastWeights(p, shape.latitude(x, z), boundary.mountain(),
                regions[4 + LandformRecipe.WORN_SHIELD.ordinal()], regions[4 + LandformRecipe.CLASTIC_BASIN.ordinal()]);
    }

    AeolianLandforms aeolian() { return aeolian; }

    /**
     * Diagnostics for revision 13+ (null before): the coast style weights (strand, archipelago, cliffed, barrier,
     * deltaic), then the smooth and rough texture weights, the rock-form height, and the wind's activity, sand supply
     * and directionality.
     */
    public double @org.jspecify.annotations.Nullable [] landStyleProbe(double x, double z) {
        if (landStyle == null) return null;
        Vec p = shape.surfacePoint(x, z);
        double[] regions = blendedRegions(surfaceWarp(p, REGION_WARP_SCALE, REGION_WARP, 3, SALT_REGION_WARP));
        BoundaryEffect boundary = boundaries(plates(p), p);
        double shield = regions[4 + LandformRecipe.WORN_SHIELD.ordinal()], clastic = regions[4 + LandformRecipe.CLASTIC_BASIN.ordinal()];
        double[] coast = landStyle.coastWeights(p, shape.latitude(x, z), boundary.mountain(), shield, clastic);
        double texture = landStyle.texture(p, boundary.mountain(), shield, clastic);
        AeolianLandforms.Field wind = aeolian.field(x, z);
        double[] out = java.util.Arrays.copyOf(coast, coast.length + 6);
        out[coast.length] = LandStyle.smoothWeight(texture);
        out[coast.length + 1] = LandStyle.roughWeight(texture);
        out[coast.length + 2] = landStyle.forms(x, z, null);
        out[coast.length + 3] = wind.activity();
        out[coast.length + 4] = wind.supply();
        out[coast.length + 5] = wind.directionality();
        return out;
    }

    /**
     * Revisions 11 and 12 fix relief that broke on large (Earth-sized) planets: hills are mixed from fixed-wavelength
     * noises ({@link #blendedHills}) instead of one noise at a blended wavelength, which stretched them into parallel
     * streaks; regional relief fills the scales between local hills and provinces ({@link #regionalRelief}); hills
     * flatten near sea level; the abyssal-hill fabric works on spheres, stays on the deep ocean floor and widens with
     * the mountain scale; and beaches are limited to a physical width (see {@code CoastalLandforms.beachOcean}).
     */
    public boolean planetScaleRelief() { return generationRevision >= 11; }

    /**
     * Revisions 9 and 10 add life to the shores, seas and wet ground: sea lettuce, kelp, red seaweed, seagrass, sea
     * sponges, moss (on damp ground and in cold fresh water), floating sargassum, blooms and red tides, and microbial
     * crusts (see {@code Biota}).
     */
    public boolean hasLife() { return generationRevision >= 9; }

    /**
     * The first revision whose stromatolite reefs follow the period ({@link Period#stromatoliteReefs}: widespread in
     * the Tonian, patchy on carbonate platforms in the Early Ediacaran, rare relicts in the Cenozoic) and whose living
     * heads grow only in standing water, never on the swash of sand flats (see {@code SurfaceGeology.periodReefs}).
     * 4 December 2026, before it shipped: meant to join the next revision pair (13 Terran, 14 deep), whichever
     * number that ends up as.
     */
    public static final int REV_STROMATOLITE_RANGE = 13;

    /** Stromatolite reefs by period, and living heads only in standing water (from {@link #REV_STROMATOLITE_RANGE}). */
    public boolean periodStromatolites() { return generationRevision >= REV_STROMATOLITE_RANGE; }

    /**
     * Whether generation places the static macroalgae, seagrass and sponge blocks (sea lettuce, kelp, red seaweed,
     * seagrass, sargassum, sea sponges): revisions 9 and 10 only. From revision 11 (3 December 2026, before it shipped)
     * these are evolving organisms that arise in the world instead (see {@code Lineage}); the mats (crusts, moss) and
     * the blooms stay. Older revisions generate exactly as before.
     */
    public boolean staticMacroLife() { return generationRevision >= 9 && generationRevision <= 10; }

    /**
     * Revisions 13 and 14 (4 December 2026): microbial crusts on dry land follow moisture. How much ground they cover
     * rises smoothly with the climate's humidity (interpolated between its cells, {@link ClimateModel#smoothHumidity}),
     * from none in hyperarid country through scattered patches in deserts to near-continuous crust in semi-arid
     * country, in irregular patches at two scales (see {@code Biota}). Before, crust was all-or-nothing per climate
     * cell, so its edges ran along the 128-block cell grid.
     */
    public boolean moistureCrusts() { return generationRevision >= 13; }

    /** The world's sea level (the sea's water surface is a block below it). */
    public int seaLevel() { return seaLevel; }

    /** A barren world (the generator's {@code biosphere} setting): only microbes and simple marine algae. */
    public boolean barren() { return barren; }

    /** The world's geological period (the generator's {@code period} setting). */
    public Period period() { return period; }

    public double erosionStrength() { return erosionStrength; }

    /**
     * Revisions 7 and 8 add surface and mineral geology: large boulders (glacial erratics, granite tors with stacked
     * and balancing boulders), ore-bearing rocks (kimberlite pipes, pegmatite dikes, skarn, massive sulfide lenses)
     * with gossans and float rocks over them, polymetallic nodule fields, and stromatolites (living ones in hypersaline
     * lagoons and saline crater lakes, ancient ones inside old carbonate platforms).
     */
    public boolean hasSurfaceGeology() { return generationRevision >= 7; }

    /**
     * Revisions 5 and 6 add volcanoes, the magma beneath them, aquifers and hydrothermal features
     * ({@link Volcanism}, {@link Underground}).
     */
    public boolean hasVolcanism() { return generationRevision >= 5; }

    /** Volcanoes and their plumbing, or null before revision 5. */
    Volcanism volcanism() { return volcanoes; }

    CoastalLandforms coasts() { return coasts; }

    public double glacialDebris(double x, double z, double height) {
        return glaciationStrength == 0 ? 0 : glaciers.sample(x, z, height).debris() * glaciationStrength;
    }

    private double computeResistance(int x, int unused, int z) {
        double px = x * shape.periodicCell(32), pz = z * 32.0;
        int top = (int) Math.floor(sampleParts(px, pz).height());
        return net.github.claraworlddom.serilis.common.world.geology.RockType.byIndex(
                erosionGeology.column(px, pz, top).rockAt(top)).erosionResistance();
    }

    private double resistance(double x, double z) {
        double step = shape.periodicCell(32), gx = x / step, gz = z / 32;
        int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
        return bilerp(gx - ix, gz - iz, resistance.get(shape.wrapCellX(ix, step), 0, iz),
                resistance.get(shape.wrapCellX(ix + 1, step), 0, iz),
                resistance.get(shape.wrapCellX(ix, step), 0, iz + 1),
                resistance.get(shape.wrapCellX(ix + 1, step), 0, iz + 1));
    }

    public enum RegionType {
        DEEP_SEA, SHALLOW, CONTINENTAL
    }

    /**
     * @param pos    plate centre (also its first site)
     * @param sites  Voronoi sites that make up the plate
     * @param motion drift direction and speed, tangent to the surface
     * @param id     hash identifying the plate, for per-boundary randomness
     * @param weight distances to this plate's sites are multiplied by this (above 1 = smaller territory)
     * @param continent roughly the fraction of the plate its continent covers (0 for none)
     * @param lead      how strongly the continent is pulled towards the plate's leading side (negative: trailing)
     */
    public record Plate(int cellX, int cellY, int cellZ, Vec pos, Vec[] sites, boolean oceanic, Vec motion, double density, long id,
                        double weight, double continent, double lead, Vec continentAxis, double elongation) {
    }

    /** The plate under a point, the plate across its nearest edge, and the distance to that edge. */
    public record PlateHit(Plate nearest, Plate across, double edgeDistance) {
    }

    /**
     * @param elevation height relative to sea level before boundary profiles and detail noise
     * @param hotspot   1 for a volcanic hotspot: a seamount field that breaks the surface as a cluster of islands
     */
    public record Region(int cellX, int cellY, int cellZ, Vec pos, RegionType type, double elevation, double hotspot, Plate plate) {
    }

    // ---------------------------------------------------------------- plates

    Plate plate(int cx, int cy, int cz) {
        return plateCache.get(cx, cy, cz);
    }

    private Plate computePlate(int cx, int cy, int cz) {
        // sites sit on the surface, so every cell edge crosses it at right angles.
        // the centre stays near the middle of its cell so scattered sites stay within reach of the 3x3x3 search
        Vec pos = shape.project(new Vec(
                (cx + 0.25 + 0.5 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_PLATE))) * PLATE_SPACING,
                (cy + 0.25 + 0.5 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_PLATE + 100))) * PLATE_SPACING,
                (cz + 0.25 + 0.5 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_PLATE + 200))) * PLATE_SPACING));
        Vec up = shape.up(pos);
        Vec[] sites = new Vec[1 + (int) Long.remainderUnsigned(noise.hash(cx, cy, cz, SALT_PLATE + 900), MAX_PLATE_SITES)];
        sites[0] = pos;
        for (int i = 1; i < sites.length; i++) {
            Vec offset = tangent(randomDirection(cx, cy, cz, SALT_PLATE + 1000 + i * 10), up);
            double distance = (0.25 + 0.75 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_PLATE + 1005 + i * 10))) * PLATE_SITE_SPREAD * PLATE_SPACING;
            sites[i] = shape.project(pos.add(offset.scale(distance)));
        }
        boolean oceanic = TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_PLATE + 300)) < OCEANIC_PLATE_CHANCE;
        Vec direction = tangent(randomDirection(cx, cy, cz, SALT_PLATE + 400), up);
        double speed = 0.5 + 0.5 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_PLATE + 700));
        double density = TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_PLATE + 800));
        // continents mostly ride towards the leading edge (overriding ocean floor there), with a passive trailing margin
        double roll = TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_PLATE + 1600));
        double continent = !oceanic ? 0.3 + 0.5 * roll : roll < MICROCONTINENT_CHANCE ? 0.08 : 0;
        double lead = -0.2 + 0.8 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_PLATE + 1700));
        return new Plate(cx, cy, cz, pos, sites, oceanic, direction.scale(speed), density, noise.hash(cx, cy, cz, SALT_PLATE + 1500), 1,
                continent, lead, tangent(randomDirection(cx, cy, cz, SALT_CRUST + 1700), up),
                1.15 + 0.65 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_CRUST + 1701)));
    }

    /** The microplate in a microplate cell, or null if that cell has none. */
    Plate microplate(int cx, int cy, int cz) {
        return microplateCache.get(cx, cy, cz);
    }

    private Plate computeMicroplate(int cx, int cy, int cz) {
        if (TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_MICROPLATE)) >= MICROPLATE_CHANCE) return null;
        Vec pos = shape.project(new Vec(
                (cx + 0.2 + 0.6 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_MICROPLATE + 100))) * MICROPLATE_SPACING,
                (cy + 0.2 + 0.6 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_MICROPLATE + 200))) * MICROPLATE_SPACING,
                (cz + 0.2 + 0.6 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_MICROPLATE + 300))) * MICROPLATE_SPACING));
        if (largePlates(pos).hit().edgeDistance() > MICROPLATE_EDGE_REACH) return null;
        boolean oceanic = TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_MICROPLATE + 400)) < MICROPLATE_OCEANIC_CHANCE;
        Vec up = shape.up(pos);
        // a second site keeps it from being a plain oval
        Vec second = shape.project(pos.add(tangent(randomDirection(cx, cy, cz, SALT_MICROPLATE + 900), up)
                .scale((0.15 + 0.2 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_MICROPLATE + 950))) * MICROPLATE_SPACING)));
        Vec direction = tangent(randomDirection(cx, cy, cz, SALT_MICROPLATE + 500), up);
        double speed = 0.5 + 0.7 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_MICROPLATE + 600));
        double density = TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_MICROPLATE + 700));
        return new Plate(cx, cy, cz, pos, new Vec[]{pos, second}, oceanic, direction.scale(speed), density,
                noise.hash(cx, cy, cz, SALT_MICROPLATE + 800), MICROPLATE_WEIGHT, oceanic ? 0 : 0.7, 0,
                direction, 1.25);
    }

    private Vec randomDirection(int cx, int cy, int cz, int salt) {
        return new Vec(
                TerrainNoise.unit(noise.hash(cx, cy, cz, salt)) - 0.5,
                TerrainNoise.unit(noise.hash(cx, cy, cz, salt + 1)) - 0.5,
                TerrainNoise.unit(noise.hash(cx, cy, cz, salt + 2)) - 0.5);
    }

    /** The unit vector of {@code v} flattened onto the surface plane with normal {@code up}. */
    private static Vec tangent(Vec v, Vec up) {
        return v.sub(up.scale(v.dot(up))).normalize();
    }

    /**
     * Continental-crust score of {@code plate}'s crust at {@code p}: above 0 continental, below 0 oceanic, with the
     * continental margin within {@link #CRUST_MARGIN} of 0. Each plate has its own field (defined everywhere, but only
     * meaningful on and near the plate): warped noise, raised towards the plate's centre and its leading side.
     */
    double crust(Plate plate, Vec p) {
        if (plate.continent() <= 0) return -1;
        // the plate's own copy of the field: the same noise, far away
        long id = plate.id();
        Vec axis = plate.continentAxis();
        Vec local = p.sub(plate.pos());
        Vec stretched = p.add(axis.scale(local.dot(axis) * (1 / plate.elongation() - 1)));
        Vec q = stretched.add(new Vec((id & 0xFFFF) * 3.1, (id >>> 16 & 0xFFFF) * 3.1, (id >>> 32 & 0xFFFF) * 3.1)
                .scale(scales.planetFactor()));
        q = noise.warp(q, CONTINENT_WARP_SCALE, CONTINENT_WARP, 3, SALT_CRUST);
        double shape = noise.fbm(q, CONTINENT_SCALE, 5, SALT_CRUST + 50);
        double nearest = Double.MAX_VALUE;
        for (Vec site : plate.sites()) {
            Vec delta = p.sub(site);
            double along = delta.dot(axis);
            // Equal-area ellipse: stretch the long axis and narrow its perpendicular by reciprocal factors.
            nearest = Math.min(nearest, along * along / plate.elongation()
                    + Math.max(0, delta.dot(delta) - along * along) * plate.elongation());
        }
        double centre = Math.sqrt(nearest) / PLATE_SPACING;
        double speed = plate.motion().length();
        double ahead = speed > 0 ? p.sub(plate.pos()).dot(plate.motion()) / speed / PLATE_SPACING : 0;
        return 1.4 * shape + plate.lead() * ahead - 1.6 * Math.max(0, centre - 0.2) + 1.1 * (plate.continent() - 0.25);
    }

    /** Sample the continuous crust field across plate borders; regional cells no longer dictate every coast bend. */
    private double coastalCrust(PlateNeighbourhood hood, Vec p) {
        double total = 0, weights = 0;
        for (int n = 0; n < hood.plates().length; n++) {
            double w = 1 - smoothstep(hood.edgeDistance()[n] / scales.planet(600));
            if (w <= 0) continue;
            total += w * hood.crust(n, p);
            weights += w;
        }
        return total / weights;
    }

    /** 0..1 continental weight of a crust score: 0 on ocean floor, 1 on a continent, smooth across the margin. */
    static double continental(double crust) {
        return smoothstep((crust + CRUST_MARGIN) / (2 * CRUST_MARGIN));
    }

    /** All plates around a point, with distances to the nearest one's cell edges. */
    /** @param siteDistance weighted distance to each plate's closest site */
    /** @param crustCache each plate's crust score at the point, worked out when first asked for (NaN until then) */
    private record PlateNeighbourhood(TectonicTerrain terrain, Plate[] plates, int nearest, double[] edgeDistance, double[] siteDistance,
                                      double[] crustCache) {
        int across() {
            int across = -1;
            for (int n = 0; n < plates.length; n++) {
                if (n != nearest && (across < 0 || edgeDistance[n] < edgeDistance[across])) across = n;
            }
            return across;
        }

        PlateHit hit() {
            int across = across();
            return new PlateHit(plates[nearest], plates[across], edgeDistance[across]);
        }

        /** Plate {@code n}'s crust score at {@code p}, the point this neighbourhood was found for. */
        double crust(int n, Vec p) {
            double c = crustCache[n];
            if (Double.isNaN(c)) crustCache[n] = c = terrain.crust(plates[n], p);
            return c;
        }
    }

    private PlateNeighbourhood plates(Vec p) {
        return plates(p, true);
    }

    /** Large plates only (used to decide where microplates may form). */
    private PlateNeighbourhood largePlates(Vec p) {
        return plates(p, false);
    }

    private PlateNeighbourhood plates(Vec p, boolean withMicroplates) {
        Vec w = surfaceWarp(p, PLATE_WARP_SCALE, PLATE_WARP, 4, SALT_PLATE_WARP);
        int cx = (int) Math.floor(w.x() / PLATE_SPACING), cy = (int) Math.floor(w.y() / PLATE_SPACING), cz = (int) Math.floor(w.z() / PLATE_SPACING);
        Plate[] found = new Plate[54];
        double[] siteDist = new double[54]; // weighted distance to each plate's closest site
        int count = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!shape.usesCell(cx + dx, cy + dy, cz + dz, PLATE_SPACING)) continue;
                    found[count++] = plate(cx + dx, cy + dy, cz + dz);
                }
            }
        }
        int mx = (int) Math.floor(w.x() / MICROPLATE_SPACING), my = (int) Math.floor(w.y() / MICROPLATE_SPACING), mz = (int) Math.floor(w.z() / MICROPLATE_SPACING);
        for (int dx = -1; dx <= 1 && withMicroplates; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!shape.usesCell(mx + dx, my + dy, mz + dz, MICROPLATE_SPACING)) continue;
                    Plate micro = microplate(mx + dx, my + dy, mz + dz);
                    if (micro != null) found[count++] = micro;
                }
            }
        }
        int nearest = 0;
        for (int n = 0; n < count; n++) {
            double best = Double.MAX_VALUE;
            for (Vec site : found[n].sites()) best = Math.min(best, w.distSq(site));
            siteDist[n] = Math.sqrt(best) * found[n].weight();
            if (siteDist[n] < siteDist[nearest]) nearest = n;
        }
        Plate[] plates = java.util.Arrays.copyOf(found, count);
        // half the difference in site distance: 0 on the edge between two plates, and (unlike the exact bisector
        // distance) continuous where the nearest site switches between two sites of the same plate
        double[] edge = new double[count];
        for (int n = 0; n < count; n++) {
            edge[n] = (siteDist[n] - siteDist[nearest]) / 2;
        }
        double[] crust = new double[count];
        java.util.Arrays.fill(crust, Double.NaN);
        return new PlateNeighbourhood(this, plates, nearest, edge, java.util.Arrays.copyOf(siteDist, count), crust);
    }

    public PlateHit plateAt(double x, double z) {
        return plates(shape.surfacePoint(x, z)).hit();
    }

    /** Continental-crust score of the plate under a column (above 0 continental, see {@link #crust}). */
    public double crustAt(double x, double z) {
        Vec p = shape.surfacePoint(x, z);
        return crust(plates(p).hit().nearest(), p);
    }

    // ---------------------------------------------------------------- regions

    Region region(int cx, int cy, int cz) {
        return regionCache.get(cx, cy, cz);
    }

    private Region computeRegion(int cx, int cy, int cz) {
        Vec pos = shape.project(new Vec(
                (cx + 0.15 + 0.7 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_REGION))) * REGION_SPACING,
                (cy + 0.15 + 0.7 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_REGION + 100))) * REGION_SPACING,
                (cz + 0.15 + 0.7 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_REGION + 200))) * REGION_SPACING));
        double roll = TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_REGION + 300));
        // half random, half smooth noise: neighbouring regions tend to share levels, so land drains broadly
        // instead of forming a closed bowl between every pair of regions
        double variation = 0.5 * TerrainNoise.unit(noise.hash(cx, cy, cz, SALT_REGION + 400))
                + 0.5 * (noise.fbm(pos, scales.planet(2600), 2, SALT_REGION + 450) * 0.5 + 0.5);

        PlateHit hit = plates(pos).hit();
        Plate plate = hit.nearest();
        double crust = crust(plate, pos);
        if (hit.edgeDistance() < PASSIVE_EDGE_REACH && closing(plate, hit.across()) <= TRANSFORM_THRESHOLD && crust(hit.across(), pos) < 0) {
            // a continent doesn't simply stop at a spreading or sliding edge with ocean floor: it thins out before it,
            // so coasts don't trace the plate outline
            double t = 1 - hit.edgeDistance() / PASSIVE_EDGE_REACH;
            crust -= 0.35 * t * t;
        }

        // mix the random roll with low-frequency noise, so similar regions cluster (inland seas, island chains)
        double landiness = 0.45 * roll + 0.55 * (noise.fbm(pos, scales.planet(1600), 2, SALT_LANDINESS) * 0.5 + 0.5);
        RegionType type;
        if (crust > -CRUST_MARGIN) {
            // continental crust: land, fraying into islands and shelf seas across the margin
            double landChance = crust >= CRUST_MARGIN ? 1 : 0.1 + 0.9 * continental(crust);
            type = landiness < landChance ? RegionType.CONTINENTAL : RegionType.SHALLOW;
        } else {
            // abyssal plain past a strip of shelf; the odd region is a hotspot, shaped per sample instead of as a whole cell
            type = crust > -2.5 * CRUST_MARGIN && landiness < 0.6 ? RegionType.SHALLOW : RegionType.DEEP_SEA;
        }
        double hotspot = crust < -3 * CRUST_MARGIN && landiness > HOTSPOT_LANDINESS ? 1 : 0;
        double elevation = switch (type) {
            case DEEP_SEA -> -52 + 12 * (variation - 0.5);
            case SHALLOW -> -16 + 8 * (variation - 0.5);
            case CONTINENTAL -> 6 + 22 * variation; // lowlands to plateaus
        };
        return new Region(cx, cy, cz, pos, type, elevation, hotspot, plate);
    }

    private Region nearestRegion(Vec w) {
        int cx = (int) Math.floor(w.x() / REGION_SPACING), cy = (int) Math.floor(w.y() / REGION_SPACING), cz = (int) Math.floor(w.z() / REGION_SPACING);
        Region best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!shape.usesCell(cx + dx, cy + dy, cz + dz, REGION_SPACING)) continue;
                    Region r = region(cx + dx, cy + dy, cz + dz);
                    double d = w.distSq(r.pos());
                    if (d < bestD) {
                        bestD = d;
                        best = r;
                    }
                }
            }
        }
        return best;
    }

    /** The landform recipe of the region at a column (revision 13+ rock forms), or null in deep-sea regions. */
    LandformRecipe recipeAt(double x, double z) {
        Region r = regionAt(x, z);
        if (r.type() == RegionType.DEEP_SEA) return null;
        return LandformRecipe.forProvince(erosionGeology.province(new Geology.ProvinceRef(provinceKey(r), r.type())));
    }

    /** The region whose cell contains the column, after the same warp the height function uses. */
    public Region regionAt(double x, double z) {
        return nearestRegion(surfaceWarp(shape.surfacePoint(x, z), REGION_WARP_SCALE, REGION_WARP, 3, SALT_REGION_WARP));
    }

    /**
     * The region whose rocks underlie a column (its geological province): {@link #regionAt}, with the contacts warped
     * again at outcrop scale and frayed by a few blocks, so they wind and interfinger instead of running straight.
     */
    public Region provinceRegionAt(double x, double z) {
        long h = noise.hash(shape.canonicalX((int) Math.floor(x)), 0, (int) Math.floor(z), SALT_CONTACT + 10);
        Vec jitter = new Vec(TerrainNoise.unit(h) - 0.5, TerrainNoise.unit(TerrainNoise.mix(h)) - 0.5, TerrainNoise.unit(TerrainNoise.mix(h + 1)) - 0.5);
        return nearestRegionHit(contactWarped(x, z).add(jitter.scale(CONTACT_JITTER))).region();
    }

    /** How far a province lookup's point can be from the one it was frayed from ({@link #provinceRegionAt}). */
    static final double CONTACT_JITTER = 6;

    /**
     * A province lookup without the fraying: the region, the lookup point's distance (blocks, after warping) from
     * the nearest contact, so a grid of these can tell where columns in between may belong elsewhere, and the warped
     * lookup point itself (smooth, so it can be interpolated between grid points).
     */
    public record ProvinceHit(Region region, double margin, Vec point) {
    }

    public ProvinceHit provinceHit(double x, double z) {
        return nearestRegionHit(contactWarped(x, z));
    }

    /**
     * The province regions near a warped lookup point ({@link ProvinceHit#point}): every one at most {@code within}
     * blocks further than the nearest, nearest first, with their distances.
     */
    public record ProvinceCandidates(Region[] regions, double[] distances) {
        /** The distance to {@code region}'s centre, or infinity if it isn't a candidate. */
        public double distance(Region region) {
            long key = provinceKey(region);
            for (int i = 0; i < regions.length; i++) if (provinceKey(regions[i]) == key) return distances[i];
            return Double.POSITIVE_INFINITY;
        }
    }

    public ProvinceCandidates provinceCandidates(Vec w, double within) {
        int cx = (int) Math.floor(w.x() / REGION_SPACING), cy = (int) Math.floor(w.y() / REGION_SPACING), cz = (int) Math.floor(w.z() / REGION_SPACING);
        double nearest = Math.sqrt(w.distSq(nearestRegionHit(w).region().pos()));
        double limit = nearest + within;
        double reach = limit + (shape.projection() == WorldShape.Projection.FLAT ? 0 : REGION_SPACING / 2);
        int radius = (int) Math.ceil(reach / REGION_SPACING) + 1;
        Region[] regions = new Region[64];
        double[] distances = new double[64];
        int n = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            double bx = axisDistance(w.x(), cx + dx);
            if (bx > reach) continue;
            for (int dy = -radius; dy <= radius; dy++) {
                double by = axisDistance(w.y(), cy + dy);
                if (bx * bx + by * by > reach * reach) continue;
                for (int dz = -radius; dz <= radius; dz++) {
                    double bz = axisDistance(w.z(), cz + dz);
                    if (bx * bx + by * by + bz * bz > reach * reach) continue;
                    if (!shape.usesCell(cx + dx, cy + dy, cz + dz, REGION_SPACING)) continue;
                    Region r = region(cx + dx, cy + dy, cz + dz);
                    double d = Math.sqrt(w.distSq(r.pos()));
                    if (d > limit) continue;
                    if (n == regions.length) {
                        regions = java.util.Arrays.copyOf(regions, n * 2);
                        distances = java.util.Arrays.copyOf(distances, n * 2);
                    }
                    int i = n++;
                    while (i > 0 && distances[i - 1] > d) {
                        distances[i] = distances[i - 1];
                        regions[i] = regions[i - 1];
                        i--;
                    }
                    distances[i] = d;
                    regions[i] = r;
                }
            }
        }
        int keep = 0;
        while (keep < n && distances[keep] <= distances[0] + within) keep++;
        return new ProvinceCandidates(java.util.Arrays.copyOf(regions, keep), java.util.Arrays.copyOf(distances, keep));
    }

    private Vec contactWarped(double x, double z) {
        Vec p = surfaceWarp(shape.surfacePoint(x, z), REGION_WARP_SCALE, REGION_WARP, 3, SALT_REGION_WARP);
        return surfaceWarp(p, CONTACT_WARP_SCALE, CONTACT_WARP, 3, SALT_CONTACT);
    }

    /** Like {@link #nearestRegion}, with the distance to the bisector with the second nearest. */
    private ProvinceHit nearestRegionHit(Vec w) {
        int cx = (int) Math.floor(w.x() / REGION_SPACING), cy = (int) Math.floor(w.y() / REGION_SPACING), cz = (int) Math.floor(w.z() / REGION_SPACING);
        Region best = null;
        double bestD = Double.MAX_VALUE, secondD = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!shape.usesCell(cx + dx, cy + dy, cz + dz, REGION_SPACING)) continue;
                    Region r = region(cx + dx, cy + dy, cz + dz);
                    double d = w.distSq(r.pos());
                    if (d < bestD) {
                        secondD = bestD;
                        bestD = d;
                        best = r;
                    } else if (d < secondD) {
                        secondD = d;
                    }
                }
            }
        }
        return new ProvinceHit(best, (Math.sqrt(secondD) - Math.sqrt(bestD)) / 2, w);
    }

    // ---------------------------------------------------------------- plate boundaries

    /**
     * What plate boundaries do to the terrain at one point: an elevation change, a mountain-relief strength, and the
     * abyssal-hill fabric of the sea floor (which is aligned with each plate's spreading direction).
     */
    private record BoundaryEffect(double elevation, double mountain, String kind, double fabric, Geo geo,
                                  double spine, double structure, double folds) {
        static final BoundaryEffect NONE = new BoundaryEffect(0, 0, "interior", 0, Geo.NONE);

        BoundaryEffect(double elevation, double mountain, String kind, Geo geo) {
            this(elevation, mountain, kind, 0, geo);
        }

        BoundaryEffect(double elevation, double mountain, String kind, double fabric, Geo geo) {
            this(elevation, mountain, kind, fabric, geo, 0, 0, 0);
        }

        /** Weighted sum of profiles (weights summing to 1); the kind is the heaviest one's. */
        static final class Mix {
            private double elevation, mountain, collision, arc, rift, ridge, transform, wedge, heaviest = -1;
            private double spine, structure, folds;
            private String kind = "";

            /**
             * Structural relief of one profile (revision 3+), with the same weight as its {@link #add}: the crest
             * spine (0..1), structural elevation (fold ridges, fault blocks, foreland basins) and the fold-belt weight.
             */
            void structure(double weight, double spine, double structure, double folds) {
                this.spine += weight * spine;
                this.structure += weight * structure;
                this.folds += weight * folds;
            }

            void add(double weight, double elevation, double mountain, String kind, Geo geo) {
                this.elevation += weight * elevation;
                this.mountain += weight * mountain;
                collision += weight * geo.collision();
                arc += weight * geo.arc();
                rift += weight * geo.rift();
                ridge += weight * geo.ridge();
                transform += weight * geo.transform();
                wedge += weight * geo.wedge();
                if (weight > heaviest) {
                    heaviest = weight;
                    this.kind = kind;
                }
            }

            BoundaryEffect result() {
                return new BoundaryEffect(elevation, mountain, kind, 0, new Geo(collision, arc, rift, ridge, transform, wedge),
                        spine, structure, folds);
            }
        }
    }

    /**
     * What a boundary means for the rocks, per kind, each roughly 0..1: continental collision (uplift, metamorphism,
     * granite), volcanic arc (andesite, diorite), rift, mid-ocean ridge (fresh basalt), transform (faulting), and the
     * accretionary wedge scraped off at a trench (folded mudstones).
     */
    record Geo(double collision, double arc, double rift, double ridge, double transform, double wedge) {
        static final Geo NONE = new Geo(0, 0, 0, 0, 0, 0);
    }

    /**
     * The geological setting of a column, for {@link Geology}: crust and province, and how strongly each kind of
     * plate boundary acts here.
     *
     * @param province    identifies the region cell (a geological province: one rock sequence)
     * @param datum       the broad surface (regions and boundaries, no relief) as an absolute y
     */
    public record GeoSetting(RegionType region, boolean oceanicPlate, long province, double hotspot, double datum,
                             double collision, double arc, double rift, double ridge, double transform, double wedge) {
    }

    /** Identifies a region cell, as a geological province. */
    public static long provinceKey(Region region) {
        return TerrainNoise.mix(region.cellX() * 0x9E3779B97F4A7C15L ^ TerrainNoise.mix(region.cellY() * 0xD1B54A32D192ED03L ^ region.cellZ()));
    }

    /** The geological setting at a column (expensive: meant for a coarse lattice). */
    public GeoSetting geoSetting(double x, double z) {
        double[] t = tectonicSetting(x, z);
        Region region = provinceRegionAt(x, z);
        Sample sample = sampleParts(x, z);
        // the strata's datum is the ground before any volcano was built on it
        return new GeoSetting(region.type(), t[5] > 0.5, provinceKey(region), region.hotspot(), sample.broad() - sample.edifice(),
                t[0], t[1], t[2], t[3], t[6], t[7]);
    }

    /**
     * How strongly each kind of plate boundary acts at a column, without sampling the terrain (so volcano placement
     * can use it): {collision, arc, rift, ridge, hotspot, oceanic (1/0), transform, wedge}.
     */
    double[] tectonicSetting(double x, double z) {
        Vec p = shape.surfacePoint(x, z);
        PlateNeighbourhood hood = plates(p);
        Plate[] plates = hood.plates();
        double[] dist = hood.siteDistance();
        int h = hood.nearest();
        double collision = 0, arc = 0, rift = 0, ridge = 0, transform = 0, wedge = 0;
        for (int n = 0; n < plates.length; n++) {
            double d = (dist[n] - dist[h]) / 2;
            if (n == h || d > BOUNDARY_REACH) continue;
            Geo g = boundary(plates[h], plates[n], d, p, continental(hood.crust(h, p)), continental(hood.crust(n, p))).geo();
            double taper = 1 - smoothstep((Math.abs(d) - (BOUNDARY_REACH - BOUNDARY_TAPER)) / BOUNDARY_TAPER);
            collision += g.collision() * taper;
            arc += g.arc() * taper;
            rift += g.rift() * taper;
            ridge += g.ridge() * taper;
            transform += g.transform() * taper;
            wedge += g.wedge() * taper;
        }
        Region region = provinceRegionAt(x, z);
        return new double[]{Math.min(collision, 1.5), Math.min(arc, 1.5), Math.min(rift, 1.5), Math.min(ridge, 1.5), region.hotspot(),
                hood.crust(h, p) < 0 ? 1 : 0, Math.min(transform, 1), Math.min(wedge, 1.5)};
    }

    /** Height of a column before any volcano (for placing volcanoes on the ground they rise from). */
    double preVolcanicHeight(double x, double z) {
        return sampleParts(x, z, null, false).height();
    }

    /** The volcanic pile at a column: {thickness in blocks, magma composition ordinal (-1 if none)}. */
    double[] volcanicPile(double x, double z, int height) {
        return volcanoes == null ? new double[]{0, -1} : volcanoes.pile(x, z, height);
    }

    /**
     * Diagnostics: every volcano on a bounded planet, one line each:
     * {@code kind composition active|dormant x z base radius height lavaLake}.
     */
    public java.util.List<String> listVolcanoes() {
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (volcanoes == null || !shape.bounded()) return lines;
        double cell = volcanoes.cellSize(), cellX = shape.periodicCell(cell);
        int nx = (int) Math.ceil(shape.width() / cellX) + 1, nz = (int) Math.ceil(shape.height() / cell) + 1;
        for (int cz = -nz / 2 - 1; cz <= nz / 2 + 1; cz++) {
            for (int cx = -nx / 2 - 1; cx <= nx / 2 + 1; cx++) {
                Volcanism.Volcano v = volcanoes.volcano(cx, cz);
                if (v == null || (shape.wrapsX() && (cx < -nx / 2 || cx >= nx - nx / 2 - 1))) continue;
                lines.add(String.format(java.util.Locale.ROOT, "%s %s %s %d %d base %.0f radius %.0f height %.0f lake %s%s",
                        v.kind.name().toLowerCase(java.util.Locale.ROOT), v.composition.id(), v.active ? "active" : "dormant",
                        Math.round(v.x), Math.round(v.z), v.base, v.radius, v.height,
                        Double.isNaN(v.lavaLake) ? "-" : String.valueOf(Math.round(v.lavaLake)), v.plume ? " plume" : ""));
            }
        }
        return lines.stream().distinct().toList();
    }

    /** One line about the nearest volcano for the probe, or null when there is none nearby. */
    public @org.jspecify.annotations.Nullable String describeVolcano(int x, int z) {
        if (volcanoes == null) return null;
        Volcanism.Volcano v = volcanoes.nearest(x, z);
        if (v == null) return null;
        double d = Math.hypot(volcanoes.dx(x, v.x), z - v.z);
        if (d > v.reach) return null;
        return String.format(java.util.Locale.ROOT, "%s %s %s, %.0f blocks to its axis (%d, %d); chamber at y %.0f%s",
                v.active ? "active" : "dormant", v.composition.id(), v.kind.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '),
                d, Math.round(v.x), Math.round(v.z), v.chamberY, Double.isNaN(v.lavaLake) ? "" : String.format(java.util.Locale.ROOT, ", lava lake at y %.0f", v.lavaLake));
    }

    /**
     * Abyssal hills: long low ridges parallel to the mid-ocean ridge that made the crust, i.e. perpendicular to the
     * plate's motion. In -1..1.
     */
    private double abyssalFabric(Plate plate, Vec p) {
        double offset = (plate.id() & 0xFFFF) * 0.37; // different plates get different hills
        if (planetScaleRelief()) return abyssalFabric3d(plate, p, offset);
        Vec up = shape.up(p);
        Vec motion = plate.motion();
        Vec dir = motion.sub(up.scale(motion.dot(up))).normalize();
        Vec along = new Vec(up.y() * dir.z() - up.z() * dir.y(), up.z() * dir.x() - up.x() * dir.z(), up.x() * dir.y() - up.y() * dir.x());
        double a = p.dot(dir), b = p.dot(along);
        double hills = 1 - Math.abs(noise.noise(a / 150 + offset, b / 1100, offset, SALT_FABRIC));
        double second = noise.noise(a / 60, b / 400 + offset, offset, SALT_FABRIC + 1);
        return (hills * hills * 2 - 1) * 0.8 + 0.2 * second;
    }

    /** The abyssal-hill fabric of the plates near a point, blended as {@link #boundaries} blends their views. */
    private double blendedFabric(PlateNeighbourhood hood, Vec p) {
        Plate[] plates = hood.plates();
        double[] dist = hood.siteDistance();
        double nearestDist = dist[hood.nearest()], sum = 0, weightSum = 0;
        for (int h = 0; h < plates.length; h++) {
            double e = (dist[h] - nearestDist) / PLATE_VIEW_BLEND;
            if (e >= 1) continue;
            double weight = 1 - smoothstep(e);
            sum += weight * abyssalFabric(plates[h], p);
            weightSum += weight;
        }
        return sum / weightSum;
    }

    /**
     * The abyssal-hill fabric from revision 11. Before, the across/along directions were projected onto the tangent
     * plane at the point itself, which on a sphere is perpendicular to p, so both coordinates were zero and the "hills"
     * were one constant offset per plate. Here the noise is 3D (no projected coordinate), squeezed along the plate's
     * motion axis (tangent at its centre) and domain-warped: separate hills about three times as long as wide, lying
     * across the motion and wandering in direction. Ridged noise (1 - |n|) here traced unbroken lines thousands of
     * blocks long that ringed the axis like fingerprints. Real abyssal hills are 1-10 km wide and 10-50 km long, en
     * echelon (Goff, 2020): sizes grow with the mountain scale, so an Earth-sized planet gets hills about 7 km by 20 km.
     */
    private double abyssalFabric3d(Plate plate, Vec p, double offset) {
        Vec up = shape.up(plate.pos());
        Vec motion = plate.motion();
        Vec axis = motion.sub(up.scale(motion.dot(up))).normalize();
        double size = scales.mountain(1);
        Vec w = noise.warp(p, 900 * size, 260 * size, 2, SALT_FABRIC + 2);
        double a = w.dot(axis);
        Vec rest = w.sub(axis.scale(a));
        Vec q = rest.scale(1 / (600 * size)).add(axis.scale(a / (200 * size)));
        Vec r = rest.scale(1 / (240 * size)).add(axis.scale(a / (80 * size)));
        double hills = noise.noise(q.x() + offset, q.y(), q.z() + offset, SALT_FABRIC);
        double second = noise.noise(r.x(), r.y() + offset, r.z(), SALT_FABRIC + 1);
        return Math.clamp(1.6 * hills + 0.35 * second, -1, 1);
    }

    /**
     * The profile across the edge between {@code here} (the plate under the point) and {@code other}, at distance
     * {@code d} from the edge. Each case is written along a signed coordinate {@code u} that is the same function on
     * both sides of the edge, so the terrain is continuous across it.
     */
    /** Closing speed of two plates: > 0 when they move towards each other (symmetric in the two). */
    private static double closing(Plate here, Plate other) {
        return here.motion().sub(other.motion()).dot(other.pos().sub(here.pos()).normalize());
    }

    private BoundaryEffect boundary(Plate here, Plate other, double d, Vec p, double hereContinental, double otherContinental) {
        // Profile distances are expressed in reference-world blocks; vertical amplitudes never scale with width.
        d /= scales.planetFactor();
        double closing = closing(here, other);

        // along-strike variation: features wander sideways, and strengthen, weaken and widen along each boundary.
        // sampled at the point itself, so both plates see the same values and the field stays continuous
        double strikeShift = STRIKE_SHIFT * noise.fbm(p, STRIKE_SCALE, 2, SALT_STRIKE);
        double strikeStrength = 0.5 + 0.8 * (noise.fbm(p, STRIKE_SCALE * 1.3, 2, SALT_STRIKE + 1) * 0.5 + 0.5);
        double strikeWidth = 0.75 + 0.55 * (noise.fbm(p, STRIKE_SCALE * 0.9, 2, SALT_STRIKE + 2) * 0.5 + 0.5);

        if (closing > TRANSFORM_THRESHOLD) {
            double s = strikeStrength * Math.min(1, (closing - TRANSFORM_THRESHOLD) / (FULL_CONVERGENCE - TRANSFORM_THRESHOLD));
            // what meets here depends on the crust each plate brings to the edge (blended across continental margins,
            // so the profile changes smoothly along the boundary): continent-continent collision, ocean-ocean island
            // arc, or ocean diving under continent. With like crust the denser plate dives.
            boolean hereDenser = here.density() > other.density();
            double cc = hereContinental * otherContinental, oo = (1 - hereContinental) * (1 - otherContinental);
            double hereDives = (1 - hereContinental) * otherContinental, otherDives = hereContinental * (1 - otherContinental);
            BoundaryEffect.Mix mix = new BoundaryEffect.Mix();
            if (cc > 0) {
                // continental collision: the main range astride the suture, and a broad high plateau behind it
                double u = ((hereDenser ? -d : d) + strikeShift) / strikeWidth;
                double range = asymGauss(u - 60, 300, 480);
                double plateau = asymGauss(u - 450, 280, 700);
                mix.add(cc, s * (40 * range + 20 * plateau), s * range, "collision", new Geo(s * (range + 0.4 * plateau), 0, 0, 0, 0, 0));
                if (structuralRelief()) {
                    // across the range from its crest: negative towards the foreland on the lower plate, where the
                    // thrust front folds the cover into parallel anticlines and loads a flexural basin beyond them
                    double front = u - 60;
                    double belt = beltStrength(p, 0) * asymGauss(front + 430, 210, 230);
                    double folds = belt > 0.01 ? belt * foldRidges(p, u, SALT_STRUCTURE) : 0;
                    mix.structure(cc, s * gauss(front, 85), s * (FOLD_HEIGHT * folds - FORELAND_DEPTH * gauss(front + 820, 230)), s * belt);
                }
            }
            if (oo > 0) {
                // ocean-ocean: volcanic island arc behind the trench. Each boundary has its own continuity, from a
                // scattered chain of separate islands to a nearly unbroken arc (xor keeps it the same from both sides)
                double u = ((hereDenser ? -d : d) + strikeShift) / strikeWidth;
                double continuity = TerrainNoise.unit(TerrainNoise.mix(here.id() ^ other.id()));
                double threshold = TerrainNoise.lerp(continuity, 0.3, -0.45);
                double islands = smoothstep((noise.fbm(p, ISLAND_SCALE, 3, SALT_ISLANDS) - threshold) / 0.35);
                double arc = asymGauss(u - 230, 110, 190) * islands;
                mix.add(oo, s * (trench(u) + 80 * arc), s * 0.55 * arc, "island arc",
                        new Geo(0, s * asymGauss(u - 230, 110, 190), 0, 0, 0, s * gauss(u + 60, 130)));
            }
            // ocean under continent: trench offshore, steep seaward flank, coastal range ~300 blocks inland, long gentle back slope
            double terrane = smoothstep((noise.fbm(p, scales.planet(560), 2, SALT_CRUST + 90) + 0.1) / 0.4);
            if (hereDives > 0) subduction(mix, hereDives, s, (-d + strikeShift) / strikeWidth, terrane);
            if (otherDives > 0) subduction(mix, otherDives, s, (d + strikeShift) / strikeWidth, terrane);
            if (structuralRelief() && hereDives + otherDives > 0) {
                double belts = beltStrength(p, 1);
                if (hereDives > 0) retroArc(mix, hereDives, s, belts, p, (-d + strikeShift) / strikeWidth);
                if (otherDives > 0) retroArc(mix, otherDives, s, belts, p, (d + strikeShift) / strikeWidth);
            }
            return mix.result();
        }
        if (closing < -TRANSFORM_THRESHOLD) {
            double s = strikeStrength * Math.min(1, (-closing - TRANSFORM_THRESHOLD) / (FULL_CONVERGENCE - TRANSFORM_THRESHOLD));
            double w = d / strikeWidth; // symmetric profiles: only the width varies along strike
            // ocean floor on both sides spreads at a mid-ocean ridge; anywhere continent is torn apart, it rifts
            double ridgeWeight = (1 - hereContinental) * (1 - otherContinental);
            BoundaryEffect.Mix mix = new BoundaryEffect.Mix();
            if (ridgeWeight < 1) {
                // Project onto the pair's shared boundary plane: both young margins read the same along-strike
                // embayments instead of two unrelated plate noises. Symmetry uses |d|, including across the seam.
                Vec normal = other.pos().sub(here.pos()).normalize();
                Vec middle = here.pos().add(other.pos()).scale(0.5);
                Vec along = p.sub(normal.scale(p.sub(middle).dot(normal)));
                long pair = TerrainNoise.mix(here.id() ^ other.id());
                along = along.add(new Vec((pair & 65535) * 0.7, 0, (pair >>> 16 & 65535) * 0.7).scale(scales.planetFactor()));
                double margin = 650 + 180 * noise.fbm(along, scales.planet(650), 2, SALT_CRUST + 80);
                double shelves = 9 * gauss(Math.abs(w) - margin, 170);
                // continental rift valley with raised shoulders, deep enough to flood where it is strongest
                mix.add(1 - ridgeWeight, s * (-40 * gauss(w, 260) + 10 * gauss(Math.abs(w) - 420, 160) + shelves), 0, "rift",
                        new Geo(0, 0, s * gauss(w, 320), 0, 0, 0));
                if (structuralRelief()) {
                    // broad extension beyond the axial valley breaks the crust into tilted fault blocks: ranges with
                    // long back slopes and steep fault scarps, separated by flat basins. Some rifts stay narrow.
                    double a = Math.abs(w);
                    double belt = beltStrength(p, 2) * smoothstep((a - 220) / 140) * (1 - smoothstep((a - 950) / 250));
                    double blocks = belt > 0.01 ? belt * faultBlocks(p, w, SALT_STRUCTURE + 10) : 0;
                    mix.structure(1 - ridgeWeight, 0, s * RANGE_HEIGHT * blocks, 0);
                }
            }
            if (ridgeWeight > 0) {
                // mid-ocean ridge with an axial rift valley along its crest
                double ridge = gauss(w, 380);
                mix.add(ridgeWeight, s * (32 * ridge - 9 * gauss(w, 55)), s * 0.2 * ridge, "ridge", new Geo(0, 0, 0, s * ridge, 0, 0));
            }
            return mix.result();
        }
        return new BoundaryEffect(0, 0, "transform", new Geo(0, 0, 0, 0, gauss(d, 150), 0));
    }

    /**
     * Trench: steep inner wall towards the overriding plate, gentle outer slope, and the outer rise where the diving
     * plate flexes before going under. {@code u} > 0 on the overriding plate.
     */
    private static double trench(double u) {
        return -50 * asymGauss(u + 90, 170, 70) + 7 * gauss(u + 430, 170);
    }

    /**
     * Ocean diving under a continent, along {@code u}: > 0 on the overriding plate, < 0 on the plate diving
     * underneath (the same physical coordinate from both sides, so it can be shifted and stretched freely).
     */
    private static void subduction(BoundaryEffect.Mix mix, double weight, double s, double u, double terrane) {
        double range = asymGauss(u - 300, 170, 480);
        double accreted = terrane * gauss(u - 80, 100);
        mix.add(weight, s * (trench(u) + 40 * range + 24 * accreted), s * (0.85 * range + 0.3 * accreted), "subduction",
                new Geo(0, s * range, 0, 0, 0, s * (gauss(u + 60, 150) + 0.4 * accreted)));
    }

    /**
     * Structural relief of an ocean-continent margin (revision 3+): the crest spine of the coastal range, and behind
     * it a retro-arc fold-and-thrust belt and foreland basin (like the sub-Andean belt), where {@code belts} allows.
     */
    private void retroArc(BoundaryEffect.Mix mix, double weight, double s, double belts, Vec p, double u) {
        double behind = u - 300;
        double belt = belts * asymGauss(behind - 420, 200, 230);
        double folds = belt > 0.01 ? belt * foldRidges(p, u, SALT_STRUCTURE + 5) : 0;
        mix.structure(weight, s * gauss(behind, 75), s * (FOLD_HEIGHT * folds - FORELAND_DEPTH * gauss(behind - 760, 220)), s * belt);
    }

    /**
     * 0..1: how strongly a structural belt develops along this stretch of a boundary. Varies slowly along strike, so
     * some ranges have broad fold belts or fault-block provinces and others end in a plain mountain front.
     */
    private double beltStrength(Vec p, int kind) {
        return smoothstep((noise.fbm(p, STRIKE_SCALE * 0.7, 2, SALT_STRUCTURE + 20 + kind) + 0.25) / 0.5);
    }

    /**
     * 0..1 fold ridges across a fold-and-thrust belt: narrow anticlines between broad synclines, each plunging out
     * along strike at its own place, so neighbouring folds end en echelon. {@code u} is the across-belt coordinate
     * in reference blocks, shared by both plates' views of the boundary.
     */
    private double foldRidges(Vec p, double u, int salt) {
        double wavelength = FOLD_WAVELENGTH * scales.mountainFactor() / scales.planetFactor();
        // the phase wanders along strike, so the folds bend and fan rather than running ruler-straight
        double phase = u / wavelength + 0.45 * noise.fbm(p, scales.mountain(FOLD_WAVELENGTH * 5), 2, salt);
        double c = 0.5 + 0.5 * Math.cos(2 * Math.PI * phase);
        // per-fold closures; continuous, because neighbouring folds meet along syncline axes where c is zero
        int fold = (int) (Math.round(phase) & 255);
        double closure = smoothstep((noise.fbm(p, scales.mountain(FOLD_WAVELENGTH * 7), 2, salt + 1 + fold) + 0.35) / 0.45);
        return c * c * closure;
    }

    /**
     * 0..1 tilted fault blocks across a rift flank: each block's back slope rises gently away from its basin and ends
     * in a short, steep fault scarp. Blocks die out along strike independently, like basin-and-range ranges.
     */
    private double faultBlocks(Vec p, double w, int salt) {
        double wavelength = RANGE_WAVELENGTH * scales.mountainFactor() / scales.planetFactor();
        double phase = Math.abs(w) / wavelength + 0.3 * noise.fbm(p, scales.mountain(RANGE_WAVELENGTH * 4), 2, salt);
        double f = phase - Math.floor(phase);
        double tilt = f < 0.78 ? Math.pow(f / 0.78, 1.6) : 1 - smoothstep((f - 0.78) / 0.22);
        int block = (int) ((long) Math.floor(phase) & 255);
        return tilt * smoothstep((noise.fbm(p, scales.mountain(RANGE_WAVELENGTH * 3), 2, salt + 1 + block) + 0.2) / 0.5);
    }

    /** Sum of the profiles of all nearby edges of the plate under the point (each continuous, so the sum is too). */
    private BoundaryEffect boundaries(PlateNeighbourhood hood, Vec p) {
        // the sum of edge profiles as seen from each plate near the point, blended with weights that are equal on an
        // edge: a third plate's profile depends on which plate it is paired with, so using only the nearest plate's
        // view would jump along every edge that third plate's influence reaches
        Plate[] plates = hood.plates();
        double[] dist = hood.siteDistance();
        double nearestDist = dist[hood.nearest()];
        double weightSum = 0, elevation = 0, mountain = 0, fabric = 0, spine = 0, structure = 0, folds = 0;
        for (int h = 0; h < plates.length; h++) {
            double e = (dist[h] - nearestDist) / PLATE_VIEW_BLEND;
            if (e >= 1) continue;
            double weight = 1 - smoothstep(e);
            // (revision 11+ works the fabric out only where it shows: see blendedFabric)
            if (!planetScaleRelief()) fabric += weight * abyssalFabric(plates[h], p);
            double viewElevation = 0, viewMountain = 0, viewSpine = 0, viewStructure = 0, viewFolds = 0;
            for (int n = 0; n < plates.length; n++) {
                // signed: negative when the other plate is nearer, i.e. the point lies past the edge between them
                double d = (dist[n] - dist[h]) / 2;
                if (n == h || d > BOUNDARY_REACH) continue;
                BoundaryEffect effect = boundary(plates[h], plates[n], d, p, continental(hood.crust(h, p)), continental(hood.crust(n, p)));
                // fade the long tails out before the cut-off, so skipping far edges changes nothing
                double taper = 1 - smoothstep((Math.abs(d) - (BOUNDARY_REACH - BOUNDARY_TAPER)) / BOUNDARY_TAPER);
                viewElevation += effect.elevation() * taper;
                viewMountain += effect.mountain() * taper;
                viewSpine += effect.spine() * taper;
                viewStructure += effect.structure() * taper;
                viewFolds += effect.folds() * taper;
            }
            weightSum += weight;
            elevation += weight * viewElevation;
            mountain += weight * Math.min(1, viewMountain);
            spine += weight * Math.min(1, viewSpine);
            structure += weight * viewStructure;
            folds += weight * Math.min(1, viewFolds);
        }
        PlateHit hit = hood.hit();
        String kind = BoundaryEffect.NONE.kind();
        if (hit.edgeDistance() <= BOUNDARY_REACH) {
            int across = hood.across();
            kind = boundary(hit.nearest(), hit.across(), hit.edgeDistance(), p,
                    continental(hood.crust(hood.nearest(), p)), continental(hood.crust(across, p))).kind();
        }
        return new BoundaryEffect(elevation / weightSum, mountain / weightSum, kind, fabric / weightSum, Geo.NONE,
                spine / weightSum, structure / weightSum, folds / weightSum);
    }

    // ---------------------------------------------------------------- height

    /** Terrain height (top solid block y) at an arbitrary column. */
    public int heightAt(int x, int z) {
        return columnAt(x, z)[0];
    }

    /** River water surface at a column, or {@link #NO_WATER}. */
    public int waterLevelAt(int x, int z) {
        return columnAt(x, z)[1];
    }

    /** {height, waterLevel} of a column: interpolated from the sample grid, then carved by rivers. */
    public int[] columnAt(int x, int z) {
        return columnAt(x, z, true);
    }

    /**
     * {@link #columnAt} without headwater streams (revision 3+; identical before): for scattered structural searches,
     * where routing the streams around every probe would cost far more than the probe itself.
     */
    public int[] groundColumnAt(int x, int z) {
        return columnAt(x, z, false);
    }

    private int[] columnAt(int x, int z, boolean localStreams) {
        // the same rule as chunkColumns: raw columns for this column and its four neighbours, then containment
        java.util.Map<Long, double[]> parts = new java.util.HashMap<>();
        java.util.function.LongFunction<double[]> part = key -> parts.computeIfAbsent(key,
                k -> erodedParts((int) (k >> 32), (int) (long) k));
        java.util.function.LongFunction<Double> eroded = key -> {
            int gx = (int) (key >> 32), gz = (int) (long) key;
            double[] c = part.apply(key);
            return smoothedHeight(c, part.apply(gridKey(gx - SAMPLE_STEP, gz)), part.apply(gridKey(gx + SAMPLE_STEP, gz)),
                    part.apply(gridKey(gx, gz - SAMPLE_STEP)), part.apply(gridKey(gx, gz + SAMPLE_STEP)));
        };
        java.util.Map<Long, int[]> columns = new java.util.HashMap<>();
        return containedColumn(x, z, (qx, qz) -> columns.computeIfAbsent(gridKey(qx, qz),
                unused -> rawColumnAt(qx, qz, eroded, localStreams)));
    }

    /**
     * A cheap column for distant level-of-detail views: the eroded height straight at (x, z), without the grid
     * interpolation, smoothing and block-scale detail (all smaller than a LoD cell), then rivers, lakes and sea as for
     * {@link #columnAt}. About a dozen times cheaper than an isolated {@link #columnAt}.
     */
    public int[] lodColumnAt(double x, double z) {
        // headwater streams are a few blocks wide: below distant-terrain resolution, and costly to route per sample
        return finishColumn(x, z, erodedParts(x, z)[1], false);
    }

    private int[] rawColumnAt(int x, int z, java.util.function.LongFunction<Double> eroded, boolean localStreams) {
        int x0 = Math.floorDiv(x, SAMPLE_STEP) * SAMPLE_STEP;
        int z0 = Math.floorDiv(z, SAMPLE_STEP) * SAMPLE_STEP;
        double fx = (x - x0) / (double) SAMPLE_STEP, fz = (z - z0) / (double) SAMPLE_STEP;
        return finishColumn(x, z, detailedHeight(x, z, fx, fz, eroded.apply(gridKey(x0, z0)), eroded.apply(gridKey(x0 + SAMPLE_STEP, z0)),
                eroded.apply(gridKey(x0, z0 + SAMPLE_STEP)), eroded.apply(gridKey(x0 + SAMPLE_STEP, z0 + SAMPLE_STEP))), localStreams);
    }

    private static long gridKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /**
     * A column before containment: interpolated from its grid cell, with player-scale detail, then hydrology.
     * Detail is stronger on steep ground (rockier) and weaker on flat ground and the sea floor.
     */
    private int[] rawColumn(double x, double z, double fx, double fz, double v00, double v10, double v01, double v11) {
        return finishColumn(x, z, detailedHeight(x, z, fx, fz, v00, v10, v01, v11), true);
    }

    private double detailedHeight(double x, double z, double fx, double fz, double v00, double v10, double v01, double v11) {
        return detailedHeight(x, z, fx, fz, v00, v10, v01, v11, true);
    }

    /**
     * @param wind whether to add dunes and yardangs (revision 13+); the pond-bank checks leave them out: they only
     *             ever raise the ground, so banks stay at least as high, and working out the climate there would cost
     *             the routing dearly
     */
    private double detailedHeight(double x, double z, double fx, double fz, double v00, double v10, double v01, double v11, boolean wind) {
        double height = bilerp(fx, fz, v00, v10, v01, v11);
        double slopeX = TerrainNoise.lerp(fz, v10 - v00, v11 - v01) / SAMPLE_STEP;
        double slopeZ = TerrainNoise.lerp(fx, v01 - v00, v11 - v10) / SAMPLE_STEP;
        double slope = Math.sqrt(slopeX * slopeX + slopeZ * slopeZ);
        double amplitude = height >= seaLevel ? Math.clamp(0.8 + slope * 2.5, 0.8, 3.5) : 0.6;
        height += amplitude * noise.fbm(shape.surfacePoint(x, z), DETAIL_SCALE, 2, SALT_DETAIL);
        // revision 13+: dunes and yardangs where the climate is dry and windy
        if (wind && aeolian != null && height > seaLevel) height += aeolian.height(x, z, height, slope) * Math.sqrt(verticalScale) / 2;
        return height;
    }

    /** Exact pre-water terrain for bounded pond-bank checks. Never calls hydrology, avoiding recursive routing. */
    private double detailedHeightForWater(double x, double z) {
        int px = (int) Math.floor(x), pz = (int) Math.floor(z);
        int gx = Math.floorDiv(px, SAMPLE_STEP) * SAMPLE_STEP, gz = Math.floorDiv(pz, SAMPLE_STEP) * SAMPLE_STEP;
        return detailedHeight(px, pz, (px - gx) / (double) SAMPLE_STEP, (pz - gz) / (double) SAMPLE_STEP,
                smoothedSample(gx, gz), smoothedSample(gx + SAMPLE_STEP, gz),
                smoothedSample(gx, gz + SAMPLE_STEP), smoothedSample(gx + SAMPLE_STEP, gz + SAMPLE_STEP), false);
    }

    private double smoothedSample(int x, int z) {
        return smoothedHeight(erodedParts(x, z), erodedParts(x - SAMPLE_STEP, z), erodedParts(x + SAMPLE_STEP, z),
                erodedParts(x, z - SAMPLE_STEP), erodedParts(x, z + SAMPLE_STEP));
    }

    /**
     * Water can't stand above a dry neighbour's ground (that's a wall of water in mid-air, where coarse water levels
     * meet finer terrain): lower the surface to that ground, or dry the column out.
     */
    private static int[] contain(int[] column, int[]... neighbours) {
        int water = column[1];
        if (water == NO_WATER) return column;
        for (int[] n : neighbours) {
            if (n[1] == NO_WATER && n[0] < water) water = n[0];
        }
        if (water == column[1]) return column;
        return new int[]{column[0], water > column[0] ? water : NO_WATER};
    }

    @FunctionalInterface
    private interface RawColumns { int[] get(int x, int z); }

    private static int[] firstContainment(int x, int z, RawColumns raw) {
        return contain(raw.get(x, z), raw.get(x - 1, z), raw.get(x + 1, z), raw.get(x, z - 1), raw.get(x, z + 1));
    }

    private static int[] containedColumn(int x, int z, RawColumns raw) {
        int[] original = raw.get(x, z), column = firstContainment(x, z, raw);
        if (column[1] != NO_WATER || original[1] == NO_WATER) return column;
        // A neighbour can itself dry during containment. Raw-neighbour checks alone miss the resulting one-block
        // shoreline gap. Bevel only that quantisation-sized dry collar; never build a tall artificial retaining wall.
        for (int[] direction : CARDINAL) {
            int[] neighbour = raw.get(x + direction[0], z + direction[1]);
            if (neighbour[1] != column[0] + 1) continue;
            int[] bevel = shoreBevel(column, firstContainment(x + direction[0], z + direction[1], raw));
            if (bevel != column) return bevel;
        }
        return column;
    }

    private static final int[][] CARDINAL = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    static int[] shoreBevel(int[] dry, int[] neighbour) {
        return dry[1] == NO_WATER && neighbour[1] > neighbour[0] && neighbour[1] == dry[0] + 1
                ? new int[]{dry[0] + 1, NO_WATER} : dry;
    }

    /**
     * Applies hydrology (lake plains, river and flood channels, and sea/lake/river water) to an interpolated column
     * height. Done per column, so narrow channels are not smeared. Water is always explicit: {height, waterLevel}.
     */
    private int[] finishColumn(double x, double z, double height, boolean localStreams) {
        Hydrology water = hydrology();
        if (water == null) {
            // unbounded maps have no routed water: everything below sea level is sea
            int h = (int) Math.floor(height);
            return new int[]{h, h < seaLevel - 1 ? seaLevel - 1 : NO_WATER};
        }
        Hydrology.Column column = water.column(x, z, height, localStreams);
        double ground = column.height(), head = column.waterLevel();
        if (head > seaLevel - 1 && head > ground
                && water.waterBody(x, z, true, ground) != Hydrology.WaterBody.LAKE) {
            double mouthHead = Math.min(head, coasts.riverHead(x, z));
            if (mouthHead < head) {
                // Lower the channel bed with the mouth's water surface, so the join neither dams the river nor
                // turns it into a dry shelf. Preserve deeper existing beds.
                ground = Math.min(ground, mouthHead - Math.min(3, head - ground));
                head = mouthHead;
            }
        }
        boolean inlandWater = head > ground && head != seaLevel - 1;
        int carved = (int) Math.floor(inlandWater ? ground : coasts.height(x, z, ground));
        int level = Double.isInfinite(head) ? NO_WATER : (int) Math.floor(head);
        if (!inlandWater && coasts.marineOpening(x, z, carved)) level = Math.max(level, seaLevel - 1);
        return new int[]{carved, level > carved ? level : NO_WATER};
    }

    /** Whether {@link #hydrology} is already worked out (or not needed): asking for it then won't wait for routing. */
    public boolean hydrologyReady() {
        return !shape.bounded() || hydrology != null;
    }

    /** Seas, lakes and rivers, worked out once (lazily) for bounded maps; null for unbounded ones. */
    public @org.jspecify.annotations.Nullable Hydrology hydrology() {
        if (!shape.bounded()) return null;
        Hydrology water = hydrology;
        if (water == null) {
            synchronized (this) {
                water = hydrology;
                if (water == null) {
                    ClimateModel climate = new ClimateModel(this, seaLevel);
                    Geology substrate = new Geology(this, seaLevel);
                    water = new Hydrology(shape, seaLevel, this::sample, climate::humidity, seed ^ 0x52495645L,
                            (x, z) -> {
                                int y = (int) Math.floor(sample(x, z));
                                var rock = net.github.claraworlddom.serilis.common.world.geology.RockType.byIndex(
                                        substrate.column(x, z, y).rockAt(y));
                                return switch (rock) {
                                    case CHALK, SHALE, CLAYSTONE, ROCK_SALT, COAL -> 0.95;
                                    case SANDSTONE, CONGLOMERATE, LIMESTONE, DOLOMITE -> 0.65;
                                    default -> 0.15;
                                };
                            }, this::detailedHeightForWater, structuralRelief());
                    hydrology = water;
                }
            }
        }
        return water;
    }

    /**
     * Height in blocks that structural relief (fold ridges, fault blocks, foreland basins) adds at a column, so the
     * rock layers can be folded and lifted with it. Interpolated from a lattice; 0 before revision 3.
     */
    public double structuralHeight(double x, double z) {
        if (!structuralRelief()) return 0;
        double step = shape.periodicCell(STRUCTURE_STEP), gx = x / step, gz = z / STRUCTURE_STEP;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
        return bilerp(gx - i, gz - j, structureGrid.get(shape.wrapCellX(i, step), 0, j),
                structureGrid.get(shape.wrapCellX(i + 1, step), 0, j),
                structureGrid.get(shape.wrapCellX(i, step), 0, j + 1),
                structureGrid.get(shape.wrapCellX(i + 1, step), 0, j + 1));
    }

    private double computeStructure(int i, int j) {
        double x = i * shape.periodicCell(STRUCTURE_STEP), z = j * (double) STRUCTURE_STEP;
        Vec p = shape.surfacePoint(x, z);
        return boundaries(plates(p), p).structure() * verticalScale;
    }

    /** Base terrain height (before erosion and rivers), for coarse uses such as climate. */
    public double baseHeight(double x, double z) {
        return sample(x, z);
    }

    /**
     * Heights for the 16x16 columns starting at (minX, minZ), which must be multiples of {@link #SAMPLE_STEP}.
     * Gives the same result as {@link #heightAt} for each column, with 25 samples instead of 256 * 4.
     */
    public int[] chunkHeights(int minX, int minZ) {
        return chunkColumns(minX, minZ).heights();
    }

    /** Final heights and river water levels for the 16x16 columns starting at (minX, minZ); see {@link #chunkHeights}. */
    public ChunkColumns chunkColumns(int minX, int minZ) {
        // final grid points from one cell outside the chunk (index -1) to one past it (index 5), so the ring of
        // neighbouring columns needed for containment can be interpolated; each needs its four neighbours' erosion
        // (smoothing), so raw erosion comes from two points out
        int erodedSide = 16 / SAMPLE_STEP + 3, rawSide = erodedSide + 2;
        double[][] parts = new double[rawSide * rawSide][];
        for (int i = 0; i < rawSide; i++) {
            for (int j = 0; j < rawSide; j++) {
                parts[i * rawSide + j] = erodedParts(minX + (i - 2) * SAMPLE_STEP, minZ + (j - 2) * SAMPLE_STEP);
            }
        }
        double[] samples = new double[erodedSide * erodedSide];
        for (int i = 0; i < erodedSide; i++) {
            for (int j = 0; j < erodedSide; j++) {
                int c = (i + 1) * rawSide + (j + 1);
                samples[i * erodedSide + j] = smoothedHeight(parts[c], parts[c - rawSide], parts[c + rawSide], parts[c - 1], parts[c + 1]);
            }
        }
        // Lazy extra halo for inspecting a neighbour's containment. Usually only the original one-column ring is
        // evaluated. The final ring heights include the same shoreline bevels as standalone columns.
        int[][] raw = new int[22 * 22][];
        RawColumns lookup = (x, z) -> {
            int at = (x + 3) * 22 + z + 3;
            if (raw[at] != null) return raw[at];
            int i = Math.floorDiv(x, SAMPLE_STEP) + 1;
            double fx = Math.floorMod(x, SAMPLE_STEP) / (double) SAMPLE_STEP;
            int j = Math.floorDiv(z, SAMPLE_STEP) + 1;
            double fz = Math.floorMod(z, SAMPLE_STEP) / (double) SAMPLE_STEP;
            return raw[at] = rawColumn(minX + x, minZ + z, fx, fz,
                    samples[i * erodedSide + j], samples[(i + 1) * erodedSide + j],
                    samples[i * erodedSide + j + 1], samples[(i + 1) * erodedSide + j + 1]);
        };
        int[] heights = new int[256], waterLevels = new int[256], ringHeights = new int[18 * 18];
        for (int x = -1; x <= 16; x++) {
            for (int z = -1; z <= 16; z++) {
                int[] column = containedColumn(x, z, lookup);
                ringHeights[(x + 1) * 18 + z + 1] = column[0];
                if (x >= 0 && x < 16 && z >= 0 && z < 16) {
                    heights[x * 16 + z] = column[0];
                    waterLevels[x * 16 + z] = column[1];
                }
            }
        }
        return new ChunkColumns(heights, waterLevels, ringHeights);
    }

    /** Height at one point, without grid interpolation (for previews; generation uses {@link #chunkColumns}). */
    public double sampleHeight(double x, double z) {
        return sampleColumn(x, z)[0];
    }

    /** {height, waterLevel} at one point without grid interpolation (for previews). */
    public int[] sampleColumn(double x, double z) {
        return finishColumn(x, z, erodedSample(x, z), false);
    }

    /** Base height plus erosion, with the gradient from the neighbouring grid points. */
    double erodedSample(double x, double z) {
        return erodedParts(x, z)[1];
    }

    /** {base height, eroded height} at a grid point. */
    private double[] erodedParts(double x, double z) {
        double ix = x / SAMPLE_STEP, iz = z / SAMPLE_STEP;
        return ix == Math.floor(ix) && iz == Math.floor(iz) ? erosionSamples.get((int) ix, 0, (int) iz)
                : computeErodedParts(x, z);
    }

    /** The same physical mask is used at every surface sampling level; it is not a routed watercourse. */
    public double erosionPosition(double x, double z) {
        double gx = x / SAMPLE_STEP, gz = z / SAMPLE_STEP;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
        return bilerp(gx - i, gz - j, erosionSamples.get(i, 0, j)[2], erosionSamples.get(i + 1, 0, j)[2],
                erosionSamples.get(i, 0, j + 1)[2], erosionSamples.get(i + 1, 0, j + 1)[2]);
    }

    /**
     * A grid point's final height: its base plus its erosion offset averaged 2:1:1:1:1 with the four neighbouring
     * grid points' offsets. Gullies are at least 10 grid steps wide, but where the flow direction is poorly defined
     * the offset can spike at a single grid point, which interpolation turns into a knife-edge blade.
     */
    private static double smoothedHeight(double[] centre, double[] west, double[] east, double[] north, double[] south) {
        double offset = (2 * (centre[1] - centre[0]) + (west[1] - west[0]) + (east[1] - east[0])
                + (north[1] - north[0]) + (south[1] - south[0])) / 6;
        return centre[0] + offset;
    }

    /**
     * Downhill flow gradient {gx, gz, coherence} of the broad surface, smooth at the scale of the gullies: central differences
     * over +-{@value #FLOW_STEP} blocks on a {@value #FLOW_STEP}-block lattice, interpolated. A gradient taken over
     * a few blocks flips across every kink of the boundary profiles, and in the largest gully octave a flipped
     * direction shifts the stripes by a whole gully: a cliff, which reads as a thin wall.
     */
    private double[] flowGradient(double x, double z) {
        // Catmull-Rom over 4x4 lattice points: the direction's rate of change is continuous too (with bilinear
        // weights it kinks at every lattice line, and the gully stripes crease along it in straight lines)
        double gx = x / FLOW_STEP, gz = z / FLOW_STEP;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
        double fx = gx - i, fz = gz - j;
        double rx = 0, rz = 0, energy = 0, absoluteWeight = 0;
        for (int dj = -1; dj <= 2; dj++) {
            double wz = catmullRom(fz, dj);
            double row0 = 0, row1 = 0;
            for (int di = -1; di <= 2; di++) {
                double[] v = flowCache.get(i + di, 0, j + dj);
                double wx = catmullRom(fx, di);
                row0 += wx * v[0];
                row1 += wx * v[1];
                double weight = Math.abs(wx * wz);
                energy += weight * (v[0] * v[0] + v[1] * v[1]);
                absoluteWeight += weight;
            }
            rx += wz * row0;
            rz += wz * row1;
        }
        // Opposing slopes cancel near crests/saddles: stripe orientation is unreliable there even when the
        // remaining gradient is nonzero. Reuse this traversal to fade erosion rather than raising a narrow fin.
        double coherence = energy > 1e-12 ? Math.clamp((rx * rx + rz * rz) * absoluteWeight / energy, 0, 1) : 0;
        return new double[]{rx, rz, coherence};
    }

    /** Catmull-Rom weight of lattice point {@code offset} (-1..2) at fraction {@code t} of the cell from point 0. */
    private static double catmullRom(double t, int offset) {
        return switch (offset) {
            case -1 -> ((-t + 2) * t - 1) * t / 2;
            case 0 -> ((3 * t - 5) * t * t + 2) / 2;
            case 1 -> ((-3 * t + 4) * t + 1) * t / 2;
            default -> (t - 1) * t * t / 2;
        };
    }

    private double[] computeFlow(int i, int j) {
        double x = i * (double) FLOW_STEP, z = j * (double) FLOW_STEP;
        // Planet-scale slopes become almost flat on huge maps. Retain physical local drainage directions there
        // rather than letting a continent's rescaled wavelength disable every local gully octave.
        double local = 1 - Math.min(1, 1 / scales.planetFactor());
        Sample w = sampleParts(x - FLOW_STEP, z), e = sampleParts(x + FLOW_STEP, z);
        Sample n = sampleParts(x, z - FLOW_STEP), s = sampleParts(x, z + FLOW_STEP);
        double west = TerrainNoise.lerp(local, w.broad(), w.height()), east = TerrainNoise.lerp(local, e.broad(), e.height());
        double north = TerrainNoise.lerp(local, n.broad(), n.height()), south = TerrainNoise.lerp(local, s.broad(), s.height());
        return new double[]{(east - west) / (2 * FLOW_STEP), (south - north) / (2 * FLOW_STEP)};
    }

    /**
     * Erodes {@code height}, with gullies following the smoothed regional slope ({@link #flowGradient}), not every
     * small bump, which would make their direction twitch.
     */
    private double[] computeErodedParts(double x, double z) {
        double height, smoothLand = 0;
        if (landStyle != null) {
            Sample parts = sampleParts(x, z);
            double raw = parts.height();
            height = glaciationStrength == 0 ? raw : TerrainNoise.lerp(glaciationStrength, raw, glaciers.sample(x, z, raw).height());
            smoothLand = parts.smooth();
        } else {
            height = sample(x, z);
        }
        double[] flow = flowGradient(x, z);
        double gx = flow[0], gz = flow[1];
        // gullies on land only, fading out towards the coast; deeper with taller relief
        double land = smoothstep((height - seaLevel) / (12 * Math.sqrt(verticalScale)));
        // on near-vertical broad slopes (volcanic island flanks) gullies add nothing and their direction swings fast
        double broadSlope = Math.sqrt(gx * gx + gz * gz);
        double steepFade = Math.clamp(1.6 - broadSlope, 0, 1);
        // under water, only continental slopes get gullies: submarine canyons cut by sediment flows
        double canyons = 0.6 * smoothstep((seaLevel - 15 - height) / 25) * smoothstep((broadSlope - 0.06) / 0.12);
        double strength = Math.max(land, canyons) * steepFade * Math.min(1, Math.sqrt(verticalScale) / 2)
                * erosionStrength * smoothstep(flow[2]);
        if (strength > 0.01) strength *= 1.2 - 0.6 * resistance(x, z);
        // (revision 13+) worn plains are barely dissected
        if (smoothLand > 0) strength *= 1 - 0.55 * smoothLand;
        ErosionFilter.Sample result = erosion.sample(x, z, gx, gz, strength);
        double eroded = height + result.displacement();
        // gullies never cut land below sea level (sea-level pits far inland), and canyons never build islands
        double finalHeight = height >= seaLevel ? Math.max(eroded, seaLevel) : Math.min(eroded, Math.max(height, seaLevel - 4));
        return new double[]{height, finalHeight, result.position()};
    }

    /**
     * One sample point: the full height, and the broad surface (regions and plate boundaries only, without mountain
     * relief, hills and seabed noise) that the erosion filter takes its flow direction from.
     */
    record Sample(double height, double broad, double edifice, double smooth) {
        Sample(double height, double broad, double edifice) {
            this(height, broad, edifice, 0);
        }
    }

    /** Raw height at one sample point. */
    double sample(double x, double z) {
        double raw = sampleParts(x, z).height();
        return glaciationStrength == 0 ? raw : TerrainNoise.lerp(glaciationStrength, raw, glaciers.sample(x, z, raw).height());
    }

    Sample sampleParts(double x, double z) {
        return sampleParts(x, z, null, true);
    }

    /** Indices into the optional stage array filled by {@link #sampleParts(double, double, double[])}. */
    private static final int PART_REGIONS = 0, PART_BOUNDARY = 1, PART_MOUNTAINS = 2, PART_HILLS = 3, PART_TERRACES = 4,
            PART_STRUCTURE = 5, PART_VOLCANO = 6, PART_COUNT = 7;

    /**
     * @param parts if not null, receives each stage's contribution in blocks (see the {@code PART_} indices); only
     *              diagnostics pass one, so the generation path stays unchanged
     */
    private Sample sampleParts(double x, double z, double @org.jspecify.annotations.Nullable [] parts, boolean withVolcanoes) {
        Vec p = shape.surfacePoint(x, z);
        double[] regions = blendedRegions(surfaceWarp(p, REGION_WARP_SCALE, REGION_WARP, 3, SALT_REGION_WARP));
        double elevation = regions[0];
        if (regions[1] > 0.01) {
            // hotspot: a raised seamount field with separate volcanic islands, fading out towards the region edge
            double islands = smoothstep((noise.fbm(p, ISLAND_SCALE * 0.8, 3, SALT_ISLANDS + 50) - 0.2) / 0.2);
            elevation += regions[1] * (25 + 60 * islands);
        }

        PlateNeighbourhood hood = plates(p);
        double crust = coastalCrust(hood, p);
        double coastBlend = 0.85 * (1 - smoothstep(Math.abs(crust) / 0.45));
        double coastDatum = -36 + 54 * smoothstep((crust + 0.18) / 0.36);
        elevation = TerrainNoise.lerp(coastBlend, elevation, coastDatum);
        BoundaryEffect boundary = boundaries(hood, p);
        elevation += boundary.elevation();
        // revision 13+: regional coast style and land texture (see LandStyle)
        LandStyle.Coast coast = null;
        double smoothLand = 0, roughLand = 0;
        if (landStyle != null) {
            double shield = regions[4 + LandformRecipe.WORN_SHIELD.ordinal()], clastic = regions[4 + LandformRecipe.CLASTIC_BASIN.ordinal()];
            double texture = landStyle.texture(p, boundary.mountain(), shield, clastic);
            smoothLand = LandStyle.smoothWeight(texture);
            roughLand = LandStyle.roughWeight(texture);
            double near = LandStyle.coastReach(elevation);
            if (near > 0) coast = landStyle.coast(p, shape.latitude(x, z), boundary.mountain(), shield, clastic, near);
            double gain = LandStyle.textureGain(smoothLand, roughLand);
            if (coast != null) gain = TerrainNoise.lerp(near, gain, coast.shortGain());
            elevation += regionalRelief(p, gain);
            elevation = coast != null ? coast.shoreface(elevation) : elevation + SHOREFACE_STEP * Math.tanh(elevation / SHOREFACE_WIDTH);
        } else if (planetScaleRelief()) {
            elevation += regionalRelief(p);
            // the shoreface: waves plane shoals down to wave base and coastal plains build up just above the sea, so
            // little ground lies within a few metres of sea level and the coast is a line, not a land/water maze
            elevation += SHOREFACE_STEP * Math.tanh(elevation / SHOREFACE_WIDTH);
        }
        double broad = elevation;
        // structural ridges and basins stay out of the broad surface: gullies keep draining across the belt
        if (structuralRelief()) elevation += boundary.structure();
        // seamounts rise only from the deep ocean floor
        double deep = 1 - smoothstep((elevation + 40) / 30);
        if (deep > 0) elevation += deep * seamounts(x, z);

        double land = smoothstep((elevation + 10) / 30);
        // land character: plains, rolling hills, uplands, and terraced plateaus, varying slowly across continents
        double character = noise.fbm(p, CHARACTER_SCALE, 2, SALT_CHARACTER);
        double plains = 1 - smoothstep((character + 0.35) / 0.25);
        double uplands = smoothstep((character - 0.1) / 0.25);
        double plateau = smoothstep((character - 0.38) / 0.18) * land;
        double hillScale = 0.2 * plains + (1 - plains) * (1 + 1.4 * uplands);
        double recipeWeight = land * (1 - Math.min(1, boundary.mountain() * 2));
        double hillWavelength = TerrainNoise.lerp(recipeWeight, 220, regions[2]);
        double hillAmplitude = TerrainNoise.lerp(recipeWeight, 1, regions[3]);
        double hillNoise = planetScaleRelief() ? blendedHills(p, regions, recipeWeight) : noise.fbm(p, hillWavelength, 4, SALT_HILLS);
        // (rough country around the mountain belts, not on them: their own relief stays as it was)
        if (landStyle != null) hillNoise = landStyle.hills(p, hillNoise, smoothLand * land,
                roughLand * land * (1 - Math.min(1, boundary.mountain() * 2)));
        double hills = hillNoise * hillAmplitude * (3 + 14 * land) * TerrainNoise.lerp(land, 1, hillScale);
        double mountains = 0, spineRelief = 0;
        if (boundary.mountain() > 0.01) {
            double relief = mountainRelief(p, hood.hit().edgeDistance());
            // in a fold-and-thrust belt the cover is folded into orderly parallel ridges rather than chaotic peaks
            if (structuralRelief()) relief *= 1 - 0.75 * Math.min(1, boundary.folds());
            if (structuralRelief() && boundary.spine() > 0.01) {
                // a continuous main divide along the range axis, with the ridged peaks rising out of it
                double withSpine = smoothMax(relief, SPINE_FLOOR * boundary.spine(), 0.12);
                spineRelief = boundary.mountain() * (withSpine - relief) * 140;
                relief = withSpine;
            }
            mountains = boundary.mountain() * relief * 140;
        }
        // Mature interior uplands retain broad worn ridges, rather than borrowing active-belt pinnacles.
        double maturity = smoothstep((noise.fbm(p, scales.planet(1800), 2, SALT_CHARACTER + 80) - 0.05) / 0.3);
        double worn = land * uplands * maturity * (1 - Math.min(1, boundary.mountain() * 2));
        if (worn > 0.01) mountains += 28 * worn * Math.pow(noise.ridged(p, 650, 3, SALT_MOUNTAINS + 90), 0.65);
        // sea floor: abyssal hills aligned with spreading, plus small-scale roughness
        // (revision 11+: abyssal hills only on the deep ocean floor, like the seamounts; shelves and lowlands are smooth)
        double fabric = !planetScaleRelief() ? boundary.fabric() : deep * (1 - land) > 1e-3 ? deep * blendedFabric(hood, p) : 0;
        double seabed = (1 - land) * (fabric * 9 + noise.fbm(p, 90, 3, SALT_SEABED) * 3);
        double roughness = Math.sqrt(verticalScale);
        if (planetScaleRelief()) {
            // Coastal plains and the inner shelf are built of young sediment, which buries the older hills: near sea
            // level the hills flatten, so the shore follows the broad (fractal) surface instead of every hilltop.
            double nearSea = 1 - smoothstep(Math.abs(elevation * verticalScale) / (COASTAL_PLAIN_RELIEF * roughness));
            // (revision 13+: how much is buried depends on the coast's style)
            double burial = coast != null ? coast.burial() : 0.75;
            hills *= 1 - burial * nearSea;
            seabed *= 1 - burial * nearSea;
        }
        double height = seaLevel + (elevation + mountains) * verticalScale + (hills + seabed) * roughness;
        double terraces = 0;
        if (plateau > 0 && height > seaLevel) {
            // stepped plateaus with escarpments: a smooth staircase, steep at each step's edge
            // Terrace the broad plateau structure, not every local hill: the latter made concentric exposure rings.
            double step = TERRACE_STEP * roughness, relative = Math.max(0, elevation * verticalScale);
            double level = Math.floor(relative / step), f = relative / step - level;
            double terraced = (level + f * f * f * f) * step;
            terraces = plateau * (terraced - relative);
            height += terraces;
        }
        // revision 13+: inselbergs, kopjes, mesas and buttes on land away from the mountain belts
        double rockForms = 0;
        if (landStyle != null && height > seaLevel + 3 && boundary.mountain() < 0.5) {
            // not in the sea, nor on the young sediment of coastal plains
            double ground = smoothstep((height - seaLevel - 3) / 12);
            double layered = regions[4 + LandformRecipe.BEDDED_UPLAND.ordinal()] + regions[4 + LandformRecipe.CLASTIC_BASIN.ordinal()];
            double rounded = regions[4 + LandformRecipe.WORN_SHIELD.ordinal()] + 0.12 * regions[4 + LandformRecipe.MIXED.ordinal()];
            rockForms = landStyle.forms(x, z, rounded, layered, null) * ground * (1 - 2 * boundary.mountain()) * roughness / 2;
            height += rockForms;
        }
        if (parts != null) {
            parts[PART_REGIONS] = seaLevel + (broad - boundary.elevation()) * verticalScale;
            parts[PART_BOUNDARY] = boundary.elevation() * verticalScale;
            parts[PART_MOUNTAINS] = mountains * verticalScale;
            // seamounts are part of the ocean-floor detail
            parts[PART_HILLS] = (elevation - broad - (structuralRelief() ? boundary.structure() : 0)) * verticalScale
                    + (hills + seabed) * roughness;
            parts[PART_TERRACES] = terraces + rockForms;
            // structure: fold ridges, fault blocks, basins and the crest spine (also included in the mountain part)
            parts[PART_STRUCTURE] = ((structuralRelief() ? boundary.structure() : 0) + spineRelief) * verticalScale;
            parts[PART_MOUNTAINS] += (structuralRelief() ? boundary.structure() : 0) * verticalScale;
        }
        // volcanic edifices (revision 5+) sit on top of everything, and in the broad surface too, so gullies radiate
        double edifice = withVolcanoes && volcanoes != null ? volcanoes.apply(x, z, height) - height : 0;
        if (parts != null) parts[PART_VOLCANO] = edifice;
        return new Sample(height + edifice, seaLevel + broad * verticalScale + edifice, edifice, smoothLand);
    }

    /**
     * Hill noise blended across landform recipes (revision 11+): each recipe's hills at its own fixed wavelength, the
     * noises mixed by the recipes' weights (normalised so the mix keeps the same spread). Before, one noise was sampled
     * at the blended wavelength. Noise at p / wavelength, with p the point on the planet, shifts by |p| times the
     * wavelength's relative change: on an Earth-sized planet (|p| about 6 million blocks) a blend across a region
     * edge squeezed the noise about 30-fold along the blend direction, into parallel streaks hundreds of blocks
     * long, all running the same way.
     *
     * @param recipeWeight how much the recipes apply (the rest is the mixed recipe's default hills)
     */
    private double blendedHills(Vec p, double[] regions, double recipeWeight) {
        LandformRecipe[] recipes = LandformRecipe.values();
        double sum = 0, squares = 0;
        for (int k = 0; k < recipes.length; k++) {
            double w = recipeWeight * regions[4 + k] + (recipes[k] == LandformRecipe.MIXED ? 1 - recipeWeight : 0);
            if (w < 1e-3) continue;
            sum += w * noise.fbm(p, recipes[k].wavelength, 4, SALT_HILLS);
            squares += w * w;
        }
        return squares > 0 ? sum / Math.sqrt(squares) : 0;
    }

    /** Shoreface steepening (revision 11+), elevation units: how far ground is pushed away from sea level, and over what. */
    static final double SHOREFACE_STEP = 3, SHOREFACE_WIDTH = 2;
    /** Blocks (times the root of the vertical scale) above and below sea level over which coastal sediment buries hills. */
    static final double COASTAL_PLAIN_RELIEF = 6;
    /** Shortest regional-relief wavelength (blocks): local hills and mountains cover everything shorter. */
    static final double REGIONAL_MIN_WAVELENGTH = 1024;
    /** Regional relief of the longest octave (elevation units), and the gain per halving of the wavelength. */
    static final double REGIONAL_AMPLITUDE = 5, REGIONAL_GAIN = 0.6;

    /**
     * Regional relief (revision 11+), in elevation units: the undulation of the land and sea floor between the size of
     * local hills and that of geological provinces. Province-scale sizes grow with the planet but local hills do not,
     * so on large planets the scales in between were empty, and lowlands and shelves lay dead flat for tens of
     * kilometres with coastlines that were smooth arcs. Real relief is roughly self-affine over this range (amplitude
     * growing as wavelength^0.7 or so, which gives coastlines of fractal dimension about 1.25, as measured for real
     * ones by Mandelbrot and Richardson). The octaves run from half a province down to
     * {@link #REGIONAL_MIN_WAVELENGTH}, so the reference planet, whose provinces are smaller, gets none.
     */
    private double regionalRelief(Vec p) {
        double sum = 0, amplitude = REGIONAL_AMPLITUDE;
        int octave = 0;
        for (double wavelength = REGION_SPACING / 2; wavelength >= REGIONAL_MIN_WAVELENGTH / 2; wavelength /= 2.03, octave++) {
            // fade the shortest octave in, so planets of every size get continuous amounts
            double weight = Math.min(1, Math.log(wavelength / (REGIONAL_MIN_WAVELENGTH / 2)) / Math.log(2.03));
            sum += weight * amplitude * noise.noise(p.x() / wavelength, p.y() / wavelength, p.z() / wavelength, SALT_REGIONAL + octave * 1013);
            amplitude *= REGIONAL_GAIN;
        }
        return sum;
    }

    /** Regional relief's octaves shorter than this (blocks) take the coast/texture gain (revision 13+). */
    static final double REGIONAL_SHORT_WAVELENGTH = 24_000;

    /**
     * {@link #regionalRelief(Vec)} with the octaves below {@link #REGIONAL_SHORT_WAVELENGTH} multiplied by
     * {@code shortGain} (revision 13+), phased in over two octaves: smooth plains and strands lose the small inlets,
     * islands and knolls, archipelagos and rough country gain them.
     */
    private double regionalRelief(Vec p, double shortGain) {
        double sum = 0, amplitude = REGIONAL_AMPLITUDE;
        int octave = 0;
        for (double wavelength = REGION_SPACING / 2; wavelength >= REGIONAL_MIN_WAVELENGTH / 2; wavelength /= 2.03, octave++) {
            double weight = Math.min(1, Math.log(wavelength / (REGIONAL_MIN_WAVELENGTH / 2)) / Math.log(2.03));
            double shortness = Math.clamp(Math.log(REGIONAL_SHORT_WAVELENGTH / wavelength) / Math.log(4), 0, 1);
            weight *= 1 + (shortGain - 1) * shortness;
            sum += weight * amplitude * noise.noise(p.x() / wavelength, p.y() / wavelength, p.z() / wavelength, SALT_REGIONAL + octave * 1013);
            amplitude *= REGIONAL_GAIN;
        }
        return sum;
    }

    /** Scattered seamounts (in elevation units), some flat-topped like guyots, on a coarse cell grid. */
    private double seamounts(double x, double z) {
        double cellSize = shape.periodicCell(SEAMOUNT_CELL);
        int cx = (int) Math.floor(x / cellSize), cz = (int) Math.floor(z / SEAMOUNT_CELL);
        double total = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                long h = noise.hash(shape.wrapCellX(cx + dx, cellSize), 7, cz + dz, SALT_SEAMOUNT);
                // seamounts cluster in volcanic provinces, leaving open abyssal plains between them
                double cellX = (cx + dx + 0.5) * cellSize, cellZ = (cz + dz + 0.5) * SEAMOUNT_CELL;
                double province = smoothstep(noise.fbm(shape.surfacePoint(cellX, cellZ), 5000, 2, SALT_SEAMOUNT + 1) * 2.5);
                if (TerrainNoise.unit(h) >= SEAMOUNT_CHANCE * province) continue;
                long h2 = TerrainNoise.mix(h);
                double mx = (cx + dx + 0.2 + 0.6 * TerrainNoise.unit(h2)) * cellSize;
                double mz = (cz + dz + 0.2 + 0.6 * TerrainNoise.unit(TerrainNoise.mix(h2))) * SEAMOUNT_CELL;
                double radius = 150 + 200 * TerrainNoise.unit(TerrainNoise.mix(h2 + 1));
                double distance = Math.sqrt((x - mx) * (x - mx) + (z - mz) * (z - mz));
                if (distance >= radius) continue;
                double peak = 18 + 55 * TerrainNoise.unit(TerrainNoise.mix(h2 + 2));
                double cone = peak * Math.pow(1 - distance / radius, 1.6);
                boolean guyot = TerrainNoise.unit(TerrainNoise.mix(h2 + 3)) < 0.35;
                total += guyot ? Math.min(cone, peak * 0.75) : cone;
            }
        }
        return total;
    }

    /** Blended region values at a point: {elevation, hotspot}. */
    private double[] blendedRegions(Vec w) {
        // nearest region first (3x3x3), then everything within the blend distance (up to 5x5x5, pruned by cell bounds)
        double nearest = Math.sqrt(w.distSq(nearestRegion(w).pos()));
        // projected sites can sit up to half a cell outside their cell box on a sphere
        double reach = nearest + REGION_BLEND + (shape.projection() == WorldShape.Projection.FLAT ? 0 : REGION_SPACING / 2);
        int cx = (int) Math.floor(w.x() / REGION_SPACING), cy = (int) Math.floor(w.y() / REGION_SPACING), cz = (int) Math.floor(w.z() / REGION_SPACING);
        double weightSum = 0, elevation = 0, hotspot = 0, hillScale = 0, hillAmplitude = 0;
        double[] recipeWeights = new double[LandformRecipe.values().length];
        for (int dx = -2; dx <= 2; dx++) {
            double bx = axisDistance(w.x(), cx + dx);
            if (bx > reach) continue;
            for (int dy = -2; dy <= 2; dy++) {
                double by = axisDistance(w.y(), cy + dy);
                if (bx * bx + by * by > reach * reach) continue;
                for (int dz = -2; dz <= 2; dz++) {
                    double bz = axisDistance(w.z(), cz + dz);
                    if (bx * bx + by * by + bz * bz > reach * reach) continue;
                    if (!shape.usesCell(cx + dx, cy + dy, cz + dz, REGION_SPACING)) continue;
                    Region r = region(cx + dx, cy + dy, cz + dz);
                    // weight 1 for the nearest region (and exactly on an edge), falling to 0 at REGION_BLEND farther away
                    double e = (Math.sqrt(w.distSq(r.pos())) - nearest) / REGION_BLEND;
                    if (e >= 1) continue;
                    double weight = 1 - smoothstep(e);
                    weightSum += weight;
                    elevation += weight * r.elevation();
                    hotspot += weight * r.hotspot();
                    LandformRecipe recipe = LandformRecipe.forProvince(erosionGeology.province(new Geology.ProvinceRef(provinceKey(r), r.type())));
                    hillScale += weight * recipe.wavelength;
                    hillAmplitude += weight * recipe.amplitude;
                    recipeWeights[recipe.ordinal()] += weight;
                }
            }
        }
        double[] result = new double[4 + recipeWeights.length];
        result[0] = elevation / weightSum;
        result[1] = hotspot / weightSum;
        result[2] = hillScale / weightSum;
        result[3] = hillAmplitude / weightSum;
        for (int k = 0; k < recipeWeights.length; k++) result[4 + k] = recipeWeights[k] / weightSum;
        return result;
    }

    /** Distance along one axis from a coordinate to a region cell (0 if inside it). */
    private double axisDistance(double v, int cell) {
        double min = cell * REGION_SPACING, max = min + REGION_SPACING;
        return v < min ? min - v : v > max ? v - max : 0;
    }

    /**
     * 0..1 mountain relief: crests parallel to the nearest plate edge (the distance to it is the across-range
     * coordinate), broken up along their length by ridged noise.
     */
    private double mountainRelief(Vec p, double edgeDistance) {
        // domain-warped ridged noise, gathered into massifs of higher peaks; the erosion filter adds the drainage
        Vec warped = noise.warp(p, scales.mountain(900), scales.mountain(230), 2, SALT_MOUNTAINS + 70);
        double peaks = noise.ridged(warped, scales.mountain(340), 5, SALT_MOUNTAINS);
        double massifs = smoothstep(noise.fbm(p, scales.massif(1100), 2, SALT_MOUNTAINS + 80) * 0.6 + 0.5);
        // only a faint, heavily warped grain along the range (smooth, so erosion directions don't jump)
        double grain = 0.5 + 0.5 * Math.cos(2 * Math.PI * (edgeDistance / scales.mountain(420)
                + 2.2 * noise.fbm(p, scales.mountain(520), 2, SALT_MOUNTAINS + 50)));
        return Math.clamp(peaks * (0.55 + 0.6 * massifs) + 0.15 * grain * peaks, 0, 1);
    }

    /**
     * One step of {@link #explain}: what a generation stage did to a column, in blocks.
     *
     * @param value  the stage's contribution (or, for stages marked absolute, the height after it)
     * @param absolute whether {@code value} is a height rather than a change
     */
    public record Stage(String name, double value, boolean absolute, String note) {
    }

    /** The "hills and sea floor" stage of {@link #explain} alone, without routing (tests). */
    double hillsStage(double x, double z) {
        double[] parts = new double[PART_COUNT];
        sampleParts(x, z, parts, false);
        return parts[PART_HILLS];
    }

    /**
     * Diagnostic breakdown of one column into the stages that built it, in generation order: regional datum, plate
     * boundaries, mountain relief, hills and sea floor, plateau terraces, glaciation, erosion, grid smoothing and
     * player-scale detail, then hydrology and the coast. Worked out on demand (about as costly as a few isolated
     * {@link #columnAt} calls); nothing is stored per column. The final stage equals {@link #columnAt}.
     */
    public java.util.List<Stage> explain(int x, int z) {
        java.util.List<Stage> stages = new java.util.ArrayList<>();
        double[] parts = new double[PART_COUNT];
        Sample sample = sampleParts(x, z, parts, true);
        Vec p = shape.surfacePoint(x, z);
        PlateNeighbourhood hood = plates(p);
        BoundaryEffect boundary = boundaries(hood, p);
        stages.add(new Stage("regions", parts[PART_REGIONS], true, "province datum and coastal crust blend"));
        stages.add(new Stage("plate boundaries", parts[PART_BOUNDARY], false,
                String.format(java.util.Locale.ROOT, "%s, edge %.0f blocks away", boundary.kind(), hood.hit().edgeDistance())));
        if (generationRevision >= 3) {
            stages.add(new Stage("structural relief", parts[PART_STRUCTURE], false,
                    String.format(java.util.Locale.ROOT, "spine %.2f, fold belt %.2f", boundary.spine(), boundary.folds())));
        }
        stages.add(new Stage("mountain relief", parts[PART_MOUNTAINS] - parts[PART_STRUCTURE], false,
                String.format(java.util.Locale.ROOT, "strength %.2f", boundary.mountain())));
        stages.add(new Stage("hills and sea floor", parts[PART_HILLS], false, ""));
        stages.add(new Stage("plateau terraces", parts[PART_TERRACES], false, landStyle == null ? "" : "and rock forms"));
        double[] style = landStyleProbe(x, z);
        if (style != null) {
            int dominant = 0;
            for (int k = 1; k < LandStyle.COAST_STYLES; k++) if (style[k] > style[dominant]) dominant = k;
            stages.add(new Stage("land style", 0, false, String.format(java.util.Locale.ROOT,
                    "coast %s %.2f, smooth %.2f, rough %.2f, rock form %.0f, wind activity %.2f supply %.2f steady %.2f",
                    LandStyle.COAST_NAMES[dominant], style[dominant], style[5], style[6], style[7], style[8], style[9], style[10])));
        }
        if (volcanoes != null) {
            String volcano = describeVolcano(x, z);
            stages.add(new Stage("volcanic edifice", parts[PART_VOLCANO], false, volcano == null ? "" : volcano));
        }
        double raw = sample.height();
        stages.add(new Stage("relief", raw, true, String.format(java.util.Locale.ROOT, "broad surface y %.1f", sample.broad())));
        double glaciated = sample(x, z);
        stages.add(new Stage("glaciation", glaciated - raw, false, glaciationStrength == 0 ? "off" : ""));
        double[] eroded = computeErodedParts(x, z);
        stages.add(new Stage("erosion", eroded[1] - eroded[0], false,
                String.format(java.util.Locale.ROOT, "gully position %.2f", eroded[2])));
        double detailed = detailedHeightForWater(x, z);
        stages.add(new Stage("grid and detail", detailed - eroded[1], false, "4-block grid, smoothing, block-scale noise"));
        Hydrology water = hydrology();
        if (water != null) {
            Hydrology.Column hydro = water.column(x, z, detailed);
            stages.add(new Stage("hydrology", hydro.height() - detailed, false, Double.isInfinite(hydro.waterLevel()) ? "dry"
                    : String.format(java.util.Locale.ROOT, "%s, water y %.1f",
                    water.waterBody(x, z, true, hydro.height()).name().toLowerCase(java.util.Locale.ROOT), hydro.waterLevel())));
        }
        int[] column = columnAt(x, z);
        stages.add(new Stage("final column", column[0], true, column[1] == NO_WATER ? "dry" : "water y " + column[1]));
        return stages;
    }

    /** One line for the debug screen. */
    public String describe(int x, int z) {
        Vec p = shape.surfacePoint(x, z);
        PlateNeighbourhood hood = plates(p);
        PlateHit hit = hood.hit();
        Region region = regionAt(x, z);
        return String.format("%s crust, region %s, %s boundary %.0f blocks away",
                hood.crust(hood.nearest(), p) < 0 ? "oceanic" : "continental", region.type().name().toLowerCase(),
                boundaries(hood, p).kind(), hit.edgeDistance());
    }

    /**
     * Domain warp along the surface only: moving points off the surface would make the slice wander through the 3D
     * cell lattice and shatter cells into fragments.
     */
    private Vec surfaceWarp(Vec p, double scale, double amplitude, int octaves, int salt) {
        Vec offset = noise.warp(p, scale, amplitude, octaves, salt).sub(p);
        Vec up = shape.up(p);
        return p.add(offset.sub(up.scale(offset.dot(up))));
    }

    // ---------------------------------------------------------------- math

    private static double gauss(double v, double sigma) {
        return Math.exp(-v * v / (2 * sigma * sigma));
    }

    /** A bell curve with a different width on each side of its peak (for steep and gentle flanks). */
    private static double asymGauss(double v, double sigmaBelow, double sigmaAbove) {
        return gauss(v, v < 0 ? sigmaBelow : sigmaAbove);
    }

    /** A maximum with a rounded join over {@code k}, so a crest floor meets the peaks without a crease. */
    private static double smoothMax(double a, double b, double k) {
        double h = Math.clamp(0.5 + 0.5 * (a - b) / k, 0, 1);
        return TerrainNoise.lerp(h, b, a) + k * h * (1 - h);
    }

    private static double smoothstep(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double bilerp(double fx, double fz, double v00, double v10, double v01, double v11) {
        return TerrainNoise.lerp(fz, TerrainNoise.lerp(fx, v00, v10), TerrainNoise.lerp(fx, v01, v11));
    }
}
