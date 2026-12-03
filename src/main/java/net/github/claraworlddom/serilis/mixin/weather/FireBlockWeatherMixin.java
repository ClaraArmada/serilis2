package net.github.claraworlddom.serilis.mixin.weather;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.github.claraworlddom.serilis.common.world.weather.WeatherHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fire asks "is it raining anywhere" before "is it raining next to me"; under the planetary weather only the second
 * question means anything, so the first is always yes there and the local answer (rain round the fire) decides
 * whether rain puts it out or stops it spreading.
 */
@Mixin(FireBlock.class)
public abstract class FireBlockWeatherMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
    private boolean serilis$localRain(ServerLevel level, Operation<Boolean> original) {
        return WeatherHooks.governs(level) || original.call(level);
    }
}
