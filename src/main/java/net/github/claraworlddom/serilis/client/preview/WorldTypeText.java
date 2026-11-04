package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Text that belongs to the terran world type: a description on the world type button, and geological progress
 * messages while a terran world loads. Also hides vanilla's development-only "TW" (test world) title screen button
 * unless the client config asks for it.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class WorldTypeText {
    private static final Tooltip TERRAN_INFO = Tooltip.create(Component.translatable("generator.serilis.terran.info"));
    private static final Tooltip TERRAN_DEEP_INFO = Tooltip.create(Component.translatable("generator.serilis.terran_deep.info"));
    private static final int LOADING_MESSAGES = 32;
    /** How long each loading message stays up, in milliseconds. */
    private static final long MESSAGE_TIME = 2200;
    /** World type buttons currently showing the terran description. */
    private static final Set<AbstractWidget> DESCRIBED = Collections.newSetFromMap(new WeakHashMap<>());

    private WorldTypeText() {
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof TitleScreen) || SerilisClientConfig.SHOW_TEST_WORLD_BUTTON.getAsBoolean()) return;
        List<GuiEventListener> testWorld = new ArrayList<>();
        for (GuiEventListener listener : event.getListenersList()) {
            if (listener instanceof AbstractWidget widget && widget.getMessage().getString().equals("TW")) testWorld.add(listener);
        }
        testWorld.forEach(event::removeListener);
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Pre event) {
        if (!(event.getScreen() instanceof CreateWorldScreen screen)) return;
        // the world tab's widgets come and go with the tab, so look for the type button each frame (a handful of widgets)
        for (GuiEventListener listener : screen.children()) {
            if (listener instanceof CycleButton<?> button && button.getValue() instanceof WorldCreationUiState.WorldTypeEntry type) {
                boolean deep = type.preset() != null && type.preset().is(PresetEditors.TERRAN_DEEP);
                boolean terran = deep || type.preset() != null && type.preset().is(PresetEditors.TERRAN);
                if (terran) {
                    // every frame: vanilla clears it whenever any setting changes
                    button.setTooltip(deep ? TERRAN_DEEP_INFO : TERRAN_INFO);
                    DESCRIBED.add(button);
                } else if (DESCRIBED.remove(button)) {
                    button.setTooltip(null); // vanilla sets its own (amplified) when the type changes
                }
            }
        }
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof LevelLoadingScreen screen) || !loadingTerran()) return;
        long step = Util.getMillis() / MESSAGE_TIME;
        Component message = Component.translatable("serilis.loading." + Math.floorMod(step * 5, LOADING_MESSAGES));
        int y = screen.height - 34;
        event.getGuiGraphics().centeredText(Minecraft.getInstance().font, Component.translatable("serilis.loading.title"), screen.width / 2, y, 0xFFE0D8C8);
        event.getGuiGraphics().centeredText(Minecraft.getInstance().font, message, screen.width / 2, y + 12, 0xFFA0A0A0);
    }

    /** Whether the world being loaded in this client is a terran world. */
    private static boolean loadingTerran() {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return false;
        ServerLevel overworld = server.overworld();
        return overworld != null && overworld.getChunkSource().getGenerator() instanceof SLChunkGenerator;
    }
}
