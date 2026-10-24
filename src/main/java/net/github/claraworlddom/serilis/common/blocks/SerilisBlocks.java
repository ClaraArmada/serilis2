package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.Serilis;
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
    public static final List<DeferredBlock<Block>> DEBUG_BLOCKS = List.of(ATMOSPHERE_PROBE, TEMPERATURE_DEBUG, WIND_DEBUG, GRAVITY_DEBUG, CHEMICAL_DEBUG);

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
