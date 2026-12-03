package net.github.claraworlddom.serilis.common.world.wind;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * The wind pushes entities on the server (players push themselves on their client, see {@code ClientWind}): items in
 * the air, projectiles in flight, unridden boats, and mobs, more the smaller they are (the force grows with the area
 * the wind meets, the mass with the volume), little on the ground (friction) and not at all in water. The push is the
 * players' rule ({@link #PUSH} per m/s of the wind felt there: free wind × exposure).
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class WindEntities {
    /** Acceleration per tick per m/s of wind, blocks/tick² (as for players). */
    static final double PUSH = 0.0006;
    static final double GROUND_FACTOR = 0.35;
    /** Below this felt wind (m/s) nothing is pushed. */
    static final double CALM = 1;

    /** Measured cost (nanoseconds) of the pushes, for {@code /serilis wind}. */
    private static long nanos, count;

    private WindEntities() {
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        if (entity instanceof Player || !(entity.level() instanceof ServerLevel level)) return;
        double factor = factor(entity);
        if (factor <= 0 || !SerilisConfig.windEffect() || !(level.getChunkSource().getGenerator() instanceof SLChunkGenerator)) return;
        long start = System.nanoTime();
        ClimateModel.Wind free = WindExposure.freeWind(level, entity.getX(), entity.getZ());
        if (free != null && free.speed() >= CALM) {
            float e = WindExposure.exposure(level, entity.getBlockX(), (int) Math.floor(entity.getY() + entity.getBbHeight() * 0.5), entity.getBlockZ(), free.x(), free.z());
            if (e > 0 && free.speed() * e >= CALM) {
                double push = PUSH * factor * e;
                entity.setDeltaMovement(entity.getDeltaMovement().add(free.x() * push, 0, free.z() * push));
            }
        }
        nanos += System.nanoTime() - start;
        count++;
    }

    /** How strongly the wind takes this entity (0 = not at all). */
    static double factor(Entity entity) {
        if (entity.isInWater() || entity.isNoGravity() && !(entity instanceof LivingEntity)) return 0;
        if (entity instanceof ItemEntity) return entity.onGround() ? 0 : 2; // light: a dropped stack tumbles, a lying one stays
        if (entity instanceof Projectile) return entity.getDeltaMovement().lengthSqr() > 0.0025 ? 1 : 0; // in flight
        if (entity instanceof AbstractBoat) return entity.isVehicle() ? 0 : 0.5; // ridden boats are pushed by their driver's client
        if (entity instanceof LivingEntity living) {
            if (living.isPassenger()) return 0;
            double size = Math.clamp(living.getBbWidth(), 0.3, 3); // area/volume ~ 1/size
            return (living.onGround() ? GROUND_FACTOR : 1) * 0.6 / size;
        }
        return 0;
    }

    /** Average cost of one push, ns, and how many since start. */
    public static String cost() {
        return count == 0 ? "no pushes yet" : String.format(java.util.Locale.ROOT, "%.0f ns per entity tick over %d", nanos / (double) count, count);
    }
}
