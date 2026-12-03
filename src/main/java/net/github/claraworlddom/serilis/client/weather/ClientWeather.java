package net.github.claraworlddom.serilis.client.weather;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.WeatherPayload;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.weather.PlanetWeather;
import net.github.claraworlddom.serilis.common.world.weather.WeatherHooks;
import net.github.claraworlddom.serilis.common.world.weather.WeatherSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * The planetary weather on the client: the cells round the player the server sends ({@link WeatherSnapshot}),
 * blended from the previous ones over a step so changes don't jump. It answers vanilla's weather questions where the
 * server runs the planetary weather ({@link WeatherHooks}): rain or snow per column (rain where the cells' rain at
 * the ground is at least {@link PlanetWeather#RAIN_MIN} mm/h; snow above the snow line, sleet in the 57 blocks (1-3 °C)
 * below it, rain lower down), and the rain and thunder strength where the camera is, eased over a few seconds, which
 * vanilla's sky darkening, fog, star fading, rain splashes and rain sounds follow.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class ClientWeather {
    /** Sleet (rain and snow mixed) falls in this band below the snow line (blocks: 1 to 3 °C at the climate's lapse rate). */
    static final double SLEET_BAND = 2 / ClimateModel.LAPSE_RATE;
    /** Rain this heavy (mm/h) or more shows at full strength. */
    static final double FULL_RAIN = 12;

    private static volatile @Nullable WeatherSnapshot latest, previous;
    private static volatile @Nullable ResourceKey<Level> dimension;
    private static long receivedTick;
    private static float rain, oldRain, thunder, oldThunder;
    /** The cloud detail's drift with the wind (blocks), integrated each tick. */
    private static double driftX, driftZ;

    private ClientWeather() {
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        WeatherHooks.setClient(new WeatherHooks.Client() {
            @Override
            public Biome.@Nullable Precipitation precipitationAt(Level level, BlockPos pos) {
                return ClientWeather.precipitationAt(level, pos);
            }

            @Override
            public float rainLevel(Level level, float partialTicks) {
                return active(level) ? oldRain + (rain - oldRain) * partialTicks : -1;
            }

            @Override
            public float thunderLevel(Level level, float partialTicks) {
                return active(level) ? oldThunder + (thunder - oldThunder) * partialTicks : -1;
            }
        });
        event.register(WeatherPayload.TYPE, (payload, context) -> receive(payload.data()));
    }

    static void receive(byte[] data) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        WeatherSnapshot s = data.length == 0 ? null : WeatherSnapshot.decode(data);
        if (s == null || level == null) {
            clear();
            return;
        }
        WeatherSnapshot old = latest;
        boolean sameGrid = old != null && old.cellX() == s.cellX() && old.cellZ() == s.cellZ() && dimension == level.dimension();
        previous = sameGrid && old.step() != s.step() ? old : sameGrid ? previous : null;
        latest = s;
        dimension = level.dimension();
        if (!sameGrid || old.step() != s.step()) receivedTick = level.getGameTime();
    }

    public static void clear() {
        latest = previous = null;
        dimension = null;
        rain = oldRain = thunder = oldThunder = 0;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    /** Whether the planetary weather governs the client's current level. */
    public static boolean active() {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && active(level);
    }

    static boolean active(Level level) {
        return latest != null && level.dimension() == dimension;
    }

    public static @Nullable WeatherSnapshot latest() {
        return latest;
    }

    /** The snapshot before the latest (blended from), or null. */
    public static @Nullable WeatherSnapshot previousSnapshot() {
        return previous;
    }

    // ---------------------------------------------------------------- fields

    /** How far the blend from the previous snapshot to the latest has got (0..1). */
    static double blend(float partialTicks) {
        WeatherSnapshot s = latest;
        ClientLevel level = Minecraft.getInstance().level;
        if (s == null || previous == null || level == null) return 1;
        return Math.clamp((level.getGameTime() - receivedTick + partialTicks) / Math.max(1.0, s.stepTicks()), 0, 1);
    }

    @FunctionalInterface
    interface Field {
        float[] of(WeatherSnapshot s);
    }

    /** A field at a block position, interpolated between cells and blended over the step. */
    static double value(Field field, double x, double z, float partialTicks) {
        WeatherSnapshot s = latest;
        if (s == null) return 0;
        double v = sample(s, field.of(s), x, z);
        WeatherSnapshot p = previous;
        if (p == null) return v;
        double t = blend(partialTicks);
        return t >= 1 ? v : sample(p, field.of(p), x, z) + (v - sample(p, field.of(p), x, z)) * t;
    }

    /** Bilinear between cell centres, clamped at the snapshot's edge (indices unwrapped, as the player's coordinates). */
    static double sample(WeatherSnapshot s, float[] f, double x, double z) {
        double fx = (x - s.gridX0()) / s.cellX() - 0.5 - s.ix0(), fz = (z - s.gridZ0()) / s.cellZ() - 0.5 - s.iz0();
        int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
        double ax = fx - ix, az = fz - iz;
        int x1 = Math.clamp(ix, 0, s.width() - 1), x2 = Math.clamp(ix + 1, 0, s.width() - 1);
        int z1 = Math.clamp(iz, 0, s.height() - 1) * s.width(), z2 = Math.clamp(iz + 1, 0, s.height() - 1) * s.width();
        double top = f[z1 + x1] + (f[z1 + x2] - f[z1 + x1]) * ax, bottom = f[z2 + x1] + (f[z2 + x2] - f[z2 + x1]) * ax;
        return top + (bottom - top) * az;
    }

    public static double rainAt(double x, double z) {
        return value(WeatherSnapshot::rain, x, z, 1);
    }

    public static double snowLineAt(double x, double z) {
        return value(WeatherSnapshot::snowY, x, z, 1);
    }

    public static double driftX() {
        return driftX;
    }

    public static double driftZ() {
        return driftZ;
    }

    // ---------------------------------------------------------------- vanilla's questions

    static Biome.@Nullable Precipitation precipitationAt(Level level, BlockPos pos) {
        if (!active(level)) return null;
        if (level instanceof ClientLevel client
                && !client.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())))
            return Biome.Precipitation.NONE;
        if (rainAt(pos.getX() + 0.5, pos.getZ() + 0.5) < PlanetWeather.RAIN_MIN) return Biome.Precipitation.NONE;
        double snowLine = snowLineAt(pos.getX() + 0.5, pos.getZ() + 0.5);
        double y = pos.getY();
        if (y >= snowLine) return Biome.Precipitation.SNOW;
        if (y < snowLine - SLEET_BAND) return Biome.Precipitation.RAIN;
        // sleet: snow in a share of columns that grows towards the snow line
        int h = pos.getX() * 73856093 ^ pos.getZ() * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        double share = (y - (snowLine - SLEET_BAND)) / SLEET_BAND;
        return ((h >>> 8) & 0xFFFF) / 65536.0 < share ? Biome.Precipitation.SNOW : Biome.Precipitation.RAIN;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        oldRain = rain;
        oldThunder = thunder;
        if (level == null || !active(level) || mc.gameRenderer == null) return;
        if (mc.isPaused()) return;
        Vec3 at = mc.gameRenderer.mainCamera().position();
        double r = rainAt(at.x, at.z);
        float target = r < PlanetWeather.RAIN_MIN ? 0 : (float) Math.clamp(Math.sqrt(r / FULL_RAIN), 0.15, 1);
        float storm = (float) value(WeatherSnapshot::storm, at.x, at.z, 1);
        // eased over about five seconds, as vanilla's rain fades in and out
        rain += (target - rain) * 0.02f;
        thunder += (Math.min(storm, rain) - thunder) * 0.02f;
        WeatherSnapshot s = latest;
        if (s != null) {
            driftX += value(WeatherSnapshot::windX, at.x, at.z, 1) * s.windScale();
            driftZ += value(WeatherSnapshot::windZ, at.x, at.z, 1) * s.windScale();
        }
    }

    @SubscribeEvent
    public static void registerDebugEntry(RegisterDebugEntriesEvent event) {
        event.register(Identifier.fromNamespaceAndPath(Serilis.MODID, "weather"), (displayer, level, clientChunk, serverChunk) -> displayer.addLine(debugLine()));
    }

    static String debugLine() {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.gameRenderer == null) return "Weather: vanilla";
        Vec3 at = mc.gameRenderer.mainCamera().position();
        double r = rainAt(at.x, at.z);
        Biome.Precipitation p = mc.level == null ? Biome.Precipitation.NONE : precipitationAt(mc.level, BlockPos.containing(at));
        return String.format(Locale.ROOT, "Weather: %s %.2f mm/h (strength %.2f), cloud %.0f%% base y %.0f top y %.0f, snow line y %.0f, storm %.2f, wind %.1f %.1f m/s; %s",
                p.name().toLowerCase(Locale.ROOT), r, rain, 100 * value(WeatherSnapshot::cover, at.x, at.z, 1), value(WeatherSnapshot::base, at.x, at.z, 1),
                value(WeatherSnapshot::top, at.x, at.z, 1), snowLineAt(at.x, at.z), value(WeatherSnapshot::storm, at.x, at.z, 1),
                value(WeatherSnapshot::windX, at.x, at.z, 1), value(WeatherSnapshot::windZ, at.x, at.z, 1), SerilisClouds.debugLine());
    }
}
