package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.github.claraworlddom.serilis.common.world.wrap.WrapLight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Light on a wrapping server level (see {@link WorldWrap}) spreads across the seam: neighbours past it are the
 * canonical blocks on the other side ({@code BlockLightEngineWrapMixin}, {@code SkyLightEngineWrapMixin}), and chunks
 * past it are the canonical chunks. Client light engines are untouched (the client's frame carries on past the seam).
 */
@Mixin(LightEngine.class)
public abstract class LightEngineWrapMixin implements WrapLight {
    @Shadow
    @Final
    protected LightChunkGetter chunkSource;

    @Unique
    private int serilis$width() {
        return chunkSource instanceof ServerChunkCache cache ? WorldWrap.width(cache.level) : 0;
    }

    @Override
    public long serilis$canonicalNode(long node) {
        int width = serilis$width();
        if (width == 0) return node;
        int x = BlockPos.getX(node);
        return WorldWrap.outside(x, width) ? BlockPos.asLong(WorldWrap.wrap(x, width), BlockPos.getY(node), BlockPos.getZ(node)) : node;
    }

    @ModifyVariable(method = "getChunk", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int serilis$canonicalChunk(int chunkX) {
        int width = serilis$width();
        return width == 0 ? chunkX : WorldWrap.wrapChunk(chunkX, width);
    }
}
