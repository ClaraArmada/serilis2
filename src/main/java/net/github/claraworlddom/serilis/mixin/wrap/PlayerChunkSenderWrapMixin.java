package net.github.claraworlddom.serilis.mixin.wrap;

import com.google.common.collect.Comparators;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Chunks are sent nearest first; on a wrapping level "nearest" is measured across the seam (see {@link WorldWrap}),
 * so the chunks just over it arrive with their neighbours instead of last.
 */
@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderWrapMixin {
    @Shadow
    @Final
    private LongSet pendingChunks;

    @Shadow
    @Final
    private boolean memoryConnection;

    @Shadow
    private float batchQuota;

    @Inject(method = "collectChunksToSend", at = @At("HEAD"), cancellable = true)
    private void serilis$collectAcrossSeam(ChunkMap chunkMap, ChunkPos playerPos, CallbackInfoReturnable<List<LevelChunk>> cir) {
        int width = WorldWrap.width(((ChunkMapAccessor) chunkMap).serilis$level());
        if (width == 0) return;
        int period = width >> 4;
        Comparator<Long> byDistance = Comparator.comparingLong(key -> {
            int dx = Math.floorMod(ChunkPos.getX(key) - playerPos.x() + period / 2, period) - period / 2;
            int dz = ChunkPos.getZ(key) - playerPos.z();
            return (long) dx * dx + (long) dz * dz;
        });
        int maxBatchSize = Mth.floor(this.batchQuota);
        List<Long> keys = !this.memoryConnection && this.pendingChunks.size() > maxBatchSize
                ? this.pendingChunks.stream().collect(Comparators.least(maxBatchSize, byDistance))
                : this.pendingChunks.stream().sorted(byDistance).toList();
        List<LevelChunk> chunks = keys.stream().map(chunkMap::getChunkToSend).filter(Objects::nonNull).toList();
        for (LevelChunk chunk : chunks) this.pendingChunks.remove(chunk.getPos().pack());
        cir.setReturnValue(chunks);
    }
}
