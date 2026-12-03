package net.github.claraworlddom.serilis.mixin.temperature;

import net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lava heats and boils off the water beside it, dries mud and melts ice and snow (see {@link TemperatureEffects#heatTick}),
 * and hisses, bubbles and steams against water ({@code HotWaterFx}).
 */
@Mixin(LavaFluid.class)
public abstract class LavaFluidMixin {
    @Inject(method = "randomTick", at = @At("HEAD"))
    private void serilis$heat(ServerLevel level, BlockPos pos, FluidState state, RandomSource random, CallbackInfo ci) {
        TemperatureEffects.heatTick(level, pos, random);
    }

    @Inject(method = "animateTick", at = @At("HEAD"))
    private void serilis$water(Level level, BlockPos pos, FluidState state, RandomSource random, CallbackInfo ci) {
        net.github.claraworlddom.serilis.common.world.HotWaterFx.animate(level, pos, random, TemperatureEffects.LAVA_C, true);
    }
}
