package net.github.claraworlddom.serilis.common.network;

import net.github.claraworlddom.serilis.Serilis;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = Serilis.MODID)
public final class SerilisNetwork {
    private SerilisNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        // optional: clients without the mod can still join; client handlers are registered in client code
        event.registrar("2").optional()
                .playToClient(WindPayload.TYPE, WindPayload.STREAM_CODEC)
                .playToClient(WorldWrapPayload.TYPE, WorldWrapPayload.STREAM_CODEC)
                .playToClient(GeoProbePayload.TYPE, GeoProbePayload.STREAM_CODEC)
                .playToClient(CubeSectionPayload.TYPE, CubeSectionPayload.STREAM_CODEC)
                .playToClient(TerrainParamsPayload.TYPE, TerrainParamsPayload.STREAM_CODEC);
    }
}
