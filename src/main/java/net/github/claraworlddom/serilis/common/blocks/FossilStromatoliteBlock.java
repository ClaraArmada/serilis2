package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.common.world.geology.StromatoliteForm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Map;

/**
 * A fossil (sub-fossil) stromatolite head standing where it grew: the same growth forms and joins as a living
 * {@link StromatoliteBlock} (columns, cones, branches, merging domes, clubs on stems), but dead and lithified: no mat,
 * no oxygen, no growth, its laminae weathered pale (the dead heads on a saline lake's old shorelines; the raised heads
 * of Hamelin Pool's old beach ridges, left as its sea level fell). Generation places it where fossil stromatolite stands
 * above the ground; inside rock the fossil reef is the full block of cut rock ({@code biogenic/fossil_stromatolite}),
 * as a reef bed seen in a quarry face is.
 * <p>
 * Uses {@link StromatoliteBlock}'s properties, so block states, shapes and models follow the same forms.
 */
public class FossilStromatoliteBlock extends Block implements SimpleWaterloggedBlock {
    private final Map<BlockState, VoxelShape> shapes = new HashMap<>();

    public FossilStromatoliteBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(StromatoliteBlock.FORM, StromatoliteBlock.Form.DOMAL)
                .setValue(StromatoliteBlock.UP, false).setValue(StromatoliteBlock.DOWN, false)
                .setValue(StromatoliteBlock.NORTH, false).setValue(StromatoliteBlock.EAST, false).setValue(StromatoliteBlock.SOUTH, false)
                .setValue(StromatoliteBlock.WEST, false).setValue(StromatoliteBlock.WATERLOGGED, false));
        for (BlockState state : stateDefinition.getPossibleStates()) shapes.put(state, StromatoliteBlock.shape(state));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(StromatoliteBlock.FORM, StromatoliteBlock.UP, StromatoliteBlock.DOWN, StromatoliteBlock.NORTH, StromatoliteBlock.EAST,
                StromatoliteBlock.SOUTH, StromatoliteBlock.WEST, StromatoliteBlock.WATERLOGGED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state);
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return state.getValue(StromatoliteBlock.FORM) != StromatoliteBlock.Form.MASSIVE;
    }

    /** The state joined to the fossil heads around it as they stand (as {@link StromatoliteBlock#connected}). */
    public BlockState connected(BlockState state, LevelReader level, BlockPos pos) {
        if (state.getValue(StromatoliteBlock.FORM) == StromatoliteBlock.Form.MASSIVE) return state;
        state = state.setValue(StromatoliteBlock.UP, level.getBlockState(pos.above()).getBlock() instanceof FossilStromatoliteBlock)
                .setValue(StromatoliteBlock.DOWN, level.getBlockState(pos.below()).getBlock() instanceof FossilStromatoliteBlock);
        StromatoliteForm.Floor floor = floor(level, pos);
        for (Direction d : Direction.Plane.HORIZONTAL) state = state.setValue(StromatoliteBlock.side(d), joins(floor, level, pos.relative(d)));
        return state;
    }

    private static StromatoliteForm.Floor floor(LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        BlockState under = level.getBlockState(below);
        if (under.getBlock() instanceof FossilStromatoliteBlock) return StromatoliteForm.floor(under.getValue(StromatoliteBlock.FORM).form(), false);
        return StromatoliteForm.floor(null, under.isFaceSturdy(level, below, Direction.UP));
    }

    private static boolean joins(StromatoliteForm.Floor floor, LevelReader level, BlockPos neighbourPos) {
        if (floor != StromatoliteForm.Floor.FULL) return false;
        BlockState n = level.getBlockState(neighbourPos);
        if (!(n.getBlock() instanceof FossilStromatoliteBlock)) return false;
        return StromatoliteForm.joins(floor, n.getValue(StromatoliteBlock.FORM) == StromatoliteBlock.Form.MASSIVE
                ? StromatoliteForm.Floor.FULL : floor(level, neighbourPos));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        LevelReader level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        StromatoliteBlock.Form form = null;
        for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP}) {
            BlockState n = level.getBlockState(pos.relative(d));
            if (n.getBlock() instanceof FossilStromatoliteBlock && n.getValue(StromatoliteBlock.FORM) != StromatoliteBlock.Form.MASSIVE) {
                form = n.getValue(StromatoliteBlock.FORM);
                break;
            }
        }
        if (form == null) form = StromatoliteBlock.Form.of(StromatoliteForm.forRegion(pos.getX(), pos.getZ(), 0));
        BlockState state = defaultBlockState().setValue(StromatoliteBlock.FORM, form)
                .setValue(StromatoliteBlock.WATERLOGGED, level.getFluidState(pos).getType() == Fluids.WATER);
        return connected(state, level, pos);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        if (state.getValue(StromatoliteBlock.WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        if (state.getValue(StromatoliteBlock.FORM) == StromatoliteBlock.Form.MASSIVE) return state;
        if (direction == Direction.UP) return state.setValue(StromatoliteBlock.UP, neighbour.getBlock() instanceof FossilStromatoliteBlock);
        if (direction == Direction.DOWN) return connected(state, level, pos);
        return state.setValue(StromatoliteBlock.side(direction), joins(floor(level, pos), level, neighbourPos));
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(StromatoliteBlock.WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }
}
