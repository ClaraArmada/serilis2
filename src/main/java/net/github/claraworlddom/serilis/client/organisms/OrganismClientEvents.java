package net.github.claraworlddom.serilis.client.organisms;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.OrganismsPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/**
 * Wires organism snapshots, their render pipeline, a debug line and the lineage-colour key (N by default, in the Debug
 * category) into the client.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class OrganismClientEvents {
    public static final net.minecraft.client.KeyMapping LINEAGE_COLOURS = new net.minecraft.client.KeyMapping("key.serilis.organism_lineage_colours",
            com.mojang.blaze3d.platform.InputConstants.KEY_N, net.minecraft.client.KeyMapping.Category.DEBUG);

    private OrganismClientEvents() {
    }

    @SubscribeEvent
    public static void registerPipelines(RegisterRenderPipelinesEvent event) {
        OrganismRenderer.register(event);
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(OrganismsPayload.TYPE, (payload, context) -> ClientOrganisms.receive(payload));
        event.register(net.github.claraworlddom.serilis.common.network.OrganismInspectPayload.TYPE, (payload, context) -> OrganismInspector.receive(payload));
    }

    @SubscribeEvent
    public static void registerDebugEntry(RegisterDebugEntriesEvent event) {
        event.register(Identifier.fromNamespaceAndPath(Serilis.MODID, "organisms"),
                (displayer, level, clientChunk, serverChunk) -> displayer.addLine(OrganismRenderer.debugLine()));
        event.register(Identifier.fromNamespaceAndPath(Serilis.MODID, "organism_sounds"),
                (displayer, level, clientChunk, serverChunk) -> displayer.addLine(OrganismSounds.debugLine()));
    }

    @SubscribeEvent
    public static void registerKeys(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent event) {
        event.register(LINEAGE_COLOURS);
    }

    @SubscribeEvent
    public static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        while (LINEAGE_COLOURS.consumeClick()) {
            boolean on = OrganismRenderer.toggleLineageView();
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player != null) player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable(
                    on ? "message.serilis.organism_colours.lineage" : "message.serilis.organism_colours.natural"));
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientOrganisms.clear();
    }
}
