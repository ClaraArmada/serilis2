package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * A dimension's sky, for clients (sent at login for dimensions with Serilis terrain, when the realistic sky is on):
 * the planet's shape (latitude, longitude and size come from it), a seed for its moon and faint stars (derived from
 * the world's, which it doesn't reveal), and the sky settings.
 */
public record SkyParamsPayload(Identifier dimension, WorldShape shape, long skySeed, double yearDays, double epochYears, double axialTilt,
                               double bodyScale, boolean localTime) implements CustomPacketPayload {
    public static final Type<SkyParamsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "sky_params"));
    public static final StreamCodec<ByteBuf, SkyParamsPayload> STREAM_CODEC = StreamCodec.of(SkyParamsPayload::write, SkyParamsPayload::read);

    private static void write(ByteBuf buf, SkyParamsPayload p) {
        FriendlyByteBuf out = new FriendlyByteBuf(buf);
        out.writeIdentifier(p.dimension);
        out.writeVarInt(p.shape.projection().ordinal());
        out.writeVarInt(p.shape.width());
        out.writeDouble(p.shape.aspectRatio());
        out.writeLong(p.skySeed);
        out.writeDouble(p.yearDays);
        out.writeDouble(p.epochYears);
        out.writeDouble(p.axialTilt);
        out.writeDouble(p.bodyScale);
        out.writeBoolean(p.localTime);
    }

    private static SkyParamsPayload read(ByteBuf buf) {
        FriendlyByteBuf in = new FriendlyByteBuf(buf);
        Identifier dimension = in.readIdentifier();
        WorldShape.Projection projection = WorldShape.Projection.values()[in.readVarInt()];
        int width = in.readVarInt();
        double aspect = in.readDouble();
        return new SkyParamsPayload(dimension, new WorldShape(projection, width, aspect), in.readLong(), in.readDouble(), in.readDouble(),
                in.readDouble(), in.readDouble(), in.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
