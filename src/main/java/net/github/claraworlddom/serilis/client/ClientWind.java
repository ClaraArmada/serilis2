package net.github.claraworlddom.serilis.client;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.effects.SerilisEffects;
import net.github.claraworlddom.serilis.common.network.WindPayload;
import net.minecraft.client.Minecraft;
import net.github.claraworlddom.serilis.client.wind.BlownSand;
import net.github.claraworlddom.serilis.client.wind.ParticleWind;
import net.github.claraworlddom.serilis.common.world.wind.WindExposure;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/**
 * Applies the wind push to the local player (and the boat it steers). Player movement is client-authoritative, so
 * pushing on the server would fight the client; instead the server sends the free wind and the client shelters it at
 * the player's body ({@link WindExposure}) and nudges its own player, in the player's
 * own tick: not on client ticks, which go on while the game is paused or the tick rate is lowered (the nudges would
 * pile up and fling the player when it moves again).
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class ClientWind {
    /** Acceleration per tick per m/s of wind, in blocks/tick². */
    private static final double PUSH = 0.0006;
    /** Friction holds you in place on the ground; in the air, swimming or gliding the wind has its full effect. */
    private static final double GROUND_FACTOR = 0.35;
    private static final double BOAT_FACTOR = 0.5;

    private static volatile float windX, windZ;

    private ClientWind() {
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(WindPayload.TYPE, (payload, context) -> {
            windX = payload.x();
            windZ = payload.z();
            net.github.claraworlddom.serilis.common.world.HotWaterFx.windX = windX; // steam drifts with it
            net.github.claraworlddom.serilis.common.world.HotWaterFx.windZ = windZ;
        });
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || player != Minecraft.getInstance().player) return;
        if (!player.hasEffect(SerilisEffects.WIND) || player.getAbilities().flying || player.isSpectator()) return;
        float wx = windX, wz = windZ;
        // the wind at the player's body, sheltered by the blocks around (the same rule as the server's)
        float exposure = WindExposure.exposure(player.level(), BlockPos.containing(player.getX(), player.getY() + 1, player.getZ()), wx, wz);
        if (player.getVehicle() instanceof AbstractBoat boat && boat.isLocalInstanceAuthoritative()) {
            // a boat's sail area is small but it slides on water: about half the push of a standing player
            double factor = PUSH * BOAT_FACTOR * exposure;
            boat.addDeltaMovement(new Vec3(wx * factor, 0, wz * factor));
            return;
        }
        double factor = PUSH * exposure * (player.onGround() ? GROUND_FACTOR : 1);
        player.addDeltaMovement(new Vec3(wx * factor, 0, wz * factor));
    }

    /** Particles drift in this tick's wind; wind-blown sand and dust are lifted after the world has ticked. */
    @SubscribeEvent
    public static void onClientTickPre(ClientTickEvent.Pre event) {
        ParticleWind.update();
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.isPaused()) BlownSand.tick(minecraft);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        windX = windZ = 0;
        ParticleWind.update();
    }

    /** The free wind around the player (m/s towards +x), before shelter. */
    public static float windX() {
        return windX;
    }

    /** The free wind around the player (m/s towards +z), before shelter. */
    public static float windZ() {
        return windZ;
    }
}
