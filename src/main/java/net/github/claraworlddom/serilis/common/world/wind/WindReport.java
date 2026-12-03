package net.github.claraworlddom.serilis.common.world.wind;

import com.mojang.brigadier.context.CommandContext;
import net.github.claraworlddom.serilis.common.world.probe.Atmosphere;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.Locale;

/** {@code /serilis wind}: the wind where the command runs (free wind, shelter, height, felt wind, blown sand) and its cost. */
public final class WindReport {
    private WindReport() {
    }

    public static int here(CommandContext<CommandSourceStack> c) {
        CommandSourceStack source = c.getSource();
        ServerLevel level = source.getLevel();
        // the block at chest height of whoever runs it
        BlockPos pos = BlockPos.containing(source.getPosition().add(0, 1, 0));
        Atmosphere.Reading air = Atmosphere.read(level, pos);
        if (air == null) {
            source.sendFailure(Component.literal("No Serilis climate in this world."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Wind at " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ()).withStyle(ChatFormatting.AQUA), false);
        for (Component line : Atmosphere.report(air, false, true, false)) source.sendSuccess(() -> line, false);
        // what it would lift from the ground here (the first open block over the column)
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
        BlockPos surface = new BlockPos(pos.getX(), top - 1, pos.getZ());
        WindErosion.Kind kind = WindErosion.surface(level, surface);
        double u = air.freeWind().speed() * WindExposure.exposure(level, pos.getX(), top, pos.getZ(), air.freeWind().x(), air.freeWind().z())
                * WindShelter.profile(1.0) / WindShelter.profile(0.5);
        String ground = switch (kind) {
            case NONE -> "nothing loose and dry to lift";
            case SAND -> u > WindErosion.SAND_THRESHOLD ? "sand hopping" : String.format(Locale.ROOT, "sand, still (needs %.1f m/s)", WindErosion.SAND_THRESHOLD);
            case DUST -> u > WindErosion.DUST_THRESHOLD ? "dust lifting" : String.format(Locale.ROOT, "silt/loam, still (needs %.1f m/s)", WindErosion.DUST_THRESHOLD);
        };
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Ground: %s, wind 1 m up %.1f m/s", ground, u)).withStyle(ChatFormatting.GRAY), false);
        WindShelterCache cache = ((WindExposure.Holder) level).serilis$windShelter();
        long hits = cache.hits(), misses = cache.misses();
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Cost: entity push %s; %s; exposure cache %d hits, %d misses (%.0f %%)",
                WindEntities.cost(), WindExposure.computeCost(), hits, misses, hits + misses == 0 ? 0.0 : 100.0 * hits / (hits + misses))).withStyle(ChatFormatting.DARK_GRAY), false);
        return 1;
    }
}
