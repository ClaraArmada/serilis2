package net.github.claraworlddom.serilis.client.map;

import com.mojang.blaze3d.platform.InputConstants;
import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/** The debug map's key (M by default, in the Debug category). */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class DebugMapKeys {
    public static final KeyMapping OPEN = new KeyMapping("key.serilis.debug_map", InputConstants.KEY_M, KeyMapping.Category.DEBUG);

    private DebugMapKeys() {
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        while (OPEN.consumeClick()) {
            if (Minecraft.getInstance().gui.screen() == null) DebugMapScreen.open();
        }
    }
}
