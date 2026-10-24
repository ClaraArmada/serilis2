package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.github.claraworlddom.serilis.common.world.wrap.WrappingLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Block access on a wrapping server level takes positions past the seam as their canonical copies (see
 * {@link WorldWrap}): an entity or a player's hand reaching across the seam, fluids spreading over it, neighbour
 * updates spilling over. Client levels never wrap (their width is 0), so this is a no-op there.
 */
@Mixin(Level.class)
public abstract class LevelWrapMixin implements WrappingLevel {
    @Unique
    private int serilis$wrapWidth;

    @Override
    public int serilis$wrapWidth() {
        return serilis$wrapWidth;
    }

    @Override
    public void serilis$setWrapWidth(int width) {
        serilis$wrapWidth = width;
    }

    @Unique
    private BlockPos serilis$canonical(BlockPos pos) {
        int width = serilis$wrapWidth;
        return width == 0 ? pos : WorldWrap.wrap(pos, width);
    }

    @ModifyVariable(method = "getBlockState", at = @At("HEAD"), argsOnly = true)
    private BlockPos serilis$wrapGetBlockState(BlockPos pos) {
        return serilis$canonical(pos);
    }

    @ModifyVariable(method = "getFluidState", at = @At("HEAD"), argsOnly = true)
    private BlockPos serilis$wrapGetFluidState(BlockPos pos) {
        return serilis$canonical(pos);
    }

    @ModifyVariable(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"), argsOnly = true)
    private BlockPos serilis$wrapSetBlock(BlockPos pos) {
        return serilis$canonical(pos);
    }

    @ModifyVariable(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z", at = @At("HEAD"), argsOnly = true)
    private BlockPos serilis$wrapDestroyBlock(BlockPos pos) {
        return serilis$canonical(pos);
    }

    @ModifyVariable(method = "getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;", at = @At("HEAD"), argsOnly = true)
    private BlockPos serilis$wrapGetBlockEntity(BlockPos pos) {
        return serilis$canonical(pos);
    }

    @ModifyVariable(method = "removeBlockEntity", at = @At("HEAD"), argsOnly = true)
    private BlockPos serilis$wrapRemoveBlockEntity(BlockPos pos) {
        return serilis$canonical(pos);
    }
}
