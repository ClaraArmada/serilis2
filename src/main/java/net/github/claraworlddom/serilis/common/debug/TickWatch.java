package net.github.claraworlddom.serilis.common.debug;

import net.github.claraworlddom.serilis.Serilis;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A development watchdog for long server ticks (off unless the JVM is started with {@code -Dserilis.tickWatch=<ms>}):
 * a daemon thread samples the server thread's stack every few milliseconds while a tick runs past half the threshold,
 * and a tick longer than the threshold is logged with its length, the garbage collectors' time inside it and where
 * the samples were (the innermost Serilis frame of each, else the top frame), most frequent first. Costs nothing
 * when off; when on, a stack sample only while a tick is already slow.
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class TickWatch {
    /** The threshold (ms), 0 when off. */
    public static final int THRESHOLD = Integer.getInteger("serilis.tickWatch", 0);
    private static final int SAMPLE_MS = 4;
    private static volatile Thread serverThread;
    private static volatile long tickStart;
    private static volatile int tick;
    private static final Map<String, Integer> SAMPLES = new HashMap<>();
    private static long gcAtStart;
    private static Thread sampler;
    /** Every tick's length (ms) since the server started, for {@link PerfHarness}'s summary. */
    static final List<float[]> LONG = new ArrayList<>();
    static long ticks;
    static double totalMillis;

    private TickWatch() {
    }

    public static boolean on() {
        return THRESHOLD > 0;
    }

    @SubscribeEvent
    public static void onTickStart(ServerTickEvent.Pre event) {
        if (!on()) return;
        if (serverThread == null) {
            serverThread = Thread.currentThread();
            startSampler();
        }
        synchronized (SAMPLES) {
            SAMPLES.clear();
        }
        gcAtStart = gcMillis();
        tick++;
        tickStart = System.nanoTime();
    }

    @SubscribeEvent
    public static void onTickEnd(ServerTickEvent.Post event) {
        if (!on() || tickStart == 0) return;
        double millis = (System.nanoTime() - tickStart) / 1e6;
        tickStart = 0;
        ticks++;
        totalMillis += millis;
        if (millis < THRESHOLD) return;
        long gc = gcMillis() - gcAtStart;
        LONG.add(new float[]{event.getServer().getTickCount(), (float) millis, gc});
        StringBuilder where = new StringBuilder();
        synchronized (SAMPLES) {
            SAMPLES.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8)
                    .forEach(e -> where.append("\n    ").append(e.getValue() * SAMPLE_MS).append(" ms ~ ").append(e.getKey()));
        }
        Serilis.LOGGER.warn(String.format(Locale.ROOT, "[tickWatch] tick %d took %.0f ms (gc %d ms):%s", event.getServer().getTickCount(), millis, gc, where));
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        serverThread = null;
        if (sampler != null) sampler.interrupt();
        sampler = null;
    }

    private static long gcMillis() {
        long sum = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) sum += Math.max(0, b.getCollectionTime());
        return sum;
    }

    private static void startSampler() {
        sampler = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(SAMPLE_MS);
                } catch (InterruptedException e) {
                    return;
                }
                Thread server = serverThread;
                long start = tickStart;
                if (server == null || start == 0 || (System.nanoTime() - start) / 1e6 < THRESHOLD / 2.0) continue;
                String key = where(server.getStackTrace());
                synchronized (SAMPLES) {
                    SAMPLES.merge(key, 1, Integer::sum);
                }
            }
        }, "Serilis tick watch");
        sampler.setDaemon(true);
        sampler.start();
    }

    /** The innermost Serilis frame (and the frame it called), else the top three frames. */
    private static String where(StackTraceElement[] stack) {
        for (int i = 0; i < stack.length; i++) {
            if (stack[i].getClassName().startsWith("net.github.claraworlddom")) {
                String s = frame(stack[i]);
                if (i > 0) s += " -> " + frame(stack[i - 1]);
                // and the outermost Serilis frame, for context
                for (int j = stack.length - 1; j > i; j--) {
                    if (stack[j].getClassName().startsWith("net.github.claraworlddom")) {
                        s += "  [from " + frame(stack[j]) + "]";
                        break;
                    }
                }
                return s;
            }
        }
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Math.min(4, stack.length); i++) s.append(i == 0 ? "" : " <- ").append(frame(stack[i]));
        return s.toString();
    }

    private static String frame(StackTraceElement e) {
        String c = e.getClassName();
        return c.substring(c.lastIndexOf('.') + 1) + "." + e.getMethodName() + ":" + e.getLineNumber();
    }
}
