package net.github.claraworlddom.serilis.mixin;

import net.github.claraworlddom.serilis.common.world.RandomTickSections;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips the per-section random tick walk for chunks with nothing to random-tick (see {@link RandomTickSections}).
 * Precipitation, which comes first, still runs.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    @Inject(method = "tickChunk", cancellable = true,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", shift = At.Shift.AFTER))
    private void serilis$skipInertChunks(LevelChunk chunk, int tickSpeed, CallbackInfo ci) {
        if (chunk instanceof RandomTickSections sections && !sections.serilis$anyRandomTicking(((ServerLevel) (Object) this).getGameTime())) {
            Profiler.get().pop(); // the "tickBlocks" section the method would have closed
            ci.cancel();
        }
    }
}
