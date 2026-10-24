package net.github.claraworlddom.serilis.common.world.probe;

import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The air at a position, from the world's climate model: temperature (with altitude), humidity, dew point, pressure
 * (standard atmosphere, one block = one metre above sea level), density, wind and light.
 */
public final class Atmosphere {
    private Atmosphere() {
    }

    public record Reading(double temperature, double humidity, double dewPoint, double pressure, double density,
                          ClimateModel.Wind wind, boolean sheltered, int skyLight, int blockLight, boolean raining) {
    }

    /** null outside Serilis worlds. */
    public static Reading read(ServerLevel level, BlockPos pos) {
        if (!(level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return null;
        ClimateModel climate = generator.climate(level.getChunkSource().randomState());
        double t = climate.temperature(pos.getX(), pos.getZ(), pos.getY());
        double rh = Math.clamp(climate.humidity(pos.getX(), pos.getZ()), 0.01, 1);
        // Magnus formula
        double a = 17.62, b = 243.12, gamma = Math.log(rh) + a * t / (b + t);
        double dewPoint = b * gamma / (a - gamma);
        double altitude = pos.getY() - generator.getSeaLevel();
        double pressure = 1013.25 * Math.pow(Math.max(0.01, 1 - 2.25577e-5 * altitude), 5.25588);
        double density = pressure * 100 / (287.05 * (t + 273.15));
        boolean sheltered = !level.canSeeSky(pos);
        ClimateModel.Wind wind = sheltered ? new ClimateModel.Wind(0, 0) : climate.wind(pos.getX(), pos.getZ());
        return new Reading(t, rh, dewPoint, pressure, density, wind, sheltered,
                level.getBrightness(LightLayer.SKY, pos), level.getBrightness(LightLayer.BLOCK, pos), level.isRainingAt(pos));
    }

    public static List<Component> report(Reading r, boolean temperature, boolean wind, boolean all) {
        List<Component> lines = new ArrayList<>();
        if (r == null) {
            lines.add(Component.literal("No Serilis climate in this world").withStyle(ChatFormatting.GRAY));
            return lines;
        }
        if (temperature || all) {
            lines.add(line("Temperature", String.format(Locale.ROOT, "%.1f °C", r.temperature())));
        }
        if (all) {
            lines.add(line("Humidity", String.format(Locale.ROOT, "%.0f %%  (dew point %.1f °C)", r.humidity() * 100, r.dewPoint())));
            lines.add(line("Pressure", String.format(Locale.ROOT, "%.1f hPa, air density %.3f kg/m³", r.pressure(), r.density())));
        }
        if (wind || all) {
            lines.add(line("Wind", r.sheltered() ? "sheltered (no open sky above)"
                    : String.format(Locale.ROOT, "%.1f m/s towards %s (%.0f°)", r.wind().speed(), compass(r.wind().bearing()), r.wind().bearing())));
        }
        if (all) {
            lines.add(line("Light", String.format(Locale.ROOT, "sky %d, block %d%s", r.skyLight(), r.blockLight(), r.raining() ? ", raining" : "")));
        }
        return lines;
    }

    static Component line(String label, String value) {
        return Component.literal(label + ": ").withStyle(ChatFormatting.GRAY).append(Component.literal(value).withStyle(ChatFormatting.WHITE));
    }

    static String compass(double bearing) {
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return names[(int) Math.round(bearing / 45) % 8];
    }
}
