package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A header announces a sparse column; subsequent messages carry one independently addressed cube.
 * Coordinates are separate signed ints, never BlockPos/SectionPos packed keys. Empty light means no stored layer. */
public record CubeSectionPayload(Identifier dimension, int x, int y, int z, boolean header,
                                 byte[] blocks, byte[] sky, byte[] light) implements CustomPacketPayload {
    public static final int MAX_BLOCK_BYTES = 256 << 10;
    public static final Type<CubeSectionPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID,"cube_section"));
    public static final StreamCodec<ByteBuf,CubeSectionPayload> STREAM_CODEC = StreamCodec.of(CubeSectionPayload::write, CubeSectionPayload::read);
    public CubeSectionPayload {
        if (blocks.length > MAX_BLOCK_BYTES || (sky.length != 0 && sky.length != 2048) || (light.length != 0 && light.length != 2048)
                || (header && (blocks.length != 0 || sky.length != 0 || light.length != 0)) || (!header && blocks.length == 0))
            throw new IllegalArgumentException("invalid cube packet lengths");
    }
    private static void write(ByteBuf buf, CubeSectionPayload p) {
        FriendlyByteBuf out = new FriendlyByteBuf(buf);
        out.writeIdentifier(p.dimension); out.writeInt(p.x); out.writeInt(p.y); out.writeInt(p.z); out.writeBoolean(p.header);
        out.writeByteArray(p.blocks); out.writeByteArray(p.sky); out.writeByteArray(p.light);
    }
    private static CubeSectionPayload read(ByteBuf buf) {
        FriendlyByteBuf in = new FriendlyByteBuf(buf);
        return new CubeSectionPayload(in.readIdentifier(), in.readInt(), in.readInt(), in.readInt(), in.readBoolean(),
                in.readByteArray(MAX_BLOCK_BYTES), in.readByteArray(2048), in.readByteArray(2048));
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
