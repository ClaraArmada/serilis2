package net.github.claraworlddom.serilis.common.world.wind;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Optional, very slow aeolian transport ({@link SerilisConfig#aeolianTransport()}, off by default): once a second,
 * near each player a few random columns are tried; where the top is exposed dry sand and the wind felt ~1 m up is
 * strong (past {@link #THRESHOLD}, well above the saltation threshold so only real blows move blocks), the top
 * block moves one block downwind if that column is no higher. Sand piles up in the lee of walls (where the wind
 * drops) and slides off at 45° ({@code LooseBlock}), so drifts and small dunes with slip faces form over days.
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class AeolianTransport {
    static final int INTERVAL = 20, TRIES = 6, RADIUS = 32;
    static final double THRESHOLD = 9;
    private static final float ONE_METRE = WindShelter.profile(1.0) / WindShelter.profile(0.5);

    private AeolianTransport() {
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % INTERVAL != 0 || !SerilisConfig.aeolianTransport()) return;
        if (!(level.getChunkSource().getGenerator() instanceof SLChunkGenerator)) return;
        RandomSource random = level.getRandom();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (ServerPlayer player : level.players()) {
            for (int i = 0; i < TRIES; i++) {
                int x = player.getBlockX() + random.nextInt(2 * RADIUS + 1) - RADIUS;
                int z = player.getBlockZ() + random.nextInt(2 * RADIUS + 1) - RADIUS;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                tryMove(level, random, pos, x, z);
            }
        }
    }

    private static void tryMove(ServerLevel level, RandomSource random, BlockPos.MutableBlockPos pos, int x, int z) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        if (WindErosion.surface(level, pos.set(x, top - 1, z)) != WindErosion.Kind.SAND) return;
        ClimateModel.Wind free = WindExposure.freeWind(level, x, z);
        if (free == null) return;
        double u = free.speed() * WindExposure.exposure(level, x, top, z, free.x(), free.z()) * ONE_METRE;
        if (u <= THRESHOLD || random.nextDouble() >= (u - THRESHOLD) / 6) return;
        // one block downwind, to the nearest of the eight neighbours
        double angle = Math.atan2(free.z(), free.x());
        int dx = (int) Math.round(Math.cos(angle)), dz = (int) Math.round(Math.sin(angle));
        int tx = x + dx, tz = z + dz;
        if (level.getChunkSource().getChunkNow(tx >> 4, tz >> 4) == null) return;
        int targetTop = level.getHeight(Heightmap.Types.MOTION_BLOCKING, tx, tz);
        if (targetTop > top) return; // can't climb a step: it piles up against it instead
        BlockPos target = new BlockPos(tx, targetTop, tz);
        if (!level.getBlockState(target).isAir() || !level.getFluidState(target.below()).isEmpty()) return;
        BlockState sand = level.getBlockState(pos);
        level.setBlock(pos, level.getFluidState(pos).createLegacyBlock(), Block.UPDATE_ALL);
        level.setBlock(target, sand, Block.UPDATE_ALL);
    }
}
