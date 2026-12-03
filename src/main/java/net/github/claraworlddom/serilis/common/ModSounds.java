package net.github.claraworlddom.serilis.common;

import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, Serilis.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKS_HITTING = SOUND_EVENTS.register(
            "rocks_hitting",
            () -> SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(Serilis.MODID, "rocks_hitting"))
    );

    /** The organisms' own sounds (organism.&lt;name&gt;; see client/organisms/OrganismSoundRules.Kind), synthesised by assetgen/SoundGen. */
    public static final String[] ORGANISM_SOUND_NAMES = {"cilia", "stroke", "stroke_soft", "click", "ripple", "scrape", "squelch", "gulp", "bubble", "plop"};
    public static final java.util.Map<String, DeferredHolder<SoundEvent, SoundEvent>> ORGANISM = new java.util.LinkedHashMap<>();

    static {
        for (String name : ORGANISM_SOUND_NAMES) {
            ORGANISM.put(name, SOUND_EVENTS.register("organism." + name,
                    () -> SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(Serilis.MODID, "organism." + name))));
        }
    }

    /**
     * Molten rock and hot blocks meeting water (lava.&lt;name&gt;; see MeltWaterEffects and HotWaterFx), synthesised by
     * assetgen/SoundGen: hiss (steam venting), boil (rolling boiling), quench (glass crackling as it chills), pop (a
     * steam burst).
     */
    public static final String[] LAVA_SOUND_NAMES = {"hiss", "boil", "quench", "pop"};
    public static final java.util.Map<String, DeferredHolder<SoundEvent, SoundEvent>> LAVA = new java.util.LinkedHashMap<>();

    static {
        for (String name : LAVA_SOUND_NAMES) {
            LAVA.put(name, SOUND_EVENTS.register("lava." + name,
                    () -> SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(Serilis.MODID, "lava." + name))));
        }
    }

    public static void register(IEventBus eventBus) {
        SOUND_EVENTS.register(eventBus);
    }
}
