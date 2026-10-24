package net.github.claraworlddom.serilis.common.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * A small decorative block (rock, twig, pebble, ...) that faces the player when placed.
 * The shape is given for north and rotated to match the blockstate model rotation.
 */
public class HorizontalShapeBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    // shapes are in pixels (0-16), facing north
    public static final VoxelShape BOULDER = Block.box(0, 0, 0, 16, 6, 16);
    public static final VoxelShape DRIFTWOOD = Block.box(4, 0, 4, 12, 4, 12);
    public static final VoxelShape FLAT = Block.box(0, 0, 0, 16, 0.2, 16);
    public static final VoxelShape ROCK = Block.box(4, 0, 3, 13, 3, 13);
    public static final VoxelShape TWIG = Block.box(5, 0, 1, 10, 1, 14);

    private final Map<Direction, VoxelShape> shapes;

    public HorizontalShapeBlock(VoxelShape northShape, Properties properties) {
        super(properties);
        this.shapes = Shapes.rotateHorizontal(northShape);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
        return shapes.get(state.getValue(FACING));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }
}
