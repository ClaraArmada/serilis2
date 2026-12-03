package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * The organisms near a player, a few times a second, packed tight: relative to an origin block, each organism is
 * {@link #BYTES} bytes: id (low 32 bits), x/y/z in sixteenths of a block (signed 16 bits: ±2048 blocks), size in
 * 1/200 block, hue (1/256), flags ({@link OrganismFlags}), translucency (1/255), recent diet's pigment (signed, 1/127: green
 * negative, orange-red positive), part count (0 for a one-part organism). A jointed organism's record is followed by
 * {@link #PART_BYTES} bytes per part: offset from the organism (x/y/z, signed 16 bits, 1/256 block), full size along
 * its own axes (3 × 1/128 block), orientation (quaternion w, x, y, z, signed bytes /127), hue offset (signed, 1/1500)
 * and translucency offset (signed, 1/500), repeated units now (1-255) and their glide offset (share of a unit, 1/254).
 * A one-part organism of repeated units sends one part (its units drawn). Bytes 16-19 of the record: an everted stomach, how far out (1/255; 0: in) and
 * its offset from the organism (x/y/z, signed, 1/64 block). Byte 20 (network protocol 12, 3 December 2026): its look,
 * the kind of life ({@code Lineage} ordinal, low 4 bits) and its pigment gene (high 4 bits, 0-15), so macroalgae,
 * sponges, slime moulds and lichens are drawn in their own colours ({@link #look}). The client draws them all in one
 * instanced draw, interpolating between snapshots.
 */
public record OrganismsPayload(int originX, int originY, int originZ, int count, byte[] data) implements CustomPacketPayload {
    public static final int BYTES = 21, PART_BYTES = 17;

    /** The look byte: lineage ordinal (0-15) and pigment (0..1, in sixteenths). */
    public static byte look(int lineage, float pigment) {
        return (byte) ((lineage & 15) | Math.clamp(Math.round(pigment * 15), 0, 15) << 4);
    }
    public static final Type<OrganismsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "organisms"));
    public static final StreamCodec<ByteBuf, OrganismsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OrganismsPayload::originX,
            ByteBufCodecs.VAR_INT, OrganismsPayload::originY,
            ByteBufCodecs.VAR_INT, OrganismsPayload::originZ,
            ByteBufCodecs.VAR_INT, OrganismsPayload::count,
            ByteBufCodecs.BYTE_ARRAY, OrganismsPayload::data,
            OrganismsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
