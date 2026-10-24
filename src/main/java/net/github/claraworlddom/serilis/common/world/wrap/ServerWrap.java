package net.github.claraworlddom.serilis.common.world.wrap;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.minecraft.server.level.ChunkTracker;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Field;

/** Server side of {@link WorldWrap}: setting levels up, and moving entities that cross the seam. */
public final class ServerWrap {
    /**
     * Chunk periods of the wrapping levels. Chunk generation keeps a neighbourhood of chunks in the coordinates of
     * the chunk being generated, but a neighbour across the seam, when it is advanced in turn, asks for its own
     * neighbours in canonical coordinates: such a request is answered from the copy one period away.
     */
    private static volatile int[] chunkPeriods = new int[0];

    private ServerWrap() {
    }

    public static int[] chunkPeriods() {
        return chunkPeriods;
    }

    /**
     * Chessboard distance between chunks, across the seam where that is shorter (for chunk generation, which only
     * ever looks a few chunks around: on levels that don't wrap this is the plain distance).
     */
    public static int chessboardDistance(int x1, int z1, int x2, int z2) {
        int dx = Math.abs(x1 - x2);
        for (int period : chunkPeriods) dx = Math.min(dx, Math.abs(Math.floorMod(x1 - x2 + period / 2, period) - period / 2));
        return Math.max(dx, Math.abs(z1 - z2));
    }

    /** Called once a level is constructed: decides whether it wraps, and makes its chunk ticket trackers periodic. */
    public static void init(ServerLevel level) {
        int width = 0;
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator) {
            WorldShape shape = generator.shape();
            // chunks must tile the period exactly
            if (shape.wrapsX() && shape.width() % 16 == 0) width = shape.width();
        }
        ((WrappingLevel) level).serilis$setWrapWidth(width);
        if (width == 0) return;
        int period = width >> 4;
        int[] periods = chunkPeriods;
        if (java.util.Arrays.stream(periods).noneMatch(p -> p == period)) {
            periods = java.util.Arrays.copyOf(periods, periods.length + 1);
            periods[periods.length - 1] = period;
            chunkPeriods = periods;
        }
        ((WrapTracker) level.getBlockTicks()).serilis$setWrapWidth(width);
        ((WrapTracker) level.getFluidTicks()).serilis$setWrapWidth(width);
        // the trackers are private (some of private classes), so they are found by type
        DistanceManager distanceManager = level.getChunkSource().chunkMap.getDistanceManager();
        int trackers = 0;
        try {
            for (Class<?> c = distanceManager.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (!ChunkTracker.class.isAssignableFrom(field.getType())) continue;
                    field.setAccessible(true);
                    ((WrapTracker) field.get(distanceManager)).serilis$setWrapWidth(width);
                    trackers++;
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Couldn't make chunk tickets wrap around " + level.dimension().identifier(), e);
        }
        Serilis.LOGGER.info("{} wraps around east-west every {} blocks ({} chunk trackers)", level.dimension().identifier(), width, trackers);
    }

    /**
     * Moves an entity (with its vehicle and passengers) by one width if it has stepped over the seam. Players' frames
     * and the movement checks of their connections follow, so their clients see no change.
     */
    public static void wrapIfOutside(Entity entity) {
        Entity root = entity.getRootVehicle();
        int width = WorldWrap.width(root.level());
        if (width == 0 || !WorldWrap.outside(root.getX(), width)) return;
        double dx = WorldWrap.wrap(root.getX(), width) - root.getX();
        shift(root, dx, (int) Math.round(dx / width));
    }

    private static void shift(Entity entity, double dx, int widths) {
        entity.setPos(entity.getX() + dx, entity.getY(), entity.getZ());
        entity.xo += dx;
        entity.xOld += dx;
        // a path planned on the old side leads the wrong way now: plan again from here
        if (entity instanceof net.minecraft.world.entity.Mob mob) mob.getNavigation().stop();
        if (entity instanceof ServerPlayer player) {
            WrapFrame frame = (WrapFrame) player;
            frame.serilis$setFrame(frame.serilis$frame() - widths);
            if (player.connection != null) ((WrapConnection) player.connection).serilis$shiftX(dx);
        }
        for (Entity passenger : entity.getPassengers()) shift(passenger, dx, widths);
    }

    /** The client-frame offset of a player, in blocks. */
    public static double frameOffset(ServerPlayer player) {
        int width = WorldWrap.width(player.level());
        return width == 0 ? 0 : (double) ((WrapFrame) player).serilis$frame() * width;
    }
}
