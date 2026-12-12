package net.github.claraworlddom.serilis.common.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.cubic.CubeResidency;
import net.github.claraworlddom.serilis.common.world.cubic.CubeSection;
import net.github.claraworlddom.serilis.common.blocks.HorizontalShapeBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SandType;
import net.github.claraworlddom.serilis.common.world.geology.SoilType;
import net.minecraft.core.Direction;
import net.github.claraworlddom.serilis.common.fluids.MoltenComposition;
import net.github.claraworlddom.serilis.common.fluids.MoltenContents;
import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.blocks.OrganismBlock;
import net.github.claraworlddom.serilis.common.blocks.StromatoliteBlock;
import net.github.claraworlddom.serilis.common.world.geology.StromatoliteForm;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.ColumnProfile;
import net.github.claraworlddom.serilis.common.world.tectonic.Period;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.github.claraworlddom.serilis.common.world.tectonic.SpawnSearch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Util;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Plate-tectonic terrain (see {@link TectonicTerrain}): stone below the terrain surface, water below sea level, and
 * nothing else — no decoration, ores, structures or carvers. Columns outside the configured map are left empty.
 */
public class SLChunkGenerator extends ChunkGenerator {

    private static final Codec<WorldShape.Projection> PROJECTION_CODEC = Codec.STRING.comapFlatMap(
            name -> Arrays.stream(WorldShape.Projection.values())
                    .filter(p -> p.name().equalsIgnoreCase(name)).findFirst()
                    .map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "Unknown projection '" + name + "', expected flat, equirectangular or mercator")),
            p -> p.name().toLowerCase(Locale.ROOT));

    private record RawShape(WorldShape.Projection projection, int width, double aspectRatio) {
    }

    /** "world": {"projection": "equirectangular", "width": 32768, "aspect_ratio": 2.0}; all fields optional. */
    public static final Codec<WorldShape> WORLD_SHAPE_CODEC = RecordCodecBuilder.<RawShape>create(instance -> instance.group(
            PROJECTION_CODEC.optionalFieldOf("projection", WorldShape.Projection.FLAT).forGetter(RawShape::projection),
            // Minecraft's hard world limit is 30M blocks from the centre
            Codec.intRange(0, 59_999_968).optionalFieldOf("width", 0).forGetter(RawShape::width),
            Codec.doubleRange(0.1, 10).optionalFieldOf("aspect_ratio", 1.0).forGetter(RawShape::aspectRatio)
    ).apply(instance, RawShape::new)).flatXmap(raw -> {
        try {
            return DataResult.success(new WorldShape(raw.projection(), raw.width(), raw.aspectRatio()));
        } catch (IllegalArgumentException e) {
            return DataResult.error(e::getMessage);
        }
    }, shape -> DataResult.success(new RawShape(shape.projection(), shape.width(), shape.aspectRatio())));

    public static final Codec<Period> PERIOD_CODEC = Codec.STRING.comapFlatMap(name -> {
        try {
            return DataResult.success(Period.byName(name));
        } catch (IllegalArgumentException e) {
            return DataResult.error(e::getMessage);
        }
    }, Period::serializedName);

    public static final MapCodec<SLChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter((c) -> c.biomeSource), // may need to change later
            Codec.INT.optionalFieldOf("sea_level", 63).forGetter(c -> c.seaLevel),
            // reported to vanilla systems; should match the dimension type the generator is used in
            Codec.intRange(DimensionType.MIN_Y, DimensionType.MAX_Y).optionalFieldOf("min_y", -64).forGetter(c -> c.minY),
            Codec.intRange(16, DimensionType.Y_SIZE).optionalFieldOf("height", 384).forGetter(c -> c.height),
            Codec.doubleRange(0.1, 16).optionalFieldOf("vertical_scale", 1.0).forGetter(c -> c.verticalScale),
            Codec.doubleRange(0, 2).optionalFieldOf("erosion_strength", 1.0).forGetter(c -> c.erosionStrength),
            WORLD_SHAPE_CODEC.optionalFieldOf("world", WorldShape.UNBOUNDED).forGetter(c -> c.shape),
            Codec.intRange(0, TectonicTerrain.LATEST_REVISION).optionalFieldOf("generator_revision", 0).forGetter(c -> c.generationRevision),
            // the old setting: "alive" (default) or "barren"; read for old worlds, and still written (so a world opened
            // in an older version keeps its life or lack of it as far as that version can tell)
            Codec.STRING.validate(s -> s.equals("alive") || s.equals("barren") ? DataResult.success(s) : DataResult.error(() -> "biosphere: alive or barren"))
                    .optionalFieldOf("biosphere").forGetter(c -> java.util.Optional.of(c.period.barren() ? "barren" : "alive")),
            // the geological period (see Period); absent in old saves, which take theirs from "biosphere"
            PERIOD_CODEC.optionalFieldOf("period").forGetter(c -> java.util.Optional.of(c.period))
    ).apply(instance, instance.stable((biomes, sea, minY, height, vertical, erosion, shape, revision, biosphere, period) ->
            new SLChunkGenerator(biomes, sea, minY, height, vertical, erosion, shape, revision,
                    period.orElseGet(() -> Period.fromBiosphere(biosphere.map("barren"::equals).orElse(false)))))));

    private static final Identifier TERRAIN_RANDOM = Identifier.fromNamespaceAndPath(Serilis.MODID, "terrain");
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final Strategy<BlockState> BLOCK_STATES = Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);

    private final int seaLevel;
    private final int minY;
    private final int height;
    private final double verticalScale;
    private final double erosionStrength;
    private final WorldShape shape;
    private final int generationRevision;
    /** The geological period (the {@code period} setting, formerly {@code biosphere}). */
    private final Period period;
    // Built once per seed; parallel first-chunk requests share routing and cache initialization.
    private volatile @Nullable TerrainSections terrain;

    public SLChunkGenerator(BiomeSource biomeSource, int seaLevel, int minY, int height, double verticalScale, double erosionStrength, WorldShape shape) {
        this(biomeSource, seaLevel, minY, height, verticalScale, erosionStrength, shape, 1);
    }

    public SLChunkGenerator(BiomeSource biomeSource, int seaLevel, int minY, int height, double verticalScale, double erosionStrength, WorldShape shape, int generationRevision) {
        this(biomeSource, seaLevel, minY, height, verticalScale, erosionStrength, shape, generationRevision, false);
    }

    public SLChunkGenerator(BiomeSource biomeSource, int seaLevel, int minY, int height, double verticalScale, double erosionStrength, WorldShape shape,
                            int generationRevision, boolean barren) {
        this(biomeSource, seaLevel, minY, height, verticalScale, erosionStrength, shape, generationRevision, Period.fromBiosphere(barren));
    }

    public SLChunkGenerator(BiomeSource biomeSource, int seaLevel, int minY, int height, double verticalScale, double erosionStrength, WorldShape shape,
                            int generationRevision, Period period) {
        super(biomeSource);
        this.period = period;
        if (height < 16 || height > DimensionType.Y_SIZE || (height & 15) != 0 || (minY & 15) != 0
                || minY < DimensionType.MIN_Y || (long)minY + height > (long)DimensionType.MAX_Y + 1)
            throw new IllegalArgumentException("Terran height exceeds the currently supported bounded coordinate format");
        this.seaLevel = seaLevel;
        this.minY = minY;
        this.height = height;
        this.verticalScale = verticalScale;
        this.erosionStrength = erosionStrength;
        this.shape = shape;
        this.generationRevision = generationRevision;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    public WorldShape shape() {
        return shape;
    }

    public int generationRevision() { return generationRevision; }

    public SLChunkGenerator withShape(WorldShape shape) {
        return new SLChunkGenerator(biomeSource, seaLevel, minY, height, verticalScale, erosionStrength, shape, generationRevision, period);
    }

    /** The same world with an alive (Cenozoic) or barren (Tonian) biosphere. */
    public SLChunkGenerator withBiosphere(boolean barren) {
        return withPeriod(Period.fromBiosphere(barren));
    }

    /** The same world in another geological period. */
    public SLChunkGenerator withPeriod(Period period) {
        return new SLChunkGenerator(biomeSource, seaLevel, minY, height, verticalScale, erosionStrength, shape, generationRevision, period);
    }

    /** No plants, animals or fungi have ever lived ({@link Period#barren}). */
    public boolean barren() {
        return period.barren();
    }

    public Period period() {
        return period;
    }

    public double verticalScale() {
        return verticalScale;
    }

    public double erosionStrength() {
        return erosionStrength;
    }

    /** The seed the terrain uses, derived from the world seed, so every world gets its own planet. */
    public static long terrainSeed(RandomState random) {
        return random.getOrCreateRandomFactory(TERRAIN_RANDOM).at(0, 0, 0).nextLong();
    }

    /**
     * The terrain a world with this seed will get, without a running server (for the world creation preview).
     * Builds the RandomState exactly as {@code ChunkMap} does for generators that are not noise-based.
     */
    public TerrainSections terrainForSeed(HolderGetter<NormalNoise> noises, long worldSeed) {
        RandomState random = RandomState.create(noises, worldSeed, false, Blocks.STONE.defaultBlockState(), 63, NoiseRouterData.none());
        return createTerrain(terrainSeed(random));
    }

    public TerrainSections terrainForSeed(HolderGetter<NormalNoise> noises, long worldSeed, int climateCacheCells, int caveCacheRegions) {
        RandomState random = RandomState.create(noises, worldSeed, false, Blocks.STONE.defaultBlockState(), 63, NoiseRouterData.none());
        TectonicTerrain terrain = new TectonicTerrain(terrainSeed(random), getSeaLevel(), shape, verticalScale, erosionStrength, 1, generationRevision, period);
        ClimateModel climate = climateCacheCells == 0 ? new ClimateModel(terrain, getSeaLevel())
                : new ClimateModel(terrain, getSeaLevel(), climateCacheCells);
        return new TerrainSections(terrain, climate, getSeaLevel(), caveCacheRegions);
    }

    private TerrainSections createTerrain(long terrainSeed) {
        TectonicTerrain terrain = new TectonicTerrain(terrainSeed, getSeaLevel(), shape, verticalScale, erosionStrength, 1, generationRevision, period);
        return new TerrainSections(terrain, new ClimateModel(terrain, getSeaLevel()), getSeaLevel());
    }

    private TerrainSections terrain(RandomState random) {
        long seed = terrainSeed(random);
        TerrainSections current = this.terrain;
        if (current == null || current.terrain().seed() != seed) {
            synchronized (this) {
                current = this.terrain;
                if (current == null || current.terrain().seed() != seed) this.terrain = current = createTerrain(seed);
            }
        }
        return current;
    }

    /** This world's terrain, geology and climate (built lazily; for probes and other tools). */
    public TerrainSections terrainSections(RandomState random) {
        return terrain(random);
    }

    /** The climate of this world (built lazily alongside the terrain). */
    public ClimateModel climate(RandomState random) {
        return terrain(random).climate();
    }

    /** The climate for a given terrain (also used by the world creation preview). */
    public ClimateModel climateFor(TerrainSections terrain) {
        return terrain.climate();
    }

    // packed material id -> block state, filled on first use (blocks aren't registered when this class loads)
    private static volatile BlockState @Nullable [] blockTable;
    private volatile CubeResidency cubeResidency;

    public CubeResidency cubeResidency() {
        CubeResidency current = cubeResidency;
        if (current == null) synchronized (this) {
            current = cubeResidency;
            if (current == null) cubeResidency = current = new CubeResidency(SerilisConfig.residentCubes());
        }
        return current;
    }

    public String cubeFingerprint(RandomState random) {
        // Existing revisions are save-format contracts for procedural cubes. Preserve their algorithms when adding
        // a revision; changing an existing one requires materializing those cubes or an explicit migration.
        return "terran:"+generationRevision+":"+terrainSeed(random)+":"+seaLevel+":"+shape.projection()+":"+shape.width()+":"
                +Double.toHexString(shape.aspectRatio())+":"+Double.toHexString(verticalScale)+":"+Double.toHexString(erosionStrength);
    }
    public LevelChunkSection generateCube(RandomState random,net.github.claraworlddom.serilis.common.world.cubic.CubeRegionStore.Position pos,
            net.minecraft.world.level.chunk.PalettedContainerRO<Holder<Biome>> biomes) {
        TerrainSections terrain=terrain(random);
        return fillSection(terrain,terrain.footprint(pos.x(),pos.z()),pos.y(),new LevelChunkSection(new PalettedContainer<>(AIR,BLOCK_STATES),biomes));
    }
    public Set<BlockState> cubePalette(RandomState random,net.github.claraworlddom.serilis.common.world.cubic.CubeRegionStore.Position pos) {
        return possibleCubeBlocks(terrain(random).footprint(pos.x(),pos.z()),pos.y());
    }

    private static Set<BlockState> possibleCubeBlocks(TerrainSections.Footprint footprint,int sectionY) {
        Set<BlockState> states=new java.util.HashSet<>();
        int minY=sectionY*16;
        for(int x=0;x<16;x++)for(int z=0;z<16;z++)footprint.column(x,z).anyMaterial(minY,minY+15,material->{
            states.add(materialBlock(material)); return false;
        });
        return Set.copyOf(states);
    }

    /** The block for a packed terrain material (see {@link TerrainSections.Material#with}). */
    public BlockState blockFor(int material) {
        return materialBlock(material);
    }

    /** {@link #blockFor} without a generator (the table is the same for every world). */
    public static BlockState materialBlock(int material) {
        BlockState[] table = blockTable;
        if (table == null) blockTable = table = buildBlockTable();
        return material >= 0 && material < table.length && table[material] != null ? table[material] : STONE;
    }

    private static BlockState[] buildBlockTable() {
        BlockState[] table = new BlockState[Math.max(Math.max(TerrainSections.Material.BOULDER.with((RockType.values().length - 1) | 3 << 5),
                TerrainSections.Material.DEPOSIT.with(Deposit.values().length - 1)), TerrainSections.Material.LIFE.with(Organism.values().length * 2 - 1)) + 1];
        table[TerrainSections.Material.AIR.id()] = AIR;
        table[TerrainSections.Material.WATER.id()] = WATER;
        table[TerrainSections.Material.SNOW.id()] = Blocks.SNOW_BLOCK.defaultBlockState();
        table[TerrainSections.Material.ICE.id()] = Blocks.ICE.defaultBlockState();
        table[TerrainSections.Material.PACKED_ICE.id()] = Blocks.PACKED_ICE.defaultBlockState();
        table[TerrainSections.Material.FIRN.id()] = SerilisBlocks.FIRN.get().defaultBlockState();
        for (RockType rock : RockType.values()) {
            SerilisBlocks.RockBlocks blocks = SerilisBlocks.ROCKS.get(rock);
            table[TerrainSections.Material.ROCK.with(rock.ordinal())] = blocks.stone().get().defaultBlockState();
            table[TerrainSections.Material.GRAVEL.with(rock.ordinal())] = blocks.gravel().get().defaultBlockState();
            for (int facing = 0; facing < 4; facing++) {
                table[TerrainSections.Material.LOOSE_ROCK.with(rock.ordinal() | facing << 5)] = blocks.loose().get().defaultBlockState()
                        .setValue(HorizontalShapeBlock.FACING, Direction.from2DDataValue(facing));
                table[TerrainSections.Material.BOULDER.with(rock.ordinal() | facing << 5)] = blocks.boulder().get().defaultBlockState()
                        .setValue(HorizontalShapeBlock.FACING, Direction.from2DDataValue(facing));
            }
        }
        for (SoilType soil : SoilType.values()) {
            table[TerrainSections.Material.SOIL.with(soil.ordinal())] = SerilisBlocks.soil(soil).get().defaultBlockState();
        }
        for (SandType sand : SandType.values()) {
            table[TerrainSections.Material.SAND.with(sand.ordinal())] = SerilisBlocks.SANDS.get(sand).get().defaultBlockState();
        }
        for (MagmaComposition c : MagmaComposition.values()) {
            for (int heat = 0; heat < MagmaComposition.HEAT_STEPS; heat++) {
                table[TerrainSections.Material.MOLTEN.with(c.variant(heat))] = SerilisBlocks.MOLTEN_ROCK.get()
                        .state(new MoltenContents(MoltenComposition.of(c), heat));
            }
            table[TerrainSections.Material.MUSH.with(c.ordinal())] = SerilisBlocks.CRYSTAL_MUSH.get(c).get().defaultBlockState();
        }
        for (Deposit d : Deposit.values()) {
            BlockState state = SerilisBlocks.DEPOSITS.get(d).get().defaultBlockState();
            // nodules only form on the sea floor: generated in the water
            if (d == Deposit.POLYMETALLIC_NODULE) state = state.setValue(net.github.claraworlddom.serilis.common.blocks.FallingShapeBlock.WATERLOGGED, true);
            table[TerrainSections.Material.DEPOSIT.with(d.ordinal())] = state;
        }
        for (Organism o : Organism.values()) {
            BlockState state = SerilisBlocks.ORGANISMS.get(o).get().defaultBlockState();
            table[TerrainSections.Material.LIFE.with(o.ordinal() << 1)] = state;
            table[TerrainSections.Material.LIFE.with(o.ordinal() << 1 | 1)] = state.hasProperty(OrganismBlock.WATERLOGGED)
                    ? state.setValue(OrganismBlock.WATERLOGGED, true) : state;
        }
        return table;
    }

    // ---------------------------------------------------------------- terrain, one 16^3 section at a time

    // replaces fillFromNoise, buildSurface and applyCarvers (merged in 26.x)
    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState random, StructureManager structure, BiomeManager biomeManager, @Nullable WorldGenRegion carverBiomeRegion, Set<Holder<Biome>> possibleBiomes) {
        // chunk steps are dispatched one at a time on a single "worldgen" executor; doing the work there would
        // generate every chunk in sequence. Like vanilla's noise generator, hand it to the parallel worker pool
        return CompletableFuture.supplyAsync(() -> {
            TerrainSections terrain = terrain(random);
            TerrainSections.Footprint footprint = terrain.footprint(chunk.getPos().x(), chunk.getPos().z());
            if (!footprint.anyOnMap()) return chunk;

            // the chunk is just a stack of sections here; each one is filled on its own
            LevelChunkSection[] sections = chunk.getSections();
            for (int index = 0; index < sections.length; index++) {
                int sectionY = chunk.getSectionYFromSectionIndex(index);
                if (SerilisConfig.cubeLoading() && terrain.uniformMaterial(footprint, sectionY) == TerrainSections.MIXED) {
                    int sx = chunk.getPos().x(), sz = chunk.getPos().z();
                    var possible=possibleCubeBlocks(footprint,sectionY);
                    var cube = new CubeSection(cubeResidency(), sections[index].getBiomes(), biomes ->
                            fillSection(terrain, terrain.footprint(sx, sz), sectionY,
                                    new LevelChunkSection(new PalettedContainer<>(AIR, BLOCK_STATES), biomes)),
                            predicate->possible.stream().anyMatch(predicate));
                    if(SerilisConfig.cubicDiskStorage()) {
                        var ref=cubeResidency().proceduralRecord(new net.github.claraworlddom.serilis.common.world.cubic.CubeRegionStore.Position(sx,sectionY,sz));
                        if(ref!=null)cube.reuseRecord(ref);
                    }
                    sections[index]=cube;
                } else sections[index] = fillSection(terrain, footprint, sectionY, sections[index]);
            }
            updateHeightmaps(chunk, terrain, footprint);
            return chunk;
        }, Util.backgroundExecutor().forName("buildTerrain"));
    }

    // ---------------------------------------------------------------- spawn

    private volatile @Nullable ChunkPos spawnOrigin;
    private volatile long spawnOriginSeed;

    /**
     * Where the world's spawn search starts: the nearest temperate, dry, continental ground to the map centre (vanilla
     * then picks a safe block in the chunks around it).
     */
    @Override
    public ChunkPos getOrigin(RandomState random) {
        TerrainSections terrain = terrain(random);
        ChunkPos origin = this.spawnOrigin;
        if (origin == null || spawnOriginSeed != terrain.terrain().seed()) {
            origin = findSpawnOrigin(terrain);
            spawnOrigin = origin;
            spawnOriginSeed = terrain.terrain().seed();
        }
        return origin;
    }

    private ChunkPos findSpawnOrigin(TerrainSections terrain) {
        TectonicTerrain tectonic = terrain.terrain();
        SpawnSearch.Point found = SpawnSearch.find(shape, (x,z) -> isGoodSpawn(terrain, tectonic, x, z));
        if (found != null) return new ChunkPos(found.x() >> 4, found.z() >> 4);
        Serilis.LOGGER.warn("No temperate dry spawn found within the bounded search; using Minecraft's fallback near the origin");
        return ChunkPos.ZERO;
    }

    private boolean isGoodSpawn(TerrainSections terrain, TectonicTerrain tectonic, int x, int z) {
        if (!shape.contains(x, z)) return false;
        // cheap checks first: low land in a continental region
        double base = tectonic.baseHeight(x, z);
        if (base < getSeaLevel() + 3 || base > getSeaLevel() + 180) return false;
        if (tectonic.regionAt(x, z).type() != TectonicTerrain.RegionType.CONTINENTAL) return false;
        ColumnProfile column = terrain.column(x, z);
        if (column.hasWater() || !isDryGround(column.surfaceMaterial())) return false;
        double temperature = terrain.climate().temperature(x, z, column.topNonAirY());
        return temperature > 4 && temperature < 26;
    }

    /** Soil, sand, gravel or bare rock (not snow, ice or water). */
    private static boolean isDryGround(int material) {
        return switch (TerrainSections.Material.kind(material)) {
            case ROCK, GRAVEL, SOIL, SAND -> true;
            default -> false;
        };
    }

    /** Fills one section, returning the section to store (a new single-value one for uniform cubes). */
    private LevelChunkSection fillSection(TerrainSections terrain, TerrainSections.Footprint footprint, int sectionY, LevelChunkSection section) {
        int uniform = terrain.uniformMaterial(footprint, sectionY);
        if (uniform == TerrainSections.Material.AIR.id()) return section; // fresh sections are already air
        if (uniform != TerrainSections.MIXED) {
            // a uniform 16^3 cube: a single-value palette (a few bytes) instead of 4096 stored entries
            return new LevelChunkSection(new PalettedContainer<>(blockFor(uniform), BLOCK_STATES), section.getBiomes());
        }
        // mixed section: per block, locked for the duration as vanilla's noise generator does
        int minY = SectionPos.sectionToBlockCoord(sectionY);
        section.acquire();
        try {
            for (int x = 0; x < TerrainSections.SIZE; x++) {
                for (int z = 0; z < TerrainSections.SIZE; z++) {
                    for (int y = 0; y < TerrainSections.SIZE; y++) {
                        int material = terrain.materialAt(footprint, x, minY + y, z);
                        if (material == LIVING_STROMATOLITE || material == THROMBOLITE) section.setBlockState(x, y, z, stromatolite(terrain, footprint, x, minY + y, z, material), false);
                        else if (material == FOSSIL_STROMATOLITE && minY + y > footprint.column(x, z).height())
                            section.setBlockState(x, y, z, stromatolite(terrain, footprint, x, minY + y, z, material), false);
                        else if (material != TerrainSections.Material.AIR.id()) section.setBlockState(x, y, z, blockFor(material), false);
                    }
                }
            }
        } finally {
            section.release();
        }
        return section;
    }

    // ---------------------------------------------------------------- living stromatolites (benthic)

    private static final int THROMBOLITE = TerrainSections.Material.DEPOSIT.with(Deposit.THROMBOLITE.ordinal());
    private static final int LIVING_STROMATOLITE = TerrainSections.Material.DEPOSIT.with(Deposit.STROMATOLITE.ordinal());
    /**
     * Fossil stromatolite: a full block of cut rock inside the ground (ancient reef beds), a shaped
     * {@link net.github.claraworlddom.serilis.common.blocks.FossilStromatoliteBlock head} where it stands above it (dead
     * heads on a saline lake's old shores). Same material either way, so maps and checksums are unchanged.
     */
    private static final int FOSSIL_STROMATOLITE = TerrainSections.Material.DEPOSIT.with(Deposit.FOSSIL_STROMATOLITE.ordinal());

    /**
     * A living stromatolite shaped as it stands: the reef's growth form (one per region; stemmed for heads reaching the
     * surface of warm, arid shallows: {@link StromatoliteForm#forHead}), joined to the stromatolites
     * above, below and beside it (looked up in the neighbouring chunk's columns at the edges; beside it only where both
     * stand on a full floor, as {@link StromatoliteBlock} joins them), and waterlogged at or
     * under the water's surface. The terrain's materials are unchanged (a stromatolite is still a stromatolite to
     * every map, heightmap and checksum); only the block state is finer. Old chunks keep their full blocks.
     */
    private BlockState stromatolite(TerrainSections terrain, TerrainSections.Footprint footprint, int x, int y, int z, int material) {
        ColumnProfile column = footprint.column(x, z);
        StromatoliteForm form = headForm(terrain, footprint, x, y, z, material);
        BlockState base = material == THROMBOLITE ? SerilisBlocks.DEPOSITS.get(Deposit.THROMBOLITE).get().defaultBlockState()
                : material == LIVING_STROMATOLITE ? SerilisBlocks.DEPOSITS.get(Deposit.STROMATOLITE).get().defaultBlockState()
                : SerilisBlocks.FOSSIL_STROMATOLITE_HEAD.get().defaultBlockState();
        BlockState state = base
                .setValue(StromatoliteBlock.FORM, material == THROMBOLITE ? StromatoliteBlock.Form.DOMAL : StromatoliteBlock.Form.of(form))
                .setValue(StromatoliteBlock.UP, headAt(column, y + 1, material))
                .setValue(StromatoliteBlock.DOWN, headAt(column, y - 1, material))
                .setValue(StromatoliteBlock.WATERLOGGED, column.hasWater() && y <= column.waterLevel());
        // sideways joins only where both stand on a full floor (merged feet, domes grown together; no lintels)
        StromatoliteForm.Floor floor = stromatoliteFloor(terrain, footprint, x, y, z, material);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int nx = x + d.getStepX(), nz = z + d.getStepZ();
            boolean join = floor == StromatoliteForm.Floor.FULL && livingStromatolite(terrain, footprint, nx, y, nz, material)
                    && StromatoliteForm.joins(floor, stromatoliteFloor(terrain, footprint, nx, y, nz, material));
            state = state.setValue(StromatoliteBlock.side(d), join);
        }
        return state;
    }

    /** The form of the living stromatolite at a column of a footprint (local x, z; may lie in the next footprint). */
    private StromatoliteForm headForm(TerrainSections terrain, TerrainSections.Footprint footprint, int x, int y, int z, int material) {
        int size = TerrainSections.SIZE;
        if (x < 0 || z < 0 || x >= size || z >= size) {
            footprint = terrain.footprint(footprint.sectionX() + Math.floorDiv(x, size), footprint.sectionZ() + Math.floorDiv(z, size));
            x = Math.floorMod(x, size);
            z = Math.floorMod(z, size);
        }
        ColumnProfile column = footprint.column(x, z);
        int wx = footprint.sectionX() * size + x, wz = footprint.sectionZ() * size + z;
        StromatoliteForm form = StromatoliteForm.forRegion(wx, wz, terrain.terrain().seed());
        if (form == StromatoliteForm.COLUMNAR || form == StromatoliteForm.DOMAL) {
            // heads reaching the surface in warm, arid shallows grow on stems (Hamelin Pool's clubs and mushrooms)
            int top = y;
            while (top < y + 16 && headAt(column, top + 1, material)) top++;
            if (column.hasWater() && top >= column.waterLevel()) {
                double cx = shape.canonicalX(wx);
                form = StromatoliteForm.forHead(form, true, terrain.climate().temperature(cx, wz, column.waterLevel()), terrain.climate().humidity(cx, wz));
            }
        }
        return form;
    }

    /** What the stromatolite at a column (local x, z; may lie in the next footprint) and height stands on. */
    private StromatoliteForm.Floor stromatoliteFloor(TerrainSections terrain, TerrainSections.Footprint footprint, int x, int y, int z, int material) {
        if (livingStromatolite(terrain, footprint, x, y - 1, z, material))
            return StromatoliteForm.floor(headForm(terrain, footprint, x, y - 1, z, material), false);
        int size = TerrainSections.SIZE;
        TerrainSections.Footprint f = x < 0 || z < 0 || x >= size || z >= size
                ? terrain.footprint(footprint.sectionX() + Math.floorDiv(x, size), footprint.sectionZ() + Math.floorDiv(z, size)) : footprint;
        ColumnProfile column = f.column(Math.floorMod(x, size), Math.floorMod(z, size));
        return StromatoliteForm.floor(null, column.onMap() && TerrainSections.Material.kind(column.material(y - 1)).solid());
    }
    /** Whether a column holds a stromatolite head of {@code material} at {@code y}: above its ground (caps stand on it). */
    private static boolean headAt(ColumnProfile column, int y, int material) {
        return column.material(y) == material && (material != FOSSIL_STROMATOLITE || y > column.height());
    }

    /** Whether there's a head of {@code material} (living or fossil) at a column (local; may lie in the next footprint). */
    private static boolean livingStromatolite(TerrainSections terrain, TerrainSections.Footprint footprint, int x, int y, int z, int material) {
        int size = TerrainSections.SIZE;
        if (x < 0 || z < 0 || x >= size || z >= size) {
            footprint = terrain.footprint(footprint.sectionX() + Math.floorDiv(x, size), footprint.sectionZ() + Math.floorDiv(z, size));
            x = Math.floorMod(x, size);
            z = Math.floorMod(z, size);
        }
        ColumnProfile column = footprint.column(x, z);
        return column.onMap() && headAt(column, y, material);
    }

    /** Heightmaps vanilla would otherwise re-derive by scanning every column after this step. */
    private static final Heightmap.Types[] FINAL_HEIGHTMAPS = {Heightmap.Types.MOTION_BLOCKING,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE};

    /**
     * Heightmaps come straight from the column profiles: only each column's top few blocks matter. The final ones are
     * filled here too, exactly, so vanilla doesn't scan every column (see {@link TerrainHeightmaps}).
     */
    private void updateHeightmaps(ChunkAccess chunk, TerrainSections terrain, TerrainSections.Footprint footprint) {
        Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        Heightmap[] finals = new Heightmap[FINAL_HEIGHTMAPS.length];
        for (int k = 0; k < finals.length; k++) finals[k] = chunk.getOrCreateHeightmapUnprimed(FINAL_HEIGHTMAPS[k]);
        for (int x = 0; x < TerrainSections.SIZE; x++) {
            for (int z = 0; z < TerrainSections.SIZE; z++) {
                ColumnProfile column = footprint.column(x, z);
                if (!column.onMap()) continue;
                updateHeightmap(chunk, oceanFloor, x, z, column.topSolidY(), column);
                updateHeightmap(chunk, worldSurface, x, z, column.topNonAirY(), column);
                for (int k = 0; k < finals.length; k++) fillFinalHeightmap(chunk, finals[k], FINAL_HEIGHTMAPS[k], x, z, column);
            }
        }
        if (chunk instanceof TerrainHeightmaps marked) marked.serilis$markHeightmapsFinal();
    }

    /** The highest block of the column that the heightmap counts, found from the top, skipping open water. */
    private void fillFinalHeightmap(ChunkAccess chunk, Heightmap heightmap, Heightmap.Types type, int x, int z, ColumnProfile column) {
        int y = Math.min(column.topNonAirY(), chunk.getMaxY());
        while (y >= chunk.getMinY()) {
            int material = column.material(y);
            BlockState state = blockFor(material);
            if (type.isOpaque().test(state)) {
                heightmap.update(x, y, z, state);
                return;
            }
            y = TerrainSections.Material.kind(material) == TerrainSections.Material.WATER ? column.nextBelowWater(y) : y - 1;
        }
    }

    private void updateHeightmap(ChunkAccess chunk, Heightmap heightmap, int x, int z, int y, ColumnProfile column) {
        if (y < chunk.getMinY()) return;
        int clamped = Math.min(y, chunk.getMaxY());
        heightmap.update(x, clamped, z, blockFor(column.material(clamped)));
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        if (!shape.contains(x, z)) return level.getMinY();
        ColumnProfile column = terrain(random).column(x, z);
        boolean ignoresWater = type == Heightmap.Types.OCEAN_FLOOR || type == Heightmap.Types.OCEAN_FLOOR_WG;
        int top = ignoresWater ? column.topSolidY() : column.topNonAirY();
        // the first free block above the column
        return Math.clamp(top + 1, level.getMinY(), level.getMaxY() + 1);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        BlockState[] states = new BlockState[level.getHeight()];
        Arrays.fill(states, AIR);
        if (shape.contains(x, z)) {
            ColumnProfile column = terrain(random).column(x, z);
            for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
                states[y - level.getMinY()] = blockFor(column.material(y));
            }
        }
        return new NoiseColumn(level.getMinY(), states);
    }

    @Override
    public void addDebugScreenInfo(List<String> list, RandomState random, BlockPos pos, SamplerContext samplerContext) {
        if (shape.contains(pos.getX(), pos.getZ())) {
            TerrainSections terrain = terrain(random);
            list.add("SL terrain: " + terrain.terrain().describe(pos.getX(), pos.getZ()));
            int surface = terrain.column(pos.getX(), pos.getZ()).topNonAirY();
            ClimateModel.Climate climate = climate(random).climateAt(pos.getX(), pos.getZ(), surface);
            list.add(String.format(java.util.Locale.ROOT, "SL climate: %.1f°C at the surface, humidity %.0f%%, wind %.1f m/s towards %.0f°",
                    climate.temperature(), climate.humidity() * 100, climate.wind().speed(), climate.wind().bearing()));
        } else {
            list.add("SL terrain: outside the map");
        }
        String stations = net.github.claraworlddom.serilis.common.organisms.world.ObservationStations.debugLine;
        if (!stations.isEmpty()) list.add(stations);
    }

    // ---------------------------------------------------------------- nothing else is generated

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        // no features, ores or vegetation (this also skips features added by biome modifiers)
    }

    @Override
    public void createStructures(RegistryAccess registryAccess, ChunkGeneratorStructureState state, StructureManager structureManager, ChunkAccess centerChunk, StructureTemplateManager structureTemplateManager, ResourceKey<Level> level) {
    }

    @Override
    public void createReferences(WorldGenLevel level, StructureManager structureManager, ChunkAccess centerChunk) {
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion worldGenRegion) {
    }

    @Override
    public WeightedList<MobSpawnSettings.SpawnerData> getMobsAt(Level level, StructureManager structureManager, MobCategory category, BlockPos pos) {
        // an empty list also skips the per-chunk spawning work
        // a barren world (Tonian, Early Ediacaran) has no animals to spawn
        return SerilisConfig.naturalMobSpawning() && !period.barren() ? super.getMobsAt(level, structureManager, category, pos) : WeightedList.of();
    }

    // ---------------------------------------------------------------- dimensions

    @Override
    public int getGenDepth() {
        return height;
    }

    @Override
    public int getSeaLevel() {
        return seaLevel;
    }

    @Override
    public int getMinY() {
        return minY;
    }
}
