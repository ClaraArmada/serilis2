package net.github.claraworlddom.serilis.client.organisms;

/**
 * The organisms' sounds without Minecraft: what each kind of sound is, how loud, high and far-reaching it is for a
 * body's size, which organisms are listened to (the nearest few), how many sounds may play at once, and when a stroke
 * starts. {@link OrganismSounds} plays them. All of it is allocation-free once built.
 * <p>
 * Size sets loudness and pitch as it does for real sound sources: a small body moves little water and resonates high, a
 * large one moves more and lower (a struck object's pitch goes roughly as 1/size; here more gently, so the range fits
 * Minecraft's 0.5-2 pitch). Small ones are heard only from a few blocks away.
 */
public final class OrganismSoundRules {
    /** Ticks between the server's snapshots (as {@code OrganismEvents.SYNC_INTERVAL}). */
    public static final int SNAPSHOT_TICKS = 4;
    /**
     * Sound crossing the water's surface: water and air differ about 3600 times in acoustic impedance, so almost all of
     * it is reflected (about 30 dB lost). Kept a little audible (−20 dB) so a player above the water still notices life.
     */
    public static final float THROUGH_SURFACE = 0.1f;

    /** A kind of sound: its file name, about how long it plays (ticks), how loud it is relative to others, how often one organism may make it. */
    public enum Kind {
        /** Cilia beating: a soft, fluttering hiss (thousands of cilia in metachronal waves, 10-40 beats a second). */
        CILIA("cilia", 24, 0.3f, 18),
        /** A muscle stroke: water pushed, a dull thump. */
        STROKE("stroke", 10, 1f, 16),
        /** A jelly body's stroke: slower, softer, duller (a bell's pulse). */
        STROKE_SOFT("stroke_soft", 16, 0.75f, 20),
        /** Mineral parts knocking as a stroke snaps a jointed skeleton: small, bright clicks. */
        CLICK("click", 4, 0.55f, 12),
        /** A stroke running down many repeated units: a ripple of tiny strokes. */
        RIPPLE("ripple", 22, 0.8f, 24),
        /** Crawling or stretching on the floor: a faint scrape. */
        SCRAPE("scrape", 18, 0.45f, 30),
        /** Food taken in: a wet squelch and suck. */
        SQUELCH("squelch", 8, 0.7f, 40),
        /** Another organism engulfed: a deeper gulp. */
        GULP("gulp", 12, 1.1f, 20),
        /** A few bubbles: rising, quickly fading blips. */
        BUBBLE("bubble", 6, 0.45f, 80),
        /** Crossing the water's surface, or bobbing at it: a plop. */
        PLOP("plop", 6, 0.8f, 16);

        public final String path;
        public final int ticks, cooldown;
        public final float loudness;

        Kind(String path, int ticks, float loudness, int cooldown) {
            this.path = path;
            this.ticks = ticks;
            this.loudness = loudness;
            this.cooldown = cooldown;
        }
    }

    static final int KINDS = Kind.values().length;

    private OrganismSoundRules() {
    }

    // ---------------------------------------------------------------- size

    /** Loudness of a body of this size (blocks) at the source, before distance: about size^1.2, 0.2 for a 0.15-block blob. */
    public static float gain(float size) {
        return Math.clamp(0.2f * (float) Math.pow(Math.max(size, 1e-3f) / 0.15f, 1.2), 0.05f, 0.8f);
    }

    /** Playback pitch for a body of this size: 1 at 0.3 blocks, higher for smaller, lower for bigger (0.5-2). */
    public static float pitch(float size) {
        return Math.clamp((float) Math.pow(0.3f / Math.max(size, 1e-3f), 0.35), 0.5f, 2f);
    }

    /** How far (blocks) a body of this size is heard: about 4 blocks for a 0.15-block blob, 12 for a big body. */
    public static float range(float size) {
        return Math.clamp(2 + 12 * size, 2.5f, 14f);
    }

    /** Fading with distance within the range: flat near, falling to nothing at its edge. */
    public static float fade(float distance, float range) {
        if (distance >= range) return 0;
        float r = distance / range;
        return 1 - r * r;
    }

