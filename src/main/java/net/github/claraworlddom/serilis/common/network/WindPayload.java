package net.github.claraworlddom.serilis.common.network;

import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import io.netty.buffer.ByteBuf;

/** The free wind (m/s, x east, z south) around a player, before shelter (the client shelters it per block). Sent about once a second. */
public record WindPayload(float x, float z) implements CustomPacketPayload {
    public static final Type<WindPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "wind"));
    public static final StreamCodec<ByteBuf, WindPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, WindPayload::x,
            ByteBufCodecs.FLOAT, WindPayload::z,
            WindPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
