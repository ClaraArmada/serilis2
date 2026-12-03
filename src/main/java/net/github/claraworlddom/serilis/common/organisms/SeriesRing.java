package net.github.claraworlddom.serilis.common.organisms;

import java.util.Arrays;

/**
 * A bounded time series: the last {@code capacity} samples, each a time and a fixed number of values (columns), in a
 * ring (older samples are overwritten). Used for population history (per species, per kind, deaths by cause), sampled
 * once a census.
 */
public final class SeriesRing {
    private final long[] time;
    private final float[] values;
    private final int columns;
    private int start, size;

    public SeriesRing(int capacity, int columns) {
        this.time = new long[Math.max(1, capacity)];
        this.values = new float[time.length * columns];
        this.columns = columns;
    }

    public int capacity() {
        return time.length;
    }

    public int columns() {
        return columns;
    }

    public int size() {
        return size;
    }

    public void add(long t, float... v) {
        int at;
        if (size < time.length) at = (start + size++) % time.length;
        else {
            at = start;
            start = (start + 1) % time.length;
        }
        time[at] = t;
        for (int c = 0; c < columns; c++) values[at * columns + c] = c < v.length ? v[c] : 0;
    }

    /** Forgets every sample. */
    public void clear() {
        start = size = 0;
    }

    /** The {@code k}-th sample, oldest first. */
    public long time(int k) {
        return time[(start + k) % time.length];
    }

    public float value(int k, int column) {
        return values[((start + k) % time.length) * columns + column];
    }

    /** One column, oldest first. */
    public float[] column(int column) {
        float[] out = new float[size];
        for (int k = 0; k < size; k++) out[k] = value(k, column);
        return out;
    }

    /** Flat form: size, then per sample its time (two ints) and its values (float bits). */
    public int[] save() {
        int[] out = new int[1 + size * (2 + columns)];
        out[0] = size;
        int o = 1;
        for (int k = 0; k < size; k++) {
            long t = time(k);
            out[o++] = (int) (t >>> 32);
            out[o++] = (int) t;
            for (int c = 0; c < columns; c++) out[o++] = Float.floatToRawIntBits(value(k, c));
        }
        return out;
    }

    /** Reads {@link #save} (as many samples as fit; extra columns dropped, missing ones zero). */
    public static SeriesRing load(int[] in, int at, int capacity, int columns, int savedColumns) {
        SeriesRing r = new SeriesRing(capacity, columns);
        if (in == null || at >= in.length) return r;
        int n = in[at], o = at + 1;
        float[] v = new float[columns];
        for (int k = 0; k < n && o + 2 + savedColumns <= in.length; k++) {
            long t = (long) in[o] << 32 | in[o + 1] & 0xFFFFFFFFL;
            o += 2;
            Arrays.fill(v, 0);
            for (int c = 0; c < savedColumns; c++, o++) if (c < columns) v[c] = Float.intBitsToFloat(in[o]);
            r.add(t, v);
        }
        return r;
    }

    /** How many ints {@link #save} wrote at {@code at}. */
    public static int savedLength(int[] in, int at, int savedColumns) {
        return at >= in.length ? 0 : 1 + in[at] * (2 + savedColumns);
    }

    /** A compact text sparkline of a column (the last {@code width} samples, at most): ▁▂▃▄▅▆▇█, scaled to its maximum. */
    public static String sparkline(float[] v, int width) {
        final String bars = "▁▂▃▄▅▆▇█";
        int n = Math.min(width, v.length), from = v.length - n;
        float max = 0;
        for (int k = from; k < v.length; k++) max = Math.max(max, v[k]);
        StringBuilder sb = new StringBuilder(n);
        for (int k = from; k < v.length; k++) {
            int b = max <= 0 ? 0 : Math.clamp(Math.round(v[k] / max * 7), 0, 7);
            sb.append(v[k] <= 0 ? ' ' : bars.charAt(b));
        }
        return sb.toString();
    }
}
