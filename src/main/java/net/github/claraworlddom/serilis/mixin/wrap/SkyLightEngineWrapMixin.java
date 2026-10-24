package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WrapLight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.lighting.SkyLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Sky light spreads across the seam of a wrapping level, and the sky sources of the chunk across it count as
 * neighbours (see {@code LightEngineWrapMixin}).
 */
@Mixin(SkyLightEngine.class)
public abstract class SkyLightEngineWrapMixin {
    @Redirect(method = {"propagateIncrease", "propagateDecrease"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;offset(JLnet/minecraft/core/Direction;)J"))
    private long serilis$neighbourAcrossSeam(long node, Direction direction) {
        return ((WrapLight) this).serilis$canonicalNode(BlockPos.offset(node, direction));
    }

    @ModifyVariable(method = "getChunkSources", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int serilis$sourcesAcrossSeam(int chunkX) {
        // same mapping as a block node, applied to the chunk's first block
        long node = ((WrapLight) this).serilis$canonicalNode(BlockPos.asLong(chunkX << 4, 0, 0));
        return BlockPos.getX(node) >> 4;
    }
}
