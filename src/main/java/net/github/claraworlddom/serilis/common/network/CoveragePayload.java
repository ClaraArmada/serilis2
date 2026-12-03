package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.organisms.Census;
import net.github.claraworlddom.serilis.common.organisms.Coverage;
import net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld;
import net.minecraft.commands.Commands;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * The debug map's organism overlay (players allowed to use cheats): the map asks for a grid over what it shows
 * ({@link Request}); the server answers with {@link Coverage#encode}: density, dominant species and kind per cell,
 * a legend, and the observation stations.
 */
public record CoveragePayload(byte[] data) implements CustomPacketPayload {
    public static final Type<CoveragePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "organism_coverage"));
    public static final StreamCodec<ByteBuf, CoveragePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE_ARRAY, CoveragePayload::data, CoveragePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** A grid of {@code width} × {@code height} cells of {@code cell} blocks from (x0, z0); no cells: only the stations. */
    public record Request(int x0, int z0, int cell, int width, int height) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "organism_coverage_request"));
        public static final StreamCodec<ByteBuf, Request> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Request::x0,
                ByteBufCodecs.VAR_INT, Request::z0,
                ByteBufCodecs.VAR_INT, Request::cell,
                ByteBufCodecs.VAR_INT, Request::width,
                ByteBufCodecs.VAR_INT, Request::height,
                Request::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        /** Server side: answers players allowed to use cheats. */
        public static void handle(Request request, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) return;
            OrganismWorld world = OrganismWorld.of(player.level());
            List<Coverage.Station> stations = new ArrayList<>();
            for (var e : world.stations().all().entrySet()) {
                stations.add(new Coverage.Station(e.getKey().getX(), e.getKey().getY(), e.getKey().getZ(), e.getValue(), world.stations().active(e.getKey())));
            }
            var p = world.population();
            Coverage c = Coverage.build(Census.members(p), p.census().book(), SerilisConfig.organismRegions() ? world.regionModel() : null,
                    request.x0(), request.z0(), request.cell(), request.width(), request.height(), stations);
            PacketDistributor.sendToPlayer(player, new CoveragePayload(c.encode()));
        }
    }
}
