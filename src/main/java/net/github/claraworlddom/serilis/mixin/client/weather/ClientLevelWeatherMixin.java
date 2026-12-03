package net.github.claraworlddom.serilis.mixin.client.weather;

import net.github.claraworlddom.serilis.common.world.weather.WeatherHooks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The client's rain and snow per column (the weather renderer, splashes and rain sounds ask this) from the planetary
 * weather where the server sends it, not from the biome.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelWeatherMixin {
    @Inject(method = "getPrecipitationAt", at = @At("HEAD"), cancellable = true)
    private void serilis$localPrecipitation(BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> cir) {
        Biome.Precipitation p = WeatherHooks.precipitationAt((ClientLevel) (Object) this, pos);
        if (p != null) cir.setReturnValue(p);
    }
}
