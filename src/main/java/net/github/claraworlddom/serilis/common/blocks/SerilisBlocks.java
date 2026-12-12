package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.fluids.MoltenRockBlock;
import net.github.claraworlddom.serilis.common.fluids.MoltenRockFluid;
import net.github.claraworlddom.serilis.common.fluids.SerilisFluids;
import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SandType;
import net.github.claraworlddom.serilis.common.world.geology.SoilType;
import net.minecraft.util.ColorRGBA;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class SerilisBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Serilis.MODID);

    // falling dust particle color shared by all soils
    private static final ColorRGBA SOIL_DUST = new ColorRGBA(14406560);
    // falling dust particle color of gravels (vanilla gravel's)
    private static final ColorRGBA GRAVEL_DUST = new ColorRGBA(-8356741);

    // soils //

    public static final DeferredBlock<Block> CLAY = soil("clay", SoilType.CLAY.cohesion(), MapColor.CLAY, SoundType.SAND);
    public static final DeferredBlock<Block> RED_CLAY = soil("red_clay", SoilType.RED_CLAY.cohesion(), MapColor.CLAY, SoundType.SAND);
    public static final DeferredBlock<Block> SANDY_CLAY = soil("sandy_clay", SoilType.SANDY_CLAY.cohesion(), MapColor.DIRT, SoundType.GRAVEL);
    public static final DeferredBlock<Block> SANDY_CLAY_LOAM = soil("sandy_clay_loam", SoilType.SANDY_CLAY_LOAM.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> SANDY_LOAM = soil("sandy_loam", SoilType.SANDY_LOAM.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> LOAMY_SAND = soil("loamy_sand", SoilType.LOAMY_SAND.cohesion(), MapColor.CLAY, SoundType.SAND);
    public static final DeferredBlock<Block> SAND = soil("sand", SoilType.SAND_COHESION, MapColor.SAND, SoundType.SAND);
    public static final DeferredBlock<Block> RED_SAND = soil("red_sand", SoilType.SAND_COHESION, MapColor.CLAY, SoundType.SAND);
    public static final DeferredBlock<Block> SILT = soil("silt", SoilType.SILT.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> SILTY_LOAM = soil("silty_loam", SoilType.SILTY_LOAM.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> SILTY_CLAY_LOAM = soil("silty_clay_loam", SoilType.SILTY_CLAY_LOAM.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> SILTY_CLAY = soil("silty_clay", SoilType.SILTY_CLAY.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> CLAY_LOAM = soil("clay_loam", SoilType.CLAY_LOAM.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> LOAM = soil("loam", SoilType.LOAM.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> PERMAFROST = soil("permafrost", SoilType.PERMAFROST.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> CHALKY_SOIL = soil("chalky_soil", SoilType.CHALKY_SOIL.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> PEAT = soil("peat", SoilType.PEAT.cohesion(), MapColor.CLAY, SoundType.GRAVEL);
    public static final DeferredBlock<Block> VOLCANIC_SOIL = soil("volcanic_soil", SoilType.VOLCANIC_SOIL.cohesion(), MapColor.CLAY, SoundType.GRAVEL);

    /** Every sand colour; yellow and red are the original sand blocks above. Assets are generated (see AssetGen). */
    public static final Map<SandType, DeferredBlock<Block>> SANDS;

    static {
        Map<SandType, DeferredBlock<Block>> sands = new EnumMap<>(SandType.class);
        for (SandType sand : SandType.values()) {
            sands.put(sand, switch (sand) {
                case YELLOW -> SAND;
                case RED -> RED_SAND;
                default -> soil(sand.id(), SoilType.SAND_COHESION, sandMapColor(sand), SoundType.SAND);
            });
        }
        SANDS = Collections.unmodifiableMap(sands);
    }

    // rocks //

    // sedimentary rocks

      // limestone
    public static final DeferredBlock<Block> LIMESTONE = BLOCKS.registerBlock("limestone/limestone",
            Block::new,
            p -> p.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(1F, 6.0F)
    );

    public static final DeferredBlock<Block> LIMESTONE_ROCK = BLOCKS.registerBlock("limestone/limestone_rock",
            p -> new FallingShapeBlock(HorizontalShapeBlock.ROCK, p),
            p -> p.sound(SoundType.STONE).noOcclusion().forceSolidOn()
    );

    public static final DeferredBlock<Block> LIMESTONE_BOULDER = BLOCKS.registerBlock("limestone/limestone_boulder",
            p -> new FallingShapeBlock(HorizontalShapeBlock.BOULDER, p),
            p -> p.sound(SoundType.STONE).noOcclusion().strength(1.5F, 6.0F).requiresCorrectToolForDrops().mapColor(MapColor.STONE)
    );

      //flint rock
    public static final DeferredBlock<Block> LIMESTONE_FLINT_ROCK = BLOCKS.registerBlock("limestone/limestone_flint_rock",
            p -> new FallingShapeBlock(HorizontalShapeBlock.ROCK, p),
            p -> p.sound(SoundType.STONE).noOcclusion().forceSolidOn()
    );

      // shale

      // sandstone

      // conglomerate

      // coal

      // shale

      // chalk

      // rock salt

      // dolomite

      // claystone

      // chert

    // metamorphic rocks

      // gneiss

      // marble

      // phyllite

      // quartzite

      // schist

      // slate

    // igneous intrusive rocks

      // granite

      // diorite

      // gabbro

    // igneous extrusive rocks

      // andesite

      // basalt

      // dacite

      // rhyolite

    // ice //

    /** Compacted old snow on ice sheets and sea ice, above the packed ice. */
    public static final DeferredBlock<Block> FIRN = BLOCKS.registerBlock("firn",
            Block::new,
            p -> p.mapColor(MapColor.SNOW).strength(0.6F).sound(SoundType.SNOW)
    );

    // minerals //

    // surface features //

    public static final DeferredBlock<Block> PEBBLE = BLOCKS.registerBlock("pebble",
            p -> new FallingShapeBlock(HorizontalShapeBlock.FLAT, p),
            p -> p.sound(SoundType.GRAVEL).noOcclusion()
    );

    public static final DeferredBlock<Block> TWIG = BLOCKS.registerBlock("twig",
            p -> new HorizontalShapeBlock(HorizontalShapeBlock.TWIG, p),
            p -> p.sound(SoundType.WOOD).noOcclusion()
    );

    public static final DeferredBlock<Block> DRIFTWOOD = BLOCKS.registerBlock("driftwood",
            p -> new HorizontalShapeBlock(HorizontalShapeBlock.DRIFTWOOD, p),
            p -> p.sound(SoundType.WOOD).noOcclusion()
    );

    /** The blocks made of one rock. */
    public record RockBlocks(DeferredBlock<Block> stone, DeferredBlock<Block> gravel, DeferredBlock<Block> loose, DeferredBlock<Block> boulder,
                             DeferredBlock<Block> cobblestone) {
    }

    /**
     * Stone, gravel, loose rock, boulder and cobblestone for every rock type, registered as {@code <rock>/<rock>},
     * {@code <rock>/<rock>_gravel}, {@code <rock>/<rock>_rock}, {@code <rock>/<rock>_boulder} and
     * {@code <rock>/<rock>_cobblestone} (limestone's stone,
     * loose rock and boulder are the hand-made blocks above). Textures, models and loot tables are generated at build
     * time from the same {@link RockType} list.
     */
    public static final Map<RockType, RockBlocks> ROCKS;

    static {
        Map<RockType, RockBlocks> rocks = new EnumMap<>(RockType.class);
        for (RockType rock : RockType.values()) {
            String id = rock.id(), dir = id + "/";
            boolean limestone = rock == RockType.LIMESTONE;
            DeferredBlock<Block> stone = limestone ? LIMESTONE : BLOCKS.registerBlock(dir + id, Block::new,
                    p -> p.mapColor(rockMapColor(rock)).requiresCorrectToolForDrops().strength(rockHardness(rock), 6.0F));
            DeferredBlock<Block> gravel = BLOCKS.registerBlock(dir + id + "_gravel",
                    p -> new LooseBlock(GRAVEL_DUST, SoilType.GRAVEL_COHESION, p),
                    p -> p.mapColor(rockMapColor(rock)).strength(0.6F).sound(SoundType.GRAVEL));
            DeferredBlock<Block> loose = limestone ? LIMESTONE_ROCK : BLOCKS.registerBlock(dir + id + "_rock",
                    p -> new FallingShapeBlock(HorizontalShapeBlock.ROCK, p),
                    p -> p.sound(SoundType.STONE).noOcclusion().forceSolidOn());
            DeferredBlock<Block> boulder = limestone ? LIMESTONE_BOULDER : BLOCKS.registerBlock(dir + id + "_boulder",
                    p -> new FallingShapeBlock(HorizontalShapeBlock.BOULDER, p),
                    p -> p.sound(SoundType.STONE).noOcclusion().strength(rockHardness(rock) * 1.25F, 6.0F).requiresCorrectToolForDrops()
                            .mapColor(rockMapColor(rock)));
            // what stone breaks into (unless mined with silk touch), and what smelts back into it
            DeferredBlock<Block> cobblestone = BLOCKS.registerBlock(dir + id + "_cobblestone", Block::new,
                    p -> p.mapColor(rockMapColor(rock)).requiresCorrectToolForDrops().strength(rockHardness(rock) * 1.1F, 6.0F));
            rocks.put(rock, new RockBlocks(stone, gravel, loose, boulder, cobblestone));
        }
        ROCKS = Collections.unmodifiableMap(rocks);
    }

    // volcanic //

    /** Molten rock ({@code molten_rock}, composition and heat in its state); see {@link MoltenRockFluid}. */
    public static final DeferredBlock<MoltenRockBlock> MOLTEN_ROCK = BLOCKS.registerBlock("molten_rock",
            p -> new MoltenRockBlock(SerilisFluids.MOLTEN_ROCK.get(), p),
            p -> p.mapColor(MapColor.FIRE).replaceable().noCollision().randomTicks().strength(100.0F)
                    .lightLevel(MoltenRockBlock::light).pushReaction(PushReaction.POPPED).noLootTable().liquid()
                    .sound(SoundType.EMPTY));
    /** Glassy basalt (tachylite): mafic or intermediate melt quenched in air. */
    public static final DeferredBlock<Block> GLASSY_BASALT = BLOCKS.registerSimpleBlock("volcanic/glassy_basalt",
            p -> p.mapColor(MapColor.COLOR_BLACK).requiresCorrectToolForDrops().strength(2.0F, 6.0F).sound(SoundType.GLASS));
    /** Pillow basalt: mafic or intermediate melt quenched under water. */
    public static final DeferredBlock<Block> PILLOW_BASALT = BLOCKS.registerSimpleBlock("volcanic/pillow_basalt",
            p -> p.mapColor(MapColor.COLOR_BLACK).requiresCorrectToolForDrops().strength(1.5F, 6.0F).sound(SoundType.BASALT));
    /**
     * Hyaloclastite: melt shattered into glass shards and granules as it advanced into water (see {@code MeltWater}).
     * Fresh, it is loose, black and gritty, and slides like gravel.
     */
    public static final DeferredBlock<Block> HYALOCLASTITE = BLOCKS.registerBlock("volcanic/hyaloclastite",
            p -> new LooseBlock(new ColorRGBA(0xFF2A2824), SoilType.GRAVEL_COHESION, p),
            p -> p.mapColor(MapColor.COLOR_BLACK).strength(0.7F).sound(SoundType.GRAVEL));
    /** Crystal mush: hot, mostly crystallised magma, per composition ({@code crystal_mush/<composition>}). */
    public static final Map<MagmaComposition, DeferredBlock<HotBlock>> CRYSTAL_MUSH;
    /** Hydrothermal deposits and vents ({@code hydrothermal/<deposit>}). */
    public static final Map<Deposit, DeferredBlock<Block>> DEPOSITS;

    static {
        Map<MagmaComposition, DeferredBlock<HotBlock>> mush = new EnumMap<>(MagmaComposition.class);
        for (MagmaComposition c : MagmaComposition.values()) {
            mush.put(c, BLOCKS.registerBlock("crystal_mush/" + c.id(),
                    p -> new HotBlock(2.0F, c.solidus, p),
                    // drawn glowing, but emitting no block light: reservoirs hold millions of these, and lighting
                    // each one would flood the light engine for nothing (they are sealed in rock)
                    p -> p.mapColor(MapColor.TERRACOTTA_ORANGE).requiresCorrectToolForDrops().strength(2.5F, 8.0F)
                            .emissiveRendering(state -> true).sound(SoundType.BASALT)));
        }
        Map<Deposit, DeferredBlock<Block>> deposits = new EnumMap<>(Deposit.class);
        for (Deposit d : Deposit.values()) {
            String id = d.path();
            deposits.put(d, switch (d) {
                case OCHRE_MAT, ALGAL_MAT -> BLOCKS.registerBlock(id, Block::new,
                        p -> p.mapColor(d == Deposit.OCHRE_MAT ? MapColor.COLOR_ORANGE : MapColor.COLOR_GREEN).strength(0.6F).sound(SoundType.MUD));
                case ALTERED_CLAY -> BLOCKS.registerBlock(id, Block::new,
                        p -> p.mapColor(MapColor.TERRACOTTA_WHITE).strength(0.7F).sound(SoundType.MUD));
                case SULFUR -> BLOCKS.registerBlock(id, Block::new,
                        p -> p.mapColor(MapColor.COLOR_YELLOW).requiresCorrectToolForDrops().strength(0.9F, 2.0F).sound(SoundType.CALCITE));
                case GOSSAN -> BLOCKS.registerBlock(id, Block::new,
                        p -> p.mapColor(MapColor.TERRACOTTA_ORANGE).requiresCorrectToolForDrops().strength(1.2F, 4.0F).sound(SoundType.TUFF));
                // living stromatolites take shapes from their growth form and neighbours (StromatoliteBlock)
                case STROMATOLITE, THROMBOLITE -> BLOCKS.registerBlock(id, StromatoliteBlock::new,
                        p -> p.mapColor(MapColor.TERRACOTTA_GREEN).requiresCorrectToolForDrops().strength(1.4F, 6.0F).sound(SoundType.CALCITE));
                case FOSSIL_STROMATOLITE -> BLOCKS.registerBlock(id, Block::new,
                        p -> p.mapColor(d == Deposit.STROMATOLITE ? MapColor.TERRACOTTA_GREEN : MapColor.SAND).requiresCorrectToolForDrops()
                                .strength(1.4F, 6.0F).sound(SoundType.CALCITE));
                case POLYMETALLIC_NODULE -> BLOCKS.registerBlock(id, p -> new FallingShapeBlock(HorizontalShapeBlock.ROCK, p),
                        p -> p.mapColor(MapColor.COLOR_BLACK).sound(SoundType.STONE).noOcclusion().forceSolidOn().strength(0.8F));
                case SULFIDE -> BLOCKS.registerBlock(id, Block::new,
                        p -> p.mapColor(MapColor.COLOR_BLACK).requiresCorrectToolForDrops().strength(2.2F, 6.0F).sound(SoundType.NETHER_ORE));
                default -> BLOCKS.registerBlock(id, Block::new,
                        p -> p.mapColor(d == Deposit.TRAVERTINE ? MapColor.SAND : MapColor.QUARTZ).requiresCorrectToolForDrops()
                                .strength(1.2F, 5.0F).sound(SoundType.CALCITE));
            });
        }
        CRYSTAL_MUSH = Collections.unmodifiableMap(mush);
        DEPOSITS = Collections.unmodifiableMap(deposits);
    }

    /**
     * A fossil stromatolite head standing where it grew, shaped like a living one ({@link FossilStromatoliteBlock});
     * generation puts it where fossil stromatolite stands above the ground (4 December 2026).
     */
    public static final DeferredBlock<FossilStromatoliteBlock> FOSSIL_STROMATOLITE_HEAD = BLOCKS.registerBlock("biogenic/fossil_stromatolite_head",
            FossilStromatoliteBlock::new, p -> p.mapColor(MapColor.SAND).requiresCorrectToolForDrops().strength(1.4F, 6.0F).sound(SoundType.CALCITE));

    // life //

    /** Algae, seagrass, sponges, moss, floating mats and microbial crusts ({@code life/<organism>}); see {@link Organism}. */
    public static final Map<Organism, DeferredBlock<Block>> ORGANISMS;

    static {
        Map<Organism, DeferredBlock<Block>> organisms = new EnumMap<>(Organism.class);
        for (Organism o : Organism.values()) {
            String id = "life/" + o.id();
            organisms.put(o, switch (o.form) {
                case FLOATING -> BLOCKS.registerBlock(id, p -> new FloatingOrganismBlock(o, p),
                        p -> p.mapColor(MapColor.PLANT).instabreak().sound(SoundType.LILY_PAD).noOcclusion().randomTicks()
                                .pushReaction(PushReaction.POPPED));
                case SPONGE -> BLOCKS.registerBlock(id, p -> new OrganismBlock(o, p),
                        p -> p.mapColor(MapColor.COLOR_YELLOW).strength(0.4F).sound(SoundType.WET_SPONGE).noOcclusion().randomTicks()
                                .pushReaction(PushReaction.POPPED));
                // on floors and walls (MatBlock)
                case CARPET -> BLOCKS.registerBlock(id, p -> new MatBlock(o, p),
                        p -> p.mapColor(o == Organism.MOSS ? MapColor.COLOR_GREEN : MapColor.COLOR_BROWN).strength(0.1F)
                                .sound(o == Organism.MOSS ? SoundType.MOSS_CARPET : SoundType.SAND).noOcclusion().randomTicks()
                                .pushReaction(PushReaction.POPPED));
                default -> BLOCKS.registerBlock(id, p -> new OrganismBlock(o, p),
                        p -> p.mapColor(MapColor.WATER).instabreak().noCollision().sound(SoundType.WET_GRASS).noOcclusion().randomTicks()
                                .replaceable().pushReaction(PushReaction.POPPED));
            });
        }
        ORGANISMS = Collections.unmodifiableMap(organisms);
    }

    /** Organic detritus: dead organisms settled into layers that pile up (see {@link DetritusBlock}). */
    public static final DeferredBlock<DetritusBlock> DETRITUS = BLOCKS.registerBlock("life/detritus", DetritusBlock::new,
            // like snow layers: only a full pile blocks the view (partial ones would hide their neighbours' faces and
            // leave see-through holes)
            p -> p.mapColor(MapColor.COLOR_BROWN).strength(0.2F).sound(SoundType.MUD).pushReaction(PushReaction.POPPED).forceSolidOff()
                    .isViewBlocking((state, level, pos, aabb) -> state.getValue(DetritusBlock.LAYERS) >= 8));

    // plants //

    public static final DeferredBlock<Block> SWITCHGRASS = tallGrass("switchgrass");
    public static final DeferredBlock<Block> BLUESTEM = tallGrass("bluestem");
    public static final DeferredBlock<Block> GRAMA = tallGrass("grama");
    public static final DeferredBlock<Block> FESCUE = tallGrass("fescue");
    public static final DeferredBlock<Block> PRAIRIE_GRASS = tallGrass("prairie_grass");


    // Debug Test Blocks //

    /** Reports the air around it: temperature, humidity, dew point, pressure, density, wind, light. */
    public static final DeferredBlock<Block> ATMOSPHERE_PROBE = debug("atmosphere_probe", DebugBlock.Reading.ATMOSPHERE);

    // for testing temperature system
    public static final DeferredBlock<Block> TEMPERATURE_DEBUG = debug("temperature_debug", DebugBlock.Reading.TEMPERATURE);

    // for testing pressure, weight, and gravity system
    public static final DeferredBlock<Block> GRAVITY_DEBUG = debug("gravity_debug", DebugBlock.Reading.GRAVITY);

    // for testing chemical reactions and interactions
    public static final DeferredBlock<Block> CHEMICAL_DEBUG = debug("chemical_debug", DebugBlock.Reading.CHEMICAL);

    // for testing wind and air flow mechanics
    public static final DeferredBlock<Block> WIND_DEBUG = debug("wind_debug", DebugBlock.Reading.WIND);

    /** Every debug block, for the debug tab. */
    /** The temperature test (see {@link net.github.claraworlddom.serilis.common.world.HeatField}). */
    public static final DeferredBlock<HeatBlock> HEATER_DEBUG = heat("heater_debug", HeatBlock.Role.HEATER),
            COOLER_DEBUG = heat("cooler_debug", HeatBlock.Role.COOLER), CONDUCTOR_DEBUG = heat("heat_conductor_debug", HeatBlock.Role.CONDUCTOR),
            INSULATOR_DEBUG = heat("heat_insulator_debug", HeatBlock.Role.INSULATOR);

    /** Keeps the detailed organism simulation running around it (see {@code ObservationStations}). */
    public static final DeferredBlock<ObservationStationBlock> OBSERVATION_STATION = BLOCKS.registerBlock("observation_station",
            ObservationStationBlock::new, p -> p.mapColor(MapColor.COLOR_CYAN).strength(1F, 6.0F));

    public static final List<DeferredBlock<? extends Block>> DEBUG_BLOCKS = List.of(ATMOSPHERE_PROBE, TEMPERATURE_DEBUG, WIND_DEBUG, GRAVITY_DEBUG,
            CHEMICAL_DEBUG, HEATER_DEBUG, COOLER_DEBUG, CONDUCTOR_DEBUG, INSULATOR_DEBUG, OBSERVATION_STATION);

    private static DeferredBlock<HeatBlock> heat(String name, HeatBlock.Role role) {
        return BLOCKS.registerBlock(name, p -> new HeatBlock(role, p), p -> p.mapColor(MapColor.STONE).strength(1F, 6.0F));
    }

    /** The block of a soil type. */
    public static DeferredBlock<Block> soil(SoilType soil) {
        return switch (soil) {
            case CLAY -> CLAY;
            case RED_CLAY -> RED_CLAY;
            case SANDY_CLAY -> SANDY_CLAY;
            case SANDY_CLAY_LOAM -> SANDY_CLAY_LOAM;
            case SANDY_LOAM -> SANDY_LOAM;
            case LOAMY_SAND -> LOAMY_SAND;
            case SILT -> SILT;
            case SILTY_LOAM -> SILTY_LOAM;
            case SILTY_CLAY_LOAM -> SILTY_CLAY_LOAM;
            case SILTY_CLAY -> SILTY_CLAY;
            case CLAY_LOAM -> CLAY_LOAM;
            case LOAM -> LOAM;
            case PERMAFROST -> PERMAFROST;
            case CHALKY_SOIL -> CHALKY_SOIL;
            case PEAT -> PEAT;
            case VOLCANIC_SOIL -> VOLCANIC_SOIL;
        };
    }

    private static float rockHardness(RockType rock) {
        return switch (rock) {
            case CHALK -> 0.8F;
            case COAL, ROCK_SALT, CLAYSTONE -> 1.0F;
            default -> switch (rock.category()) {
                case SEDIMENTARY -> 1.2F;
                case METAMORPHIC, EXTRUSIVE -> 1.8F;
                case INTRUSIVE -> 2.0F;
            };
        };
    }

    private static MapColor rockMapColor(RockType rock) {
        return switch (rock) {
            case SANDSTONE -> MapColor.SAND;
            case CHALK, MARBLE, QUARTZITE, DIORITE, ROCK_SALT -> MapColor.QUARTZ;
            case DOLOMITE -> MapColor.TERRACOTTA_WHITE;
            case GRANITE, RHYOLITE -> MapColor.TERRACOTTA_PINK;
            case CLAYSTONE -> MapColor.TERRACOTTA_BROWN;
            case BASALT, GABBRO -> MapColor.DEEPSLATE;
            case COAL -> MapColor.COLOR_BLACK;
            case SHALE, SLATE, PHYLLITE -> MapColor.COLOR_GRAY;
            case CHERT -> MapColor.TERRACOTTA_LIGHT_GRAY;
            default -> MapColor.STONE;
        };
    }

    private static MapColor sandMapColor(SandType sand) {
        return switch (sand) {
            case YELLOW -> MapColor.SAND;
            case RED -> MapColor.COLOR_ORANGE;
            case WHITE -> MapColor.QUARTZ;
            case BROWN -> MapColor.DIRT;
            case BLACK -> MapColor.COLOR_BLACK;
            case PINK -> MapColor.TERRACOTTA_WHITE;
            case GREEN -> MapColor.TERRACOTTA_GREEN;
            case GREY -> MapColor.COLOR_LIGHT_GRAY;
        };
    }

    /** A soil or sand block (see {@link LooseBlock} for how it falls and slides). */
    private static DeferredBlock<Block> soil(String name, double cohesion, MapColor mapColor, SoundType sound) {
        return BLOCKS.registerBlock("soil/" + name,
                p -> new LooseBlock(SOIL_DUST, cohesion, p),
                p -> p.mapColor(mapColor).strength(0.5F).sound(sound));
    }

    private static DeferredBlock<Block> tallGrass(String name) {
        return BLOCKS.registerBlock(name,
                DoublePlantBlock::new,
                p -> p.mapColor(MapColor.PLANT).replaceable().noCollision().instabreak().sound(SoundType.GRASS).offsetType(BlockBehaviour.OffsetType.XYZ).ignitedByLava().pushReaction(PushReaction.POPPED));
    }

    private static DeferredBlock<Block> debug(String name, DebugBlock.Reading reading) {
        return BLOCKS.registerBlock(name,
                p -> new DebugBlock(reading, p),
                p -> p.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(1F, 6.0F));
    }
}
