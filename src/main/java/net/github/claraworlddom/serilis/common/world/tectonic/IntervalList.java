package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.Arrays;

/**
 * Vertical runs of material in one column ({bottom, top, material}, inclusive), in priority order: where runs overlap,
 * the earlier one wins. Used for bodies that replace the generated rock: magma, crystal mush, aquifers, cenotes.
 */
final class IntervalList {
    private int[] runs = new int[12];
    private int n;

    /** Adds a run (ignored if empty). */
    void add(int bottom, int top, int material) {
        if (top < bottom) return;
        if (n + 3 > runs.length) runs = Arrays.copyOf(runs, runs.length * 2);
        runs[n++] = bottom;
        runs[n++] = top;
        runs[n++] = material;
    }

    boolean isEmpty() {
        return n == 0;
    }

    /** The packed runs, or null if there are none. */
    int[] toArray() {
        return n == 0 ? null : Arrays.copyOf(runs, n);
    }

    /** Material at {@code y} from packed runs (earliest covering run), or -1 if none covers it. */
    static int materialAt(int[] runs, int y) {
        for (int k = 0; k < runs.length; k += 3) {
            if (y >= runs[k] && y <= runs[k + 1]) return runs[k + 2];
        }
        return -1;
    }

    static int bottom(int[] runs) {
        int b = Integer.MAX_VALUE;
        for (int k = 0; k < runs.length; k += 3) b = Math.min(b, runs[k]);
        return b;
    }

    static int top(int[] runs) {
        int t = Integer.MIN_VALUE;
        for (int k = 0; k < runs.length; k += 3) t = Math.max(t, runs[k + 1]);
        return t;
    }
}
