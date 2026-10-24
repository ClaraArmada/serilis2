package net.github.claraworlddom.serilis.client.lod;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.TerrainParamsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.RegisterDebugEntriesEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** Wires distant terrain into the game: drawing after the sky, chunks arriving, fog, the server's terrain settings. */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class LodEvents {
    private LodEvents() {
    }

    @SubscribeEvent
    public static void registerPipelines(RegisterRenderPipelinesEvent event) {
        LodPipelines.register(event);
    }

    /** A line on the debug screen (F3) with distant terrain's progress: tiles built, queued, chunks remembered. */
    @SubscribeEvent
    public static void registerDebugEntry(RegisterDebugEntriesEvent event) {
        event.register(Identifier.fromNamespaceAndPath(Serilis.MODID, "distant_terrain"),
                (displayer, level, clientChunk, serverChunk) -> displayer.addLine(LodManager.debugLine()));
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(TerrainParamsPayload.TYPE, (payload, context) -> LodManager.onTerrainParams(payload));
    }

    @SubscribeEvent
    public static void afterSky(RenderLevelStageEvent.AfterSky event) {
        LodManager manager = LodManager.get();
        if (manager != null) manager.render(event.getLevelRenderState().cameraRenderState, event.getModelViewMatrix());
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel().isClientSide() && event.getLevel() == Minecraft.getInstance().level) {
            LodManager.onChunk(event.getChunk().getPos().x(), event.getChunk().getPos().z(), false);
        }
    }

    /**
     * The game fogs out its own terrain at the render distance, and the open air a little beyond; with distant terrain
     * both move out to the distant edge. Fog in water, lava, powder snow, blindness and darkness is left alone.
     */
    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog event) {
        double distance = LodManager.distanceBlocks();
        if (distance <= 0) return;
        var fog = event.getFogData();
        fog.renderDistanceStart = (float) (distance * 0.8);
        fog.renderDistanceEnd = (float) distance;
        if (event.getType() == FogType.ATMOSPHERIC && event.getEnvironment() instanceof AtmosphericFogEnvironment && fog.environmentalEnd > 0) {
            // the air's haze is stretched to end a little past distant terrain (rain still thickens it, in proportion)
            float scale = Math.max(1f, (float) (distance * 1.25) / fog.environmentalEnd);
            fog.environmentalStart *= scale;
            fog.environmentalEnd *= scale;
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        LodManager.onLogout();
    }
}
