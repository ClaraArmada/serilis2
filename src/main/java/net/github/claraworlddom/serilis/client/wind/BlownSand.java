package net.github.claraworlddom.serilis.client.wind;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.MaterialColours;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.common.world.wind.WindErosion;
import net.github.claraworlddom.serilis.common.world.wind.WindShelter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Locale;

/**
 * Sand and dust lifted by the wind around the player. Each tick a few random columns nearby are tried; where the top
 * is dry, uncovered loose sand or silt/loam ({@link WindErosion}) and the wind felt about a metre up passes the
 * threshold, grains hop downwind (more as the wind grows: saltation flux ~ u(u² − u_t²), after Owen 1964) and dust
 * puffs drift off, coloured like the ground. Capped by the client config (off / low / high).
 */
public final class BlownSand {
    static final int RADIUS = 28, VERTICAL = 24;
    /** Spawns live at most this long (ticks): the budget counts the spawns over this window, in bins. */
    private static final int WINDOW = 160, BIN = 20;
    private static final int[] bins = new int[WINDOW / BIN];
    private static long lastBin = Long.MIN_VALUE;
    /** Felt wind ~1 m up per unit of the exposure at the first open block (0.5 m): the log profile's ratio. */
    private static final float ONE_METRE = WindShelter.profile(1.0) / WindShelter.profile(0.5);
    /** Flux scale: at ~12 m/s nearly every column tried throws sand. */
    private static final double FLUX = 1400;

    private static final Identifier SAND_SPRITE = Identifier.withDefaultNamespace("generic_0");
    private static final Identifier DUST_SPRITE = Identifier.withDefaultNamespace("generic_3");

    private static long nanos, ticks;

    private BlownSand() {
    }

    public static void tick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        ParticleWind wind = ParticleWind.current();
        SerilisClientConfig.BlownSand mode = SerilisClientConfig.windBlownSand();
        if (level == null || player == null || wind == null || mode == SerilisClientConfig.BlownSand.OFF) return;
        double speed = wind.speed();
        if (speed * WindShelter.MAX_PROFILE < WindErosion.SAND_THRESHOLD) return;
        long start = System.nanoTime();
        long binIndex = level.getGameTime() / BIN;
        int bin = (int) Math.floorMod(binIndex, (long) bins.length);
        if (binIndex != lastBin) bins[bin] = 0;
        lastBin = binIndex;
        int live = 0;
        for (int b : bins) live += b;
        boolean high = mode == SerilisClientConfig.BlownSand.HIGH;
        int budget = high ? 600 : 150;
        int tries = high ? 24 : 8;
        RandomSource random = level.getRandom();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < tries && live < budget; i++) {
            int x = player.getBlockX() + random.nextInt(2 * RADIUS + 1) - RADIUS;
            int z = player.getBlockZ() + random.nextInt(2 * RADIUS + 1) - RADIUS;
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (Math.abs(top - player.getBlockY()) > VERTICAL) continue;
            WindErosion.Kind kind = WindErosion.surface(level, pos.set(x, top - 1, z));
            if (kind == WindErosion.Kind.NONE) continue;
            float exposure = wind.exposure(level, x, top, z);
            double u = speed * exposure * ONE_METRE; // felt wind ~1 m up
            if (u <= WindErosion.SAND_THRESHOLD) continue;
            int colour = MaterialColours.block(level.getBlockState(pos));
            if (kind == WindErosion.Kind.SAND) {
                double chance = u * (u * u - WindErosion.SAND_THRESHOLD * WindErosion.SAND_THRESHOLD) / FLUX;
                if (random.nextDouble() < chance) {
                    int grains = 1 + random.nextInt(3);
                    for (int g = 0; g < grains; g++) spawn(minecraft, level, random, x, top, z, wind, exposure, colour, false);
                    live += grains;
                    bins[bin] += grains;
                }
            }
            // dust: from silt and loam past its threshold, and a little from sand in strong wind; fine soil stays damp
            // and crusted for a while after rain, so none while it rains anywhere (a stand-in for soil moisture)
            if (level.isRaining()) continue;
            double dustThreshold = kind == WindErosion.Kind.DUST ? WindErosion.DUST_THRESHOLD : WindErosion.DUST_THRESHOLD + 3;
            if (u > dustThreshold && random.nextDouble() < (u - dustThreshold) / 10) {
                spawn(minecraft, level, random, x, top, z, wind, exposure, ARGB.srgbLerp(0.25f, colour, 0xFFFFFFFF), true);
                live++;
                bins[bin]++;
            }
        }
        nanos += System.nanoTime() - start;
        if (++ticks % 6000 == 0) Serilis.LOGGER.info("Blown sand: {}", cost());
    }

    private static void spawn(Minecraft minecraft, ClientLevel level, RandomSource random, int x, int top, int z,
                              ParticleWind wind, float exposure, int colour, boolean dust) {
        TextureAtlasSprite sprite = minecraft.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES).getSprite(dust ? DUST_SPRITE : SAND_SPRITE);
        double carry = exposure * (dust ? 0.8 : 0.4 + random.nextDouble() * 0.4);
        double yd = dust ? 0.01 + random.nextDouble() * 0.03 : 0.06 + random.nextDouble() * 0.1;
        double y = top + (dust ? 0.1 + random.nextDouble() * 0.5 : 0.05);
        minecraft.particleEngine.add(new WindBlownParticle(level, x + random.nextDouble(), y, z + random.nextDouble(),
                wind.x() * carry, yd, wind.z() * carry, sprite, colour, dust));
    }

    /** Average cost per client tick while blowing. */
    public static String cost() {
        return ticks == 0 ? "not blowing yet" : String.format(Locale.ROOT, "%.1f us per tick over %d ticks", nanos / 1000.0 / ticks, ticks);
    }
}
