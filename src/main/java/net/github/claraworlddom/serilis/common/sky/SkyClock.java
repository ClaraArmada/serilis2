package net.github.claraworlddom.serilis.common.sky;

/**
 * Local time for the client's sky. Vanilla's sky colour, light, stars and sunrise glow follow its day clock; on a
 * planet with a real sky the client reads that clock as the time of day at which vanilla's sun would stand as high as
 * the real sun does where the camera is (its latitude, longitude, the season, an eclipse). Only the client's own clock
 * is shifted (the server's time, and with it gameplay, stays the shared one).
 */
public final class SkyClock {
    private SkyClock() {
    }

    /** The client's clock manager (identity), and the apparent time of day to show it (NaN: unchanged). */
    private static volatile Object clientClocks;
    private static volatile double apparentTimeOfDay = Double.NaN;

    /** Set by the client each frame. */
    public static void set(Object clocks, double timeOfDay) {
        clientClocks = clocks;
        apparentTimeOfDay = timeOfDay;
    }

    public static void clear() {
        apparentTimeOfDay = Double.NaN;
    }

    /** The clock reading a timeline sampler of {@code clocks} should see. */
    public static long reading(Object clocks, long totalTicks) {
        double t = apparentTimeOfDay;
        if (clocks != clientClocks || Double.isNaN(t)) return totalTicks;
        long day = Math.floorDiv(totalTicks, (long) Sky.DAY_TICKS);
        return day * (long) Sky.DAY_TICKS + (long) t;
    }
}
