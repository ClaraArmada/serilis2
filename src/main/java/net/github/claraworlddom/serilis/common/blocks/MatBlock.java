package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.common.world.BiotaActivity;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A surface-hugging organism ({@link Organism.Form#CARPET}: microbial crusts, moss) on any of five faces of its block:
 * the floor ({@code down}) and the four walls, like vanilla's glow lichen. Which faces it covers is in the block state;
 * an old save's carpet (no faces stored) loads as a floor mat. Mats spread over floors and up walls, and reach the top
 * of a block above them only by climbing its side (see {@link BiotaActivity#spreadMat}).
 */
public class MatBlock extends OrganismBlock {
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN, NORTH = BlockStateProperties.NORTH,
            EAST = BlockStateProperties.EAST, SOUTH = BlockStateProperties.SOUTH, WEST = BlockStateProperties.WEST;
    /** The faces a mat can cover, in order. */
    public static final Direction[] FACES = {Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final VoxelShape FLOOR = Block.box(0, 0, 0, 16, 1, 16);
    private static final VoxelShape[] WALL = {Block.box(0, 0, 0, 16, 16, 1), Block.box(15, 0, 0, 16, 16, 16),
            Block.box(0, 0, 15, 16, 16, 16), Block.box(0, 0, 0, 1, 16, 16)};

    public MatBlock(Organism organism, Properties properties) {
        super(organism, properties);
        registerDefaultState(stateDefinition.any().setValue(WATERLOGGED, false).setValue(DOWN, true)
                .setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(DOWN, NORTH, EAST, SOUTH, WEST);
    }

    public static BooleanProperty property(Direction face) {
        return switch (face) {
            case DOWN -> DOWN;
            case NORTH -> NORTH;
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> null;
        };
    }

    public static boolean has(BlockState state, Direction face) {
        BooleanProperty p = property(face);
        return p != null && state.hasProperty(p) && state.getValue(p);
    }

    public static BlockState with(BlockState state, Direction face) {
        return state.setValue(property(face), true);
    }

    /** The state without a face, or null if that was its last. */
    public static BlockState without(BlockState state, Direction face) {
        BlockState left = state.setValue(property(face), false);
        for (Direction d : FACES) if (left.getValue(property(d))) return left;
        return null;
    }

    /** The state covering only {@code face}. */
    public static BlockState only(BlockState state, Direction face) {
        for (Direction d : FACES) state = state.setValue(property(d), d == face);
        return state;
    }

    /** One of the faces it covers, at random (null if none). */
    public static Direction randomFace(BlockState state, RandomSource random) {
        int n = 0;
        for (Direction d : FACES) if (state.getValue(property(d))) n++;
        if (n == 0) return null;
        int pick = random.nextInt(n);
        for (Direction d : FACES) if (state.getValue(property(d)) && pick-- == 0) return d;
        return null;
    }

    /** Whether the block at {@code pos} offers a sturdy {@code face} to grow on. */
    public static boolean supports(LevelReader level, BlockPos pos, Direction face) {
        return level.getBlockState(pos).isFaceSturdy(level, pos, face);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = state.getValue(DOWN) ? FLOOR : Shapes.empty();
        for (int k = 1; k < FACES.length; k++) if (state.getValue(property(FACES[k]))) shape = Shapes.or(shape, WALL[k - 1]);
        return shape.isEmpty() ? FLOOR : shape;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(DOWN) ? FLOOR : Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState there = context.getLevel().getBlockState(context.getClickedPos());
        Direction face = context.getClickedFace().getOpposite();
        if (property(face) == null) face = Direction.DOWN;
        if (there.is(this)) return has(there, face) ? null : with(there, face);
        if (!supports(context.getLevel(), context.getClickedPos().relative(face), face.getOpposite())) return null;
        return only(defaultBlockState(), face).setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER);
    }

    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        if (context.getItemInHand().is(asItem())) {
            Direction face = context.getClickedFace().getOpposite();
            return property(face) != null && !has(state, face);
        }
        return super.canBeReplaced(state, context);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        for (Direction d : FACES) if (state.getValue(property(d)) && supports(level, pos.relative(d), d.getOpposite())) return true;
        return false;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        if (state.getValue(WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        BooleanProperty p = property(direction);
        if (p != null && state.getValue(p) && !neighbour.isFaceSturdy(level, neighbourPos, direction.getOpposite())) {
            BlockState left = without(state, direction);
            if (left == null) return state.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
            return left;
        }
        return state;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        BiotaActivity.tickMat(level, pos, state, organism(), random);
    }
}
