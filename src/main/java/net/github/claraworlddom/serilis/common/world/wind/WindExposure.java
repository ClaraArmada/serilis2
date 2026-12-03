package net.github.claraworlddom.serilis.common.world.wind;

import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The wind where it acts: the free wind (the climate's, or whatever the weather supplies through {@link #freeWind})
 * times the exposure of the block ({@link WindShelter}: shelter × height above the ground). Exposures are cached per
 * level ({@link WindShelterCache}, invalidated by block changes through {@code LevelWindMixin}); the server and the
 * client compute them with the same code from their own copy of the blocks, so they agree.
 */
public final class WindExposure {
    /** Server entries last 5 s, client entries 2 s (chunks arriving on the client change shelter without a block change). */
    static final long SERVER_TTL = 100, CLIENT_TTL = 40;

    /** Implemented by {@link Level} (mixin): the level's exposure cache. */
    public interface Holder {
        WindShelterCache serilis$windShelter();
    }

    private WindExposure() {
    }

    /**
     * The free (unsheltered) wind over (x, z) at the reference height, m/s, or null outside Serilis worlds. The one
     * place the server reads the wind: gusts and weather belong here, shelter is applied on top.
     */
    public static ClimateModel.Wind freeWind(ServerLevel level, double x, double z) {
        if (!(level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return null;
        return generator.climate(level.getChunkSource().randomState()).wind(x, z);
    }

    /** The wind felt at (x, y, z): the free wind scaled by the exposure there; calm outside Serilis worlds. */
    public static ClimateModel.Wind local(ServerLevel level, double x, double y, double z) {
        ClimateModel.Wind free = freeWind(level, x, z);
        if (free == null) return new ClimateModel.Wind(0, 0);
        float e = exposure(level, BlockPos.containing(x, y, z), free.x(), free.z());
        return new ClimateModel.Wind(free.x() * e, free.z() * e);
    }

    public static float exposure(Level level, BlockPos pos, double windX, double windZ) {
        return exposure(level, pos.getX(), pos.getY(), pos.getZ(), windX, windZ);
    }

    /** Shelter × height profile at the block (cached), 0..{@link WindShelter#MAX_PROFILE}; 1 in calm air. */
    public static float exposure(Level level, int x, int y, int z, double windX, double windZ) {
        if (windX * windX + windZ * windZ < 1e-6) return 1;
        int sector = WindShelterCache.sector(windX, windZ);
        WindShelterCache cache = ((Holder) level).serilis$windShelter();
        long now = level.getGameTime();
        float value = cache.get(x, y, z, sector, now);
        if (Float.isNaN(value)) {
            long start = System.nanoTime(), version = cache.version();
            value = WindShelter.exposure(new LevelAir(level), x, y, z, WindShelterCache.sectorX(sector), WindShelterCache.sectorZ(sector));
            cache.put(x, y, z, sector, now, version, value);
            computeNanos += System.nanoTime() - start;
            computes++;
        }
        return value;
    }

    /** Cost of computing exposures (both sides together, for reports). */
    private static volatile long computeNanos, computes;

    public static String computeCost() {
        long n = computes;
        return n == 0 ? "none computed" : String.format(java.util.Locale.ROOT, "%.1f us per exposure over %d", computeNanos / 1000.0 / n, n);
    }

    /** A new cache for a level. */
    public static WindShelterCache newCache(Level level) {
        return new WindShelterCache(level.isClientSide() ? CLIENT_TTL : SERVER_TTL);
    }

    /** Whether a block change can change shelter (called for every block change: cheap). */
    public static boolean matters(BlockState before, BlockState after) {
        return density(before) != density(after) || before.getFluidState().isEmpty() != after.getFluidState().isEmpty();
    }

    /** How much a block blocks the wind: 0 air and plants, ~0.5 leaves (a shelterbelt's porosity), fences and walls, 1 solid. */
    public static float density(BlockState state) {
        if (state.isAir() || !state.is(BlockTags.BLOCKS_MOTION_IN_HEIGHTMAP)) return 0;
        if (state.is(BlockTags.LEAVES)) return 0.5f;
        return state.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? 1 : 0.6f;
    }

    /** The blocks of a level as the shelter function sees them: loaded chunks only (anything else is open). */
    public static final class LevelAir implements WindShelter.Air {
        private final Level level;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        private int chunkX = Integer.MIN_VALUE, chunkZ;
        private LevelChunk chunk;

        public LevelAir(Level level) {
            this.level = level;
        }

        private LevelChunk chunk(int x, int z) {
            int cx = x >> 4, cz = z >> 4;
            if (cx != chunkX || cz != chunkZ) {
                chunkX = cx;
                chunkZ = cz;
                chunk = level.getChunkSource().getChunkNow(cx, cz);
            }
            return chunk;
        }

        private BlockState state(int x, int y, int z) {
            LevelChunk c = chunk(x, z);
            if (c == null || level.isOutsideBuildHeight(y)) return null;
            return c.getBlockState(cursor.set(x, y, z));
        }

        @Override
        public float density(int x, int y, int z) {
            BlockState state = state(x, y, z);
            return state == null ? 0 : WindExposure.density(state);
        }

        @Override
        public boolean liquid(int x, int y, int z) {
            BlockState state = state(x, y, z);
            return state != null && !state.getFluidState().isEmpty();
        }

        @Override
        public int top(int x, int z) {
            LevelChunk c = chunk(x, z);
            return c == null ? WindShelter.UNKNOWN : c.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
        }
    }
}
