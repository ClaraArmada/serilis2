package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.border.WorldBorder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Server start-up for {@link SLChunkGenerator} worlds: fits the world border (none on planets, which wrap around) and
 * checks the preview matches the world.
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class TerranWorldSetup {
    private TerranWorldSetup() {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        ServerLevel overworld = event.getServer().overworld();
        if (!(overworld.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return;

        // the world creation preview rebuilds the terrain seed without a server; it must agree with the real one
        long actual = SLChunkGenerator.terrainSeed(overworld.getChunkSource().randomState());
        long previewed = generator.terrainForSeed(overworld.registryAccess().lookupOrThrow(Registries.NOISE), overworld.getSeed()).terrain().seed();
        if (actual != previewed) {
            Serilis.LOGGER.error("Terrain seed mismatch: world uses {}, the world creation preview computes {}", actual, previewed);
        } else {
            Serilis.LOGGER.debug("Terrain seed {} matches the world creation preview", actual);
        }

        fitWorldBorder(overworld, generator.shape());
    }

    private static void fitWorldBorder(ServerLevel overworld, WorldShape shape) {
        WorldBorder border = overworld.getWorldBorder();
        if (shape.wrapsX()) {
            // the planet wraps east-west, so there is no east or west edge to stop at: a border fitted to the map by
            // an earlier version is lifted again (anything else is the players' own and stays)
            int fitted = Math.max(shape.width(), shape.height());
            if (Math.abs(border.getSize() - fitted) < 1 && border.getCenterX() == 0 && border.getCenterZ() == 0) {
                border.setSize(WorldBorder.MAX_SIZE);
                Serilis.LOGGER.info("Lifted the world border: the {} map wraps around east-west", shape.projection().name().toLowerCase());
            }
            return;
        }
        // only touch an untouched (vanilla default) border, so players and commands keep control afterwards
        if (!shape.bounded() || border.getSize() < WorldBorder.MAX_SIZE - 1) return;

        // vanilla borders are square: cover the longer side, the rest of the square is left empty
        border.setCenter(0, 0);
        border.setSize(Math.max(shape.width(), shape.height()));
        Serilis.LOGGER.info("Set world border to the {}x{} {} map", shape.width(), shape.height(), shape.projection().name().toLowerCase());
    }
}
