package net.github.claraworlddom.serilis;

import net.github.claraworlddom.serilis.common.ModSounds;
import net.github.claraworlddom.serilis.common.effects.SerilisEffects;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.test.SerilisGameTests;
import net.github.claraworlddom.serilis.common.SerilisCreativeTabs;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.fluids.SerilisFluids;
import net.github.claraworlddom.serilis.common.items.SerilisItems;
import net.github.claraworlddom.serilis.common.world.SLWorldGen;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.fml.common.Mod;

@Mod(Serilis.MODID)
public class Serilis
{
    public static final String MODID = "serilis";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Serilis(IEventBus bus, ModContainer container) {
        SerilisFluids.register(bus);
        SerilisBlocks.BLOCKS.register(bus);
        SerilisItems.ITEMS.register(bus);

        bus.addListener(this::addCreative);
        bus.addListener((net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent e) ->
                e.register(net.github.claraworlddom.serilis.common.organisms.world.ObservationStations.TICKETS));

        SerilisCreativeTabs.CREATIVE_TABS.register(bus);

        SLWorldGen.CHUNK_GENERATOR.register(bus);

        ModSounds.register(bus);
        SerilisEffects.MOB_EFFECTS.register(bus);
        SerilisGameTests.register(bus);
        net.github.claraworlddom.serilis.common.test.TemperatureGameTests.register(bus);
        net.github.claraworlddom.serilis.common.test.BenthicGameTests.register(bus);
        net.github.claraworlddom.serilis.common.test.WeatherGameTests.register(bus);
        net.github.claraworlddom.serilis.common.test.LookAtGameTests.register(bus);

        container.registerConfig(ModConfig.Type.CLIENT, SerilisClientConfig.SPEC);
        container.registerConfig(ModConfig.Type.SYNCED, SerilisConfig.SPEC);
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(SerilisItems.PEBBLE);
            event.accept(SerilisItems.LIMESTONE_FLINT_ROCK);
        }

        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(SerilisItems.FLINT_FLAKE);
            event.accept(SerilisItems.FLINT_CORE);
        }
    }
}
