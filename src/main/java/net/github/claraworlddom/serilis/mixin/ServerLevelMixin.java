package net.github.claraworlddom.serilis.mixin;

import net.github.claraworlddom.serilis.common.world.RandomTickSections;
import net.github.claraworlddom.serilis.common.world.cubic.SectionSimulation;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.github.claraworlddom.serilis.common.world.cubic.VerticalTicks;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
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
    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;isRandomlyTicking()Z"))
    private boolean serilis$activeCube(LevelChunkSection section, Operation<Boolean> original,
            @Local(argsOnly = true) LevelChunk chunk, @Local(name = "sectionIndex") int index) {
        return original.call(section) && SectionSimulation.active((ServerLevel) (Object) this,
                chunk.getPos().x(), chunk.getSectionYFromSectionIndex(index), chunk.getPos().z());
    }

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void serilis$verticalEntities(Entity entity, CallbackInfo ci) {
        if (entity instanceof Player || entity.getSelfAndPassengers().anyMatch(e -> e instanceof Player)) return;
        if (!SectionSimulation.active((ServerLevel) (Object) this, entity.blockPosition())) ci.cancel();
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void serilis$verticalSchedulers(CallbackInfo ci) {
        ServerLevel level = (ServerLevel) (Object) this;
        ((VerticalTicks) level.getBlockTicks()).serilis$setActivity(pos -> SectionSimulation.active(level, pos), level::getGameTime);
        ((VerticalTicks) level.getFluidTicks()).serilis$setActivity(pos -> SectionSimulation.active(level, pos), level::getGameTime);
    }

    @Inject(method = "tickChunk", cancellable = true,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", shift = At.Shift.AFTER))
    private void serilis$skipInertChunks(LevelChunk chunk, int tickSpeed, CallbackInfo ci) {
        if (chunk instanceof RandomTickSections sections && !sections.serilis$anyRandomTicking(((ServerLevel) (Object) this).getGameTime())) {
            Profiler.get().pop(); // the "tickBlocks" section the method would have closed
            ci.cancel();
        }
    }
}
