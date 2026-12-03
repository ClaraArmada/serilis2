package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.common.world.BiotaActivity;
import net.github.claraworlddom.serilis.common.world.Nutrients;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.geology.Decomposition;
import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Organic detritus: what dead organisms settle into, in layers (1-8, like snow) that pile up into full blocks. One
 * block stands for many corpses, so the dead cost nothing once settled.
 * <ul>
 *     <li><b>Falling</b>: unsupported, a pile drops straight down (no entity) and tops up the pile it lands on; what
 *     doesn't fit stacks on top.</li>
 *     <li><b>Rotting</b>: on random ticks it loses a layer now and then, faster when mouldy, washed in the shallows or
 *     drying in the open, slower in water short of oxygen. Most of the energy is gone; the rest goes to the water's dissolved organic matter
 *     ({@link Nutrients}), which helps what grows nearby spread, so seaweeds, seagrass and moss spread faster around rotting piles. Under water
 *     a pile also uses oxygen as it rots (its sediment oxygen demand, three times as much when mouldy: see {@code WaterChemistry}).</li>
 *     <li><b>Mould</b> ({@link #MOULDY}): simple fungi (water moulds and the like) that rot it fast and creep to
 *     neighbouring piles. They appear by themselves in any world, barren ones included: simple fungi were already
 *     around before the first animals.</li>
 *     <li>Poor food for organisms (see {@code WorldHabitat}): only a fraction of what they take is energy.</li>
 *     <li><b>Decay</b> runs at the microbes' rate ({@link Decomposition}: faster warm, a third as fast without oxygen),
 *     five times faster with mould.</li>
 *     <li><b>Compaction</b> ({@link #AGE}): a full pile (6+ layers) buried under sediment or another full pile, or
 *     lying in water without oxygen, compacts over a few game days into rock: black shale, mudstone, limestone or
 *     peat (see {@link #compact}). Buried organic matter escaping decay is where black shales and, in time, oil and
 *     coal come from.</li>
 * </ul>
 */
public class DetritusBlock extends Block implements SimpleWaterloggedBlock {
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final BooleanProperty MOULDY = BooleanProperty.create("mouldy");
    /** Compaction stages a buried pile has been through (0-3); then it becomes rock. Old saves load as 0. */
    public static final int MAX_AGE = 3;
    public static final IntegerProperty AGE = IntegerProperty.create("age", 0, MAX_AGE);
    /**
     * Random ticks (about 68 s each, 17.6 a game day) per compaction stage, at 1 in this: four stages, so a buried pile
     * turns to rock in about 4 x 12 random ticks, under three game days (an hour of play).
     */
    public static final int COMPACT_ODDS = 12;
    /** Fewest layers a pile needs to compact (less is too thin to make a block of rock). */
    public static final int COMPACT_LAYERS = 6;
    private static final VoxelShape[] SHAPES = new VoxelShape[9];
    /** Random ticks (about 68 s each) per lost layer, aerobic at 20 °C, without mould (mould: five times as fast). */
    private static final int ROT = 40;
    /** Random ticks for mould to turn up by itself on a pile in a living world. */
    private static final int MOULD_ARRIVES = 30;
    private static final int FALL_DELAY = 2;

    static {
        for (int k = 1; k <= 8; k++) SHAPES[k] = Block.box(0, 0, 0, 16, k * 2, 16);
    }

    public DetritusBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LAYERS, 1).setValue(WATERLOGGED, false).setValue(MOULDY, false).setValue(AGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAYERS, WATERLOGGED, MOULDY, AGE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(LAYERS)];
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState there = context.getLevel().getBlockState(context.getClickedPos());
        if (there.is(this)) return there.setValue(LAYERS, Math.min(8, there.getValue(LAYERS) + 1));
        return defaultBlockState().setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER);
    }

    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return context.getItemInHand().is(asItem()) && state.getValue(LAYERS) < 8 || super.canBeReplaced(state, context);
    }

    /** Resting on something: a sturdy top face or a full pile. */
    private boolean supported(LevelReader level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        // a full pile, or anything it can't fall into (a sturdy top, but also sponges, stones, partial blocks)
        return below.is(this) ? below.getValue(LAYERS) == 8 : !FallingBlock.isFree(below);
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!supported(level, pos)) level.scheduleTick(pos, this, FALL_DELAY);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
                                     BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        if (state.getValue(WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        if (direction == Direction.DOWN && !supported(level, pos)) ticks.scheduleTick(pos, this, FALL_DELAY);
        return super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!supported(level, pos)) fall(level, pos, state);
    }

    /** Drops the pile straight down: it tops up a pile it lands on and stacks whatever doesn't fit. */
    private void fall(ServerLevel level, BlockPos pos, BlockState state) {
        int layers = state.getValue(LAYERS);
        boolean mouldy = state.getValue(MOULDY);
        level.setBlock(pos, state.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        BlockPos.MutableBlockPos at = pos.mutable();
        for (int k = 0; k < 512; k++) {
            BlockPos below = at.below();
            if (level.isOutsideBuildHeight(below)) return; // into the void
            BlockState there = level.getBlockState(below);
            if (there.is(this)) {
                int room = 8 - there.getValue(LAYERS), moved = Math.min(room, layers);
                if (moved > 0) {
                    level.setBlock(below, there.setValue(LAYERS, there.getValue(LAYERS) + moved).setValue(MOULDY, mouldy || there.getValue(MOULDY)), 3);
                    layers -= moved;
                    if (layers == 0) return;
                }
                break;
            }
            if (!FallingBlock.isFree(there) || there.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
                if (there.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return; // burnt
                break;
            }
            at.move(Direction.DOWN);
        }
        FluidState fluid = level.getFluidState(at);
        level.setBlock(at, defaultBlockState().setValue(LAYERS, layers).setValue(MOULDY, mouldy)
                .setValue(WATERLOGGED, fluid.getType() == Fluids.WATER), 3);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean mouldy = state.getValue(MOULDY), wet = state.getValue(WATERLOGGED);
        // (benthic) buried under more sediment or a full pile: no oxygen reaches it, little rots, and in time it
        // compacts into rock; the same in water without oxygen
        BlockPos abovePos = pos.above();
        BlockState above = level.getBlockState(abovePos);
        boolean buried = above.is(this) ? above.getValue(LAYERS) == 8 : above.isFaceSturdy(level, abovePos, Direction.DOWN);
        float oxygen = wet ? net.github.claraworlddom.serilis.common.world.WaterChemistry.oxygen(level, pos) : 1;
        boolean anoxicWater = wet && oxygen < Decomposition.AEROBIC_SHARE;
        if ((buried || anoxicWater) && state.getValue(LAYERS) >= COMPACT_LAYERS && SerilisConfig.detritusLithification()
                && random.nextInt(COMPACT_ODDS) == 0) {
            compact(state, level, pos, wet, anoxicWater, random);
            return;
        }
        if (!mouldy && !buried && !anoxicWater && random.nextInt(MOULD_ARRIVES) == 0) {
            level.setBlock(pos, state = state.setValue(MOULDY, true), 3);
            mouldy = true;
        }
        if (mouldy && random.nextInt(3) == 0) {
            // mould creeps to a neighbouring pile
            BlockPos next = pos.offset(random.nextInt(3) - 1, random.nextInt(3) - 1, random.nextInt(3) - 1);
            BlockState there = level.isLoaded(next) ? level.getBlockState(next) : null;
            if (there != null && there.is(this) && !there.getValue(MOULDY)) level.setBlock(next, there.setValue(MOULDY, true), 3);
        }
        if (random.nextDouble() >= rotChance(mouldy, wet, buried, !level.getFluidState(abovePos).is(net.minecraft.tags.FluidTags.WATER),
                BiotaActivity.temperature(level, pos), oxygen)) return;
        int layers = state.getValue(LAYERS);
        if (layers > 1) level.setBlock(pos, state.setValue(LAYERS, layers - 1), 3);
        else level.setBlock(pos, wet ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        // what rots feeds the water's nutrients, and so what grows nearby (a layer's energy: a spreading chance per two layers)
        Nutrients.add(level, pos, 4);
    }

    /**
     * Chance a random tick rots a layer away: microbes at their rate (temperature and oxygen: {@link Decomposition}),
     * {@link Decomposition#FUNGI} times faster where mould has taken hold; washed by waves in the shallows (no water
     * above) three times as often, drying in the open four times; buried, only anaerobic decay.
     */
    public static double rotChance(boolean mouldy, boolean wet, boolean buried, boolean shallows, double temperature, double oxygen) {
        double chance = 1.0 / ROT * Decomposition.temperatureFactor(temperature) * (mouldy ? Decomposition.FUNGI : 1);
        if (buried) return chance * Decomposition.ANAEROBIC;
        if (!wet) return chance * 4;
        if (shallows) return chance * 3;
        return chance * Decomposition.oxygenFactor(oxygen);
    }

    /**
     * A full pile, buried or drowned in anoxic water, compacts a stage ({@link #AGE}); at the last it becomes rock
     * ({@link Decomposition#lithify}): limestone (dolomite in a barren world) among carbonate, black shale under
     * anoxic water, mudstone under oxygenated water, peat on land (mudstone in a barren world: no plants, no peat).
     */
    private void compact(BlockState state, ServerLevel level, BlockPos pos, boolean wet, boolean anoxic, RandomSource random) {
        int age = state.getValue(AGE);
        if (age < MAX_AGE) {
            level.setBlock(pos, state.setValue(AGE, age + 1), 2);
            return;
        }
        boolean carbonate = false;
        for (Direction d : Direction.values()) carbonate |= carbonate(level.getBlockState(pos.relative(d)));
        // (3 December 2026) shells of the dead lying in its water count too; and a pile open to the water keeps its
        // carbonate only where that water is saturated with calcite: in corrosive water it dissolves, leaving mud (a buried
        // pile's pore water is buffered by the carbonate itself, which is how carbonate is kept once buried)
        if (wet) {
            carbonate |= net.github.claraworlddom.serilis.common.world.WaterChemistry.looseCarbonate(level, pos) >= SHELLY;
            if (carbonate && level.getFluidState(pos.above()).is(net.minecraft.tags.FluidTags.WATER) && !saturated(level, pos)) carbonate = false;
        }
        boolean barren = BiotaActivity.barren(level);
        RockType rock = switch (Decomposition.lithify(wet, anoxic, carbonate)) {
            case CARBONATE -> barren ? RockType.DOLOMITE : RockType.LIMESTONE;
            case BLACK_SHALE -> RockType.SHALE;
            case MUDSTONE -> RockType.CLAYSTONE;
            case PEAT -> barren ? RockType.CLAYSTONE : null;
        };
        level.setBlock(pos, rock == null ? SerilisBlocks.PEAT.get().defaultBlockState() : SerilisBlocks.ROCKS.get(rock).stone().get().defaultBlockState(), 3);
        if (wet) net.github.claraworlddom.serilis.common.world.WaterChemistry.changed(level, pos);
    }

    /** Loose shell carbonate (mol) in a pile's cell that makes it bind into limestone. */
    static final double SHELLY = 1;

    /** Whether the water over a pile is saturated with calcite (true if unknown or off). */
    static boolean saturated(ServerLevel level, BlockPos pos) {
        if (!net.github.claraworlddom.serilis.common.SerilisConfig.waterAcidity()) return true;
        double[] st = new double[net.github.claraworlddom.serilis.common.world.Carbonate.STATE];
        BlockPos at = pos.above();
        return !net.github.claraworlddom.serilis.common.world.WaterChemistry.carbonate(level, at, st) || st[net.github.claraworlddom.serilis.common.world.Carbonate.OMEGA_CALCITE] >= 1;
    }

    /** Carbonate around a pile (stromatolites, shell and reef debris in limestone, travertine): what it binds into. */
    public static boolean carbonate(BlockState state) {
        if (state.getBlock() instanceof StromatoliteBlock || state.is(SerilisBlocks.DEPOSITS.get(Deposit.FOSSIL_STROMATOLITE).get())
                || state.is(SerilisBlocks.DEPOSITS.get(Deposit.TRAVERTINE).get())) return true;
        for (RockType rock : CARBONATES) {
            SerilisBlocks.RockBlocks blocks = SerilisBlocks.ROCKS.get(rock);
            if (state.is(blocks.stone().get()) || state.is(blocks.gravel().get())) return true;
        }
        return false;
    }

    private static final RockType[] CARBONATES = {RockType.LIMESTONE, RockType.CHALK, RockType.DOLOMITE};

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }
}
