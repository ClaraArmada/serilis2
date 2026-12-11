package net.github.claraworlddom.serilis.common.debug;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

import java.util.Locale;
import java.util.UUID;

/**
 * A headless load for finding server lag (development only; off unless the JVM is started with
 * {@code -Dserilis.perfHarness=x,z,seconds,blocksPerTick[,y]}, best with {@link TickWatch} on): once a dedicated server
 * has started, a stand-in player joins the overworld at (x, y, z) and flies east at the given speed, loading and
 * generating chunks as a player would, for the given time; then the tick costs are summarised (long ticks, their
 * spacing) and the server stops. Its connection goes nowhere (an embedded channel, emptied every tick).
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class PerfHarness {
    private static final String SETTING = System.getProperty("serilis.perfHarness", "");
    private static ServerPlayer player;
    private static EmbeddedChannel channel;
    private static double x, y, z, speed;
    private static long endTick, startTick;

    private PerfHarness() {
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        if (SETTING.isEmpty()) return;
        String[] p = SETTING.split(",");
        x = Double.parseDouble(p[0]);
        z = Double.parseDouble(p[1]);
        int seconds = Integer.parseInt(p[2]);
        speed = Double.parseDouble(p[3]);
        y = p.length > 4 ? Double.parseDouble(p[4]) : 200;
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "perf-harness"), false);
        player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public GameType gameMode() {
                return GameType.SPECTATOR;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(connection);
        // every payload counts as negotiated (nothing reads them)
        channel.attr(ChannelAttributes.ADHOC_CHANNELS).set(new java.util.HashSet<>() {
            @Override
            public boolean contains(Object o) {
                return true;
            }
        });
        player.snapTo(x, y, z, 0, 0);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        startTick = server.getTickCount();
        endTick = startTick + seconds * 20L;
        Serilis.LOGGER.info("[perfHarness] a player at {} {} {} flying east at {} blocks/tick for {} s", x, y, z, speed, seconds);
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (player == null) return;
        channel.releaseOutbound();
        channel.runPendingTasks();
        x += speed;
        player.snapTo(x, y, z, 0, 0);
        ((ServerLevel) player.level()).getChunkSource().move(player);
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 1200 == 0) Serilis.LOGGER.info("[perfHarness] at x {} after {} s", Math.round(x), (server.getTickCount() - startTick) / 20);
        if (server.getTickCount() < endTick) return;
        summarise();
        player = null;
        server.halt(false);
    }

    private static void summarise() {
        StringBuilder s = new StringBuilder(String.format(Locale.ROOT, "[perfHarness] %d ticks, mean %.2f ms; ticks over %d ms: %d",
                TickWatch.ticks, TickWatch.totalMillis / Math.max(1, TickWatch.ticks), TickWatch.THRESHOLD, TickWatch.LONG.size()));
        int over100 = 0, over500 = 0;
        float max = 0;
        for (float[] l : TickWatch.LONG) {
            if (l[1] > 100) over100++;
            if (l[1] > 500) over500++;
            max = Math.max(max, l[1]);
        }
        s.append(String.format(Locale.ROOT, ", over 100 ms: %d, over 500 ms: %d, longest %.0f ms%n  long ticks (tick: ms, gc ms, ticks since the last):", over100, over500, max));
        float last = -1;
        for (float[] l : TickWatch.LONG) {
            s.append(String.format(Locale.ROOT, " %d: %.0f/%.0f/%s", (int) l[0], l[1], l[2], last < 0 ? "-" : Integer.toString((int) (l[0] - last))));
            last = l[0];
        }
        Serilis.LOGGER.info(s.toString());
    }
}
