package net.github.claraworlddom.serilis.common.world.wind;

import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * What the wind can lift from a surface. Real thresholds (Bagnold; Shao & Lu): fine dry sand starts to hop
 * (saltation) at about 5–6 m/s measured ~1 m up; silt and loam are cohesive and are mostly released by saltating
 * grains landing on them, so dust needs a stronger, drier wind (here ~7.5 m/s); clays crust and resist. Wet ground
 * (rain, water next to it), snow, plants and anything on top hold the surface.
 */
public final class WindErosion {
    public enum Kind { NONE, SAND, DUST }

    /** Felt wind at ~1 m (m/s) from which sand hops and dust lifts. */
    public static final double SAND_THRESHOLD = 5.5, DUST_THRESHOLD = 7.5;

    private static volatile Map<Block, Kind> kinds;

    private WindErosion() {
    }

    public static Kind kind(BlockState state) {
        Map<Block, Kind> map = kinds;
        if (map == null) kinds = map = build();
        return map.getOrDefault(state.getBlock(), Kind.NONE);
    }

    private static Map<Block, Kind> build() {
        Map<Block, Kind> map = new IdentityHashMap<>();
        map.put(Blocks.SAND, Kind.SAND);
        map.put(Blocks.RED_SAND, Kind.SAND);
        for (Supplier<Block> sand : SerilisBlocks.SANDS.values()) map.put(sand.get(), Kind.SAND);
        map.put(SerilisBlocks.LOAMY_SAND.get(), Kind.SAND);
        for (Supplier<Block> dust : java.util.List.<Supplier<Block>>of(SerilisBlocks.SILT, SerilisBlocks.SILTY_LOAM, SerilisBlocks.SANDY_LOAM,
                SerilisBlocks.LOAM, SerilisBlocks.VOLCANIC_SOIL)) {
            map.put(dust.get(), Kind.DUST);
        }
        return map;
    }

    /**
     * The loose surface the wind could work at the top of a column: {@code surface} is the top block (below the first
     * open block {@code above}); NONE if something lies on it, it is wet, or it isn't loose.
     */
    public static Kind surface(Level level, BlockPos surface) {
        BlockState state = level.getBlockState(surface);
        Kind kind = kind(state);
        if (kind == Kind.NONE) return kind;
        BlockPos above = surface.above();
        if (!level.getBlockState(above).isAir() || level.isRainingAt(above)) return Kind.NONE;
        for (Direction side : Direction.values()) {
            if (side == Direction.UP) continue;
            if (!level.getFluidState(surface.relative(side)).isEmpty()) return Kind.NONE; // damp from the water beside it
        }
        return kind;
    }
}
