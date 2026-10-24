package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.ServerWrap;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chunk generation around a chunk next to the seam of a wrapping level: the chunks it may read are measured across
 * the seam (see {@link ServerWrap#chessboardDistance}), so a chunk generated in canonical coordinates still finds the
 * neighbours its generation task keeps on the other side of the seam.
 */
@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionWrapMixin {
    @Shadow
    @Final
    @Mutable
    private StaticCache2D<@Nullable ChunkAccess> cache;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void serilis$neighboursAcrossSeam(ServerLevel level, StaticCache2D<GenerationChunkHolder> holders, ChunkStep step, ChunkAccess center,
                                              CallbackInfo ci) {
        if (ServerWrap.chunkPeriods().length == 0) return;
        ChunkPos centre = center.getPos();
        this.cache = holders.map((holder, x, z) -> {
            int distance = ServerWrap.chessboardDistance(centre.x(), centre.z(), x, z);
            ChunkStatus maxAllowed = distance >= step.directDependencies().size() ? null : step.directDependencies().get(distance);
            return maxAllowed == null ? null : holder.getChunkIfPresentUnchecked(maxAllowed);
        });
    }

    @Redirect(method = {"getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", "hasChunk"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ChunkPos;getChessboardDistance(II)I"))
    private int serilis$distanceAcrossSeam(ChunkPos centre, int x, int z) {
        return ServerWrap.chessboardDistance(centre.x(), centre.z(), x, z);
    }
}
