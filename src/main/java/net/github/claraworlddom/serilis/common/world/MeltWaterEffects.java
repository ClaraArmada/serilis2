package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.common.ModSounds;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * What the world does when molten rock is quenched in water ({@link MeltWater} decides what it becomes): a burst of
 * steam, the crackle of chilled glass, and now and then a littoral explosion. Server side; the steady hiss, bubbles
 * and plumes round hot blocks in water are the client's ({@link HotWaterFx}).
 */
public final class MeltWaterEffects {
    /** Most littoral explosions a second per dimension (a big ocean entry quenches many blocks at once). */
    static final int MAX_BURSTS_PER_SECOND = 3;
    /** Fragments one burst throws (at most). */
    static final int MAX_FRAGMENTS = 3;
    private static final Map<ServerLevel, long[]> BURSTS = new WeakHashMap<>();

    private MeltWaterEffects() {
    }

    /**
     * Water over a contact at {@code pos} (blocks): the deepest column of water standing over the melt's level, beside it
     * or over it (0: water only at its own level, the surface).
     */
    public static int depth(ServerLevel level, BlockPos pos) {
        int best = 0;
        for (Direction d : new Direction[]{Direction.UP, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            BlockPos n = pos.relative(d);
            if (!level.getFluidState(n).is(FluidTags.WATER)) continue;
            BlockPos.MutableBlockPos m = (d == Direction.UP ? n : n.above()).mutable();
            int depth = 0;
            while (depth < 16 && level.getFluidState(m).is(FluidTags.WATER)) {
                depth++;
                m.move(Direction.UP);
            }
            best = Math.max(best, depth);
        }
        return best;
    }

    /** Melt at {@code pos} just quenched in water into {@code product}, {@code depth} blocks down. */
    public static void quenched(ServerLevel level, BlockPos pos, HeatSolver.Product product, double burstChance, int depth) {
        RandomSource random = level.getRandom();
        // steam where the water's surface is (or at the contact, deeper down, as a cloud of bubbles)
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        if (depth <= 3) {
            level.sendParticles(ParticleTypes.CLOUD, x, pos.getY() + depth + 1.0, z, 6 + 2 * (3 - depth), 0.35, 0.15, 0.35, 0.03);
        }
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, x, pos.getY() + 0.8, z, 8, 0.3, 0.2, 0.3, 0.05);
        float muffle = depth > 0 ? 0.55F : 1F; // heard through water, duller
        level.playSound(null, pos, ModSounds.LAVA.get("quench").get(), SoundSource.BLOCKS, 0.6F * muffle,
                (0.9F + random.nextFloat() * 0.2F) * (depth > 0 ? 0.8F : 1F));
        if (depth <= 1) level.playSound(null, pos, ModSounds.LAVA.get("hiss").get(), SoundSource.BLOCKS, 0.5F, 0.85F + random.nextFloat() * 0.3F);
        if (burstChance > 0 && SerilisConfig.littoralExplosions() && random.nextDouble() < burstChance && allowBurst(level)) burst(level, pos, depth, random);
    }

    private static boolean allowBurst(ServerLevel level) {
        long[] b = BURSTS.computeIfAbsent(level, l -> new long[2]);
        long second = level.getGameTime() / 20;
        if (b[0] != second) {
            b[0] = second;
            b[1] = 0;
        }
        return b[1]++ < MAX_BURSTS_PER_SECOND;
    }

    /**
     * A littoral explosion over quenched melt at {@code pos}: a burst of steam and glowing spatter from the water's
     * surface, a bang, and a few hyaloclastite fragments thrown a few blocks (they land as loose blocks, building a
     * littoral cone; nothing is broken).
     */
    static void burst(ServerLevel level, BlockPos pos, int depth, RandomSource random) {
        BlockPos top = pos.above(depth + 1);
        double x = top.getX() + 0.5, y = top.getY() + 0.1, z = top.getZ() + 0.5;
        level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.CLOUD, x, y + 0.5, z, 30, 0.8, 0.6, 0.8, 0.12);
        level.sendParticles(ParticleTypes.LAVA, x, y, z, 8, 0.4, 0.2, 0.4, 0);
        level.sendParticles(ParticleTypes.SPLASH, x, y, z, 40, 0.8, 0.2, 0.8, 0.3);
        level.playSound(null, top, ModSounds.LAVA.get("pop").get(), SoundSource.BLOCKS, 2.0F, 0.8F + random.nextFloat() * 0.3F);
        level.playSound(null, top, ModSounds.LAVA.get("hiss").get(), SoundSource.BLOCKS, 1.2F, 0.7F + random.nextFloat() * 0.2F);
        if (!level.getBlockState(top).isAir()) return;
        int fragments = 1 + random.nextInt(MAX_FRAGMENTS);
        for (int k = 0; k < fragments; k++) {
            FallingBlockEntity f = FallingBlockEntity.fall(level, top, SerilisBlocks.HYALOCLASTITE.get().defaultBlockState());
            double a = random.nextDouble() * Math.PI * 2, out = 0.12 + 0.2 * random.nextDouble();
            f.setDeltaMovement(new Vec3(Math.cos(a) * out, 0.35 + 0.3 * random.nextDouble(), Math.sin(a) * out));
            f.needsSync = true;
        }
    }
}
