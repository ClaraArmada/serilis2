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
        // (protocol 12, 3 December 2026: the organisms' look byte, kinds of life; protocol 13: the weather snapshot;
        // protocol 14: the species divergence view; protocol 15: the look-at panel)
        event.registrar("15").optional()
                .playToClient(WindPayload.TYPE, WindPayload.STREAM_CODEC)
                .playToClient(WorldWrapPayload.TYPE, WorldWrapPayload.STREAM_CODEC)
                .playToClient(GeoProbePayload.TYPE, GeoProbePayload.STREAM_CODEC)
                .playToClient(CubeSectionPayload.TYPE, CubeSectionPayload.STREAM_CODEC)
                .playToClient(TerrainParamsPayload.TYPE, TerrainParamsPayload.STREAM_CODEC)
                .playToClient(SkyParamsPayload.TYPE, SkyParamsPayload.STREAM_CODEC)
                .playToClient(OrganismsPayload.TYPE, OrganismsPayload.STREAM_CODEC)
                .playToClient(OrganismInspectPayload.TYPE, OrganismInspectPayload.STREAM_CODEC)
                .playToServer(OrganismInspectPayload.Request.TYPE, OrganismInspectPayload.Request.STREAM_CODEC, OrganismInspectPayload.Request::handle)
                // (protocol 11, 3 December 2026) the debug map's organism overlay and the inspector's species highlight
                .playToClient(CoveragePayload.TYPE, CoveragePayload.STREAM_CODEC)
                .playToServer(CoveragePayload.Request.TYPE, CoveragePayload.Request.STREAM_CODEC, CoveragePayload.Request::handle)
                .playToClient(SpeciesMembersPayload.TYPE, SpeciesMembersPayload.STREAM_CODEC)
                .playToServer(SpeciesMembersPayload.Request.TYPE, SpeciesMembersPayload.Request.STREAM_CODEC, SpeciesMembersPayload.Request::handle)
                .playToServer(DebugTeleportPayload.TYPE, DebugTeleportPayload.STREAM_CODEC, DebugTeleportPayload::handle)
                // (protocol 13, 3 December 2026) the planetary weather round a player, and the whole planet for the debug map
                .playToClient(WeatherPayload.TYPE, WeatherPayload.STREAM_CODEC)
                .playToClient(WeatherPayload.Map.TYPE, WeatherPayload.Map.STREAM_CODEC)
                .playToServer(WeatherPayload.MapRequest.TYPE, WeatherPayload.MapRequest.STREAM_CODEC, WeatherPayload.MapRequest::handle)
                // (protocol 14, 3 December 2026) the species divergence view
                .playToClient(DivergencePayload.TYPE, DivergencePayload.STREAM_CODEC)
                .playToServer(DivergencePayload.Request.TYPE, DivergencePayload.Request.STREAM_CODEC, DivergencePayload.Request::handle)
                // (protocol 15, 4 December 2026) the look-at panel's server-side values
                .playToClient(LookAtPayload.TYPE, LookAtPayload.STREAM_CODEC)
                .playToServer(LookAtPayload.Request.TYPE, LookAtPayload.Request.STREAM_CODEC, LookAtPayload.Request::handle);
    }
}
