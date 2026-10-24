package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WrapLight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Block light spreads across the seam of a wrapping level (see {@code LightEngineWrapMixin}). */
@Mixin(BlockLightEngine.class)
public abstract class BlockLightEngineWrapMixin {
    @Redirect(method = {"propagateIncrease", "propagateDecrease"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;offset(JLnet/minecraft/core/Direction;)J"))
    private long serilis$neighbourAcrossSeam(long node, Direction direction) {
        return ((WrapLight) this).serilis$canonicalNode(BlockPos.offset(node, direction));
    }
}
