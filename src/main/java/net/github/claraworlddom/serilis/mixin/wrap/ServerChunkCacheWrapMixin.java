package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Chunk lookups past the seam of a wrapping level return the canonical chunk (see {@link WorldWrap}): collisions and
 * block access next to the seam see the chunks on the other side. Blocks inside a chunk are addressed by their
 * position within it, so a chunk answers for any copy of its positions. (Lighting keeps vanilla's view, an unloaded
 * neighbour: its storage is keyed by position, and light does not yet spread across the seam.)
 */
@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheWrapMixin {
    @Shadow
    @Final
    public ServerLevel level;

    @Unique
    private int serilis$wrapX(int chunkX) {
        int width = WorldWrap.width(level);
        return width == 0 ? chunkX : WorldWrap.wrapChunk(chunkX, width);
    }

    @ModifyVariable(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int serilis$wrapGetChunk(int chunkX) {
        return serilis$wrapX(chunkX);
    }

    @ModifyVariable(method = "getChunkNow", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int serilis$wrapGetChunkNow(int chunkX) {
        return serilis$wrapX(chunkX);
    }

    @ModifyVariable(method = "hasChunk", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int serilis$wrapHasChunk(int chunkX) {
        return serilis$wrapX(chunkX);
    }
}
