package net.github.claraworlddom.serilis.common.world.wrap;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.network.TerrainParamsPayload;
import net.github.claraworlddom.serilis.common.network.WorldWrapPayload;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Tells joining clients which dimensions wrap (before any chunk is sent to them), and the terrain settings of
 * dimensions with Serilis terrain (for distant terrain, see {@link TerrainParamsPayload}).
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class WrapEvents {
    private WrapEvents() {
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        for (ServerLevel level : player.level().getServer().getAllLevels()) {
            int width = WorldWrap.width(level);
            if (width != 0) PacketDistributor.sendToPlayer(player, new WorldWrapPayload(level.dimension().identifier(), width));
            if (SerilisConfig.shareTerrainWithClients() && level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator) {
                RandomState random = level.getChunkSource().randomState();
                PacketDistributor.sendToPlayer(player, new TerrainParamsPayload(level.dimension().identifier(), SLChunkGenerator.terrainSeed(random),
                        generator.getSeaLevel(), generator.shape(), generator.verticalScale(), generator.erosionStrength(), generator.generationRevision()));
            }
        }
    }
}