    /**
     * The volume to play a sound at: its kind's loudness × the body's gain × how strongly it is made (0..1+) × fading
     * with distance × the setting; 0 out of range.
     */
    public static float volume(Kind kind, float size, float distance, float intensity, float setting) {
        return Math.clamp(kind.loudness * gain(size) * intensity * fade(distance, range(size)) * setting, 0f, 1f);
    }

    // ---------------------------------------------------------------- characteristics

    /**
     * The stroke a body makes: many repeated units ripple, a jelly body pulses softly, otherwise a stroke (a skeleton
     * adds clicks, see {@link #clicks}).
     */
    public static Kind strokeKind(boolean jelly, int mostUnits) {
        if (mostUnits >= 6) return Kind.RIPPLE;
        return jelly ? Kind.STROKE_SOFT : Kind.STROKE;
    }

    /** Whether a stroke also clicks: a mineral skeleton that isn't jelly. */
    public static boolean clicks(boolean mineral, boolean jelly) {
        return mineral && !jelly;
    }

    /** Timbre's pitch shift: jelly duller (lower), mineral brighter (higher). */
    public static float timbrePitch(boolean jelly, boolean mineral) {
        return (jelly ? 0.85f : 1f) * (mineral ? 1.12f : 1f);
    }

    // ---------------------------------------------------------------- strokes

    /**
     * How strongly a stroke is made, for its volume: more parts move more water (0.7 for a body of two parts, 1.3 at
     * eight or more).
     */
    public static float strokeIntensity(int parts) {
        return Math.clamp(0.5f + 0.1f * parts, 0.7f, 1.3f);
    }

    // ---------------------------------------------------------------- the nearest organisms

    /** The nearest few organisms within a range of the listener, nearest first, found without allocating. */
    public static final class Nearest {
        public final int capacity;
        public final int[] index;
        public final float[] distance2;
        public int count;

        public Nearest(int capacity) {
            this.capacity = capacity;
            index = new int[capacity];
            distance2 = new float[capacity];
        }

        /**
         * Picks from {@code count} organisms at {@code xyz} (x, y, z each) the {@code k} (at most the capacity) nearest
         * within {@code range} of (cx, cy, cz); a max-heap of the best so far, then sorted nearest first.
         */
        public int select(double[] xyz, int count, double cx, double cy, double cz, double range, int k) {
            k = Math.min(k, capacity);
            this.count = 0;
            if (k <= 0) return 0;
            float limit = (float) (range * range);
            for (int i = 0; i < count; i++) {
                double dx = xyz[i * 3] - cx;
                if (dx > range || dx < -range) continue;
                double dz = xyz[i * 3 + 2] - cz;
                if (dz > range || dz < -range) continue;
                double dy = xyz[i * 3 + 1] - cy;
                float d2 = (float) (dx * dx + dy * dy + dz * dz);
                if (d2 > limit) continue;
                if (this.count < k) {
                    // add and sift up
                    int at = this.count++;
                    while (at > 0) {
                        int parent = (at - 1) >> 1;
                        if (distance2[parent] >= d2) break;
                        distance2[at] = distance2[parent];
                        index[at] = index[parent];
                        at = parent;
                    }
                    distance2[at] = d2;
                    index[at] = i;
                } else if (d2 < distance2[0]) {
                    // replace the farthest and sift down
                    int at = 0;
                    while (true) {
                        int child = 2 * at + 1;
                        if (child >= k) break;
                        if (child + 1 < k && distance2[child + 1] > distance2[child]) child++;
                        if (distance2[child] <= d2) break;
                        distance2[at] = distance2[child];
                        index[at] = index[child];
                        at = child;
                    }
                    distance2[at] = d2;
                    index[at] = i;
                }
            }
            // nearest first (insertion sort: a few dozen at most)
            for (int a = 1; a < this.count; a++) {
                float d = distance2[a];
                int idx = index[a], b = a - 1;
                while (b >= 0 && distance2[b] > d) {
                    distance2[b + 1] = distance2[b];
                    index[b + 1] = index[b];
                    b--;
                }
                distance2[b + 1] = d;
                index[b + 1] = idx;
            }
            return this.count;
        }
    }

    // ---------------------------------------------------------------- the budget

    /** At most {@code cap} organism sounds playing at once, and at most {@code perTick} started in one tick. */
    public static final class Budget {
        private final long[] ends;
        private final int perTick;
        private int cap;
        private long tick = Long.MIN_VALUE;
        private int started;

