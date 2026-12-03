package net.github.claraworlddom.serilis.client.sky;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.SkyParamsPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/** Wires the real sky into the client: its parameters, pipelines and a debug line. */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class SkyClientEvents {
    private SkyClientEvents() {
    }

    @SubscribeEvent
    public static void registerPipelines(RegisterRenderPipelinesEvent event) {
        CelestialRenderer.register(event);
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(SkyParamsPayload.TYPE, (payload, context) -> ClientSky.receive(payload));
    }

    @SubscribeEvent
    public static void registerDebugEntry(RegisterDebugEntriesEvent event) {
        event.register(Identifier.fromNamespaceAndPath(Serilis.MODID, "sky"), (displayer, level, clientChunk, serverChunk) -> displayer.addLine(ClientSky.debugLine()));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientSky.clear();
    }
}
