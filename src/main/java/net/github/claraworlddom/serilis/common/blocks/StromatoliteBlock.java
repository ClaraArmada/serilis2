package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.common.world.geology.StromatoliteForm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A living stromatolite: laminated carbonate built by a microbial mat that traps and binds sediment, with the living
 * mat on its top. Its shape comes from its {@link StromatoliteForm growth form} and what it connects to (another
 * stromatolite above, below and beside it), like a wall or fence: columns, cones, branching columns, merging domes, or
 * clubs and mushrooms on narrow stems.
 * The form is shared by a reef (generation picks one per region; placed blocks take their neighbours').
 * {@link Form#MASSIVE} is the full block of old saves (they load as it, unchanged), and of the inside of old reefs.
 * <p>
 * Its mat makes oxygen ({@code WaterChemistry}) and, submerged and lit, sheds a thin stream of bubbles (client only,
 * at a rate from its production: {@link StromatoliteForm#bubbleChance}).
 */
public class StromatoliteBlock extends Block implements SimpleWaterloggedBlock {
    /** {@link StromatoliteForm} as a block state value. */
    public enum Form implements StringRepresentable {
        MASSIVE, COLUMNAR, CONICAL, BRANCHING, DOMAL, STEMMED;

        public StromatoliteForm form() {
            return StromatoliteForm.values()[ordinal()];
        }

        public static Form of(StromatoliteForm form) {
            return values()[form.ordinal()];
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Form> FORM = EnumProperty.create("form", Form.class);
    public static final BooleanProperty UP = BlockStateProperties.UP, DOWN = BlockStateProperties.DOWN,
            NORTH = BlockStateProperties.NORTH, EAST = BlockStateProperties.EAST, SOUTH = BlockStateProperties.SOUTH,
            WEST = BlockStateProperties.WEST, WATERLOGGED = BlockStateProperties.WATERLOGGED;
    /** At most this many bubbles a client tick from all stromatolites together. */
    public static final int MAX_BUBBLES_PER_TICK = 24;
    private static long bubbleTick;
    private static int bubbles;

    private final Map<BlockState, VoxelShape> shapes = new HashMap<>();

    public StromatoliteBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FORM, Form.MASSIVE).setValue(UP, false).setValue(DOWN, false)
                .setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false).setValue(WATERLOGGED, false));
        for (BlockState state : stateDefinition.getPossibleStates()) shapes.put(state, shape(state));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FORM, UP, DOWN, NORTH, EAST, SOUTH, WEST, WATERLOGGED);
    }

    public static BooleanProperty side(Direction d) {
        return switch (d) {
            case UP -> UP;
            case DOWN -> DOWN;
            case NORTH -> NORTH;
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
        };
    }

    /** The shape from the form's boxes (see {@link StromatoliteForm}). */
    private static VoxelShape shape(BlockState state) {
        StromatoliteForm form = state.getValue(FORM).form();
        boolean up = state.getValue(UP);
        VoxelShape shape = Shapes.empty();
        for (double[] b : form.core(up, state.getValue(DOWN))) shape = Shapes.or(shape, box(b));
        Direction[] sides = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (int q = 0; q < 4; q++) {
            if (!state.getValue(side(sides[q]))) continue;
            for (double[] b : form.side(up)) shape = Shapes.or(shape, box(StromatoliteForm.turn(b, q)));
        }
        return shape.optimize();
    }

    private static VoxelShape box(double[] b) {
        return Block.box(b[0], b[1], b[2], b[3], b[4], b[5]);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state);
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return state.getValue(FORM) != Form.MASSIVE;
    }

    /** The state for a stromatolite of this form at a position, joined to its neighbours as they stand. */
    public BlockState connected(BlockState state, LevelReader level, BlockPos pos) {
        if (state.getValue(FORM) == Form.MASSIVE) return state;
        state = state.setValue(UP, level.getBlockState(pos.above()).getBlock() instanceof StromatoliteBlock)
                .setValue(DOWN, level.getBlockState(pos.below()).getBlock() instanceof StromatoliteBlock);
        StromatoliteForm.Floor floor = floor(level, pos);
        for (Direction d : Direction.Plane.HORIZONTAL) state = state.setValue(side(d), joins(floor, level, pos.relative(d)));
        return state;
    }

    /** What a stromatolite at {@code pos} stands on, for joining sideways ({@link StromatoliteForm#floor}). */
    public static StromatoliteForm.Floor floor(LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        BlockState under = level.getBlockState(below);
        if (under.getBlock() instanceof StromatoliteBlock) return StromatoliteForm.floor(under.getValue(FORM).form(), false);
        return StromatoliteForm.floor(null, under.isFaceSturdy(level, below, Direction.UP));
    }

    /**
     * Whether a stromatolite standing on {@code floor} joins the block at {@code neighbourPos}: another stromatolite,
     * both grown up from a full floor (no lintels over open water; see {@link StromatoliteForm#joins}).
     */
    private static boolean joins(StromatoliteForm.Floor floor, LevelReader level, BlockPos neighbourPos) {
        if (floor != StromatoliteForm.Floor.FULL) return false;
        BlockState n = level.getBlockState(neighbourPos);
        if (!(n.getBlock() instanceof StromatoliteBlock)) return false;
        return StromatoliteForm.joins(floor, n.getValue(FORM) == Form.MASSIVE ? StromatoliteForm.Floor.FULL : floor(level, neighbourPos));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        LevelReader level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        // a reef's form: from the stromatolite it grows on or beside, else the region's
        Form form = null;
        for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP}) {
            BlockState n = level.getBlockState(pos.relative(d));
            if (n.getBlock() instanceof StromatoliteBlock && n.getValue(FORM) != Form.MASSIVE) {
                form = n.getValue(FORM);
                break;
            }
        }
        if (form == null) form = Form.of(StromatoliteForm.forRegion(pos.getX(), pos.getZ(), 0));
        BlockState state = defaultBlockState().setValue(FORM, form)
                .setValue(WATERLOGGED, level.getFluidState(pos).getType() == Fluids.WATER);
        return connected(state, level, pos);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        if (state.getValue(WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        if (state.getValue(FORM) == Form.MASSIVE) return state;
        if (direction == Direction.UP) return state.setValue(UP, neighbour.getBlock() instanceof StromatoliteBlock);
        // what is under it changed: every side join may change (they stand on it); old saves' joins are re-derived
        // this way too, as their neighbours update
        if (direction == Direction.DOWN) return connected(state, level, pos);
        return state.setValue(side(direction), joins(floor(level, pos), level, neighbourPos));
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    /** Whether its mat is alive: its top open to the water or air (not covered by another stromatolite). */
    public static boolean living(BlockState state, BlockGetter level, BlockPos pos) {
        if (state.getValue(FORM) == Form.MASSIVE) return !(level.getBlockState(pos.above()).getBlock() instanceof StromatoliteBlock);
        return !state.getValue(UP);
    }

    /** Whether its mat is under water (a shaped one stands in water; a massive one has water over it). */
    public static boolean submerged(BlockState state, BlockGetter level, BlockPos pos) {
        if (state.getValue(FORM) != Form.MASSIVE) return state.getValue(WATERLOGGED);
        return level.getFluidState(pos.above()).is(FluidTags.WATER);
    }

    /** Net oxygen it makes (g a day) from the sky light on its mat (see {@link StromatoliteForm#production}). */
    public static double production(BlockState state, Level level, BlockPos pos) {
        boolean massive = state.getValue(FORM) == Form.MASSIVE;
        return StromatoliteForm.production(living(state, level, pos), submerged(state, level, pos),
                level.getBrightness(LightLayer.SKY, massive ? pos.above() : pos));
    }

    // ---------------------------------------------------------------- growth (3 December 2026)

    /**
     * A living head grows a block upwards now and then, but only where the water is strongly supersaturated with
     * aragonite (Ω {@code GROW_OMEGA} or more: the mat's photosynthesis then tips it into precipitating carbonate, which
     * binds the grains it traps; today's living stromatolites grow at a fraction of a millimetre a year, in Shark Bay's
     * hypersaline water at Ω about 4-5). At most {@code MAX_HEIGHT} shaped blocks tall, under water, lit, with
     * {@code 1 / GROWTH_ODDS} of its random ticks (about once in three game days per head where it can).
     */
    static final double GROW_OMEGA = 3;
    static final int MAX_HEIGHT = 4, GROWTH_ODDS = 200;

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return state.getValue(FORM) != Form.MASSIVE && state.getValue(WATERLOGGED) && !state.getValue(UP);
    }

    @Override
    protected void randomTick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextInt(GROWTH_ODDS) != 0 || !net.github.claraworlddom.serilis.common.SerilisConfig.waterAcidity()) return;
        if (!canGrow(state, level, pos)) return;
        BlockPos up = pos.above();
        level.setBlock(up, connected(defaultBlockState().setValue(FORM, state.getValue(FORM)).setValue(WATERLOGGED, true), level, up), 3);
        net.github.claraworlddom.serilis.common.world.WaterChemistry.changed(level, up);
    }

    /** Whether a living head can grow a block now: room in water above it, light, not too tall, and the water saturated enough. */
    public static boolean canGrow(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        BlockPos up = pos.above();
        if (!level.getBlockState(up).is(net.minecraft.world.level.block.Blocks.WATER) || !level.getFluidState(up).isSource()
                || !level.getFluidState(up.above()).is(FluidTags.WATER)) return false;
        if (production(state, level, pos) <= 0) return false;
        int height = 1;
        for (BlockPos b = pos.below(); height <= MAX_HEIGHT && level.getBlockState(b).getBlock() instanceof StromatoliteBlock; b = b.below()) height++;
        if (height >= MAX_HEIGHT) return false;
        double[] st = new double[net.github.claraworlddom.serilis.common.world.Carbonate.STATE];
        return net.github.claraworlddom.serilis.common.world.WaterChemistry.carbonate(level, pos, st)
                && st[net.github.claraworlddom.serilis.common.world.Carbonate.OMEGA_ARAGONITE] >= GROW_OMEGA;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        double chance = StromatoliteForm.bubbleChance(production(state, level, pos));
        if (chance <= 0 || random.nextDouble() >= chance) return;
        long now = level.getGameTime();
        if (now != bubbleTick) {
            bubbleTick = now;
            bubbles = 0;
        }
        if (bubbles++ >= MAX_BUBBLES_PER_TICK) return;
        // from the mat on the head, rising
        double top = state.getValue(FORM) == Form.MASSIVE ? 1.02
                : StromatoliteForm.top(state.getValue(FORM).form().core(false, state.getValue(DOWN))) / 16 + 0.02;
        double spread = state.getValue(FORM) == Form.DOMAL || state.getValue(FORM) == Form.MASSIVE || state.getValue(FORM) == Form.STEMMED ? 0.7 : 0.35;
        level.addParticle(ParticleTypes.BUBBLE, pos.getX() + 0.5 + (random.nextDouble() - 0.5) * spread, pos.getY() + top,
                pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * spread, 0, 0.03 + random.nextDouble() * 0.03, 0);
    }
}