        public Budget(int maxCap, int perTick) {
            ends = new long[maxCap];
            cap = maxCap;
            this.perTick = perTick;
        }

        public void setCap(int cap) {
            this.cap = Math.clamp(cap, 0, ends.length);
        }

        /** Takes a place for a sound of {@code ticks} starting now, if there is one. */
        public boolean tryStart(long now, int ticks) {
            if (now != tick) {
                tick = now;
                started = 0;
            }
            if (started >= perTick) return false;
            for (int s = 0; s < cap; s++) {
                if (ends[s] <= now) {
                    ends[s] = now + Math.max(1, ticks);
                    started++;
                    return true;
                }
            }
            return false;
        }

        /** Sounds still playing. */
        public int playing(long now) {
            int n = 0;
            for (int s = 0; s < cap; s++) if (ends[s] > now) n++;
            return n;
        }

        public void clear() {
            java.util.Arrays.fill(ends, 0);
            started = 0;
        }
    }

    // ---------------------------------------------------------------- what each listened-to organism was doing

    /**
     * A fixed table of the organisms being listened to (by id), with what they were doing at the last snapshot and
     * when each kind of sound may next come from them. An organism not seen for a while gives up its place to the next
     * (the least recently seen goes first).
     */
    public static final class Voices {
        /** Quiet snapshots (a second) before a contraction counts as a new stroke. */
        public static final int REARM = 5;
        public final int capacity;
        final int[] id;
        final long[] seen;
        /** Whether the slot has been seen at least once since it was taken (no edges on the first look). */
        final boolean[] known;
        /** Snapshots since the muscles last contracted (up to {@link #REARM}). */
        final byte[] quiet;
        final byte[] flags;
        final boolean[] wet;
        final float[] eversion;
        final float[] vy;
        final long[] next;

        public Voices(int capacity) {
            this.capacity = capacity;
            id = new int[capacity];
            seen = new long[capacity];
            java.util.Arrays.fill(seen, Long.MIN_VALUE);
            known = new boolean[capacity];
            quiet = new byte[capacity];
            flags = new byte[capacity];
            wet = new boolean[capacity];
            eversion = new float[capacity];
            vy = new float[capacity];
            next = new long[capacity * KINDS];
        }

        /** The slot for an organism, taking the least recently seen one if it has none. */
        public int slot(int organism, long now) {
            int oldest = 0;
            for (int s = 0; s < capacity; s++) {
                if (seen[s] != Long.MIN_VALUE && id[s] == organism) {
                    seen[s] = now;
                    return s;
                }
                if (seen[s] < seen[oldest]) oldest = s;
            }
            int s = oldest;
            id[s] = organism;
            seen[s] = now;
            known[s] = false;
            quiet[s] = 0;
            flags[s] = 0;
            eversion[s] = 0;
            vy[s] = 0;
            // (a newcomer doesn't make every sound at once: its first ones are spread a little)
            for (int k = 0; k < KINDS; k++) next[s * KINDS + k] = now + ((organism * 31 + k * 7) & 15);
            return s;
        }

        public boolean ready(int slot, Kind kind, long now) {
            return now >= next[slot * KINDS + kind.ordinal()];
        }

        public void cool(int slot, Kind kind, long now, int ticks) {
            next[slot * KINDS + kind.ordinal()] = now + ticks;
        }

        /** Whether this organism was being listened to (and seen at or after {@code since}). */
        public int find(int organism, long since) {
            for (int s = 0; s < capacity; s++) if (seen[s] >= since && seen[s] != Long.MIN_VALUE && id[s] == organism) return s;
            return -1;
        }

        /**
         * Records whether a body's muscles are contracting and says whether a stroke starts with it: the first snapshot
         * of a contraction after at least {@link #REARM} quiet ones (one sound per stroke however long it takes, and one
         * for a wave of joints contracting one after another down a body).
         */
        public boolean stroke(int slot, boolean contracting) {
            if (!contracting) {
                if (quiet[slot] < REARM) quiet[slot]++;
                return false;
            }
            boolean starts = quiet[slot] >= REARM;
            quiet[slot] = 0;
            return starts;
        }

        public void clear() {
            java.util.Arrays.fill(seen, Long.MIN_VALUE);
        }
    }
}
