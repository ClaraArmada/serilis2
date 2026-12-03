package net.github.claraworlddom.serilis.common.effects;

import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SerilisEffects {
    public static final DeferredRegister<MobEffect> MOB_EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Serilis.MODID);

    /**
     * Standing in the wind: given to players the wind reaches (free wind × exposure, see {@code WindHandler}); the
     * amplifier is the wind strength (0 breeze, 1 strong wind, 2 gale). The push itself is applied client-side,
     * sheltered per block the same way.
     */
    public static final DeferredHolder<MobEffect, MobEffect> WIND = MOB_EFFECTS.register("wind", () -> new WindEffect());

    private SerilisEffects() {
    }

    private static final class WindEffect extends MobEffect {
        WindEffect() {
            super(MobEffectCategory.NEUTRAL, 0xC8DCE6);
        }
    }
}
