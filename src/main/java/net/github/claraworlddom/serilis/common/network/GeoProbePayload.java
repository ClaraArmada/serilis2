package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * An image from the geology probe, for the client to show: a cross-section or a map.
 *
 * @param materials whether {@code pixels} are packed terrain materials (the client colours them, -1 = air) or ARGB
 * @param markerX   where the player is in the image (-1 for nowhere)
 * @param notes     lines of text shown beside the image
 */
public record GeoProbePayload(String title, String subtitle, int width, int height, boolean materials, int[] pixels,
                              int markerX, int markerY, List<String> notes) implements CustomPacketPayload {
    public static final Type<GeoProbePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "geo_probe"));
    public static final StreamCodec<ByteBuf, GeoProbePayload> STREAM_CODEC = StreamCodec.of(GeoProbePayload::write, GeoProbePayload::read);

    private static void write(ByteBuf raw, GeoProbePayload p) {
        FriendlyByteBuf buf = new FriendlyByteBuf(raw);
        buf.writeUtf(p.title);
        buf.writeUtf(p.subtitle);
        buf.writeVarInt(p.width);
        buf.writeVarInt(p.height);
        buf.writeBoolean(p.materials);
        for (int v : p.pixels) buf.writeInt(v);
        buf.writeInt(p.markerX);
        buf.writeInt(p.markerY);
        buf.writeVarInt(p.notes.size());
        for (String note : p.notes) buf.writeUtf(note);
    }

    private static GeoProbePayload read(ByteBuf raw) {
        FriendlyByteBuf buf = new FriendlyByteBuf(raw);
        String title = buf.readUtf(), subtitle = buf.readUtf();
        int width = buf.readVarInt(), height = buf.readVarInt();
        if (width <= 0 || height <= 0 || width > 512 || height > 512) throw new IllegalArgumentException("bad probe image size");
        boolean materials = buf.readBoolean();
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) pixels[i] = buf.readInt();
        int markerX = buf.readInt(), markerY = buf.readInt();
        int count = Math.min(buf.readVarInt(), 64);
        List<String> notes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) notes.add(buf.readUtf());
        return new GeoProbePayload(title, subtitle, width, height, materials, pixels, markerX, markerY, notes);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
