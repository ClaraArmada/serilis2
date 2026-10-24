package net.github.claraworlddom.serilis.client.wrap;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.WorldWrapPayload;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client side of {@link WorldWrap}: the server sends canonical positions, and the client puts each one at the copy
 * nearest to its own player (its frame simply carries on past the seam). Used by the packet handler mixins.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class ClientWrap {
    private static final Map<Identifier, Integer> WIDTHS = new ConcurrentHashMap<>();

    private ClientWrap() {
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(WorldWrapPayload.TYPE, (payload, context) -> WIDTHS.put(payload.dimension(), payload.width()));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        WIDTHS.clear();
    }

    /** The current level's wrap width, 0 if it doesn't wrap. */
    public static int width() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || WIDTHS.isEmpty()) return 0;
        Integer width = WIDTHS.get(minecraft.level.dimension().identifier());
        return width == null ? 0 : width;
    }

    /** Where copies are measured from: the player (null before it exists, when nothing is mapped). */
    private static Player reference() {
        return Minecraft.getInstance().player;
    }

    public static double x(double x) {
        int width = width();
        Player player = reference();
        return width == 0 || player == null ? x : WorldWrap.nearest(x, player.getX(), width);
    }

    public static int chunkX(int chunkX) {
        int width = width();
        Player player = reference();
        return width == 0 || player == null ? chunkX : WorldWrap.nearestChunk(chunkX, player.chunkPosition().x(), width);
    }

    public static ChunkPos chunk(ChunkPos pos) {
        int x = chunkX(pos.x());
        return x == pos.x() ? pos : new ChunkPos(x, pos.z());
    }

    public static BlockPos pos(BlockPos pos) {
        int width = width();
        Player player = reference();
        if (width == 0 || player == null) return pos;
        int x = WorldWrap.nearest(pos.getX(), player.getX(), width);
        return x == pos.getX() ? pos : new BlockPos(x, pos.getY(), pos.getZ());
    }

    public static Vec3 vec(Vec3 v) {
        if (v == null) return null;
        double x = x(v.x);
        return x == v.x ? v : new Vec3(x, v.y, v.z);
    }

    /** The shift that puts canonical x {@code x} at its nearest copy (0 when not wrapping). */
    public static double shift(double x) {
        return x(x) - x;
    }
}
