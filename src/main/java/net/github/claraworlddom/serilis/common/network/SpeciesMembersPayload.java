package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.organisms.Population;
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
 * The members of one species near a player (snapshot ids, low 32 bits), for the inspector's species highlight
 * (players allowed to use cheats). The client asks ({@link Request}) about once a second while the highlight is on.
 */
public record SpeciesMembersPayload(int species, List<Integer> ids) implements CustomPacketPayload {
    /** Most ids sent. */
    public static final int MAX = 8192;
    public static final Type<SpeciesMembersPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "species_members"));
    public static final StreamCodec<ByteBuf, SpeciesMembersPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SpeciesMembersPayload::species,
            ByteBufCodecs.INT.apply(ByteBufCodecs.list(MAX)), SpeciesMembersPayload::ids,
            SpeciesMembersPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record Request(int species) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "species_members_request"));
        public static final StreamCodec<ByteBuf, Request> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Request::species, Request::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        /** Server side: the living members within the snapshot range of the player. */
        public static void handle(Request request, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) return;
            Population p = OrganismWorld.of(player.level()).population();
            double range = SerilisConfig.organismSyncRange();
            List<Integer> ids = new ArrayList<>();
            for (int i = 0; i < p.count() && ids.size() < MAX; i++) {
                if (p.dead(i)) continue;
                double dx = p.x(i) - player.getX(), dy = p.y(i) - player.getY(), dz = p.z(i) - player.getZ();
                if (dx * dx + dy * dy + dz * dz > range * range) continue;
                if (p.census().species(p.genome(i)) == request.species()) ids.add((int) p.id(i));
            }
            PacketDistributor.sendToPlayer(player, new SpeciesMembersPayload(request.species(), ids));
        }
    }
}
