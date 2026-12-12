package net.github.claraworlddom.serilis.common.test;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.DetritusBlock;
import net.github.claraworlddom.serilis.common.blocks.MatBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.blocks.StromatoliteBlock;
import net.github.claraworlddom.serilis.common.world.BiotaActivity;
import net.github.claraworlddom.serilis.common.world.WaterChemistry;
import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * GameTests for decay, detritus turning to rock, mats on walls and shaped stromatolites (run with
 * {@code ./gradlew runGameTestServer}). Random ticks are driven directly with seeded randomness, so the results are
 * the same every run; each test logs its costs.
 */
public final class BenthicGameTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Serilis.MODID);
    private static final List<String> TESTS = List.of("detritus_compacts_into_rock", "mats_climb_walls_before_topping",
            "stromatolite_connections_and_bubbles", "detritus_feeds_spreading", "fossil_stromatolite_heads");

    static {
        FUNCTIONS.register("detritus_compacts_into_rock", () -> BenthicGameTests::detritusCompacts);
        FUNCTIONS.register("mats_climb_walls_before_topping", () -> BenthicGameTests::matsClimb);
        FUNCTIONS.register("stromatolite_connections_and_bubbles", () -> BenthicGameTests::stromatolites);
        FUNCTIONS.register("detritus_feeds_spreading", () -> BenthicGameTests::detritusFeeds);
        FUNCTIONS.register("crust_grows_when_wet", () -> BenthicGameTests::crustGrowsWhenWet);
        FUNCTIONS.register("fossil_stromatolite_heads", () -> BenthicGameTests::fossilHeads);
    }

    private BenthicGameTests() {
    }

    public static void register(IEventBus modBus) {
        FUNCTIONS.register(modBus);
        modBus.addListener(BenthicGameTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("benthic"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (String test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(test));
            event.registerTest(id(test), new FunctionGameTestInstance(function, new TestData<>(environment, id("test_empty"), 200, 0, true)));
        }
        // (in a batch of its own: adding it to the benthic batch moved the others' places, and detritus_feeds_spreading's
        // count depends on its surroundings)
        Holder<TestEnvironmentDefinition<?>> wet = event.registerEnvironment(id("benthic_wet"), new TestEnvironmentDefinition.AllOf(List.of()));
        ResourceKey<Consumer<GameTestHelper>> crustWet = ResourceKey.create(Registries.TEST_FUNCTION, id("crust_grows_when_wet"));
        event.registerTest(id("crust_grows_when_wet"), new FunctionGameTestInstance(crustWet, new TestData<>(wet, id("test_empty"), 200, 0, true)));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Serilis.MODID, path);
    }

    private static void log(String report) {
        org.slf4j.LoggerFactory.getLogger("serilis").info(report);
    }

    /**
     * Full piles: buried under stone in water (mudstone), buried beside a stromatolite (limestone), buried on land (peat),
     * and one open to oxygenated water (stays detritus: it only rots). Random ticks until they turn.
     */
    private static void detritusCompacts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.setBiome(net.minecraft.world.level.biome.Biomes.PLAINS); // a temperate place (17 °C), whatever the test world is
        BlockState full = SerilisBlocks.DETRITUS.get().defaultBlockState().setValue(DetritusBlock.LAYERS, 8);
        for (int x = 0; x < 9; x++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        BlockPos mud = new BlockPos(1, 2, 1), reef = new BlockPos(4, 2, 1), land = new BlockPos(7, 2, 1), open = new BlockPos(1, 2, 3);
        helper.setBlock(mud, full.setValue(DetritusBlock.WATERLOGGED, true));
        helper.setBlock(reef, full.setValue(DetritusBlock.WATERLOGGED, true));
        helper.setBlock(reef.east(), SerilisBlocks.DEPOSITS.get(Deposit.STROMATOLITE).get().defaultBlockState());
        helper.setBlock(land, full);
        for (BlockPos p : new BlockPos[]{mud, reef, land}) helper.setBlock(p.above(), Blocks.STONE);
        helper.setBlock(open, full.setValue(DetritusBlock.WATERLOGGED, true));
        for (int y = 3; y <= 4; y++) helper.setBlock(open.atY(y), Blocks.WATER);
        RandomSource random = RandomSource.create(42);
        BlockPos[] piles = {mud, reef, land, open};
        int[] turned = new int[piles.length];
        long start = System.nanoTime();
        int calls = 0;
        for (int t = 1; t <= 2000; t++) {
            for (int k = 0; k < piles.length; k++) {
                if (turned[k] != 0) continue;
                BlockPos at = helper.absolutePos(piles[k]);
                BlockState state = level.getBlockState(at);
                if (!(state.getBlock() instanceof DetritusBlock)) {
                    turned[k] = t;
                    continue;
                }
                state.randomTick(level, at, random);
                calls++;
            }
        }
        long cost = (System.nanoTime() - start) / Math.max(1, calls);
        // warm: a pile kept topped up in open water, ticked over and over
        BlockPos warmAt = helper.absolutePos(open.offset(2, 0, 0));
        long warmStart = System.nanoTime();
        for (int k = 0; k < 2000; k++) {
            BlockState s = full.setValue(DetritusBlock.WATERLOGGED, true);
            level.setBlock(warmAt, s, 2);
            s.randomTick(level, warmAt, random);
        }
        cost = (System.nanoTime() - warmStart) / 2000;
        String report = String.format(Locale.ROOT, "detritus compaction: buried mud -> %s after %d random ticks, beside a stromatolite -> %s after %d, "
                        + "on land -> %s after %d; open oxygenated water: %s (expected about %d random ticks, under three game days); %d ns a random tick (warm, with a block update)",
                name(helper, mud), turned[0], name(helper, reef), turned[1], name(helper, land), turned[2], name(helper, open),
                (DetritusBlock.MAX_AGE + 1) * DetritusBlock.COMPACT_ODDS, cost);
        log(report);
        helper.assertTrue(helper.getBlockState(mud).is(SerilisBlocks.ROCKS.get(RockType.CLAYSTONE).stone().get()), "buried under oxygenated water: mudstone. " + report);
        helper.assertTrue(helper.getBlockState(reef).is(SerilisBlocks.ROCKS.get(RockType.LIMESTONE).stone().get()), "among carbonate: limestone. " + report);
        helper.assertTrue(helper.getBlockState(land).is(SerilisBlocks.PEAT.get()), "buried on land: peat. " + report);
        BlockState after = helper.getBlockState(open);
        helper.assertTrue(after.getBlock() instanceof DetritusBlock || after.is(Blocks.WATER), "open to oxygenated water it only rots. " + report);
        for (int k = 0; k < 3; k++) helper.assertTrue(turned[k] > 10 && turned[k] < 400, "slow, but within days: " + report);
        helper.succeed();
    }

    private static String name(GameTestHelper helper, BlockPos pos) {
        return helper.getBlockState(pos).getBlock().getName().getString();
    }

    /**
     * A microbial crust on a sand floor at the foot of a sand wall two blocks high: spreading from its faces, it
     * climbs the wall face before any of it reaches the wall's top; and it does reach the top.
     */
    private static void matsClimb(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.setBiome(net.minecraft.world.level.biome.Biomes.PLAINS); // a temperate place (17 °C), whatever the test world is
        for (int x = 0; x < 9; x++) for (int z = 0; z < 3; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.SAND);
        for (int z = 0; z < 3; z++) for (int y = 2; y <= 3; y++) helper.setBlock(new BlockPos(5, y, z), Blocks.SAND);
        Organism crust = Organism.MICROBIAL_CRUST;
        BlockState mat = SerilisBlocks.ORGANISMS.get(crust).get().defaultBlockState();
        helper.setBlock(new BlockPos(2, 2, 1), mat);
        RandomSource random = RandomSource.create(7);
        int firstWall = -1, firstTop = -1;
        boolean wallBelowTop = false;
        long spent = 0;
        int calls = 0;
        for (int t = 1; t <= 6000 && firstTop < 0; t++) {
            // spread from a random mat in the box
            BlockPos pick = null;
            int seen = 0;
            for (int x = 0; x < 9; x++) for (int y = 2; y <= 4; y++) for (int z = 0; z < 3; z++) {
                BlockPos p = new BlockPos(x, y, z);
                if (helper.getBlockState(p).getBlock() instanceof MatBlock && random.nextInt(++seen) == 0) pick = p;
            }
            if (pick == null) break;
            BlockPos at = helper.absolutePos(pick);
            BlockState state = level.getBlockState(at);
            Direction face = MatBlock.randomFace(state, random);
            long s = System.nanoTime();
            BiotaActivity.spreadMat(level, at, state, crust, face, random);
            spent += System.nanoTime() - s;
            calls++;
            for (int z = 0; z < 3; z++) {
                if (firstWall < 0 && MatBlock.has(helper.getBlockState(new BlockPos(4, 2, z)), Direction.EAST)) firstWall = t;
                if (firstTop < 0 && helper.getBlockState(new BlockPos(5, 4, z)).getBlock() instanceof MatBlock) {
                    firstTop = t;
                    for (int zz = 0; zz < 3; zz++) wallBelowTop |= MatBlock.has(helper.getBlockState(new BlockPos(4, 3, zz)), Direction.EAST);
                }
            }
        }
        // the random tick as a whole (judging a face, maybe spreading)
        BlockPos tickAt = helper.absolutePos(new BlockPos(2, 2, 1));
        long tickStart = System.nanoTime();
        for (int k = 0; k < 2000; k++) {
            BlockState state = level.getBlockState(tickAt);
            if (state.getBlock() instanceof MatBlock) BiotaActivity.tickMat(level, tickAt, state, crust, random);
        }
        long tickCost = (System.nanoTime() - tickStart) / 2000;
        String report = String.format(Locale.ROOT, "mats on walls: first on the wall face after %d spreads, on the wall's top after %d "
                + "(the face below the top covered then: %s); %d ns a spread attempt, %d ns a mat's random tick; conditions %s", firstWall, firstTop, wallBelowTop,
                calls == 0 ? 0 : spent / calls, tickCost, BiotaActivity.conditions(level, helper.absolutePos(new BlockPos(3, 2, 1)), crust));
        log(report);
        helper.assertTrue(firstWall > 0, "the crust grows onto the wall: " + report);
        helper.assertTrue(firstTop > firstWall, "and over its top only after climbing it: " + report);
        helper.assertTrue(wallBelowTop, "from the face just below the top: " + report);
        helper.succeed();
    }

    /**
     * A columnar pair (head on a shaft) and a neighbour in a lit pool join up as they are placed; a full (massive) old
     * block stays as it was; the head makes oxygen (bubbles), the covered shaft and a dry one do not. Columns side by
     * side join only at their feet, nothing joins over open water, and two-high domes merge at the top.
     */
    private static void stromatolites(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StromatoliteBlock block = (StromatoliteBlock) SerilisBlocks.DEPOSITS.get(Deposit.STROMATOLITE).get();
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
            helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 5; y++) helper.setBlock(new BlockPos(x, y, z), x == 0 || z == 0 || x == 6 || z == 6 ? Blocks.STONE : Blocks.WATER);
        }
        BlockPos lower = new BlockPos(2, 2, 2), upper = lower.above(), beside = lower.east(), massive = new BlockPos(4, 2, 4), dry = new BlockPos(3, 6, 3);
        BlockState columnar = block.defaultBlockState().setValue(StromatoliteBlock.FORM, StromatoliteBlock.Form.COLUMNAR);
        place(helper, block, lower, columnar.setValue(StromatoliteBlock.WATERLOGGED, true));
        place(helper, block, upper, columnar.setValue(StromatoliteBlock.WATERLOGGED, true));
        place(helper, block, beside, columnar.setValue(StromatoliteBlock.WATERLOGGED, true));
        helper.setBlock(massive, block.defaultBlockState());
        place(helper, block, massive.west(), columnar.setValue(StromatoliteBlock.WATERLOGGED, true));
        place(helper, block, dry, columnar);
        BlockState l = helper.getBlockState(lower), u = helper.getBlockState(upper), b = helper.getBlockState(beside), m = helper.getBlockState(massive);
        double lowerTop = l.getShape(level, helper.absolutePos(lower)).max(Direction.Axis.Y), upperTop = u.getShape(level, helper.absolutePos(upper)).max(Direction.Axis.Y);
        double reach = b.getShape(level, helper.absolutePos(beside)).min(Direction.Axis.X);
        double headProduction = StromatoliteBlock.production(u, level, helper.absolutePos(upper)), shaftProduction = StromatoliteBlock.production(l, level, helper.absolutePos(lower));
        double dryProduction = StromatoliteBlock.production(helper.getBlockState(dry), level, helper.absolutePos(dry));
        float field = WaterChemistry.blockProduction(level, helper.absolutePos(upper));
        String report = String.format(Locale.ROOT, "stromatolites: lower %s, upper %s, beside %s, massive %s; tops %.2f / %.2f; the neighbour reaches x %.2f; "
                        + "oxygen g a day: head %.2f, shaft %.2f, dry %.2f, the field sees the head making %.3f", l, u, b, m, lowerTop, upperTop, reach,
                headProduction, shaftProduction, dryProduction, field * net.github.claraworlddom.serilis.common.world.WaterSolver.DAY);
        log(report);
        helper.assertTrue(l.getValue(StromatoliteBlock.UP) && !l.getValue(StromatoliteBlock.DOWN) && l.getValue(StromatoliteBlock.EAST), "the lower block joins up and east: " + report);
        helper.assertTrue(u.getValue(StromatoliteBlock.DOWN) && !u.getValue(StromatoliteBlock.UP), "the upper one is a head: " + report);
        helper.assertTrue(b.getValue(StromatoliteBlock.WEST), "the neighbour joins back: " + report);
        helper.assertTrue(lowerTop == 1.0 && upperTop < 1.0, "a shaft fills to the top, a head does not: " + report);
        helper.assertTrue(reach == 0.0, "the neighbour's foot reaches across to it: " + report);
        helper.assertTrue(m.getValue(StromatoliteBlock.FORM) == StromatoliteBlock.Form.MASSIVE && !m.getValue(StromatoliteBlock.WEST)
                && m.getShape(level, helper.absolutePos(massive)).max(Direction.Axis.Y) == 1.0, "an old full block stays full: " + report);
        helper.assertTrue(headProduction > 0 && shaftProduction == 0 && dryProduction == 0, "only the living, submerged, lit head makes oxygen: " + report);
        helper.assertTrue(field > 0, "the water chemistry counts the shaped head as a producer: " + report);
        // no lintels: a second column beside the first, two high, joins it only at the feet; a block put over open
        // water beside it joins nothing; two-high domes grow together sideways at the top as well
        BlockPos upperBeside = beside.above(), gap = upperBeside.east();
        place(helper, block, upperBeside, columnar.setValue(StromatoliteBlock.WATERLOGGED, true));
        place(helper, block, gap, columnar.setValue(StromatoliteBlock.WATERLOGGED, true));
        BlockState domal = block.defaultBlockState().setValue(StromatoliteBlock.FORM, StromatoliteBlock.Form.DOMAL).setValue(StromatoliteBlock.WATERLOGGED, true);
        BlockPos domeA = new BlockPos(2, 2, 5), domeB = domeA.east();
        for (BlockPos p : new BlockPos[]{domeA, domeB, domeA.above(), domeB.above()}) place(helper, block, p, domal);
        BlockState u2 = helper.getBlockState(upper), ub = helper.getBlockState(upperBeside), g = helper.getBlockState(gap),
                l2 = helper.getBlockState(lower), da = helper.getBlockState(domeA.above()), db = helper.getBlockState(domeB.above());
        String joins = String.format(Locale.ROOT, "upper %s, upper beside %s, over the gap %s, lower %s, domes %s / %s", u2, ub, g, l2, da, db);
        log("stromatolite joins: " + joins);
        helper.assertTrue(l2.getValue(StromatoliteBlock.EAST) && !u2.getValue(StromatoliteBlock.EAST) && !ub.getValue(StromatoliteBlock.WEST),
                "two columns join at their feet, not above (no arch): " + joins);
        helper.assertTrue(!g.getValue(StromatoliteBlock.WEST) && !ub.getValue(StromatoliteBlock.EAST), "no join over open water: " + joins);
        helper.assertTrue(da.getValue(StromatoliteBlock.EAST) && db.getValue(StromatoliteBlock.WEST), "domes grown together join: " + joins);
        helper.succeed();
    }

    /**
     * Fossil stromatolite heads (4 December 2026) take the living forms' shapes and joins (a columnar head on a shaft,
     * feet joined to a neighbour) but are dead: no mat, so no oxygen in a lit pool, and no growth (not randomly
     * ticking); they don't join living heads.
     */
    private static void fossilHeads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var fossil = SerilisBlocks.FOSSIL_STROMATOLITE_HEAD.get();
        StromatoliteBlock living = (StromatoliteBlock) SerilisBlocks.DEPOSITS.get(Deposit.STROMATOLITE).get();
        for (int x = 0; x < 6; x++) for (int z = 0; z < 6; z++) {
            helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 5; y++) helper.setBlock(new BlockPos(x, y, z), x == 0 || z == 0 || x == 5 || z == 5 ? Blocks.STONE : Blocks.WATER);
        }
        BlockPos lower = new BlockPos(2, 2, 2), upper = lower.above(), beside = lower.east(), live = lower.south();
        BlockState columnar = fossil.defaultBlockState().setValue(StromatoliteBlock.FORM, StromatoliteBlock.Form.COLUMNAR).setValue(StromatoliteBlock.WATERLOGGED, true);
        for (BlockPos p : new BlockPos[]{lower, upper, beside}) {
            BlockPos at = helper.absolutePos(p);
            level.setBlock(at, fossil.connected(columnar, level, at), 3);
        }
        BlockPos liveAt = helper.absolutePos(live);
        level.setBlock(liveAt, living.connected(living.defaultBlockState().setValue(StromatoliteBlock.FORM, StromatoliteBlock.Form.COLUMNAR)
                .setValue(StromatoliteBlock.WATERLOGGED, true), level, liveAt), 3);
        BlockState l = helper.getBlockState(lower), u = helper.getBlockState(upper), b = helper.getBlockState(beside);
        BlockState shapedLiving = living.defaultBlockState().setValue(StromatoliteBlock.FORM, StromatoliteBlock.Form.COLUMNAR)
                .setValue(StromatoliteBlock.DOWN, true);
        double fossilTop = u.getShape(level, helper.absolutePos(upper)).max(Direction.Axis.Y);
        double livingTop = shapedLiving.getShape(level, BlockPos.ZERO).max(Direction.Axis.Y);
        float oxygen = WaterChemistry.blockProduction(level, helper.absolutePos(upper));
        String report = String.format(Locale.ROOT, "fossil heads: lower %s, upper %s, beside %s; head top %.3f (living %.3f); oxygen %.4f; ticking %s",
                l, u, b, fossilTop, livingTop, oxygen, u.isRandomlyTicking());
        log(report);
        helper.assertTrue(l.getValue(StromatoliteBlock.UP) && l.getValue(StromatoliteBlock.EAST) && !l.getValue(StromatoliteBlock.SOUTH),
                "the fossil shaft joins up and to its fossil neighbour, not to the living head: " + report);
        helper.assertTrue(u.getValue(StromatoliteBlock.DOWN) && !u.getValue(StromatoliteBlock.UP) && b.getValue(StromatoliteBlock.WEST), "a head on the shaft: " + report);
        helper.assertTrue(Math.abs(fossilTop - livingTop) < 1e-9, "the same head shape as a living one: " + report);
        helper.assertTrue(oxygen == 0 && !u.isRandomlyTicking(), "a fossil makes no oxygen and doesn't grow: " + report);
        helper.succeed();
    }

    private static void place(GameTestHelper helper, StromatoliteBlock block, BlockPos pos, BlockState state) {
        BlockPos at = helper.absolutePos(pos);
        helper.getLevel().setBlock(at, block.connected(state, helper.getLevel(), at), 3);
    }

    /**
     * Two crusts on sand, alike but for detritus lying at the four corners around one of them: driven by the same
     * random ticks (new growth cleared each time), the fed one spreads about half as often again (detritus is found
     * half the time, and then the odds halve).
     */
    private static void detritusFeeds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.setBiome(net.minecraft.world.level.biome.Biomes.PLAINS); // a temperate place (17 °C), whatever the test world is
        Organism crust = Organism.MICROBIAL_CRUST;
        BlockState mat = SerilisBlocks.ORGANISMS.get(crust).get().defaultBlockState();
        BlockPos fed = new BlockPos(2, 2, 2), plain = new BlockPos(7, 2, 2);
        // a clean slate around both: test positions are reused between batches, and whatever an earlier test left beside
        // a crust (a block to climb, a missing floor) changes where it can spread
        for (int x = 0; x < 10; x++) for (int z = 0; z < 5; z++) for (int y = 0; y <= 5; y++) {
            helper.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.STONE : y == 1 ? Blocks.SAND : Blocks.AIR);
        }
        // (then a moment for the lighting to catch up: a crust needs sky light 10, and the light engine works off the
        // server thread)
        helper.runAfterDelay(40, () -> detritusFeeds(helper, level, crust, mat, fed, plain));
    }

    private static final int TICKS = 32000;

    private static void detritusFeeds(GameTestHelper helper, ServerLevel level, Organism crust, BlockState mat, BlockPos fed, BlockPos plain) {
        for (int[] d : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) helper.setBlock(fed.offset(d[0], 0, d[1]), SerilisBlocks.DETRITUS.get().defaultBlockState());
        int[] spreads = new int[2];
        BlockPos[] centres = {fed, plain};
        int lightFed = level.getBrightness(net.minecraft.world.level.LightLayer.SKY, helper.absolutePos(fed).east()), lightPlain = level.getBrightness(net.minecraft.world.level.LightLayer.SKY, helper.absolutePos(plain).east());
        long start = System.nanoTime();
        // (rain forced over both: crusts spread only when wet, and the test compares food, not weather; and enough random
        // ticks that the ratio's noise, about ±0.09 at 1.5, sits well inside the bounds)
        var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(helper.absolutePos(new BlockPos(-1, -1, -1)),
                helper.absolutePos(new BlockPos(11, 6, 6)));
        net.github.claraworlddom.serilis.common.world.weather.PlanetWeather.force(level, box, 5);
        try {
            for (int k = 0; k < 2; k++) {
                RandomSource random = RandomSource.create(99);
                BlockPos c = helper.absolutePos(centres[k]);
                for (int t = 0; t < TICKS; t++) {
                    level.setBlock(c, mat, 2);
                    BiotaActivity.tickMat(level, c, mat, crust, random);
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        BlockPos n = c.relative(d);
                        if (level.getBlockState(n).getBlock() instanceof MatBlock) {
                            spreads[k]++;
                            level.setBlock(n, Blocks.AIR.defaultBlockState(), 2);
                        }
                    }
                }
            }
        } finally {
            net.github.claraworlddom.serilis.common.world.weather.PlanetWeather.clearForce(level, box);
        }
        long cost = (System.nanoTime() - start) / (2L * TICKS);
        String report = String.format(Locale.ROOT, "detritus feeding: %d spreads beside detritus against %d without, over %d random ticks "
                + "(odds 1 in %d, 1 in %d with detritus found); %d ns a tick; conditions %s; sky light beside them at the start %d and %d", spreads[0], spreads[1], TICKS, crust.spreadOdds, BiotaActivity.spreadOdds(crust, true), cost,
                BiotaActivity.conditions(level, helper.absolutePos(plain), crust), lightFed, lightPlain);
        log(report);
        helper.assertTrue(spreads[1] > 160, "an unfed crust still spreads: " + report);
        helper.assertTrue(spreads[0] > spreads[1] * 1.2 && spreads[0] < spreads[1] * 2.2, "detritus makes it spread clearly more often, not explosively: " + report);
        helper.succeed();
    }

    /**
     * (4 December 2026) A crust grows only when wet: under forced rain it spreads at its usual odds; with the weather
     * dry (forced to 0 mm/h) only on the dew's chances (0.25 × humidity², 9% at the 0.6 humidity outside Serilis
     * worlds). Same random ticks for both, new growth cleared each time.
     */
    private static void crustGrowsWhenWet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.setBiome(net.minecraft.world.level.biome.Biomes.PLAINS);
        for (int x = 0; x < 10; x++) for (int z = 0; z < 5; z++) for (int y = 0; y <= 5; y++) {
            helper.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.STONE : y == 1 ? Blocks.SAND : Blocks.AIR);
        }
        helper.runAfterDelay(40, () -> {
            Organism crust = Organism.MICROBIAL_CRUST;
            BlockState mat = SerilisBlocks.ORGANISMS.get(crust).get().defaultBlockState();
            net.minecraft.world.level.levelgen.structure.BoundingBox box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(
                    helper.absolutePos(new BlockPos(-1, -1, -1)), helper.absolutePos(new BlockPos(11, 6, 6)));
            int[] spreads = new int[2];
            try {
                for (int k = 0; k < 2; k++) {
                    net.github.claraworlddom.serilis.common.world.weather.PlanetWeather.force(level, box, k == 0 ? 5 : 0);
                    RandomSource random = RandomSource.create(99);
                    BlockPos c = helper.absolutePos(new BlockPos(4, 2, 2));
                    for (int t = 0; t < 8000; t++) {
                        level.setBlock(c, mat, 2);
                        BiotaActivity.tickMat(level, c, mat, crust, random);
                        for (Direction d : Direction.Plane.HORIZONTAL) {
                            BlockPos n = c.relative(d);
                            if (level.getBlockState(n).getBlock() instanceof MatBlock) {
                                spreads[k]++;
                                level.setBlock(n, Blocks.AIR.defaultBlockState(), 2);
                            }
                        }
                    }
                }
            } finally {
                net.github.claraworlddom.serilis.common.world.weather.PlanetWeather.clearForce(level, box);
            }
            String report = String.format(Locale.ROOT, "crust wetness: %d spreads in rain, %d dry, over 8000 random ticks each", spreads[0], spreads[1]);
            log(report);
            helper.assertTrue(spreads[0] > 40, "a wet crust spreads: " + report);
            helper.assertTrue(spreads[1] < spreads[0] * 0.2, "a dry crust spreads only on dew: " + report);
            helper.succeed();
        });
    }
}
