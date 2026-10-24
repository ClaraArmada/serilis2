package net.github.claraworlddom.serilis.common.test;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.FallingShapeBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Consumer;

/**
 * In-game tests (run with {@code ./gradlew runGameTestServer}): what the rock blocks drop, that every cobblestone smelts
 * back into stone, that loose blocks collapse, and that loose rocks and boulders fall (into water, waterlogged). The world generation itself is covered by the unit tests.
 */
public final class SerilisGameTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Serilis.MODID);

    private static final List<String> TESTS = List.of("rock_drops", "cobblestone_smelts_to_stone", "loose_pillar_collapses",
            "rocks_fall");

    static {
        FUNCTIONS.register("rock_drops", () -> SerilisGameTests::rockDrops);
        FUNCTIONS.register("cobblestone_smelts_to_stone", () -> SerilisGameTests::cobblestoneSmelts);
        FUNCTIONS.register("loose_pillar_collapses", () -> SerilisGameTests::loosePillarCollapses);
        FUNCTIONS.register("rocks_fall", () -> SerilisGameTests::rocksFall);
    }

    private SerilisGameTests() {
    }

    public static void register(IEventBus modBus) {
        FUNCTIONS.register(modBus);
        modBus.addListener(SerilisGameTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("default"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (String test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(test));
            event.registerTest(id(test), new FunctionGameTestInstance(function,
                    new TestData<>(environment, Identifier.withDefaultNamespace("empty"), 200, 0, true)));
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Serilis.MODID, path);
    }

    // ---------------------------------------------------------------- tests

    /** Stone breaks into its cobblestone (itself with silk touch); cobblestone and gravel drop themselves; boulders break into loose rocks. */
    private static void rockDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE), shovel = new ItemStack(Items.IRON_SHOVEL);
        ItemStack silkPickaxe = new ItemStack(Items.IRON_PICKAXE);
        silkPickaxe.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
        for (RockType rock : RockType.values()) {
            SerilisBlocks.RockBlocks blocks = SerilisBlocks.ROCKS.get(rock);
            expectDrop(helper, level, pos, blocks.stone().get(), pickaxe, blocks.cobblestone().get(), 1, 1);
            expectDrop(helper, level, pos, blocks.stone().get(), silkPickaxe, blocks.stone().get(), 1, 1);
            expectDrop(helper, level, pos, blocks.cobblestone().get(), pickaxe, blocks.cobblestone().get(), 1, 1);
            expectDrop(helper, level, pos, blocks.gravel().get(), shovel, blocks.gravel().get(), 1, 1);
            expectDrop(helper, level, pos, blocks.boulder().get(), pickaxe, blocks.loose().get(), 2, 4);
        }
        helper.succeed();
    }

    private static void expectDrop(GameTestHelper helper, ServerLevel level, BlockPos pos, Block block, ItemStack tool, Block expected, int min, int max) {
        List<ItemStack> drops = Block.getDrops(block.defaultBlockState(), level, pos, null, null, tool);
        int count = drops.stream().filter(stack -> stack.is(expected.asItem())).mapToInt(ItemStack::getCount).sum();
        boolean onlyExpected = drops.stream().allMatch(stack -> stack.is(expected.asItem()));
        helper.assertTrue(onlyExpected && count >= min && count <= max,
                block.getName().getString() + " with " + tool.getHoverName().getString() + " dropped " + drops + ", expected " + min + "-" + max + " " + expected.getName().getString());
    }

    private static void cobblestoneSmelts(GameTestHelper helper) {
        for (RockType rock : RockType.values()) {
            ResourceKey<Recipe<?>> key = ResourceKey.create(Registries.RECIPE, id(rock.id() + "_from_cobblestone"));
            helper.assertTrue(helper.getLevel().getServer().getRecipeManager().byKey(key).isPresent(), "missing recipe " + key.identifier());
        }
        helper.succeed();
    }

    /** A five-high sand pillar on a floor collapses to at most three high (a two-block drop holds 10% of the time), with no sand lost. */
    private static void loosePillarCollapses(GameTestHelper helper) {
        Block sand = SerilisBlocks.SAND.get();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        for (int y = 2; y <= 6; y++) helper.setBlock(new BlockPos(4, y, 4), sand);
        helper.succeedWhen(() -> {
            int total = 0, highest = 0;
            for (int x = 0; x < 9; x++) {
                for (int z = 0; z < 9; z++) {
                    for (int y = 2; y <= 8; y++) {
                        if (helper.getBlockState(new BlockPos(x, y, z)).is(sand)) {
                            total++;
                            highest = Math.max(highest, y);
                        }
                    }
                }
            }
            helper.assertTrue(total == 5, "sand blocks after the collapse: " + total);
            helper.assertTrue(highest <= 4, "sand still stands " + (highest - 1) + " high");
        });
    }

    /** A loose rock and a boulder fall when their support goes; a rock dropped into water lands waterlogged. */
    private static void rocksFall(GameTestHelper helper) {
        SerilisBlocks.RockBlocks granite = SerilisBlocks.ROCKS.get(RockType.GRANITE);
        Block rock = granite.loose().get(), boulder = granite.boulder().get();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.DIRT);
        helper.setBlock(new BlockPos(2, 3, 2), rock);
        helper.setBlock(new BlockPos(5, 2, 5), Blocks.DIRT);
        helper.setBlock(new BlockPos(5, 3, 5), boulder);
        // a one-block pool walled in, with a rock held over it
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) helper.setBlock(new BlockPos(7 + dx, 2, 7 + dz), Blocks.STONE);
        helper.setBlock(new BlockPos(7, 2, 7), Blocks.WATER);
        helper.setBlock(new BlockPos(7, 4, 7), Blocks.DIRT);
        helper.setBlock(new BlockPos(7, 5, 7), rock);
        helper.runAfterDelay(5, () -> {
            helper.setBlock(new BlockPos(2, 2, 2), Blocks.AIR);
            helper.setBlock(new BlockPos(5, 2, 5), Blocks.AIR);
            helper.setBlock(new BlockPos(7, 4, 7), Blocks.AIR);
            helper.succeedWhen(() -> {
                helper.assertBlockPresent(rock, new BlockPos(2, 2, 2));
                helper.assertBlockPresent(boulder, new BlockPos(5, 2, 5));
                helper.assertBlockPresent(rock, new BlockPos(7, 2, 7));
                helper.assertTrue(helper.getBlockState(new BlockPos(7, 2, 7)).getValue(FallingShapeBlock.WATERLOGGED), "the rock in the pool isn't waterlogged");
            });
        });
    }
}
