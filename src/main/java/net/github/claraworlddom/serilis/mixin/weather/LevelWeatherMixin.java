package net.github.claraworlddom.serilis.mixin.weather;

import net.github.claraworlddom.serilis.common.world.weather.WeatherHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Local weather where the planetary weather governs ({@link WeatherHooks}): whether and what falls at a position
 * ({@code isRainingAt} goes through this: farmland, fire, entities getting wet, fishing, dripping leaves...), and on
 * the client the rain and thunder strength where the camera is.
 */
@Mixin(Level.class)
public abstract class LevelWeatherMixin {
    @Inject(method = "precipitationAt", at = @At("HEAD"), cancellable = true)
    private void serilis$localPrecipitation(BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> cir) {
        Biome.Precipitation p = WeatherHooks.precipitationAt((Level) (Object) this, pos);
        if (p != null) cir.setReturnValue(p);
    }

    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void serilis$localRain(float partialTicks, CallbackInfoReturnable<Float> cir) {
        float v = WeatherHooks.rainLevel((Level) (Object) this, partialTicks);
        if (v >= 0) cir.setReturnValue(v);
    }

    @Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
    private void serilis$localThunder(float partialTicks, CallbackInfoReturnable<Float> cir) {
        float v = WeatherHooks.thunderLevel((Level) (Object) this, partialTicks);
        if (v >= 0) cir.setReturnValue(v);
    }
}
