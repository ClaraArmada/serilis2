package net.github.claraworlddom.serilis.common.world;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.github.claraworlddom.serilis.common.SerilisConfig;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Organic matter released by rotting detritus, organisms' waste (undigested food, metabolic waste) and lost gametes, in
 * energy units.
 * <ul>
 *     <li><b>In water</b> it is dissolved organic matter in the {@link WaterChemistry water chemistry} field: carried
 *     by currents, respired by bacteria (using oxygen), feeding plankton, and taken up by plants, which then spread
 *     ({@link BiotaActivity#fertilise}).</li>
 *     <li><b>On land</b> (or with the water chemistry off) it is pooled per 4-block cell, in memory only, and every
 *     {@value #PER_SPREAD} units a cell gathers give an organism block nearby a chance to spread, so moss and crusts
 *     thicken where things rot.</li>
 * </ul>
 */
public final class Nutrients {
    /** Energy units per fertilising chance (one detritus layer holds 4). */
    public static final float PER_SPREAD = 8;
    private static final Map<ServerLevel, Long2FloatOpenHashMap> POOLS = new WeakHashMap<>();

    private Nutrients() {
    }

    /** Adds organic matter to the water at a position (server thread). */
    public static void add(ServerLevel level, BlockPos pos, float amount) {
        if (amount <= 0) return;
        if (SerilisConfig.waterChemistry() && level.getFluidState(pos).is(FluidTags.WATER)) {
            WaterChemistry.release(level, pos, amount);
            return;
        }
        Long2FloatOpenHashMap pool = POOLS.computeIfAbsent(level, l -> new Long2FloatOpenHashMap());
        if (pool.size() > 200_000) pool.clear();
        long key = BlockPos.asLong(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2);
        float total = pool.addTo(key, amount) + amount;
        if (total < PER_SPREAD) return;
        int chances = (int) (total / PER_SPREAD);
        pool.put(key, total - chances * PER_SPREAD);
        for (int k = 0; k < Math.min(chances, 4); k++) BiotaActivity.fertilise(level, pos, level.getRandom());
    }

    /** What is pooled on land in the cell holding a position (for tests and debugging; water: see {@link WaterChemistry}). */
    public static float at(ServerLevel level, BlockPos pos) {
        Long2FloatOpenHashMap pool = POOLS.get(level);
        return pool == null ? 0 : pool.get(BlockPos.asLong(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2));
    }
}
