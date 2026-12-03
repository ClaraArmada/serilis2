package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.organisms.Divergence;
import net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld;
import net.minecraft.commands.Commands;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The divergence view (players allowed to use cheats, protocol 14, 3 December 2026): species as bands over time,
 * {@link Divergence#encode}. Sent when asked ({@link Request}: the map's V key, the open view every 10 s) or by
 * {@code /serilis organisms tree view}; the client opens the view when it arrives.
 */
public record DivergencePayload(byte[] data) implements CustomPacketPayload {
    public static final Type<DivergencePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "species_divergence"));
    public static final StreamCodec<ByteBuf, DivergencePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE_ARRAY, DivergencePayload::data, DivergencePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Sends a player the summary of their dimension's species book. */
    public static void send(ServerPlayer player) {
        var book = OrganismWorld.of(player.level()).population().census().book();
        PacketDistributor.sendToPlayer(player, new DivergencePayload(Divergence.build(book).encode()));
    }

    public record Request(boolean open) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "species_divergence_request"));
        public static final StreamCodec<ByteBuf, Request> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Request::open, Request::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        /** Server side: answers players allowed to use cheats. */
        public static void handle(Request request, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) return;
            send(player);
        }
    }
}
