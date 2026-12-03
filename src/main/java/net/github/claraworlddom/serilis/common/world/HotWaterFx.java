package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.common.ModSounds;
import net.github.claraworlddom.serilis.common.world.temperature.WaterHeating;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/**
 * Hot blocks in and beside water, as seen and heard (client only: called from the blocks' {@code animateTick}, which
 * the client calls for random blocks near the player, so the cost follows what is near and not what is loaded):
 * <ul>
 *     <li><b>Under water</b>: streams of bubbles rising off the hot surface (steam bubbles from film and nucleate
 *     boiling, which collapse as they meet colder water higher up), a shimmer of fine motes in the convecting water,
 *     and a rolling boil.</li>
 *     <li><b>At the surface</b> over it (within {@link WaterHeating#REACH} blocks): steam rising off the water and,
 *     the shallower and hotter, the more, a plume that drifts with the wind.</li>
 *     <li><b>Molten rock touching water</b>: hiss bursts where steam vents from the contact, the crackle of the chilled
 *     rind breaking, glowing spatter thrown up at the surface, and over a surface entry a low drifting haze (laze: at
 *     real ocean entries, a plume of steam and hydrochloric acid droplets from boiled sea water).</li>
 * </ul>
 * Sounds from under water are quieter and lower (water carries sound, but the ear hears it muffled).
 */
public final class HotWaterFx {
    /** The wind (m/s, east and south) as the server last sent it (see {@code ClientWind}); steam drifts with it. */
    public static volatile float windX, windZ;
    /** Particle drift per tick per m/s of wind (blocks). */
    static final double DRIFT = 0.004;
    /** At most this many effects a client tick from all hot blocks together. */
    static final int MAX_PER_TICK = 40;
    private static long tick;
    private static int spent;

    private HotWaterFx() {
    }

    private static boolean budget(Level level, int cost) {
        long now = level.getGameTime();
        if (now != tick) {
            tick = now;
            spent = 0;
        }
        if (spent >= MAX_PER_TICK) return false;
        spent += cost;
        return true;
    }

