package net.github.claraworlddom.serilis.mixin.client.wind;

import net.github.claraworlddom.serilis.client.wind.ParticleWind;
import net.github.claraworlddom.serilis.client.wind.WindDrifting;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Before each particle ticks, the wind moves it (all particles, whatever their own tick does). */
@Mixin(ParticleGroup.class)
public abstract class ParticleGroupWindMixin {
    @Inject(method = "tickParticle", at = @At("HEAD"))
    private void serilis$windDrift(Particle particle, CallbackInfo ci) {
        ParticleWind wind = ParticleWind.current();
        if (wind != null) ((WindDrifting) particle).serilis$drift(wind);
    }
}
