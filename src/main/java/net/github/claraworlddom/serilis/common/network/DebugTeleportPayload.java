package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Asks the server to teleport the player to a column clicked on the debug map. Honoured only for players allowed to
 * use cheat commands (operators, or single player with cheats on); the server, not the client, decides the height:
 * just above the ground or water there, from the terrain functions.
 */
public record DebugTeleportPayload(int x, int z) implements CustomPacketPayload {
    public static final Type<DebugTeleportPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "debug_teleport"));
    public static final StreamCodec<ByteBuf, DebugTeleportPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DebugTeleportPayload::x,
            ByteBufCodecs.VAR_INT, DebugTeleportPayload::z,
            DebugTeleportPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Server side. */
    public static void handle(DebugTeleportPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) {
            player.sendSystemMessage(Component.literal("The debug map can only teleport players allowed to use cheats."));
            return;
        }
        ServerLevel level = player.level();
        int y;
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator) {
            int[] column = generator.terrainSections(level.getChunkSource().randomState()).terrain().groundColumnAt(payload.x(), payload.z());
            y = Math.max(column[0], column[1]) + 2;
        } else {
            y = level.getMaxY() - 1;
        }
        player.teleportTo(level, payload.x() + 0.5, y, payload.z() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true);
    }
}
