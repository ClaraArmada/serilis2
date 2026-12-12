package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.LookAtReport;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The look-at panel's server-side values (protocol 15, 4 December 2026): the client asks about what its crosshair
 * targets ({@link Request}: a block, a fluid, an organism or an entity), only while the panel is on, when the target
 * changes and twice a second; the server answers with lines of text ({@code "label: value"}) worked out by
 * {@link LookAtReport}: the water's chemistry and temperature, an organism's species and condition, the rock, and in
 * debug detail the air, wind, weather and generator. {@code seq} pairs an answer with its question.
 */
public record LookAtPayload(int seq, List<String> lines) implements CustomPacketPayload {
    public static final int MAX_LINES = 32, MAX_LENGTH = 400;
    public static final Type<LookAtPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "look_at"));
    public static final StreamCodec<ByteBuf, LookAtPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LookAtPayload::seq,
            ByteBufCodecs.stringUtf8(MAX_LENGTH * 3).apply(ByteBufCodecs.list(MAX_LINES)), LookAtPayload::lines,
            LookAtPayload::new);

    public LookAtPayload {
        lines = (lines.size() > MAX_LINES ? lines.subList(0, MAX_LINES) : lines).stream()
                .map(line -> line.length() > MAX_LENGTH ? line.substring(0, MAX_LENGTH - 1) + "…" : line).toList();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** What is being looked at: nothing (the debug lines only, at the player), a block, a fluid, an organism, an entity. */
    public enum Target {
        NONE, BLOCK, FLUID, ORGANISM, ENTITY;

        static Target of(int ordinal) {
            Target[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NONE;
        }
    }

    /**
     * The client's question: {@code target} with its block position ({@code pos}; for an organism or an entity, the
     * block it is in) and id (an organism's snapshot id or an entity's id); {@code debug} asks for the debug detail too.
     */
    public record Request(int seq, int target, BlockPos pos, int id, boolean debug) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "look_at_request"));
        public static final StreamCodec<ByteBuf, Request> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Request::seq,
                ByteBufCodecs.VAR_INT, Request::target,
                BlockPos.STREAM_CODEC, Request::pos,
                ByteBufCodecs.VAR_INT, Request::id,
                ByteBufCodecs.BOOL, Request::debug,
                Request::new);
        /** Fewest milliseconds between two answers to one player (the client asks at most five times a second). */
        static final long MIN_INTERVAL_MS = 150;
        /** Farthest a target may be from the player (blocks), so a client can't make the server read far chunks. */
        static final double MAX_DISTANCE = 64;
        private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();

        public Request(int seq, Target target, BlockPos pos, int id, boolean debug) {
            this(seq, target.ordinal(), pos, id, debug);
        }

        public Target kind() {
            return Target.of(target);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        /** Whether a player asking at {@code now} (ms) after an answer at {@code last} (ms; null: never) is answered. */
        public static boolean due(Long last, long now) {
            return last == null || now - last >= MIN_INTERVAL_MS || now < last;
        }

        /** Server side: answers, rate-limited per player, about targets near the player. */
        public static void handle(Request request, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            long now = System.currentTimeMillis();
            if (!due(LAST.get(player.getUUID()), now)) return; // the client asks again soon anyway
            LAST.put(player.getUUID(), now);
            if (LAST.size() > 1024) LAST.clear();
            BlockPos pos = request.pos();
            if (pos.distToCenterSqr(player.position()) > MAX_DISTANCE * MAX_DISTANCE || !player.level().isLoaded(pos)) {
                PacketDistributor.sendToPlayer(player, new LookAtPayload(request.seq(), List.of()));
                return;
            }
            PacketDistributor.sendToPlayer(player, new LookAtPayload(request.seq(), LookAtReport.lines(player, request.kind(), pos, request.id(), request.debug())));
        }
    }
}
