package net.github.claraworlddom.serilis.client;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.effects.SerilisEffects;
import net.github.claraworlddom.serilis.common.network.WindPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/**
 * Applies the wind push to the local player. Player movement is client-authoritative, so pushing on the server would
 * fight the client; instead the server sends the wind vector and the client nudges its own player.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class ClientWind {
    /** Acceleration per tick per m/s of wind, in blocks/tick². */
    private static final double PUSH = 0.0006;
    /** Friction holds you in place on the ground; in the air, swimming or gliding the wind has its full effect. */
    private static final double GROUND_FACTOR = 0.35;

    private static volatile float windX, windZ;

    private ClientWind() {
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(WindPayload.TYPE, (payload, context) -> {
            windX = payload.x();
            windZ = payload.z();
        });
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.hasEffect(SerilisEffects.WIND) || player.getAbilities().flying || player.isSpectator()) return;
        double factor = PUSH * (player.onGround() ? GROUND_FACTOR : 1);
        player.addDeltaMovement(new Vec3(windX * factor, 0, windZ * factor));
    }
}
