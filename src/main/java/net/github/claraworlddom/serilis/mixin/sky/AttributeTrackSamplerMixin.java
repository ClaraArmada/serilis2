package net.github.claraworlddom.serilis.mixin.sky;

import net.github.claraworlddom.serilis.common.sky.SkyClock;
import net.minecraft.world.clock.ClockInstance;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.timeline.AttributeTrackSampler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Time-based environment attributes (sky colour, light, stars, the sunrise glow...) read the client's clock as the
 * real sun's local time where the camera is ({@link SkyClock}); every other reader of any clock is untouched.
 */
@Mixin(AttributeTrackSampler.class)
public abstract class AttributeTrackSamplerMixin {
    @Shadow
    @Final
    private ClockManager clockManager;

    @Redirect(method = "applyTimeBased", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/clock/ClockInstance;totalTicks()J"))
    private long serilis$localTime(ClockInstance clock) {
        return SkyClock.reading(clockManager, clock.totalTicks());
    }
}
