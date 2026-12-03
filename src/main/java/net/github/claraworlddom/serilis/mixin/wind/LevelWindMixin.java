package net.github.claraworlddom.serilis.mixin.wind;

import net.github.claraworlddom.serilis.common.world.wind.WindExposure;
import net.github.claraworlddom.serilis.common.world.wind.WindShelterCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Each level keeps its wind exposure cache; block changes that alter shelter invalidate it nearby (both sides). */
@Mixin(Level.class)
public abstract class LevelWindMixin implements WindExposure.Holder {
    @Unique
    private volatile WindShelterCache serilis$windShelter;

    @Override
    public WindShelterCache serilis$windShelter() {
        WindShelterCache cache = serilis$windShelter;
        // a race makes two caches and drops one: harmless
        if (cache == null) serilis$windShelter = cache = WindExposure.newCache((Level) (Object) this);
        return cache;
    }

    @Inject(method = "markAndNotifyBlock", at = @At("HEAD"))
    private void serilis$windBlockChanged(BlockPos pos, LevelChunk chunk, BlockState oldState, BlockState newState,
                                          int updateFlags, int updateLimit, CallbackInfo ci) {
        WindShelterCache cache = serilis$windShelter;
        if (cache != null && oldState != newState && WindExposure.matters(oldState, newState)) {
            cache.changed(pos.getX(), pos.getZ(), ((Level) (Object) this).getGameTime());
        }
    }
}
