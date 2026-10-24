package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Tells a client that a dimension wraps around east-west every {@code width} blocks, so it places what the server
 * sends at the copy nearest to itself (see {@link net.github.claraworlddom.serilis.common.world.wrap.WorldWrap}).
 * Sent at login for every wrapping dimension.
 */
public record WorldWrapPayload(Identifier dimension, int width) implements CustomPacketPayload {
    public static final Type<WorldWrapPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "world_wrap"));
    public static final StreamCodec<ByteBuf, WorldWrapPayload> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, WorldWrapPayload::dimension,
            ByteBufCodecs.VAR_INT, WorldWrapPayload::width,
            WorldWrapPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
