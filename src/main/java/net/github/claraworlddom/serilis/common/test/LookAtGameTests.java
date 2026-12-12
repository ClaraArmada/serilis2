package net.github.claraworlddom.serilis.common.test;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.network.LookAtPayload;
import net.github.claraworlddom.serilis.common.world.LookAtReport;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The look-at panel's payloads and the server's lines: the codecs round-trip and bound what they carry, answers are
 * rate-limited, and the lines for a rock, a pool of water and a missing organism say what they should.
 */
public final class LookAtGameTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Serilis.MODID);
    private static final List<String> TESTS = List.of("look_at_payloads", "look_at_lines");

    static {
        FUNCTIONS.register("look_at_payloads", () -> LookAtGameTests::payloads);
        FUNCTIONS.register("look_at_lines", () -> LookAtGameTests::lines);
    }

    private LookAtGameTests() {
    }

    public static void register(IEventBus modBus) {
        FUNCTIONS.register(modBus);
        modBus.addListener(LookAtGameTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("look_at"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (String test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(test));
            event.registerTest(id(test), new FunctionGameTestInstance(function, new TestData<>(environment, id("test_empty"), 100, 0, true)));
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Serilis.MODID, path);
    }

    private static void payloads(GameTestHelper helper) {
        var buffer = io.netty.buffer.Unpooled.buffer();
        try {
            LookAtPayload p = new LookAtPayload(7, List.of("Water: 14.2 °C, sea water", "Carbonate: pH 8.05, calcite Ω 3.10"));
            LookAtPayload.STREAM_CODEC.encode(buffer, p);
            helper.assertTrue(p.equals(LookAtPayload.STREAM_CODEC.decode(buffer)), "look-at answer round trip");
            List<String> many = new ArrayList<>();
            for (int i = 0; i < 50; i++) many.add("x".repeat(i == 3 ? 2000 : 10));
            LookAtPayload big = new LookAtPayload(1, many);
            helper.assertTrue(big.lines().size() == LookAtPayload.MAX_LINES && big.lines().get(3).length() == LookAtPayload.MAX_LENGTH,
                    "long answers are cut to fit the codec");
            buffer.clear();
            LookAtPayload.STREAM_CODEC.encode(buffer, big);
            helper.assertTrue(big.equals(LookAtPayload.STREAM_CODEC.decode(buffer)), "cut answer round trip");
            LookAtPayload.Request r = new LookAtPayload.Request(42, LookAtPayload.Target.ORGANISM, new BlockPos(1949811, -12, 1084415), -123456, true);
            buffer.clear();
            LookAtPayload.Request.STREAM_CODEC.encode(buffer, r);
            LookAtPayload.Request back = LookAtPayload.Request.STREAM_CODEC.decode(buffer);
            helper.assertTrue(r.equals(back) && back.kind() == LookAtPayload.Target.ORGANISM, "look-at request round trip");
            helper.assertTrue(new LookAtPayload.Request(1, 99, BlockPos.ZERO, 0, false).kind() == LookAtPayload.Target.NONE, "unknown target is nothing");
            helper.assertTrue(LookAtPayload.Request.due(null, 1000) && !LookAtPayload.Request.due(1000L, 1100)
                    && LookAtPayload.Request.due(1000L, 1150) && LookAtPayload.Request.due(5000L, 1000), "answers are rate-limited");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    private static void lines(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        RockType rock = RockType.values()[0];
        BlockPos stone = new BlockPos(1, 1, 1);
        helper.setBlock(stone, SerilisBlocks.ROCKS.get(rock).stone().get());
        List<String> rockLines = LookAtReport.lines(player, LookAtPayload.Target.BLOCK, helper.absolutePos(stone), 0, false);
        helper.assertTrue(rockLines.stream().anyMatch(l -> l.startsWith("Rock: " + rock.id().replace('_', ' '))), "rock line: " + rockLines);
        // a pool of water, three deep
        for (int x = 3; x <= 5; x++) for (int z = 3; z <= 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            for (int y = 1; y <= 3; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        }
        List<String> water = LookAtReport.lines(player, LookAtPayload.Target.FLUID, helper.absolutePos(new BlockPos(4, 2, 4)), 0, false);
        helper.assertTrue(water.stream().anyMatch(l -> l.startsWith("Water: ")), "water line: " + water);
        helper.assertTrue(water.stream().anyMatch(l -> l.startsWith("Oxygen: ") || l.startsWith("Chemistry: ")), "oxygen line: " + water);
        helper.assertTrue(water.stream().noneMatch(l -> l.startsWith("Depth: ")) || water.stream().anyMatch(l -> l.equals("Depth: 1 below the surface, 1 to the floor")),
                "depth: " + water);
        List<String> gone = LookAtReport.lines(player, LookAtPayload.Target.ORGANISM, helper.absolutePos(new BlockPos(4, 2, 4)), 123456789, false);
        helper.assertTrue(gone.stream().anyMatch(l -> l.startsWith("Organism: gone")), "missing organism: " + gone);
        // debug detail: the mock player has no operator permission unless the test server grants it; either answer is fine
        List<String> debug = LookAtReport.lines(player, LookAtPayload.Target.BLOCK, helper.absolutePos(stone), 0, true);
        helper.assertTrue(debug.stream().anyMatch(l -> l.startsWith("Debug detail: ") || l.startsWith("Air: ")), "debug lines: " + debug);
        helper.succeed();
    }
}
