package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;

import java.util.Arrays;

/**
 * The rock layers of one column: an ordered list of rocks, each from its bottom y up to the next layer's bottom, the
 * lowest reaching down forever and the highest up forever. Built top-down from a rock sequence, then intrusions
 * (plutons, dikes, salt domes...) are painted over it. Immutable once built.
 */
public final class Strata {
    // ascending: layer k covers [bottoms[k], bottoms[k + 1] - 1]; bottoms[0] is Integer.MIN_VALUE
    private final int[] bottoms;
    private final byte[] rocks;

    private Strata(int[] bottoms, byte[] rocks) {
        this.bottoms = bottoms;
        this.rocks = rocks;
    }

    /** A single rock all the way down. */
    public static Strata of(RockType rock) {
        return new Strata(new int[]{Integer.MIN_VALUE}, new byte[]{(byte) rock.ordinal()});
    }

    /** Rock index (see {@link RockType#byIndex}) at height {@code y}. */
    public int rockAt(int y) {
        for (int k = bottoms.length - 1; k > 0; k--) {
            if (y >= bottoms[k]) return rocks[k];
        }
        return rocks[0];
    }

    /** The rock filling all of {@code minY..maxY}, or -1 if the range crosses a layer boundary. */
    public int uniformRock(int minY, int maxY) {
        for (int k = bottoms.length - 1; k >= 0; k--) {
            if (maxY >= bottoms[k]) return minY >= bottoms[k] ? rocks[k] : -1;
        }
        return -1;
    }

    public int layers() {
        return rocks.length;
    }

    /** {@code upper}'s rocks from {@code y} up, {@code lower}'s below it: one body of rock lying over another. */
    public static Strata splice(Strata upper, Strata lower, int y) {
        int[] b = new int[upper.bottoms.length + lower.bottoms.length + 1];
        byte[] r = new byte[b.length];
        int m = 0;
        for (int k = 0; k < lower.bottoms.length && lower.bottoms[k] < y; k++) {
            b[m] = lower.bottoms[k];
            r[m++] = lower.rocks[k];
        }
        byte atY = (byte) upper.rockAt(y);
        if (m == 0 || r[m - 1] != atY) {
            b[m] = m == 0 ? Integer.MIN_VALUE : y;
            r[m++] = atY;
        }
        for (int k = 0; k < upper.bottoms.length; k++) {
            if (upper.bottoms[k] <= y) continue;
            if (r[m - 1] == upper.rocks[k]) continue;
            b[m] = upper.bottoms[k];
            r[m++] = upper.rocks[k];
        }
        return new Strata(Arrays.copyOf(b, m), Arrays.copyOf(r, m));
    }

    /** Builds a column from the top down, then paints intrusions. */
    public static final class Builder {
        private int[] bottoms = new int[16];
        private byte[] rocks = new byte[16];
        private int n;
        // while adding top-down, units are collected in descending order and flipped on first paint/build
        private boolean descending = true;
        private int lastBottom = Integer.MAX_VALUE;

        /** Adds the next unit below those so far, reaching down to {@code bottom} (inclusive). */
        public Builder down(RockType rock, int bottom) {
            if (!descending) throw new IllegalStateException("units must be added before painting");
            bottom = Math.min(bottom, lastBottom);
            if (bottom == lastBottom && n > 0) return this; // zero thickness
            ensure(n + 1);
            bottoms[n] = bottom;
            rocks[n] = (byte) rock.ordinal();
            n++;
            lastBottom = bottom;
            return this;
        }

        /** The last unit, reaching down forever. */
        public Builder rest(RockType rock) {
            ensure(n + 1);
            bottoms[n] = Integer.MIN_VALUE;
            rocks[n] = (byte) rock.ordinal();
            n++;
            lastBottom = Integer.MIN_VALUE;
            flip();
            return this;
        }

        /** The rock currently at {@code y} (after {@link #rest}). */
        public int rockAt(int y) {
            flip();
            for (int k = n - 1; k > 0; k--) if (y >= bottoms[k]) return rocks[k];
            return rocks[0];
        }

        /** Replaces everything in {@code lo..hi} with {@code rock}. */
        public Builder paint(int lo, int hi, RockType rock) {
            return paint(lo, hi, rock.ordinal());
        }

        Builder paint(int lo, int hi, int rock) {
            flip();
            if (hi < lo) return this;
            // sweep the layers bottom-up: keep each layer's parts below lo and above hi, insert the painted range once
            int[] nb = new int[n + 2];
            byte[] nr = new byte[n + 2];
            int m = 0;
            boolean placed = false;
            for (int k = 0; k < n; k++) {
                long bottom = bottoms[k], top = k + 1 < n ? bottoms[k + 1] - 1L : Long.MAX_VALUE;
                if (bottom <= lo - 1L) {
                    nb[m] = (int) bottom;
                    nr[m++] = rocks[k];
                }
                if (!placed && top >= lo) {
                    nb[m] = m == 0 ? Integer.MIN_VALUE : lo;
                    nr[m++] = (byte) rock;
                    placed = true;
                }
                if (top >= hi + 1L) {
                    nb[m] = (int) Math.max(bottom, hi + 1L);
                    nr[m++] = rocks[k];
                }
                if (m + 3 > nb.length) {
                    nb = Arrays.copyOf(nb, nb.length * 2);
                    nr = Arrays.copyOf(nr, nr.length * 2);
                }
            }
            bottoms = nb;
            rocks = nr;
            n = m;
            return this;
        }

        public Strata build() {
            flip();
            // merge neighbours of the same rock
            int[] b = new int[n];
            byte[] r = new byte[n];
            int m = 0;
            for (int k = 0; k < n; k++) {
                if (m > 0 && r[m - 1] == rocks[k]) continue;
                if (m > 0 && bottoms[k] <= b[m - 1]) {
                    r[m - 1] = rocks[k]; // empty layer below: replace it
                    continue;
                }
                b[m] = bottoms[k];
                r[m++] = rocks[k];
            }
            b[0] = Integer.MIN_VALUE;
            return new Strata(Arrays.copyOf(b, m), Arrays.copyOf(r, m));
        }

        private void flip() {
            if (!descending) return;
            descending = false;
            // collected top-down with each unit's bottom: reverse into ascending bottoms
            for (int i = 0, j = n - 1; i < j; i++, j--) {
                int tb = bottoms[i];
                bottoms[i] = bottoms[j];
                bottoms[j] = tb;
                byte tr = rocks[i];
                rocks[i] = rocks[j];
                rocks[j] = tr;
            }
        }

        private void ensure(int size) {
            if (size > bottoms.length) {
                bottoms = Arrays.copyOf(bottoms, size * 2);
                rocks = Arrays.copyOf(rocks, size * 2);
            }
        }

    }
}
