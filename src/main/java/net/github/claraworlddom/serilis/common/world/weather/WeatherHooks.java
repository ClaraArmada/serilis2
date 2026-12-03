package net.github.claraworlddom.serilis.common.world.weather;

import net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects;
import net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Where vanilla asks about the weather (mixins on {@code Level}, {@code ClientLevel}, {@code FireBlock}), the answer from
 * the planetary weather instead: the local precipitation at a position (so farmland, fire, cauldrons, entities getting
 * wet, fishing, lightning, leaves dripping and the rain drawn on the client all follow it) and, on the client, the
 * rain and thunder strength where the camera is (so the sky's darkening, fog, stars, rain sounds and splashes do).
 * Null or a negative value: not governed here, vanilla's answer stands.
 */
public final class WeatherHooks {
    private WeatherHooks() {
    }

    /** The client's side (set by client code; null on a dedicated server). */
    public interface Client {
        /** Precipitation in a column of the client's world at a height, or null where the weather isn't ours. */
        Biome.@Nullable Precipitation precipitationAt(Level level, BlockPos pos);

        /** Rain strength 0..1 where the camera is; negative: not ours. */
        float rainLevel(Level level, float partialTicks);

        /** Thunder strength 0..1 where the camera is; negative: not ours. */
        float thunderLevel(Level level, float partialTicks);
    }

    private static volatile @Nullable Client client;

    public static void setClient(Client c) {
        client = c;
    }

    /** {@code Level.precipitationAt}: as vanilla, nothing under cover or below the ground's top; else the weather's own. */
    public static Biome.@Nullable Precipitation precipitationAt(Level level, BlockPos pos) {
        if (level instanceof ServerLevel server) {
            double rain = PlanetWeather.rainAt(server, pos);
            if (Double.isNaN(rain)) return null;
            if (rain < PlanetWeather.RAIN_MIN) return Biome.Precipitation.NONE;
            if (!level.canSeeSky(pos) || level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).getY() > pos.getY()) return Biome.Precipitation.NONE;
            return phase(server, pos);
        }
        Client c = client;
        return c == null ? null : c.precipitationAt(level, pos);
    }

    /** Snow at or below 1 °C of the air at a position (the temperature model's), rain above. */
    public static Biome.Precipitation phase(ServerLevel level, BlockPos pos) {
        return WorldTemperature.of(level).airTemperature(pos) <= TemperatureEffects.SNOW_BELOW ? Biome.Precipitation.SNOW : Biome.Precipitation.RAIN;
    }

    public static float rainLevel(Level level, float partialTicks) {
        Client c = client;
        return c == null || !level.isClientSide() ? -1 : c.rainLevel(level, partialTicks);
    }

    public static float thunderLevel(Level level, float partialTicks) {
        Client c = client;
        return c == null || !level.isClientSide() ? -1 : c.thunderLevel(level, partialTicks);
    }

    /** Whether the weather of a level is the planetary weather (vanilla's global cycle replaced). */
    public static boolean governs(Level level) {
        return level instanceof ServerLevel server && PlanetWeather.of(server) != null;
    }
}
