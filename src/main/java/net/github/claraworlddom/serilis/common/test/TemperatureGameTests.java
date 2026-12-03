package net.github.claraworlddom.serilis.common.test;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects;
import net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The temperature model's block changes in controlled conditions: each test fixes the temperature over its own area
 * ({@link WorldTemperature#override}) and drives the same ticks the world does (the precipitation pass, ice and snow
 * random ticks, a hot block's random tick) until the change happens, then measures their cost.
 */
public final class TemperatureGameTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Serilis.MODID);
    private static final List<String> TESTS = List.of("temperature_freezes_and_thaws_a_pond", "temperature_snow_settles_and_melts",
            "temperature_heat_boils_water_and_dries_mud", "temperature_tick_cost", "temperature_magma_heats_and_boils_water",
            "molten_rock_pours_into_shallow_water");

    static {
        FUNCTIONS.register("temperature_freezes_and_thaws_a_pond", () -> TemperatureGameTests::freezesAndThaws);
        FUNCTIONS.register("temperature_snow_settles_and_melts", () -> TemperatureGameTests::snowSettlesAndMelts);
        FUNCTIONS.register("temperature_heat_boils_water_and_dries_mud", () -> TemperatureGameTests::heatBoils);
        FUNCTIONS.register("temperature_tick_cost", () -> TemperatureGameTests::tickCost);
        FUNCTIONS.register("temperature_magma_heats_and_boils_water", () -> TemperatureGameTests::magmaBoils);
        FUNCTIONS.register("molten_rock_pours_into_shallow_water", () -> TemperatureGameTests::moltenRockPours);
    }

    private TemperatureGameTests() {
    }

    public static void register(IEventBus modBus) {
        FUNCTIONS.register(modBus);
        modBus.addListener(TemperatureGameTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("temperature"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (String test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(test));
            event.registerTest(id(test), new FunctionGameTestInstance(function, new TestData<>(environment, id("test_empty"), 200, 0, true)));
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Serilis.MODID, path);
    }

    /** The test's whole area, for a temperature override. */
    private static BoundingBox area(GameTestHelper helper) {
        return BoundingBox.fromCorners(helper.absolutePos(new BlockPos(-1, -1, -1)), helper.absolutePos(new BlockPos(12, 16, 12)));
    }

    /** A 5×5 pond, 3 deep, walled with stone. */
    private static void pond(GameTestHelper helper) {
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) for (int y = 1; y <= 4; y++) {
            boolean wall = x == 0 || z == 0 || x == 6 || z == 6 || y == 1;
            helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE : Blocks.WATER);
        }
        // open sky over it (the test area can have something overhead)
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) for (int y = 5; y <= 14; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
    }

    /**
     * Frost freezes a pond's surface from the edges (near the freezing point) or anywhere (hard frost); warmth melts
     * the ice back to water. Only the surface freezes.
     */
    private static void freezesAndThaws(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BoundingBox box = area(helper);
        RandomSource random = RandomSource.create(11);
        try {
            pond(helper);
            BlockPos edge = helper.absolutePos(new BlockPos(1, 4, 3)), centre = helper.absolutePos(new BlockPos(3, 4, 3));
            // just below freezing: only water beside the shore freezes
            WorldTemperature.override(level, box, -3, -1);
            for (int k = 0; k < 400; k++) TemperatureEffects.precipitationTick(level, centre, random);
            helper.assertTrue(level.getBlockState(centre).is(Blocks.WATER), "open water froze at -1 °C away from the shore");
            for (int k = 0; k < 2000 && !level.getBlockState(edge).is(Blocks.ICE); k++) TemperatureEffects.precipitationTick(level, edge, random);
            helper.assertTrue(level.getBlockState(edge).is(Blocks.ICE), "water by the shore didn't freeze at -1 °C (column top "
                    + level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, edge) + ", water at " + edge
                    + ", governs " + WorldTemperature.of(level).governs(edge.above()) + ", block light " + level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, edge)
                    + ", loaded " + level.isAreaLoaded(edge, 1) + ", surface " + WorldTemperature.of(level).water(edge.getX(), edge.getY(), edge.getZ()) + ")");
            // hard frost: anywhere, and only the top
            WorldTemperature.override(level, box, -20, -10);
            for (int k = 0; k < 400 && !level.getBlockState(centre).is(Blocks.ICE); k++) TemperatureEffects.precipitationTick(level, centre, random);
            helper.assertTrue(level.getBlockState(centre).is(Blocks.ICE), "open water didn't freeze at -10 °C");
            helper.assertTrue(level.getBlockState(centre.below()).is(Blocks.WATER), "the pond froze below its surface at once");
            // thaw
            WorldTemperature.override(level, box, 15, 10);
            BlockState ice = level.getBlockState(centre);
            for (int k = 0; k < 4000 && level.getBlockState(centre).is(Blocks.ICE); k++) TemperatureEffects.iceTick(ice, level, centre, random);
            helper.assertTrue(level.getBlockState(centre).is(Blocks.WATER), "ice didn't melt at 15 °C");
            // and no freezing in warmth
            for (int k = 0; k < 400; k++) TemperatureEffects.precipitationTick(level, centre, random);
            helper.assertTrue(level.getBlockState(centre).is(Blocks.WATER), "water froze at 10 °C");
        } finally {
            WorldTemperature.clearOverride(level, box);
        }
        helper.succeed();
    }

    /** Cold snow settles layer on layer up to the limit; above 0 °C the layers melt away. */
    private static void snowSettlesAndMelts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BoundingBox box = area(helper);
        RandomSource random = RandomSource.create(5);
        try {
            for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
            WorldTemperature.override(level, box, -5, -5);
            for (int k = 0; k < 12; k++) TemperatureEffects.snow(level, at, -5);
            BlockState snow = level.getBlockState(at);
            helper.assertTrue(snow.is(Blocks.SNOW), "no snow settled at -5 °C");
            int layers = snow.getValue(SnowLayerBlock.LAYERS);
            helper.assertTrue(layers >= 4 && layers <= 8, "snow settled " + layers + " layers");
            // cold days don't melt it
            for (int k = 0; k < 500; k++) TemperatureEffects.snowTick(level.getBlockState(at), level, at, random);
            helper.assertTrue(level.getBlockState(at).getValue(SnowLayerBlock.LAYERS) == layers, "snow melted at -5 °C");
            // a thaw does
            WorldTemperature.override(level, box, 8, 8);
            for (int k = 0; k < 5000 && level.getBlockState(at).is(Blocks.SNOW); k++) TemperatureEffects.snowTick(level.getBlockState(at), level, at, random);
            helper.assertTrue(level.getBlockState(at).isAir(), "snow didn't melt at 8 °C");
        } finally {
            WorldTemperature.clearOverride(level, box);
        }
        helper.succeed();
    }

    /**
     * Beside a hot block: a puddle open to the air boils off, the body of a pool (water over water) doesn't; mud dries
     * to dirt, a wet sponge dries, ice melts.
     */
    private static void heatBoils(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BoundingBox box = area(helper);
        RandomSource random = RandomSource.create(3);
        try {
            WorldTemperature.override(level, box, 20, 15);
            for (int x = 0; x <= 8; x++) for (int z = 0; z <= 8; z++) for (int y = 1; y <= 4; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
            // the heat source at the middle of a 3×3×3 hollow; its six neighbours are what is tested
            BlockPos hot = new BlockPos(4, 3, 4);
            helper.setBlock(hot, Blocks.STONE);
            helper.setBlock(hot.east(), Blocks.WATER);
            helper.setBlock(hot.east().above(), Blocks.AIR);      // a puddle open to the air
            helper.setBlock(hot.west(), Blocks.WATER);
            helper.setBlock(hot.west().above(), Blocks.WATER);    // the body of a pool
            helper.setBlock(hot.west().above().above(), Blocks.STONE);
            helper.setBlock(hot.north(), Blocks.MUD);
            helper.setBlock(hot.south(), Blocks.WET_SPONGE);
            helper.setBlock(hot.above(), Blocks.ICE);
            BlockPos source = helper.absolutePos(hot);
            for (int k = 0; k < 600; k++) TemperatureEffects.heatTick(level, source, random);
            helper.assertTrue(level.getBlockState(source.east()).isAir(), "the puddle didn't boil off");
            helper.assertTrue(level.getBlockState(source.west()).is(Blocks.WATER), "the pool's body boiled off");
            helper.assertTrue(level.getBlockState(source.north()).is(Blocks.DIRT), "mud didn't dry");
            helper.assertTrue(level.getBlockState(source.south()).is(Blocks.SPONGE), "the sponge didn't dry");
            helper.assertTrue(!level.getBlockState(source.above()).is(Blocks.ICE), "ice didn't melt");
        } finally {
            WorldTemperature.clearOverride(level, box);
        }
        helper.succeed();
    }

    /**
     * Magma blocks are hot: they random-tick (vanilla's don't), heat the water over them to the boil at the contact
     * (the temperature model's water there, as organisms and the probe feel it), and boil it off where its surface is
     * within reach: a puddle on one, the top of a 3-deep pool over another (lowering it); water under a lid stays,
     * at the boil.
     */
    private static void magmaBoils(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BoundingBox box = area(helper);
        RandomSource random = RandomSource.create(7);
        try {
            WorldTemperature.override(level, box, 20, 15);
            for (int x = 0; x <= 12; x++) for (int z = 0; z <= 4; z++) for (int y = 1; y <= 7; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
            for (int x = 0; x <= 12; x++) for (int z = 0; z <= 4; z++) for (int y = 8; y <= 12; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            // a puddle on one; a pool 3 deep, open, over another; water under a stone lid over a third
            BlockPos puddle = new BlockPos(2, 2, 2), pool = new BlockPos(6, 2, 2), lidded = new BlockPos(10, 2, 2);
            for (BlockPos m : new BlockPos[]{puddle, pool, lidded}) helper.setBlock(m, Blocks.MAGMA_BLOCK);
            for (int y = 3; y <= 7; y++) helper.setBlock(puddle.atY(y), Blocks.AIR);
            helper.setBlock(puddle.above(), Blocks.WATER);
            for (int y = 3; y <= 7; y++) helper.setBlock(pool.atY(y), y <= 5 ? Blocks.WATER : Blocks.AIR);
            helper.setBlock(lidded.above(), Blocks.WATER);
            BlockPos aPuddle = helper.absolutePos(puddle), aPool = helper.absolutePos(pool), aLid = helper.absolutePos(lidded);
            BlockState magma = level.getBlockState(aPuddle);
            helper.assertTrue(magma.isRandomlyTicking(), "magma blocks should random-tick");
            WorldTemperature t = WorldTemperature.of(level);
            // one tick heats the water over the lidded one to the boil at the contact
            magma.randomTick(level, aLid, random);
            double contact = t.waterTemperature(aLid.above());
            helper.assertTrue(contact >= 99, "the water on a magma block should be at the boil: " + contact);
            int puddleTicks = 0, poolTicks = 0;
            while (puddleTicks < 200 && !level.getBlockState(aPuddle.above()).isAir()) {
                magma.randomTick(level, aPuddle, random);
                puddleTicks++;
            }
            helper.assertTrue(level.getBlockState(aPuddle.above()).isAir(), "the puddle on a magma block didn't boil off");
            while (poolTicks < 400 && !level.getBlockState(aPool.above(3)).isAir()) {
                magma.randomTick(level, aPool, random);
                poolTicks++;
            }
            helper.assertTrue(level.getBlockState(aPool.above(3)).isAir(), "the pool's top over a magma block didn't boil off");
            for (int k = 0; k < 200; k++) magma.randomTick(level, aLid, random);
            helper.assertTrue(level.getFluidState(aLid.above()).is(net.minecraft.tags.FluidTags.WATER), "water under a lid boiled away");
            double pool2 = t.waterTemperature(aPool.above(2));
            org.slf4j.LoggerFactory.getLogger("serilis").info(String.format(Locale.ROOT,
                    "magma boils water: contact %.1f °C, puddle off in %d random ticks, a 3-deep pool's top in %d; 2 up in the pool %.1f °C",
                    contact, puddleTicks, poolTicks, pool2));
            helper.assertTrue(pool2 > 30 && pool2 < 100, "the plume warms the water above, less with height: " + pool2);
        } finally {
            WorldTemperature.clearOverride(level, box);
        }
        helper.succeed();
    }

    /**
     * Basaltic molten rock pouring from above into a shallow pool advances into the water as flowing melt and is
     * quenched into hyaloclastite (shattered glass), not pillows; a source set gently under water a block down makes
     * pillow basalt (see also {@code molten_rock_cools_by_its_surroundings}).
     */
    private static void moltenRockPours(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var melt = net.github.claraworlddom.serilis.common.blocks.SerilisBlocks.MOLTEN_ROCK.get().state(new net.github.claraworlddom.serilis.common.fluids.MoltenContents(
                net.github.claraworlddom.serilis.common.fluids.MoltenComposition.BASALTIC, 3));
        for (int x = 0; x <= 10; x++) for (int z = 0; z <= 6; z++) for (int y = 1; y <= 6; y++) {
            boolean wall = x == 0 || z == 0 || x == 10 || z == 6 || x == 5 || y == 1;
            helper.setBlock(new BlockPos(x, y, z), wall && y <= 4 ? Blocks.STONE : y <= 3 ? Blocks.WATER : Blocks.AIR);
        }
        // a pool 2 deep (y 2-3); melt poured onto its surface from a ledge of stone, falling into it
        BlockPos pour = new BlockPos(2, 4, 3);
        helper.setBlock(pour.below(), Blocks.WATER);
        helper.setBlock(pour, melt);
        // in the other pool, a source a block down, under water
        BlockPos gentle = new BlockPos(7, 2, 3);
        helper.setBlock(gentle, melt);
        helper.runAfterDelay(190, () -> {
            int hyalo = 0, pillow = 0;
            StringBuilder found = new StringBuilder();
            for (int x = 1; x <= 4; x++) for (int z = 1; z <= 5; z++) for (int y = 2; y <= 5; y++) {
                BlockState s = helper.getBlockState(new BlockPos(x, y, z));
                if (s.is(net.github.claraworlddom.serilis.common.blocks.SerilisBlocks.HYALOCLASTITE.get())) hyalo++;
                if (s.is(net.github.claraworlddom.serilis.common.blocks.SerilisBlocks.PILLOW_BASALT.get())) pillow++;
                if (!s.isAir() && !s.is(Blocks.WATER)) found.append(' ').append(s.getBlock().getName().getString());
            }
            BlockState gentleState = helper.getBlockState(gentle);
            String report = "melt poured into shallow water left: " + found + "; melt set under water became " + gentleState.getBlock().getName().getString();
            org.slf4j.LoggerFactory.getLogger("serilis").info(report);
            helper.assertTrue(hyalo > 0 && pillow == 0, "poured melt should shatter into hyaloclastite: " + report);
            helper.assertTrue(gentleState.is(net.github.claraworlddom.serilis.common.blocks.SerilisBlocks.PILLOW_BASALT.get()), "gentle melt under water should make pillows: " + report);
            helper.succeed();
        });
    }

    /**
     * Cost of the hooks: the precipitation pass at a column, an ice random tick, a snow random tick, a hot block's
     * tick, and a temperature lookup (water and air). Logged; fails only if a call costs more than 50 µs.
     */
    private static void tickCost(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BoundingBox box = area(helper);
        RandomSource random = RandomSource.create(1);
        StringBuilder report = new StringBuilder("temperature hook cost:");
        double worst = 0;
        try {
            pond(helper);
            BlockPos water = helper.absolutePos(new BlockPos(3, 4, 3)), deep = helper.absolutePos(new BlockPos(3, 2, 3));
            BlockPos stone = helper.absolutePos(new BlockPos(0, 4, 0));
            WorldTemperature t = WorldTemperature.of(level);
            int n = 20000;
            // with the model (outside overrides: the biome's on this test world, the model's on a Serilis world)
            long start = System.nanoTime();
            double sink = 0;
            for (int k = 0; k < n; k++) sink += t.at(deep) + t.airTemperature(stone.above(3));
            double lookup = (System.nanoTime() - start) / 1000.0 / n / 2;
            report.append(String.format(Locale.ROOT, " lookup %.2f µs (%s world)", lookup, t.modelled() ? "Serilis" : "non-Serilis"));
            worst = Math.max(worst, lookup);
            WorldTemperature.override(level, box, 5, 5);
            start = System.nanoTime();
            for (int k = 0; k < n; k++) TemperatureEffects.precipitationTick(level, water, random);
            double column = (System.nanoTime() - start) / 1000.0 / n;
            report.append(String.format(Locale.ROOT, ", precipitation pass %.2f µs", column));
            helper.setBlock(new BlockPos(3, 4, 3), Blocks.ICE);
            BlockState ice = level.getBlockState(water);
            WorldTemperature.override(level, box, -1, -1);
            start = System.nanoTime();
            for (int k = 0; k < n; k++) TemperatureEffects.iceTick(ice, level, water, random);
            double iceTick = (System.nanoTime() - start) / 1000.0 / n;
            report.append(String.format(Locale.ROOT, ", ice tick %.2f µs", iceTick));
            BlockPos snowAt = stone.above();
            level.setBlock(snowAt, Blocks.SNOW.defaultBlockState(), 3);
            start = System.nanoTime();
            for (int k = 0; k < n; k++) TemperatureEffects.snowTick(level.getBlockState(snowAt), level, snowAt, random);
            double snowTick = (System.nanoTime() - start) / 1000.0 / n;
            report.append(String.format(Locale.ROOT, ", snow tick %.2f µs", snowTick));
            start = System.nanoTime();
            for (int k = 0; k < n; k++) TemperatureEffects.heatTick(level, stone, random);
            double heat = (System.nanoTime() - start) / 1000.0 / n;
            report.append(String.format(Locale.ROOT, ", hot block tick %.2f µs (%s)", heat, sink != 0 ? "ok" : "-"));
            // a magma block's random tick (the mixin) beside the pond, and a crystal mush block sealed in stone (the common case)
            BlockPos magma = helper.absolutePos(new BlockPos(3, 1, 3));
            level.setBlock(magma, Blocks.MAGMA_BLOCK.defaultBlockState(), 2);
            BlockState magmaState = level.getBlockState(magma);
            start = System.nanoTime();
            for (int k = 0; k < n; k++) magmaState.randomTick(level, magma, random);
            double magmaTick = (System.nanoTime() - start) / 1000.0 / n;
            BlockPos mush = helper.absolutePos(new BlockPos(9, 2, 9));
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                level.setBlock(mush.offset(dx, dy, dz), Blocks.STONE.defaultBlockState(), 2);
            }
            level.setBlock(mush, net.github.claraworlddom.serilis.common.blocks.SerilisBlocks.CRYSTAL_MUSH
                    .get(net.github.claraworlddom.serilis.common.world.geology.MagmaComposition.BASALTIC).get().defaultBlockState(), 2);
            BlockState mushState = level.getBlockState(mush);
            start = System.nanoTime();
            for (int k = 0; k < n; k++) mushState.randomTick(level, mush, random);
            double mushTick = (System.nanoTime() - start) / 1000.0 / n;
            report.append(String.format(Locale.ROOT, ", magma block tick under water %.2f µs, sealed crystal mush tick %.2f µs", magmaTick, mushTick));
            worst = Math.max(worst, Math.max(magmaTick, mushTick));
            worst = Math.max(worst, Math.max(Math.max(column, iceTick), Math.max(snowTick, heat)));
        } finally {
            WorldTemperature.clearOverride(level, box);
        }
        org.slf4j.LoggerFactory.getLogger("serilis").info(report.toString());
        helper.assertTrue(worst < 50, report.toString());
        helper.succeed();
    }
}
