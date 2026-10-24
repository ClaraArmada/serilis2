package net.github.claraworlddom.serilis.mixin.wrap;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.github.claraworlddom.serilis.common.world.wrap.WrapFrame;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Chunk tracking on a wrapping level (see {@link WorldWrap}). A player's view is centred in their client frame, so it
 * moves on smoothly over the seam (the canonical position jumps there) and covers chunk positions past it, which stand
 * for the canonical chunks across it. Everything that asks "does this player see chunk x" compares the copy of x
 * nearest to the view; chunks are looked up, marked pending and forgotten by their canonical position.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapWrapMixin {
    @Shadow
    @Final
    private ServerLevel level;

    @Unique
    private int serilis$width() {
        return WorldWrap.width(level);
    }

    @ModifyExpressionValue(method = "updateChunkTracking", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;chunkPosition()Lnet/minecraft/world/level/ChunkPos;"))
    private ChunkPos serilis$viewInClientFrame(ChunkPos pos, @Local(argsOnly = true) ServerPlayer player) {
        int width = serilis$width();
        if (width == 0) return pos;
        return new ChunkPos(pos.x() + ((WrapFrame) player).serilis$frame() * (width >> 4), pos.z());
    }

    @ModifyVariable(method = "markChunkPendingToSend(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/ChunkPos;)V",
            at = @At("HEAD"), argsOnly = true)
    private ChunkPos serilis$sendCanonical(ChunkPos pos) {
        int width = serilis$width();
        return width == 0 ? pos : new ChunkPos(WorldWrap.wrapChunk(pos.x(), width), pos.z());
    }

    @ModifyVariable(method = "dropChunk", at = @At("HEAD"), argsOnly = true)
    private static ChunkPos serilis$dropCanonical(ChunkPos pos, ServerPlayer player) {
        int width = WorldWrap.width(player.level());
        return width == 0 ? pos : new ChunkPos(WorldWrap.wrapChunk(pos.x(), width), pos.z());
    }

    @Redirect(method = "isChunkTracked", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ChunkTrackingView;contains(II)Z"))
    private boolean serilis$trackedNearestCopy(ChunkTrackingView view, int chunkX, int chunkZ) {
        return view.contains(serilis$nearView(view, chunkX), chunkZ);
    }

    @ModifyArg(method = "isChunkTracked", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ChunkPos;pack(II)J"), index = 0)
    private int serilis$pendingCanonical(int chunkX) {
        int width = serilis$width();
        return width == 0 ? chunkX : WorldWrap.wrapChunk(chunkX, width);
    }

    @Redirect(method = "onChunkReadyToSend", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkTrackingView;contains(Lnet/minecraft/world/level/ChunkPos;)Z"))
    private boolean serilis$readyNearestCopy(ChunkTrackingView view, ChunkPos pos) {
        return view.contains(serilis$nearView(view, pos.x()), pos.z());
    }

    /** The copy of chunk x nearest to a view's centre. */
    @Unique
    private int serilis$nearView(ChunkTrackingView view, int chunkX) {
        int width = serilis$width();
        if (width == 0 || !(view instanceof ChunkTrackingView.Positioned positioned)) return chunkX;
        return WorldWrap.nearestChunk(chunkX, positioned.center().x(), width);
    }

    // chunk holders exist only at canonical positions (tickets are periodic); neighbour lookups past the seam (chunk
    // generation, ticking status) find the canonical neighbour

    @Unique
    private long serilis$canonicalKey(long key) {
        int width = serilis$width();
        if (width == 0) return key;
        int x = ChunkPos.getX(key), wrapped = WorldWrap.wrapChunk(x, width);
        return wrapped == x ? key : ChunkPos.pack(wrapped, ChunkPos.getZ(key));
    }

    @ModifyVariable(method = "getUpdatingChunkIfPresent", at = @At("HEAD"), argsOnly = true)
    private long serilis$updatingCanonical(long key) {
        return serilis$canonicalKey(key);
    }

    @ModifyVariable(method = "getVisibleChunkIfPresent", at = @At("HEAD"), argsOnly = true)
    private long serilis$visibleCanonical(long key) {
        return serilis$canonicalKey(key);
    }

    @ModifyVariable(method = "acquireGeneration", at = @At("HEAD"), argsOnly = true)
    private long serilis$generationCanonical(long key) {
        return serilis$canonicalKey(key);
    }

    // tickets and the player map use the canonical section, even while a player is briefly past the seam
    @ModifyExpressionValue(method = {"updatePlayerStatus", "updatePlayerPos", "move"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/SectionPos;of(Lnet/minecraft/world/level/entity/EntityAccess;)Lnet/minecraft/core/SectionPos;"))
    private SectionPos serilis$canonicalSection(SectionPos pos) {
        int width = serilis$width();
        if (width == 0) return pos;
        int x = WorldWrap.wrapChunk(pos.x(), width);
        return x == pos.x() ? pos : SectionPos.of(x, pos.y(), pos.z());
    }
}
