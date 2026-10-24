package net.github.claraworlddom.serilis.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounds the chunk saves in flight. Each save copies the chunk on the main thread and encodes and writes it in the
 * background; a full save (quitting, {@code save-all flush}) starts every loaded chunk's save at once, so thousands
 * of tall-world copies (~190 sections each) piled up faster than they were written and ran the server out of memory.
 * Past {@link #MAX_ACTIVE_WRITES} the next save waits, running main-thread tasks meanwhile, until writes drain.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    private static final int MAX_ACTIVE_WRITES = 384;

    @Shadow
    @Final
    private AtomicInteger activeChunkWrites;

    @Shadow
    @Final
    private BlockableEventLoop<Runnable> mainThreadExecutor;

    @Inject(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At("HEAD"))
    private void serilis$boundActiveWrites(ChunkAccess chunk, CallbackInfoReturnable<Boolean> cir) {
        if (activeChunkWrites.get() >= MAX_ACTIVE_WRITES && mainThreadExecutor.isSameThread()) {
            mainThreadExecutor.managedBlock(() -> activeChunkWrites.get() < MAX_ACTIVE_WRITES / 2);
        }
    }
}
