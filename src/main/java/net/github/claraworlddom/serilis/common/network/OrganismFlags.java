package net.github.claraworlddom.serilis.common.network;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.github.claraworlddom.serilis.common.organisms.BodyState;
import net.github.claraworlddom.serilis.common.organisms.Genome;
import net.github.claraworlddom.serilis.common.organisms.Phenotype;
import net.github.claraworlddom.serilis.common.organisms.Population;

/**
 * The flags byte of an organism's record in {@link OrganismsPayload} (byte 12), for drawing and for the organisms'
 * sounds: dead; the cilia's beat (bits 1-2: 0 still .. 3 hard); food taken into the stomach in the last moments; a
 * blind gut expelling; a mostly watery (jelly) body; a mineral skeleton; muscles contracting (a stroke being made). Until
 * network protocol 10 the byte held only the dead flag (as 0 or 1). Pure Java, so it can be tested without the game.
 * <p>
 * Why contraction is sent rather than read from the drawn parts: the parts' offsets and orientations are quantised (1/256
 * block, 1/127), and a slow muscle (3 s to contract) moves a part less in one snapshot than that rounding does as the body
 * drifts and turns, so the client can't tell a stroke from noise.
 */
public final class OrganismFlags {
    public static final int FLAG_DEAD = 1, CILIA_SHIFT = 1, CILIA_MASK = 3 << CILIA_SHIFT, FLAG_FEEDING = 1 << 3, FLAG_EXPELLING = 1 << 4,
            FLAG_JELLY = 1 << 5, FLAG_MINERAL = 1 << 6, FLAG_CONTRACTING = 1 << 7;

    private OrganismFlags() {
    }

    /** Cilia beat level 0-3 from beat × power × ciliated surface (0 off, beyond 0.4 hard). */
    public static int ciliaLevel(float beat) {
        return beat < 0.05f ? 0 : beat < 0.2f ? 1 : beat < 0.4f ? 2 : 3;
    }

    /** The flags byte. */
    public static byte flags(boolean dead, int ciliaLevel, boolean feeding, boolean expelling, boolean jelly, boolean mineral, boolean contracting) {
        return (byte) ((dead ? FLAG_DEAD : 0) | Math.clamp(ciliaLevel, 0, 3) << CILIA_SHIFT | (feeding ? FLAG_FEEDING : 0)
                | (expelling ? FLAG_EXPELLING : 0) | (jelly ? FLAG_JELLY : 0) | (mineral ? FLAG_MINERAL : 0) | (contracting ? FLAG_CONTRACTING : 0));
    }

    /**
     * An organism's flags: dead (nothing else then), how hard its cilia beat (none out of the water), whether it just
     * swallowed food ({@code tracker}), whether its blind gut is expelling, whether its body is mostly water (less than
     * half living tissue), whether it has a skeleton (over 2% of its volume mineral), and whether its muscles are
     * contracting (their summed activation rising).
     */
    public static byte of(Population p, int i, Phenotype form, Tracker tracker) {
        if (p.dead(i)) return flags(true, 0, false, false, false, false, false);
        boolean wet = !p.outOfWater(i);
        float beat = wet ? p.node(i, Genome.OUT_CILIA) * (float) p.genome(i).trait(Genome.Trait.CILIA_POWER) * Math.min(1.5f, form.ciliated()) : 0;
        long id = p.id(i), time = p.time();
        boolean fed = tracker.fed(id, p.gut(i), time);
        BodyState body = p.body(i);
        float activity = 0;
        if (body != null) for (int k = 0; k < body.body().parts(); k++) activity += Math.abs(body.muscle(k));
        boolean contracting = body != null && tracker.contracting(id, activity, time);
        return flags(false, ciliaLevel(beat), fed, p.gutPhase(i) == 2, form.living() < 0.5f, form.mineralVolume() > 0.02f, contracting);
    }

    /**
     * What each organism had when last seen and when it last rose (game time): its stomach contents (food just
     * swallowed, by grazing or engulfing) and its muscles' summed activation (a contraction). Asking twice in a tick (two
     * players) gives the same answer.
     */
    public static final class Tracker {
        /** A rise in summed activation, per snapshot, that counts as contracting (a muscle ramps up over 3 s or more). */
        static final float CONTRACTION = 0.015f;
        private final Long2FloatOpenHashMap gut = new Long2FloatOpenHashMap(), activity = new Long2FloatOpenHashMap();
        private final Long2LongOpenHashMap fedAt = new Long2LongOpenHashMap(), contractedAt = new Long2LongOpenHashMap();
        private long clearedAt;

        private void forget(long time) {
            if (time - clearedAt > 1200) {
                // forget organisms no longer seen (one missed event at worst)
                gut.clear();
                activity.clear();
                fedAt.clear();
                contractedAt.clear();
                clearedAt = time;
            }
        }

        /** Whether food went into the stomach within the last two snapshots. */
        public boolean fed(long id, float now, long time) {
            forget(time);
            float last = gut.getOrDefault(id, Float.NaN);
            if (now > last + 1e-6f) fedAt.put(id, time);
            gut.put(id, now);
            return !Float.isNaN(last) && time - fedAt.getOrDefault(id, Long.MIN_VALUE / 2) <= 8;
        }

        /** Whether the muscles' summed activation rose since the last snapshot. */
        public boolean contracting(long id, float now, long time) {
            forget(time);
            float last = activity.getOrDefault(id, Float.NaN);
            if (now > last + CONTRACTION) contractedAt.put(id, time);
            activity.put(id, now);
            return !Float.isNaN(last) && contractedAt.getOrDefault(id, Long.MIN_VALUE / 2) == time;
        }
    }
}
