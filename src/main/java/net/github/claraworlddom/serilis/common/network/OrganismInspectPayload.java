package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.organisms.Inspection;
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

import java.util.List;

/**
 * The organism inspector's data (debug, players allowed to use cheats): the client asks about the organism under its
 * crosshair ({@link Request}), the server answers with this. {@link #values} holds the fixed fields below, then one
 * muscle activation per joint, then each part's developed size.
 */
public record OrganismInspectPayload(int id, int flags, List<Float> values, String text) implements CustomPacketPayload {
    public static final int FOUND = 1, ALLOWED = 2;
    // fixed fields in values
    public static final int SIZE = Inspection.SIZE, ENERGY = Inspection.ENERGY, CAPACITY = Inspection.CAPACITY, AGE = Inspection.AGE,
            DAMAGE = Inspection.DAMAGE, GUT = Inspection.GUT, GUT_CAP = Inspection.GUT_CAP, FAT = Inspection.FAT, FAT_CAP = Inspection.FAT_CAP,
            SPECIES = Inspection.SPECIES, GAMETES = Inspection.GAMETES, FEMALE = Inspection.FEMALE, MORPHS = Inspection.MORPHS,
            FEMALE_CHANCE = Inspection.FEMALE_CHANCE, DRAWN = Inspection.DRAWN, PARTS = Inspection.PARTS, DEAD = Inspection.DEAD,
            BUOYANCY = Inspection.BUOYANCY, DIET = Inspection.DIET, OUTPUTS = Inspection.OUTPUTS, CROWD = Inspection.CROWD, PREY = Inspection.PREY, EFFICIENCY = Inspection.EFFICIENCY,
            GUT_TYPE = Inspection.GUT_TYPE, PHASE = Inspection.PHASE, EVERSION = Inspection.EVERSION, BURDEN = Inspection.BURDEN,
            SUPPRESSION = Inspection.SUPPRESSION, IMMUNITY = Inspection.IMMUNITY, NETWORK_DAMAGE = Inspection.NETWORK_DAMAGE,
            REPAIR = Inspection.REPAIR, CHAMBERS = Inspection.CHAMBERS, INTESTINE = Inspection.INTESTINE, HEARTS = Inspection.HEARTS,
            HEART_RATE = Inspection.HEART_RATE,
            FIXED_FIELDS = Inspection.FIXED_FIELDS;

    public static final Type<OrganismInspectPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "organism_inspect"));
    public static final StreamCodec<ByteBuf, OrganismInspectPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OrganismInspectPayload::id,
            ByteBufCodecs.VAR_INT, OrganismInspectPayload::flags,
            ByteBufCodecs.FLOAT.apply(ByteBufCodecs.list(256)), OrganismInspectPayload::values,
            ByteBufCodecs.STRING_UTF8, OrganismInspectPayload::text,
            OrganismInspectPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public boolean found() {
        return (flags & FOUND) != 0;
    }

    public boolean allowed() {
        return (flags & ALLOWED) != 0;
    }

    public float value(int k) {
        return k < values.size() ? values.get(k) : 0;
    }

    /** The client's question: the organism with this snapshot id (low 32 bits of its id). */
    public record Request(int id) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "organism_inspect_request"));
        public static final StreamCodec<ByteBuf, Request> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Request::id, Request::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        /** Server side: answers players allowed to use cheats. */
        public static void handle(Request request, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) {
                PacketDistributor.sendToPlayer(player, new OrganismInspectPayload(request.id(), 0, List.of(), ""));
                return;
            }
            Population p = OrganismWorld.of(player.level()).population();
            for (int i = 0; i < p.count(); i++) {
                if ((int) p.id(i) != request.id()) continue;
                PacketDistributor.sendToPlayer(player, describe(p, i, request.id()));
                return;
            }
            PacketDistributor.sendToPlayer(player, new OrganismInspectPayload(request.id(), ALLOWED, List.of(), ""));
        }
    }

    static OrganismInspectPayload describe(Population p, int i, int id) {
        var d = net.github.claraworlddom.serilis.common.organisms.Inspection.of(p, i,
                net.github.claraworlddom.serilis.common.SerilisConfig.organismRules().limits().maxParts());
        return new OrganismInspectPayload(id, FOUND | ALLOWED, d.values(), d.text());
    }
}
