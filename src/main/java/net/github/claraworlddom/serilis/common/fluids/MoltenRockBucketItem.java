package net.github.claraworlddom.serilis.common.fluids;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * A bucket of molten rock. It carries what it scooped (composition and heat, the {@code serilis:molten_rock} data
 * component) and places exactly that; a bucket without the component holds {@link MoltenContents#DEFAULT}.
 */
public class MoltenRockBucketItem extends BucketItem {
    public MoltenRockBucketItem(MoltenRockFluid.Source fluid, Item.Properties properties) {
        super(fluid, properties);
    }

    public static ItemStack of(Item bucket, MoltenContents contents) {
        ItemStack stack = new ItemStack(bucket);
        stack.set(SerilisDataComponents.MOLTEN_ROCK.get(), contents);
        return stack;
    }

    public static MoltenContents contents(@Nullable ItemStack stack) {
        MoltenContents c = stack == null ? null : stack.get(SerilisDataComponents.MOLTEN_ROCK.get());
        return c == null ? MoltenContents.DEFAULT : c;
    }

    @Override
    public Component getName(ItemStack stack) {
        MoltenContents c = contents(stack);
        return Component.translatable(getDescriptionId() + ".composed",
                Component.translatable("composition.serilis." + c.composition().getSerializedName()));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
        builder.accept(Component.translatable("item.serilis.molten_rock_bucket.temperature", contents(stack).temperature())
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    /** Vanilla's placement, but placing the melt this bucket holds instead of the fluid's default state. */
    @Override
    public boolean emptyContents(@Nullable LivingEntity user, Level level, BlockPos pos, @Nullable BlockHitResult hitResult, @Nullable ItemStack container) {
        if (!(content instanceof MoltenRockFluid fluid)) return false;
        BlockState blockState = level.getBlockState(pos);
        Block block = blockState.getBlock();
        boolean mayReplace = blockState.canBeReplaced(content);
        boolean shiftKeyDown = user != null && user.isShiftKeyDown();
        boolean placeLiquid = mayReplace
                || block instanceof LiquidBlockContainer liquidContainer && liquidContainer.canPlaceLiquid(user, level, pos, blockState, content);
        boolean canPlace = blockState.isAir() || placeLiquid && (!shiftKeyDown || hitResult == null);
        if (!canPlace) {
            return hitResult != null && emptyContents(user, level, hitResult.getBlockPos().relative(hitResult.getDirection()), null, container);
        }
        MoltenContents contents = contents(container);
        if (block instanceof LiquidBlockContainer liquidContainer && liquidContainer.canPlaceLiquid(user, level, pos, blockState, content)) {
            liquidContainer.placeLiquid(level, pos, blockState, ((FlowingFluid) fluid).getSource(false)
                    .setValue(MoltenRockFluid.COMPOSITION, contents.composition()).setValue(MoltenRockFluid.HEAT, contents.heat()));
            playEmptySound(user, level, pos);
            return true;
        }
        if (!level.isClientSide() && mayReplace && !blockState.liquid()) level.destroyBlock(pos, true);
        BlockState melt = ((MoltenRockBlock) fluid.defaultFluidState().createLegacyBlock().getBlock()).state(contents);
        if (!level.setBlock(pos, melt, 11) && !blockState.getFluidState().isSource()) return false;
        playEmptySound(user, level, pos);
        return true;
    }
}
