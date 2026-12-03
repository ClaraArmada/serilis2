package net.github.claraworlddom.serilis.client;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.github.claraworlddom.serilis.common.world.temperature.TemperatureModel;
import net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;

import java.util.Locale;

/**
 * An F3 line with the air temperature where the player stands and its parts, in single player (it reads the integrated server's
 * climate, which is thread-safe, against the client's own blocks; recomputed twice a second). The sea is judged from
 * the surface (water at or below sea level), so it can differ from the server's on a salt-free lake at sea level.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class TemperatureDebug {
    private static String line = "";
    private static long computed = Long.MIN_VALUE;

    private TemperatureDebug() {
    }

    @SubscribeEvent
    public static void registerDebugEntry(RegisterDebugEntriesEvent event) {
        event.register(Identifier.fromNamespaceAndPath(Serilis.MODID, "temperature"), (displayer, level, clientChunk, serverChunk) -> {
            String l = line();
            if (!l.isEmpty()) displayer.addLine(l);
        });
    }

    private static String line() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        IntegratedServer server = mc.getSingleplayerServer();
        if (level == null || mc.player == null || server == null) return "";
        long now = level.getGameTime();
        if (Math.abs(now - computed) < 10) return line;
        computed = now;
        ServerLevel serverLevel = server.getLevel(level.dimension());
        if (serverLevel == null || !(serverLevel.getChunkSource().getGenerator() instanceof SLChunkGenerator g)) return line = "";
        ClimateModel climate = g.climate(serverLevel.getChunkSource().randomState());
        WorldShape shape = g.shape();
        BlockPos pos = mc.player.blockPosition();
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        int x = shape.canonicalX(pos.getX()), z = pos.getZ();
        boolean sea = surface - 1 <= g.getSeaLevel() && level.getFluidState(new BlockPos(pos.getX(), surface - 1, z)).is(FluidTags.WATER);
        TemperatureModel.Column c = new TemperatureModel.Column(climate.temperature(x, z, surface - 1), shape.latitude(x, z),
                WorldTemperature.longitude(shape, x), climate.humidity(x, z), sea, surface);
        double year = 365.2422, tilt = 23.44;
        if (SerilisConfig.SPEC.isLoaded()) {
            year = SerilisConfig.SKY_YEAR_DAYS.getAsDouble();
            tilt = SerilisConfig.SKY_AXIAL_TILT.getAsDouble();
        }
        TemperatureModel.Air a = TemperatureModel.air(new TemperatureModel.Settings(year, tilt, g.verticalScale()), c, level.getDefaultClockTime(),
                pos.getY(), level.getRainLevel(1));
        return line = String.format(Locale.ROOT, "Temperature: air %.1f °C (annual mean %.1f, season %+.1f, day %+.1f, %s %+.1f)",
                a.total(), a.mean(), a.season(), a.day(), pos.getY() >= surface ? "altitude" : "ground", a.altitude());
    }
}
