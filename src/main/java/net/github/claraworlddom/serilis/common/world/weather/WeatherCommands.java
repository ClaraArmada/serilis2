package net.github.claraworlddom.serilis.common.world.weather;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.TimeArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Commands for the planetary weather (operators):
 * <ul>
 *     <li>{@code /serilis weather [here]}: the atmosphere where you stand (vapour, humidity, cloud, base and top, rain
 *     and what falls here, anomalies, wind, lifting, instability, thunderstorm) and the costs;</li>
 *     <li>{@code /serilis weather humidity <0..1.5> [radius]}, {@code rain [radius]}, {@code snow [radius]},
 *     {@code storm [hPa]}, {@code clear [radius]}, {@code anomaly <°C> [radius]}: change the air round you (the change
 *     then moves and evolves; rain starts within a step, five seconds);</li>
 *     <li>{@code /serilis weather fastforward <steps>}: run the atmosphere ahead (a step is 100 ticks);</li>
 * </ul>
 * and, on Serilis worlds, vanilla's {@code /weather clear|rain|thunder} seeds that weather round you instead of
 * switching a global cycle (elsewhere it is vanilla's).
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class WeatherCommands {
    static final int DEFAULT_RADIUS = 1200;

    private WeatherCommands() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("serilis")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("weather")
                        .executes(WeatherCommands::here)
                        .then(Commands.literal("here").executes(WeatherCommands::here))
                        .then(Commands.literal("humidity").then(Commands.argument("relative", DoubleArgumentType.doubleArg(0, 1.5))
                                .executes(c -> humidity(c, DoubleArgumentType.getDouble(c, "relative"), DEFAULT_RADIUS))
                                .then(radius(c -> humidity(c, DoubleArgumentType.getDouble(c, "relative"), IntegerArgumentType.getInteger(c, "radius"))))))
                        .then(Commands.literal("rain").executes(c -> rain(c, DEFAULT_RADIUS, 0))
                                .then(radius(c -> rain(c, IntegerArgumentType.getInteger(c, "radius"), 0))))
                        .then(Commands.literal("snow").executes(c -> rain(c, DEFAULT_RADIUS, -1))
                                .then(radius(c -> rain(c, IntegerArgumentType.getInteger(c, "radius"), -1))))
                        .then(Commands.literal("storm").executes(c -> storm(c, 14))
                                .then(Commands.argument("hPa", DoubleArgumentType.doubleArg(1, 40)).executes(c -> storm(c, DoubleArgumentType.getDouble(c, "hPa")))))
                        .then(Commands.literal("clear").executes(c -> clear(c, DEFAULT_RADIUS))
                                .then(radius(c -> clear(c, IntegerArgumentType.getInteger(c, "radius")))))
                        .then(Commands.literal("anomaly").then(Commands.argument("celsius", DoubleArgumentType.doubleArg(-20, 20))
                                .executes(c -> anomaly(c, DoubleArgumentType.getDouble(c, "celsius"), DEFAULT_RADIUS))
                                .then(radius(c -> anomaly(c, DoubleArgumentType.getDouble(c, "celsius"), IntegerArgumentType.getInteger(c, "radius"))))))
                        .then(Commands.literal("fastforward").then(Commands.argument("steps", IntegerArgumentType.integer(1, 5000))
                                .executes(c -> fastForward(c, IntegerArgumentType.getInteger(c, "steps")))))));
        // vanilla's /weather: local weather round the caller on Serilis worlds (same nodes, so these replace its commands)
        event.getDispatcher().register(Commands.literal("weather")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(vanilla("clear", 0))
                .then(vanilla("rain", 1))
                .then(vanilla("thunder", 2)));
    }

    private interface Run {
        int run(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException;
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Integer> radius(Run run) {
        return Commands.argument("radius", IntegerArgumentType.integer(64, 20000)).executes(run::run);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> vanilla(String name, int kind) {
        return Commands.literal(name).executes(c -> vanillaWeather(c, kind, -1))
                .then(Commands.argument("duration", TimeArgument.time(1)).executes(c -> vanillaWeather(c, kind, IntegerArgumentType.getInteger(c, "duration"))));
    }

    private static int vanillaWeather(CommandContext<CommandSourceStack> c, int kind, int duration) {
        CommandSourceStack source = c.getSource();
        PlanetWeather w = PlanetWeather.of(source.getLevel());
        if (w == null) {
            // not a Serilis world: vanilla's global cycle, as /weather always did
            var random = source.getLevel().getRandom();
            switch (kind) {
                case 0 -> source.getServer().setWeatherParameters(duration < 0 ? ServerLevelConstants.RAIN_DELAY.sample(random) : duration, 0, false, false);
                case 1 -> source.getServer().setWeatherParameters(0, duration < 0 ? ServerLevelConstants.RAIN_DURATION.sample(random) : duration, true, false);
                default -> source.getServer().setWeatherParameters(0, duration < 0 ? ServerLevelConstants.THUNDER_DURATION.sample(random) : duration, true, true);
            }
            source.sendSuccess(() -> Component.translatable(kind == 0 ? "commands.weather.set.clear" : kind == 1 ? "commands.weather.set.rain" : "commands.weather.set.thunder"), true);
            return Math.max(duration, 1);
        }
        int result = switch (kind) {
            case 0 -> clear(c, 2000);
            case 1 -> rain(c, DEFAULT_RADIUS, 0);
            default -> storm(c, 14);
        };
        source.sendSuccess(() -> Component.literal("Weather here is local and moves with the wind (no global cycle on Serilis worlds); "
                + "the change starts round you and drifts away. /serilis weather shows the air here.").withStyle(ChatFormatting.GRAY), false);
        return result;
    }

    /** Vanilla's weather durations (ServerLevel's), kept apart so this class reads without ServerLevel's statics in view. */
    private static final class ServerLevelConstants {
        static final net.minecraft.util.valueproviders.IntProvider RAIN_DELAY = ServerLevel.RAIN_DELAY, RAIN_DURATION = ServerLevel.RAIN_DURATION,
                THUNDER_DURATION = ServerLevel.THUNDER_DURATION;
    }

    // ---------------------------------------------------------------- reports

    private static PlanetWeather weather(CommandContext<CommandSourceStack> c) {
        PlanetWeather w = PlanetWeather.of(c.getSource().getLevel());
        if (w == null) {
            c.getSource().sendFailure(Component.literal("This dimension has vanilla weather (no planetary weather outside Serilis worlds)."));
            return null;
        }
        if (!w.ready()) {
            c.getSource().sendFailure(Component.literal("The planetary weather is starting: " + w.costs()));
            return null;
        }
        return w;
    }

    private static int here(CommandContext<CommandSourceStack> c) {
        PlanetWeather w = weather(c);
        if (w == null) return 0;
        Vec3 at = c.getSource().getPosition();
        Atmosphere a = w.atmosphere();
        Atmosphere.State s = w.state();
        Atmosphere.Grid g = a.grid;
        int i = g.cellAt(at.x, at.z);
        double ws = Atmosphere.saturation(s.surfaceT[i]);
        BlockPos pos = BlockPos.containing(at);
        ServerLevel level = c.getSource().getLevel();
        double rain = w.rain(at.x, at.z);
        Biome.Precipitation falls = level.precipitationAt(level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos));
        ClimateModel.Wind wind = w.wind(at.x, at.z);
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT, "Cell %d,%d (%.0f×%.0f blocks), %.1f°%s, %s, surface y %.0f", i % g.nx(), i / g.nx(), g.cellX(), g.cellZ(),
                Math.abs(a.surface.latitude[i]), a.surface.latitude[i] >= 0 ? "N" : "S", a.surface.sea[i] > 0.5 ? "sea" : "land", a.surface.surfaceY[i]));
        lines.add(String.format(Locale.ROOT, "Vapour %.1f mm of %.1f saturated (%.0f%%; lifted %.0f%%), cloud water %.2f mm, cover %.0f%%, base y %.0f, top y %.0f",
                s.q[i], ws, 100 * s.q[i] / ws, 100 * s.rh[i], s.c[i], 100 * s.cover[i], s.base[i], s.top[i]));
        lines.add(String.format(Locale.ROOT, "Rain here %.2f mm/h (%s at the ground), snow line y %.0f, surface air %.1f °C (weather %+.1f °C)",
                rain, falls.name().toLowerCase(Locale.ROOT), g.sample(s.snowY, at.x, at.z), s.surfaceT[i], w.anomaly(at.x, at.z)));
        lines.add(String.format(Locale.ROOT, "Pressure %+.1f hPa, wind %.1f m/s towards %.0f° (climate %.1f m/s), lifting %+.1f °C, instability %.2f, thunderstorm %.2f",
                s.p[i], wind.speed(), wind.bearing(), Math.hypot(a.surface.windX[i], a.surface.windZ[i]), s.lift[i], s.instability[i], s.storm[i]));
        lines.add(String.format(Locale.ROOT, "Planet: %.0f mm of water in the air, %d lows forming; %s", s.totalWater(), s.lows.size(), w.costs()));
        c.getSource().sendSuccess(() -> Component.literal("Weather at " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + ":").withStyle(ChatFormatting.GOLD), false);
        for (String line : lines) c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    // ---------------------------------------------------------------- edits

    /** Applies {@code change(index, weight)} to the cells within {@code radius} of the caller (weight 1 at the centre, 0 at the edge). */
    private interface CellEdit {
        void apply(Atmosphere.State s, int i, double weight, double ws);
    }

    private static int editAround(CommandContext<CommandSourceStack> c, int radius, String done, CellEdit edit) {
        PlanetWeather w = weather(c);
        if (w == null) return 0;
        Vec3 at = c.getSource().getPosition();
        Atmosphere.Grid g = w.atmosphere().grid;
        int[] count = {0};
        w.edit(old -> {
            Atmosphere.State s = old.copy();
            int rx = (int) Math.ceil(radius / g.cellX()) + 1, rz = (int) Math.ceil(radius / g.cellZ()) + 1;
            int cx = (int) Math.floor((at.x - g.x0()) / g.cellX()), cz = (int) Math.floor((at.z - g.z0()) / g.cellZ());
            for (int dz = -rz; dz <= rz; dz++) {
                int zz = cz + dz;
                if (!g.wrapZ() && (zz < 0 || zz >= g.nz())) continue;
                for (int dx = -Math.min(rx, g.nx() / 2); dx <= Math.min(rx, g.nx() / 2); dx++) {
                    int ix = g.ix(cx + dx), iz = g.iz(zz), i = iz * g.nx() + ix;
                    double d = Math.hypot(g.dx(at.x, g.centreX(ix)), g.dz(at.z, g.centreZ(iz)));
                    double weight = d <= Math.max(radius, 0.75 * g.cellX()) ? 1 - 0.5 * Math.min(1, d / Math.max(1, radius)) : 0;
                    if (weight <= 0) continue;
                    edit.apply(s, i, weight, Atmosphere.saturation(s.surfaceT[i]));
                    count[0]++;
                }
            }
            return s;
        });
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "%s in %d cells within %d blocks; it moves with the wind from here.", done, count[0], radius)), true);
        return count[0];
    }

    private static int humidity(CommandContext<CommandSourceStack> c, double relative, int radius) {
        return editAround(c, radius, String.format(Locale.ROOT, "Humidity set to %.0f%% of saturation", 100 * relative),
                (s, i, weight, ws) -> s.q[i] = (float) (s.q[i] + (relative * ws - s.q[i]) * weight));
    }

    /** Saturated air with cloud thick enough to rain; snow: also 15 °C colder. */
    private static int rain(CommandContext<CommandSourceStack> c, int radius, int snow) {
        int changed = editAround(c, radius, snow < 0 ? "Snow clouds seeded (15 °C colder air)" : "Rain clouds seeded", (s, i, weight, ws) -> {
            if (snow < 0) s.t[i] = (float) Math.max(-20, s.t[i] - 15 * weight);
            double wsNow = Atmosphere.saturation(s.surfaceT[i] + (snow < 0 ? -15 * weight : 0));
            s.q[i] = (float) Math.max(s.q[i], 0.95 * wsNow * weight);
            s.c[i] = (float) Math.max(s.c[i], (Atmosphere.RAIN_THRESHOLD + 1.5) * weight);
        });
        if (changed > 0) {
            Vec3 at = c.getSource().getPosition();
            PlanetWeather.of(c.getSource().getLevel()).seedLocal(at.x, at.z, radius, 6, 0);
        }
        return changed;
    }

    /** A deep low round the caller, warm and saturated air with towering cloud: a thunderstorm where it is warm enough. */
    private static int storm(CommandContext<CommandSourceStack> c, double depth) {
        PlanetWeather w = weather(c);
        if (w == null) return 0;
        Vec3 at = c.getSource().getPosition();
        w.edit(s -> s.withLows(List.of(new Atmosphere.Low(at.x, at.z, depth * 0.5, 900, Atmosphere.DEEPEN_DAYS * 0.5))));
        int n = editAround(c, 900, String.format(Locale.ROOT, "Storm seeded (a %.0f hPa low deepening, warm saturated air, deep cloud)", depth), (s, i, weight, ws) -> {
            s.p[i] -= (float) (depth * 0.5 * weight);
            s.t[i] = (float) Math.min(20, s.t[i] + 4 * weight);
            s.q[i] = (float) Math.max(s.q[i], Atmosphere.saturation(s.surfaceT[i] + 4 * weight) * weight);
            s.c[i] = (float) Math.max(s.c[i], 4 * weight);
        });
        w.seedLocal(at.x, at.z, 900, depth, Math.min(1, depth / 20));
        return n;
    }

    private static int clear(CommandContext<CommandSourceStack> c, int radius) {
        int changed = editAround(c, radius, "Cleared (dry air, no cloud)", (s, i, weight, ws) -> {
            s.q[i] = (float) Math.min(s.q[i], 0.4 * ws);
            s.c[i] = (float) (s.c[i] * (1 - weight));
            s.p[i] = (float) (s.p[i] + (2 - s.p[i]) * weight);
        });
        if (changed > 0) {
            Vec3 at = c.getSource().getPosition();
            PlanetWeather.of(c.getSource().getLevel()).seedLocal(at.x, at.z, radius, 0, 0);
        }
        return changed;
    }

    private static int anomaly(CommandContext<CommandSourceStack> c, double celsius, int radius) {
        return editAround(c, radius, String.format(Locale.ROOT, "Air %+.0f °C", celsius), (s, i, weight, ws) -> s.t[i] = (float) Math.clamp(s.t[i] + celsius * weight, -20, 20));
    }

    private static int fastForward(CommandContext<CommandSourceStack> c, int steps) {
        PlanetWeather w = weather(c);
        if (w == null) return 0;
        double ms = w.fastForward(steps);
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Ran %d steps (%.2f game days of weather), %.2f ms a step.", steps,
                steps * (double) Atmosphere.STEP_TICKS / 24000, ms)), true);
        return steps;
    }
}
