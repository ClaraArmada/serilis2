package net.github.claraworlddom.serilis.common.test;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects;
import net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature;
import net.github.claraworlddom.serilis.common.world.weather.PlanetWeather;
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
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Consumer;

/**
 * The planetary weather's local precipitation as vanilla sees it: each test forces rain over its own area
 * ({@link PlanetWeather#force}) and fixes the temperature there, then checks what {@code isRainingAt} and
 * {@code precipitationAt} answer (the mixins on {@code Level}) and that the precipitation pass settles snow from it.
 */
public final class WeatherGameTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Serilis.MODID);
    private static final List<String> TESTS = List.of("weather_local_rain_and_snow");

    static {
        FUNCTIONS.register("weather_local_rain_and_snow", () -> WeatherGameTests::localRainAndSnow);
    }

    private WeatherGameTests() {
    }

    public static void register(IEventBus modBus) {
        FUNCTIONS.register(modBus);
        modBus.addListener(WeatherGameTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("weather"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (String test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(test));
            event.registerTest(id(test), new FunctionGameTestInstance(function, new TestData<>(environment, id("test_empty"), 200, 0, true)));
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Serilis.MODID, path);
    }

    /** Forced rain: rain at 10 °C, snow (settling) at -5 °C, nothing under a roof, nothing once it stops. */
    private static void localRainAndSnow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BoundingBox box = BoundingBox.fromCorners(helper.absolutePos(new BlockPos(-1, -1, -1)), helper.absolutePos(new BlockPos(12, 16, 12)));
        RandomSource random = RandomSource.create(11);
        try {
            for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y <= 14; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            }
            // a roof over one column
            helper.setBlock(new BlockPos(4, 5, 4), Blocks.STONE);
            BlockPos open = helper.absolutePos(new BlockPos(1, 2, 1)), covered = helper.absolutePos(new BlockPos(4, 2, 4));
            PlanetWeather.force(level, box, 5);
            WorldTemperature.override(level, box, 10, 10);
            helper.assertTrue(level.isRainingAt(open), "forced rain at 10 °C isn't rain at the ground");
            helper.assertTrue(!level.isRainingAt(covered), "it rains under a roof");
            WorldTemperature.override(level, box, -5, -5);
            helper.assertTrue(level.precipitationAt(open) == Biome.Precipitation.SNOW, "forced rain at -5 °C isn't snow: " + level.precipitationAt(open));
            helper.assertTrue(!level.isRainingAt(open), "snow counts as rain");
            for (int k = 0; k < 20 && !level.getBlockState(open).is(Blocks.SNOW); k++) TemperatureEffects.precipitationTick(level, open, random);
            helper.assertTrue(level.getBlockState(open).is(Blocks.SNOW), "snow didn't settle from the weather's snowfall");
            PlanetWeather.force(level, box, 0);
            helper.assertTrue(level.precipitationAt(open) == Biome.Precipitation.NONE, "precipitation once it stopped: " + level.precipitationAt(open));
        } finally {
            PlanetWeather.clearForce(level, box);
            WorldTemperature.clearOverride(level, box);
        }
        helper.succeed();
    }
}
