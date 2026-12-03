package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.tectonic.Period;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * What a client needs to evaluate a dimension's terrain functions itself (for distant terrain, which is drawn from the
 * functions rather than from chunks): the terrain seed and the generator settings. Sent at login for every dimension
 * with Serilis terrain (and its geological period: a barren world's rocks and ground differ, the Early Ediacaran's climate too), unless the server turns it off ({@code shareTerrainWithClients}).
 */
public record TerrainParamsPayload(Identifier dimension, long terrainSeed, int seaLevel, WorldShape shape, double verticalScale,
                                   double erosionStrength, int generationRevision, Period period) implements CustomPacketPayload {
    public static final Type<TerrainParamsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "terrain_params"));
    public static final StreamCodec<ByteBuf, TerrainParamsPayload> STREAM_CODEC = StreamCodec.of(TerrainParamsPayload::write, TerrainParamsPayload::read);

    private static void write(ByteBuf buf, TerrainParamsPayload p) {
        FriendlyByteBuf out = new FriendlyByteBuf(buf);
        out.writeIdentifier(p.dimension);
        out.writeLong(p.terrainSeed);
        out.writeVarInt(p.seaLevel);
        out.writeVarInt(p.shape.projection().ordinal());
        out.writeVarInt(p.shape.width());
        out.writeDouble(p.shape.aspectRatio());
        out.writeDouble(p.verticalScale);
        out.writeDouble(p.erosionStrength);
        out.writeVarInt(p.generationRevision);
        out.writeVarInt(p.period.ordinal());
    }

    private static TerrainParamsPayload read(ByteBuf buf) {
        FriendlyByteBuf in = new FriendlyByteBuf(buf);
        Identifier dimension = in.readIdentifier();
        long seed = in.readLong();
        int seaLevel = in.readVarInt();
        WorldShape.Projection projection = WorldShape.Projection.values()[in.readVarInt()];
        int width = in.readVarInt();
        double aspect = in.readDouble();
        return new TerrainParamsPayload(dimension, seed, seaLevel, new WorldShape(projection, width, aspect), in.readDouble(), in.readDouble(), in.readVarInt(),
                Period.values()[Math.clamp(in.readVarInt(), 0, Period.values().length - 1)]);
    }

    /** No plants, animals or fungi have ever lived ({@link Period#barren}). */
    public boolean barren() {
        return period.barren();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
