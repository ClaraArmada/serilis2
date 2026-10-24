package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.github.claraworlddom.serilis.common.world.wrap.WrapTracker;
import net.minecraft.server.level.ChunkTracker;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Chunk ticket levels spread from chunk to neighbouring chunk; on a wrapping level the neighbour east of the last
 * column is the first column (see {@link WorldWrap}). Covers every tracker: loading, simulation, player tickets.
 */
@Mixin(ChunkTracker.class)
public abstract class ChunkTrackerWrapMixin implements WrapTracker {
    @Unique
    private int serilis$wrapWidth;

    @Override
    public void serilis$setWrapWidth(int width) {
        serilis$wrapWidth = width;
    }

    @Unique
    private long serilis$pack(int x, int z) {
        return ChunkPos.pack(serilis$wrapWidth == 0 ? x : WorldWrap.wrapChunk(x, serilis$wrapWidth), z);
    }

    @Redirect(method = "checkNeighborsAfterUpdate", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ChunkPos;pack(II)J"))
    private long serilis$wrapNeighbor(int x, int z) {
        return serilis$pack(x, z);
    }

    @Redirect(method = "getComputedLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ChunkPos;pack(II)J"))
    private long serilis$wrapComputedNeighbor(int x, int z) {
        return serilis$pack(x, z);
    }
}
