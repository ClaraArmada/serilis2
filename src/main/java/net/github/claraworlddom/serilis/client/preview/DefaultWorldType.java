package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Makes Terran the selected world type when the create world screen opens (instead of vanilla's Default). */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class DefaultWorldType {
    // each screen is switched once, so coming back from a sub-screen or resizing keeps the player's choice
    private static final Set<Screen> HANDLED = Collections.newSetFromMap(new WeakHashMap<>());

    private DefaultWorldType() {
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof CreateWorldScreen screen) || !HANDLED.add(screen)) return;
        WorldCreationUiState state = screen.getUiState();
        var preset = state.getWorldType().preset();
        // only replace the vanilla default; a re-created or test world keeps its own preset
        if (preset == null || preset.unwrapKey().filter(WorldPresets.NORMAL::equals).isEmpty()) return;
        state.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).get(PresetEditors.TERRAN)
                .ifPresent(terran -> state.setWorldType(new WorldCreationUiState.WorldTypeEntry(terran)));
    }
}
