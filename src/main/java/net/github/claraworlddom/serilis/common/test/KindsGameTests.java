package net.github.claraworlddom.serilis.common.test;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.DetritusBlock;
import net.github.claraworlddom.serilis.common.blocks.OrganismBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.organisms.Lineage;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.github.claraworlddom.serilis.common.organisms.world.NaturalSpawning;
import net.github.claraworlddom.serilis.common.world.BiotaActivity;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature;
import net.github.claraworlddom.serilis.common.world.tectonic.Period;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * GameTests for the kinds of life (3 December 2026): the retired static seaweed, seagrass and sponge blocks rot into
 * detritus instead of spreading, and kinds of life arise by themselves on suitable ground in the water and on land,
 * by the period (none in the Tonian). Each uses its own population, so the dimension's organisms are untouched.
 */
public final class KindsGameTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Serilis.MODID);
    private static final List<String> TESTS = List.of("kinds_retired_blocks_rot", "kinds_arise_where_they_live");

    static {
        FUNCTIONS.register("kinds_retired_blocks_rot", () -> KindsGameTests::retiredBlocksRot);
        FUNCTIONS.register("kinds_arise_where_they_live", () -> KindsGameTests::ariseWhereTheyLive);
    }

    private KindsGameTests() {
    }

    public static void register(IEventBus modBus) {
        FUNCTIONS.register(modBus);
        modBus.addListener(KindsGameTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("kinds"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (String test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(test));
            event.registerTest(id(test), new FunctionGameTestInstance(function, new TestData<>(environment, id("test_empty"), 400, 0, true)));
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Serilis.MODID, path);
    }

    private static void log(String report) {
        org.slf4j.LoggerFactory.getLogger("serilis").info(report);
    }

    /** A pool (relative coordinates): stone walls and floor round water from (x0, y0, z0) to (x1, y1, z1), open above. */
    private static void pool(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) for (int y = y0 - 1; y <= y1 + 1; y++) {
            boolean inside = x >= x0 && x <= x1 && z >= z0 && z <= z1;
            BlockPos at = new BlockPos(x, y, z);
            if (inside && y == y0 - 1) helper.setBlock(at, Blocks.STONE);
            else if (inside && y <= y1) helper.setBlock(at, Blocks.WATER);
            else if (inside) helper.setBlock(at, Blocks.AIR);
            else if (y <= y1) helper.setBlock(at, Blocks.STONE);
        }
    }

    /** Kelp and sea lettuce in water, and a sargassum mat on it, rot on their random ticks: detritus, not spreading. */
    private static void retiredBlocksRot(GameTestHelper helper) {
        pool(helper, 2, 2, 2, 6, 5, 6);
        BlockState kelp = SerilisBlocks.ORGANISMS.get(Organism.KELP).get().defaultBlockState().setValue(OrganismBlock.WATERLOGGED, true);
        BlockState lettuce = SerilisBlocks.ORGANISMS.get(Organism.SEA_LETTUCE).get().defaultBlockState().setValue(OrganismBlock.WATERLOGGED, true);
        BlockState sargassum = SerilisBlocks.ORGANISMS.get(Organism.SARGASSUM).get().defaultBlockState();
        helper.setBlock(new BlockPos(3, 2, 3), kelp);
        helper.setBlock(new BlockPos(3, 3, 3), kelp);
        helper.setBlock(new BlockPos(5, 2, 5), lettuce);
        helper.setBlock(new BlockPos(4, 6, 4), sargassum);
        helper.runAfterDelay(5, () -> {
            ServerLevel level = helper.getLevel();
            RandomSource random = RandomSource.create(5);
            BlockPos[] at = {new BlockPos(3, 2, 3), new BlockPos(3, 3, 3), new BlockPos(5, 2, 5), new BlockPos(4, 6, 4)};
            Organism[] kinds = {Organism.KELP, Organism.KELP, Organism.SEA_LETTUCE, Organism.SARGASSUM};
            int[] ticks = new int[at.length];
            for (int k = 0; k < at.length; k++) {
                BlockPos abs = helper.absolutePos(at[k]);
                for (int t = 1; t <= 400; t++) {
                    BlockState state = level.getBlockState(abs);
                    if (!(state.getBlock() instanceof OrganismBlock) && !(state.getBlock() instanceof net.github.claraworlddom.serilis.common.blocks.FloatingOrganismBlock)) {
                        ticks[k] = t;
                        break;
                    }
                    BiotaActivity.tick(level, abs, state, kinds[k], random);
                }
            }
            int organisms = 0, detritus = 0;
            for (int x = 2; x <= 6; x++) for (int z = 2; z <= 6; z++) for (int y = 2; y <= 6; y++) {
                BlockState s = level.getBlockState(helper.absolutePos(new BlockPos(x, y, z)));
                if (s.getBlock() instanceof OrganismBlock || s.getBlock() instanceof net.github.claraworlddom.serilis.common.blocks.FloatingOrganismBlock) organisms++;
                if (s.getBlock() instanceof DetritusBlock) detritus++;
            }
            String report = String.format(Locale.ROOT, "retired blocks: kelp gone after %d and %d random ticks, sea lettuce %d, sargassum %d; organism blocks left %d, detritus blocks %d",
                    ticks[0], ticks[1], ticks[2], ticks[3], organisms, detritus);
            log(report);
            for (int t : ticks) helper.assertTrue(t > 0, "every retired block rots: " + report);
            helper.assertTrue(organisms == 0, "none spread: " + report);
            helper.assertTrue(detritus > 0, "the rooted ones leave detritus: " + report);
            helper.succeed();
        });
    }

    /**
     * Kinds of life arise on a pool's stone floor and on a stone platform in the open (Cenozoic forced): aquatic kinds
     * in the pool, lichens on the platform; nothing arises in the Tonian.
     */
    private static void ariseWhereTheyLive(GameTestHelper helper) {
        pool(helper, 2, 2, 2, 7, 6, 7);
        for (int x = 10; x <= 13; x++) for (int z = 2; z <= 5; z++) {
            helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 6; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        BoundingBox box = BoundingBox.fromCorners(helper.absolutePos(BlockPos.ZERO), helper.absolutePos(new BlockPos(14, 12, 9)));
        WorldTemperature.override(helper.getLevel(), box, 15, 12);
        helper.runAfterDelay(5, () -> {
            ServerLevel level = helper.getLevel();
            Population p = new Population(17);
            int water = -1, land = -1, tonian = 0;
            String waterMiss = "", landMiss = "";
            try {
                BlockPos pool = helper.absolutePos(new BlockPos(4, 2, 4)), rock = helper.absolutePos(new BlockPos(11, 2, 3));
                // (down from the pool's water surface and the air over the platform: the test world's heightmap may
                // see other things above)
                int poolTop = helper.absolutePos(new BlockPos(4, 6, 4)).getY(), rockTop = helper.absolutePos(new BlockPos(11, 4, 3)).getY();
                NaturalSpawning.forced = Period.TONIAN;
                for (int k = 0; k < 20; k++) {
                    if (NaturalSpawning.tryAt(level, p, pool.getX(), poolTop, pool.getZ(), 1, Period.TONIAN) >= 0) tonian++;
                    if (NaturalSpawning.tryAt(level, p, rock.getX(), rockTop, rock.getZ(), 1, Period.TONIAN) >= 0) tonian++;
                }
                NaturalSpawning.forced = Period.CENOZOIC;
                for (int k = 0; k < 20 && water < 0; k++) {
                    water = NaturalSpawning.tryAt(level, p, pool.getX() + k % 3, poolTop, pool.getZ() + k / 7, 1, Period.CENOZOIC);
                    if (water < 0) waterMiss = NaturalSpawning.lastMiss;
                }
                for (int k = 0; k < 20 && land < 0; k++) {
                    land = NaturalSpawning.tryAt(level, p, rock.getX() + k % 2, rockTop, rock.getZ() + k / 10, 1, Period.CENOZOIC);
                    if (land < 0) landMiss = NaturalSpawning.lastMiss;
                }
            } finally {
                NaturalSpawning.forced = null;
                WorldTemperature.clearOverride(level, box);
            }
            String report = String.format(Locale.ROOT, "arising: in the pool %s, on the rock %s, in the Tonian %d",
                    water >= 0 ? p.genome(water).profile().kind() + String.format(Locale.ROOT, " at y %.2f", p.y(water)) : "nothing (" + waterMiss + ")",
                    land >= 0 ? p.genome(land).profile().kind() : "nothing (" + landMiss + ")", tonian);
            log(report);
            helper.assertTrue(tonian == 0, "nothing arises in the Tonian: " + report);
            helper.assertTrue(water >= 0 && !p.genome(water).profile().lineage().terrestrial(), "an aquatic kind arises in the pool: " + report);
            helper.assertTrue(land >= 0 && p.genome(land).profile().lineage() == Lineage.LICHEN, "a lichen arises on the bare rock: " + report);
            helper.assertTrue(land < 0 || p.outOfWater(land), "the lichen is on land: " + report);
            helper.succeed();
        });
    }
}
