package net.github.claraworlddom.serilis.mixin.temperature;

import net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** On Serilis worlds ice and snow follow the temperature model, not the biome's temperature (see {@link TemperatureEffects}). */
@Mixin(ServerLevel.class)
public abstract class PrecipitationMixin {
    @Inject(method = "tickPrecipitation", at = @At("HEAD"), cancellable = true)
    private void serilis$temperature(BlockPos pos, CallbackInfo ci) {
        ServerLevel level = (ServerLevel) (Object) this;
        if (TemperatureEffects.precipitationTick(level, pos, level.getRandom())) ci.cancel();
    }
}
