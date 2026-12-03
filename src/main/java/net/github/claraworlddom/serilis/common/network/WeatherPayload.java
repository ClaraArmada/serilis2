package net.github.claraworlddom.serilis.common.network;

import io.netty.buffer.ByteBuf;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.weather.PlanetWeather;
import net.github.claraworlddom.serilis.common.world.weather.WeatherSnapshot;
import net.minecraft.commands.Commands;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The atmosphere round a player ({@link WeatherSnapshot#encode}), sent after each step of the planetary weather and
 * when the player moves to another cell; empty data: this dimension has no planetary weather.
 */
public record WeatherPayload(byte[] data) implements CustomPacketPayload {
    public static final Type<WeatherPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "weather"));
    public static final StreamCodec<ByteBuf, WeatherPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE_ARRAY, WeatherPayload::data, WeatherPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** The whole planet's weather for the debug map ({@link WeatherSnapshot#encodeMap}). */
    public record Map(byte[] data) implements CustomPacketPayload {
        public static final Type<Map> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "weather_map"));
        public static final StreamCodec<ByteBuf, Map> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BYTE_ARRAY, Map::data, Map::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The debug map asking for {@link Map} (players allowed to use cheats). */
    public record MapRequest(int unused) implements CustomPacketPayload {
        public static final Type<MapRequest> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "weather_map_request"));
        public static final StreamCodec<ByteBuf, MapRequest> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, MapRequest::unused, MapRequest::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void handle(MapRequest request, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) return;
            PlanetWeather w = PlanetWeather.of(player.level());
            byte[] data = w == null ? null : w.encodeMap();
            if (data != null) PacketDistributor.sendToPlayer(player, new Map(data));
        }
    }
}
