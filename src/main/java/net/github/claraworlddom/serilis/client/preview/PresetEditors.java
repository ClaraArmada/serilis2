package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterPresetEditorsEvent;

/** Enables the world creation screen's "Customize" button for the terran preset, opening the map preview. */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class PresetEditors {
    public static final ResourceKey<WorldPreset> TERRAN = ResourceKey.create(Registries.WORLD_PRESET, Identifier.fromNamespaceAndPath(Serilis.MODID, "terran"));
    public static final ResourceKey<WorldPreset> TERRAN_DEEP = ResourceKey.create(Registries.WORLD_PRESET, Identifier.fromNamespaceAndPath(Serilis.MODID, "terran_deep"));

    private PresetEditors() {
    }

    @SubscribeEvent
    public static void register(RegisterPresetEditorsEvent event) {
        event.register(TERRAN, TerrainPreviewScreen::new);
        event.register(TERRAN_DEEP, TerrainPreviewScreen::new);
    }
}
