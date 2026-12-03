package net.github.claraworlddom.serilis.common.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ColorRGBA;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ColoredFallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Soil, sand and gravel: loose material that falls straight down when undermined, and slides off slopes that are too
 * steep for it. Seen from a block, a side is a drop of {@code n} when the column next to it is open for {@code n}
 * blocks downwards:
 * <ul>
 *     <li>a drop of 1 (a 45° slope) always holds;</li>
 *     <li>a drop of 2 holds until the block is <b>disturbed</b>, then gives way with a chance of {@code 1 - cohesion}
 *     (clays hold steep banks, sand and gravel run down to 45°);</li>
 *     <li>a drop of 3 or more gives way as soon as the block is checked.</li>
 * </ul>
 * A block is checked (disturbed) whenever a neighbour changes, when it is placed or lands, when something lands on it,
 * and now and then while something walks on it. A slide moves the block over the drop, from where it falls; what was
 * above it then falls in turn, so digging into a steep bank can set off a small landslide.
 */
public class LooseBlock extends ColoredFallingBlock {
    /** Sides with at least this drop always give way. */
    private static final int UNSTABLE_DROP = 3;
    /** Chance per movement tick that walking on the block disturbs it. */
    private static final float STEP_DISTURBANCE = 0.03F;

    private final float cohesion;

    /** @param cohesion how well the material holds slopes steeper than 45°, 0..1 */
    public LooseBlock(ColorRGBA dustColor, double cohesion, Properties properties) {
        super(dustColor, properties);
        this.cohesion = (float) cohesion;
    }

    public float cohesion() {
        return cohesion;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (pos.getY() < level.getMinY()) return;
        if (isFree(level.getBlockState(pos.below()))) {
            super.tick(state, level, pos, random); // straight down
            return;
        }
        Direction side = slideDirection(level, pos, random);
        if (side != null) slide(state, level, pos, pos.relative(side));
    }

    /** The side to slide off, or null if the block holds. Prefers the deepest drop, ties broken at random. */
    private Direction slideDirection(ServerLevel level, BlockPos pos, RandomSource random) {
        Direction best = null;
        int bestDrop = 1, ties = 0;
        boolean holdsSteep = random.nextFloat() < cohesion;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            int drop = drop(level, pos.relative(direction));
            if (drop < 2 || drop < UNSTABLE_DROP && holdsSteep) continue;
            if (drop > bestDrop) {
                best = direction;
                bestDrop = drop;
                ties = 1;
            } else if (drop == bestDrop && random.nextInt(++ties) == 0) {
                best = direction;
            }
        }
        return best;
    }

    /** How many blocks downwards from {@code side} (inclusive) are open, up to {@link #UNSTABLE_DROP}. */
    private static int drop(Level level, BlockPos side) {
        BlockPos.MutableBlockPos cursor = side.mutable();
        int drop = 0;
        while (drop < UNSTABLE_DROP && cursor.getY() >= level.getMinY() && isFree(level.getBlockState(cursor))) {
            drop++;
            cursor.move(Direction.DOWN);
        }
        return drop;
    }

    /** Moves the block over the edge to {@code to}, from where it falls. Water it slides into stays. */
    private void slide(BlockState state, ServerLevel level, BlockPos from, BlockPos to) {
        FluidState displaced = level.getFluidState(to);
        level.setBlock(from, level.getFluidState(from).createLegacyBlock(), UPDATE_ALL);
        level.setBlock(to, state, UPDATE_CLIENTS);
        FallingBlockEntity entity = FallingBlockEntity.fall(level, to, state);
        falling(entity);
        if (!displaced.isEmpty()) level.setBlock(to, displaced.createLegacyBlock(), UPDATE_ALL);
    }

    /**
     * A falling loose block always comes to rest: where several fall into one gap at once (a pillar collapsing), the
     * one that finds its landing taken settles on top instead of breaking into an item as vanilla's falling blocks do.
     * (With the drop cancelled, the falling entity hands every landing to {@link #onBrokenAfterFall}.)
     */
    @Override
    protected void falling(FallingBlockEntity entity) {
        super.falling(entity);
        entity.disableDrop();
    }

    @Override
    public void onBrokenAfterFall(Level level, BlockPos pos, FallingBlockEntity entity) {
        BlockState state = entity.getBlockState();
        BlockPos.MutableBlockPos at = pos.mutable();
        for (int k = 0; k < 16 && at.getY() <= level.getMaxY(); k++, at.move(Direction.UP)) {
            BlockState there = level.getBlockState(at);
            if (there.canBeReplaced()) {
                level.setBlockAndUpdate(at, state);
                onLand(level, at.immutable(), state, there, entity);
                return;
            }
        }
        if (level instanceof ServerLevel server) entity.spawnAtLocation(server, this); // nowhere to rest: as before
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState onState, Entity entity) {
        if (!level.isClientSide() && level.getRandom().nextFloat() < STEP_DISTURBANCE) disturb(level, pos);
        super.stepOn(level, pos, onState, entity);
    }

    @Override
    public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double fallDistance) {
        if (!level.isClientSide() && fallDistance > 1) disturb(level, pos);
        super.fallOn(level, state, pos, entity, fallDistance);
    }

    private void disturb(Level level, BlockPos pos) {
        level.scheduleTick(pos, this, getDelayAfterPlace());
    }
}
