package net.github.claraworlddom.serilis.common.fluids;

import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Serilis's item data components. */
public final class SerilisDataComponents {
    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Serilis.MODID);

    /** The composition and heat of the molten rock a container holds. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<MoltenContents>> MOLTEN_ROCK =
            COMPONENTS.registerComponentType("molten_rock", b -> b.persistent(MoltenContents.CODEC).networkSynchronized(MoltenContents.STREAM_CODEC));

    private SerilisDataComponents() {
    }

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
    }
}
