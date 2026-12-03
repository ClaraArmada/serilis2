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
    private final long[] formations;

    private Strata(int[] bottoms, byte[] rocks, long[] formations) {
        this.bottoms = bottoms;
        this.rocks = rocks;
        this.formations = formations;
    }

    /** A single rock all the way down. */
    public static Strata of(RockType rock) {
        return new Strata(new int[]{Integer.MIN_VALUE}, new byte[]{(byte) rock.ordinal()}, new long[1]);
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
            if (maxY < bottoms[k]) continue;
            int rock = rocks[k];
            while (k > 0 && minY < bottoms[k]) if (rocks[--k] != rock) return -1;
            return rock;
        }
        return -1;
    }

    public int layers() {
        return rocks.length;
    }

    /** Conservative palette query without sampling each block or exposing the interval arrays. */
    public boolean anyRock(int minY,int maxY,java.util.function.IntPredicate predicate) {
        for(int k=bottoms.length-1;k>=0;k--) {
            long top=k+1<bottoms.length?bottoms[k+1]-1L:Integer.MAX_VALUE;
            if(bottoms[k]<=maxY && top>=minY && predicate.test(rocks[k]&255))return true;
        }
        return false;
    }

    /**
     * This column in a barren world: everything plants and animals make is something else. Shell and reef limestone
     * becomes dolomite (microbial and chemical carbonate), chalk and siliceous ooze (chert outside the ancient
     * packages) become pelagic claystone, coal becomes shale, and its metamorphic forms slate and phyllite.
     */
    Strata barren(int ancientOrder) {
        byte[] mapped = rocks.clone();
        boolean changed = false;
        for (int k = 0; k < mapped.length; k++) {
            RockType rock = RockType.byIndex(mapped[k] & 255), to = switch (rock) {
                case LIMESTONE -> RockType.DOLOMITE;
                case CHALK -> RockType.CLAYSTONE;
                case CHERT -> Formation.order(formations[k]) == ancientOrder ? rock : RockType.CLAYSTONE;
                case COAL -> RockType.SHALE;
                case ANTHRACITE -> RockType.SLATE;
                case GRAPHITE -> RockType.PHYLLITE;
                default -> rock;
            };
            if (to != rock) {
                mapped[k] = (byte) to.ordinal();
                changed = true;
            }
        }
        return changed ? new Strata(bottoms, mapped, formations) : this;
    }

    /** Lowest y of layer {@code k} (0 is the deepest, reaching down without end). */
    int layerBottom(int k) {
        return bottoms[k];
    }

    /** Highest y of layer {@code k}. */
    int layerTop(int k) {
        return k + 1 < bottoms.length ? bottoms[k + 1] - 1 : Integer.MAX_VALUE;
    }

    int layerRock(int k) {
        return rocks[k] & 255;
    }

    long layerFormation(int k) {
        return formations[k];
    }

    public long formationAt(int y) {
        for (int k = bottoms.length - 1; k > 0; k--) if (y >= bottoms[k]) return formations[k];
        return formations[0];
    }

    /**
     * The layer contact (the bottom y of a layer, i.e. where the rock changes) nearest to {@code y} within
     * {@code range} blocks, or {@link Integer#MIN_VALUE} if there is none: intrusions spread along such surfaces.
     */
    int contactNear(int y, int range) {
        int best = Integer.MIN_VALUE;
        long bestDistance = (long) range + 1;
        for (int k = 1; k < bottoms.length; k++) {
            long d = Math.abs((long) bottoms[k] - y);
            if (d < bestDistance && rocks[k] != rocks[k - 1]) {
                bestDistance = d;
                best = bottoms[k];
            }
        }
        return best;
    }

    /** Contiguous soluble host around y, capped without walking blocks or allocating a voxel volume. */
    int solubleThickness(int y, int cap) {
        int k = rocks.length - 1;
        while (k > 0 && y < bottoms[k]) k--;
        if (!RockType.byIndex(rocks[k]).soluble()) return 0;
        int lo = k, hi = k;
        while (lo > 0 && RockType.byIndex(rocks[lo - 1]).soluble()) lo--;
        while (hi + 1 < rocks.length && RockType.byIndex(rocks[hi + 1]).soluble()) hi++;
        long top = hi + 1 < bottoms.length ? bottoms[hi + 1] : Integer.MAX_VALUE;
        return (int) Math.min(cap, top - bottoms[lo]);
    }

    /** {@code upper}'s rocks from {@code y} up, {@code lower}'s below it: one body of rock lying over another. */
    public static Strata splice(Strata upper, Strata lower, int y) {
        int[] b = new int[upper.bottoms.length + lower.bottoms.length + 1];
        byte[] r = new byte[b.length];
        long[] f = new long[b.length];
        int m = 0;
        for (int k = 0; k < lower.bottoms.length && lower.bottoms[k] < y; k++) {
            b[m] = lower.bottoms[k];
            f[m] = lower.formations[k];
            r[m++] = lower.rocks[k];
        }
        byte atY = (byte) upper.rockAt(y);
        if (m == 0 || r[m - 1] != atY || f[m - 1] != upper.formationAt(y)) {
            b[m] = m == 0 ? Integer.MIN_VALUE : y;
            f[m] = upper.formationAt(y);
            r[m++] = atY;
        }
        for (int k = 0; k < upper.bottoms.length; k++) {
            if (upper.bottoms[k] <= y) continue;
            if (r[m - 1] == upper.rocks[k] && f[m - 1] == upper.formations[k]) continue;
            b[m] = upper.bottoms[k];
            f[m] = upper.formations[k];
            r[m++] = upper.rocks[k];
        }
        return new Strata(Arrays.copyOf(b, m), Arrays.copyOf(r, m), Arrays.copyOf(f, m));
    }

    /** Builds a column from the top down, then paints intrusions. */
    public static final class Builder {
        private int[] bottoms = new int[16];
        private byte[] rocks = new byte[16];
        private long[] formations = new long[16];
        private int n;
        // while adding top-down, units are collected in descending order and flipped on first paint/build
        private boolean descending = true;
        private int lastBottom = Integer.MAX_VALUE;

        /** Adds the next unit below those so far, reaching down to {@code bottom} (inclusive). */
        public Builder down(RockType rock, int bottom) {
            return down(rock, bottom, 0);
        }

        Builder down(RockType rock, int bottom, long formation) {
            if (!descending) throw new IllegalStateException("units must be added before painting");
            bottom = Math.min(bottom, lastBottom);
            if (bottom == lastBottom && n > 0) return this; // zero thickness
            ensure(n + 1);
            bottoms[n] = bottom;
            rocks[n] = (byte) rock.ordinal();
            formations[n] = formation;
            n++;
            lastBottom = bottom;
            return this;
        }

        /** The last unit, reaching down forever. */
        public Builder rest(RockType rock) {
            return rest(rock, 0);
        }

        Builder rest(RockType rock, long formation) {
            ensure(n + 1);
            bottoms[n] = Integer.MIN_VALUE;
            rocks[n] = (byte) rock.ordinal();
            formations[n] = formation;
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
            return paint(lo, hi, rock, 0);
        }

        Builder paint(int lo, int hi, RockType rock, long formation) {
            return paint(lo, hi, rock.ordinal(), formation);
        }

        /** Changes material without erasing the formation or merging distinct beds. */
        Builder alter(int lo, int hi, RockType rock) {
            flip();
            int[] b = Arrays.copyOf(bottoms, n);
            long[] f = Arrays.copyOf(formations, n);
            for (int k = 0; k < b.length; k++) {
                long top = k + 1 < b.length ? b[k + 1] - 1L : Integer.MAX_VALUE;
                if (b[k] <= hi && top >= lo) paint(Math.max(lo, b[k]), (int) Math.min(hi, top), rock.ordinal(), f[k]);
            }
            return this;
        }

        private Builder paint(int lo, int hi, int rock, long formation) {
            flip();
            if (hi < lo) return this;
            // sweep the layers bottom-up: keep each layer's parts below lo and above hi, insert the painted range once
            int[] nb = new int[n + 2];
            byte[] nr = new byte[n + 2];
            long[] nf = new long[n + 2];
            int m = 0;
            boolean placed = false;
            for (int k = 0; k < n; k++) {
                long bottom = bottoms[k], top = k + 1 < n ? bottoms[k + 1] - 1L : Long.MAX_VALUE;
                if (bottom <= lo - 1L) {
                    nb[m] = (int) bottom;
                    nf[m] = formations[k];
                    nr[m++] = rocks[k];
                }
                if (!placed && top >= lo) {
                    nb[m] = m == 0 ? Integer.MIN_VALUE : lo;
                    nf[m] = formation;
                    nr[m++] = (byte) rock;
                    placed = true;
                }
                if (top >= hi + 1L) {
                    nb[m] = (int) Math.max(bottom, hi + 1L);
                    nf[m] = formations[k];
                    nr[m++] = rocks[k];
                }
                if (m + 3 > nb.length) {
                    nb = Arrays.copyOf(nb, nb.length * 2);
                    nr = Arrays.copyOf(nr, nr.length * 2);
                    nf = Arrays.copyOf(nf, nf.length * 2);
                }
            }
            bottoms = nb;
            rocks = nr;
            formations = nf;
            n = m;
            return this;
        }

        public Strata build() {
            flip();
            // merge neighbours of the same rock
            int[] b = new int[n];
            byte[] r = new byte[n];
            long[] f = new long[n];
            int m = 0;
            for (int k = 0; k < n; k++) {
                if (m > 0 && r[m - 1] == rocks[k] && f[m - 1] == formations[k]) continue;
                if (m > 0 && bottoms[k] <= b[m - 1]) {
                    r[m - 1] = rocks[k]; // empty layer below: replace it
                    f[m - 1] = formations[k];
                    continue;
                }
                b[m] = bottoms[k];
                f[m] = formations[k];
                r[m++] = rocks[k];
            }
            b[0] = Integer.MIN_VALUE;
            return new Strata(Arrays.copyOf(b, m), Arrays.copyOf(r, m), Arrays.copyOf(f, m));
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
                long tf = formations[i]; formations[i] = formations[j]; formations[j] = tf;
            }
        }

        private void ensure(int size) {
            if (size > bottoms.length) {
                bottoms = Arrays.copyOf(bottoms, size * 2);
                rocks = Arrays.copyOf(rocks, size * 2);
                formations = Arrays.copyOf(formations, size * 2);
            }
        }

    }
}
