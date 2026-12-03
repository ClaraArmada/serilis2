package net.github.claraworlddom.serilis.common.fluids;

import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.redstone.Orientation;
import org.jspecify.annotations.Nullable;

/**
 * The block form of {@link MoltenRockFluid}: carries the fluid's {@link #COMPOSITION} and {@link #HEAT} (so light and
 * colour follow them), gives a bucket the melt it scoops, and keeps the heat field told of its comings and goings and
 * of changes around it (water poured beside it cools it fast; see {@code HeatField}).
 */
public class MoltenRockBlock extends LiquidBlock {
    public static final EnumProperty<MoltenComposition> COMPOSITION = MoltenRockFluid.COMPOSITION;
    public static final IntegerProperty HEAT = MoltenRockFluid.HEAT;

    public MoltenRockBlock(MoltenRockFluid.Source fluid, BlockBehaviour.Properties properties) {
        super(fluid, properties);
        registerDefaultState(stateDefinition.any().setValue(LEVEL, 0).setValue(COMPOSITION, MoltenComposition.DEFAULT)
                .setValue(HEAT, MagmaComposition.HEAT_STEPS - 1));
    }

    /** Light of a molten rock block state: hotter melt glows brighter. */
    public static int light(BlockState state) {
        return MagmaComposition.light(state.getValue(HEAT));
    }

    /** A source block of some contents. */
    public BlockState state(MoltenContents contents) {
        return defaultBlockState().setValue(COMPOSITION, contents.composition()).setValue(HEAT, contents.heat());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(COMPOSITION, HEAT);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return super.getFluidState(state).setValue(MoltenRockFluid.COMPOSITION, state.getValue(COMPOSITION))
                .setValue(MoltenRockFluid.HEAT, state.getValue(HEAT));
    }

    /** A bucket scooping a source keeps what it scooped. */
    @Override
    public ItemStack pickupBlock(@Nullable LivingEntity user, LevelAccessor level, BlockPos pos, BlockState state) {
        if (state.getValue(LEVEL) != 0) return ItemStack.EMPTY;
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 11);
        ItemStack bucket = new ItemStack(fluid.getBucket());
        bucket.set(SerilisDataComponents.MOLTEN_ROCK.get(), new MoltenContents(state.getValue(COMPOSITION), state.getValue(HEAT)));
        return bucket;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof net.minecraft.server.level.ServerLevel server && !oldState.is(this)) {
            net.github.claraworlddom.serilis.common.world.HeatField.of(server).placed(pos, state);
        }
        super.onPlace(state, level, pos, oldState, movedByPiston);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof net.minecraft.server.level.ServerLevel server) net.github.claraworlddom.serilis.common.world.HeatField.of(server).neighbourChanged(pos);
        super.neighborChanged(state, level, pos, block, orientation, movedByPiston);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, boolean movedByPiston) {
        net.github.claraworlddom.serilis.common.world.HeatField.of(level).removed(pos);
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }
}