    /**
     * A hot block's display tick: its surface at {@code sourceC}; {@code melt} for molten rock or lava (it hisses and
     * spatters where it touches water).
     */
    public static void animate(Level level, BlockPos pos, RandomSource random, double sourceC, boolean melt) {
        // water above it most often (heat rises), else a random side
        Direction d = random.nextInt(3) == 0 ? Direction.UP : Direction.getRandom(random);
        if (d == Direction.DOWN) return;
        BlockPos n = pos.relative(d);
        if (!level.getFluidState(n).is(FluidTags.WATER)) return;
        if (!budget(level, 1)) return;
        double heat = Math.clamp((sourceC - WaterHeating.BOILING) / 1050, 0.1, 1);
        // the water's surface over the contact, if within reach
        BlockPos.MutableBlockPos m = n.mutable();
        int above = 0;
        while (above <= WaterHeating.REACH && level.getFluidState(m.move(Direction.UP)).is(FluidTags.WATER)) above++;
        boolean surface = above <= WaterHeating.REACH && level.getBlockState(m).isAir();
        int surfaceY = m.getY();
        // a point on the shared face
        double fx = pos.getX() + 0.5 + d.getStepX() * 0.52 + (d.getStepX() == 0 ? (random.nextDouble() - 0.5) * 0.8 : 0);
        double fy = pos.getY() + 0.5 + d.getStepY() * 0.52 + (d.getStepY() == 0 ? (random.nextDouble() - 0.5) * 0.8 : 0);
        double fz = pos.getZ() + 0.5 + d.getStepZ() * 0.52 + (d.getStepZ() == 0 ? (random.nextDouble() - 0.5) * 0.8 : 0);
        boolean submerged = above > 0 || !surface;
        if (submerged) {
            // a stream of steam bubbles off the hot face, and a shimmer of motes in the convecting water
            int bubbles = 2 + (int) (4 * heat * random.nextDouble());
            for (int k = 0; k < bubbles; k++) {
                level.addParticle(k % 2 == 0 ? ParticleTypes.BUBBLE_COLUMN_UP : ParticleTypes.BUBBLE, fx + (random.nextDouble() - 0.5) * 0.2,
                        fy + k * 0.15, fz + (random.nextDouble() - 0.5) * 0.2, 0, 0.04 + 0.04 * random.nextDouble(), 0);
            }
            for (int k = 0; k < 3; k++) {
                level.addParticle(ParticleTypes.UNDERWATER, fx + (random.nextDouble() - 0.5), fy + random.nextDouble() * 1.5,
                        fz + (random.nextDouble() - 0.5), 0, 0.02, 0);
            }
            if (random.nextDouble() < 0.12 * heat) sound(level, fx, fy, fz, ModSounds.LAVA.get("boil").get(), 0.35F + 0.3F * (float) heat, 0.9F, random);
        }
        if (surface) {
            // steam off the water over it: more and denser the shallower and hotter
            double strength = heat * Math.exp(-above / WaterHeating.PLUME);
            double sx = m.getX() + random.nextDouble(), sz = m.getZ() + random.nextDouble(), sy = surfaceY - 0.05;
            double vx = windX * DRIFT, vz = windZ * DRIFT;
            int puffs = 1 + (int) (3 * strength * random.nextDouble());
            for (int k = 0; k < puffs; k++) {
                level.addParticle(ParticleTypes.CLOUD, sx + (random.nextDouble() - 0.5) * 0.6, sy, sz + (random.nextDouble() - 0.5) * 0.6,
                        vx, 0.03 + 0.05 * strength, vz);
            }
            if (random.nextDouble() < 0.35 * strength) {
                level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, sx, sy + 0.3, sz, vx * 2, 0.04 + 0.03 * strength, vz * 2);
            }
            if (above <= 1 && random.nextDouble() < 0.15 * strength) {
                sound(level, sx, sy, sz, ModSounds.LAVA.get("boil").get(), 0.4F + 0.4F * (float) strength, 1.0F, random);
            }
        }
        if (!melt) return;
        // molten rock against water: hiss bursts, crackling rind, spatter, laze
        if (random.nextDouble() < 0.3) {
            ParticleOptions burst = submerged ? ParticleTypes.BUBBLE_COLUMN_UP : ParticleTypes.POOF;
            for (int k = 0; k < 6; k++) {
                level.addParticle(burst, fx, fy, fz, (random.nextDouble() - 0.5) * 0.12, 0.05 + random.nextDouble() * 0.08, (random.nextDouble() - 0.5) * 0.12);
            }
            sound(level, fx, fy, fz, ModSounds.LAVA.get("hiss").get(), 0.5F + 0.3F * random.nextFloat(), 1.0F, random);
        }
        if (random.nextDouble() < 0.12) sound(level, fx, fy, fz, ModSounds.LAVA.get("quench").get(), 0.35F, 1.0F, random);
        if (surface && above == 0) {
            if (random.nextDouble() < 0.25 * heat) {
                for (int k = 0; k < 2; k++) level.addParticle(ParticleTypes.LAVA, fx, surfaceY + 0.1, fz, 0, 0, 0);
                if (random.nextDouble() < 0.3) sound(level, fx, surfaceY, fz, ModSounds.LAVA.get("pop").get(), 0.4F, 1.1F, random);
            }
            if (random.nextDouble() < 0.2) {
                // laze: a low haze drifting downwind off the entry
                double vx = windX * DRIFT * 1.5 + (random.nextDouble() - 0.5) * 0.02, vz = windZ * DRIFT * 1.5 + (random.nextDouble() - 0.5) * 0.02;
                for (int k = 0; k < 3; k++) {
                    level.addAlwaysVisibleParticle(ParticleTypes.WHITE_SMOKE, true, fx + (random.nextDouble() - 0.5) * 2, surfaceY + 0.4 + random.nextDouble() * 0.6,
                            fz + (random.nextDouble() - 0.5) * 2, vx, 0.005, vz);
                }
            }
        }
    }

    /** A sound at a point, muffled (quieter, lower) when the point is under water. */
    static void sound(Level level, double x, double y, double z, SoundEvent sound, float volume, float pitch, RandomSource random) {
        boolean under = level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
        float p = pitch * (0.9F + 0.2F * random.nextFloat()) * (under ? 0.75F : 1F);
        level.playLocalSound(x, y, z, sound, SoundSource.BLOCKS, volume * (under ? 0.45F : 1F), p, false);
    }
}
