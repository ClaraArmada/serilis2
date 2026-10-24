package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.effects.SerilisEffects;
import net.github.claraworlddom.serilis.common.network.WindPayload;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Once a second, gives players exposed to the sky the Wind effect and tells their client which way it blows. */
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
        if (!(player.level() instanceof ServerLevel level) || !(level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return;

        ClimateModel.Wind wind = SerilisConfig.windEffect() && level.canSeeSky(player.blockPosition().above())
                ? generator.climate(level.getChunkSource().randomState()).wind(player.getX(), player.getZ())
                : new ClimateModel.Wind(0, 0);
        double speed = wind.speed();
        if (speed >= CALM) {
            int strength = speed < 10 ? 0 : speed < 18 ? 1 : 2;
            // short and refreshed every second, so it fades quickly once sheltered; ambient, no particles
            player.addEffect(new MobEffectInstance(SerilisEffects.WIND, INTERVAL * 2 + 10, strength, true, false, true));
        } else {
            wind = new ClimateModel.Wind(0, 0);
        }
        PacketDistributor.sendToPlayer(player, new WindPayload((float) wind.x(), (float) wind.z()));
    }
}
