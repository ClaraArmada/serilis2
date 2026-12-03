package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.effects.SerilisEffects;
import net.github.claraworlddom.serilis.common.network.WindPayload;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.wind.WindExposure;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Once a second, gives players standing in the wind the Wind effect (by the wind at their body: free wind × exposure)
 * and tells their client the free wind around them, which the client shelters itself.
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class WindHandler {
    private static final int INTERVAL = 20;
    /** Below this speed (m/s) the air counts as calm. */
    static final double CALM = 4;

    private WindHandler() {
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % INTERVAL != 0) return;
        if (!(player.level() instanceof ServerLevel level)) return;
        if (!(level.getChunkSource().getGenerator() instanceof SLChunkGenerator)) {
            PacketDistributor.sendToPlayer(player, new WindPayload(0, 0)); // no Serilis climate here: still air
            return;
        }

        // the free wind goes to the client (for particles and blown sand everywhere around); the effect follows the
        // wind felt at the player's body, sheltered by walls, roofs and hills (see wind/WindShelter)
        ClimateModel.Wind free = WindExposure.freeWind(level, player.getX(), player.getZ());
        if (free == null) free = new ClimateModel.Wind(0, 0);
        double speed = SerilisConfig.windEffect()
                ? free.speed() * WindExposure.exposure(level, BlockPos.containing(player.getX(), player.getY() + 1, player.getZ()), free.x(), free.z())
                : 0;
        if (speed >= CALM) {
            int strength = speed < 10 ? 0 : speed < 18 ? 1 : 2;
            // short and refreshed every second, so it fades quickly once sheltered; ambient, no particles
            player.addEffect(new MobEffectInstance(SerilisEffects.WIND, INTERVAL * 2 + 10, strength, true, false, true));
        }
        PacketDistributor.sendToPlayer(player, new WindPayload((float) free.x(), (float) free.z()));
    }
}
