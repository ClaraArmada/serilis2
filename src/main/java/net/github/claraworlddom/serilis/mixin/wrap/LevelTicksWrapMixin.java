package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.github.claraworlddom.serilis.common.world.wrap.WrapTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Block and fluid ticks scheduled past the seam of a wrapping level go to the canonical position (see {@link WorldWrap}). */
@Mixin(LevelTicks.class)
public abstract class LevelTicksWrapMixin<T> implements WrapTracker {
    @Unique
    private int serilis$wrapWidth;

    @Override
    public void serilis$setWrapWidth(int width) {
        serilis$wrapWidth = width;
    }

    @ModifyVariable(method = "schedule", at = @At("HEAD"), argsOnly = true)
    private ScheduledTick<T> serilis$wrapSchedule(ScheduledTick<T> tick) {
        if (serilis$wrapWidth == 0) return tick;
        BlockPos pos = WorldWrap.wrap(tick.pos(), serilis$wrapWidth);
        return pos == tick.pos() ? tick : new ScheduledTick<>(tick.type(), pos, tick.triggerTick(), tick.priority(), tick.subTickOrder());
    }

    @ModifyVariable(method = "hasScheduledTick", at = @At("HEAD"), argsOnly = true)
    private BlockPos serilis$wrapHasScheduledTick(BlockPos pos) {
        return serilis$wrapWidth == 0 ? pos : WorldWrap.wrap(pos, serilis$wrapWidth);
    }

    @ModifyVariable(method = "willTickThisTick", at = @At("HEAD"), argsOnly = true)
    private BlockPos serilis$wrapWillTickThisTick(BlockPos pos) {
        return serilis$wrapWidth == 0 ? pos : WorldWrap.wrap(pos, serilis$wrapWidth);
    }
}
