package net.github.claraworlddom.serilis.common.world.geology;

/**
 * Decay of dead organic matter by microbes (bacteria and archaea: passive, everywhere) and fungi (the mould on
 * detritus). Pure Java, shared by corpses ({@code Population}), detritus blocks and tests.
 * <ul>
 *     <li><b>Temperature</b>: a Q10 of 2 about 20 °C (microbial respiration roughly doubles every 10 °C; Davidson
 *     and Janssens 2006, Nature 440, 165), slowing to a crawl in the cold.</li>
 *     <li><b>Oxygen</b>: aerobic decay is fast; without oxygen, sulfate reducers and fermenters carry on at about a
 *     third of the rate (anaerobic decay is slow: why organic matter survives in anoxic muds and becomes black shale).</li>
 *     <li><b>Fungi</b>: where mould has taken hold, decay runs {@link #FUNGI} times faster (their enzymes break down
 *     what bacteria leave).</li>
 * </ul>
 */
public final class Decomposition {
    public static final double Q10 = 2, REFERENCE_C = 20;
    /** The rate in water with no oxygen, as a share of the aerobic rate. */
    public static final double ANAEROBIC = 1 / 3.0;
    /** Oxygen (share of saturation) above which decay is fully aerobic. */
    public static final double AEROBIC_SHARE = 0.2;
    /** How much faster mould (simple fungi) makes it. */
    public static final double FUNGI = 5;
    /**
     * Share of a corpse's food the microbes use up over its lifetime (the rest is what scavengers can still eat and
     * what settles as detritus). Half is respired (using oxygen), half leaks out as dissolved organic matter.
     */
    public static final double CORPSE_MICROBE_SHARE = 0.5;
    /** A corpse's lifetime at the reference rate: ticks for the smallest (3 minutes) and the most (a game day). */
    public static final int CORPSE_MIN_TICKS = 3600, CORPSE_MAX_TICKS = 24000;

    private Decomposition() {
    }

    /** Relative rate from temperature (1 at 20 °C, 0.25 at 0 °C, 2 at 30 °C; clamped to -10..40 °C). */
    public static double temperatureFactor(double celsius) {
        return Math.pow(Q10, (Math.clamp(celsius, -10, 40) - REFERENCE_C) / 10);
    }

    /** Relative rate from the water's oxygen (share of saturation; 1 out of water): {@link #ANAEROBIC} with none. */
    public static double oxygenFactor(double oxygenShare) {
        return ANAEROBIC + (1 - ANAEROBIC) * Math.clamp(oxygenShare / AEROBIC_SHARE, 0, 1);
    }

    /** The microbes' rate here, relative to aerobic decay at 20 °C. */
    public static double rate(double celsius, double oxygenShare) {
        return temperatureFactor(celsius) * oxygenFactor(oxygenShare);
    }

    /**
     * Ticks a corpse lasts at the reference rate (aerobic, 20 °C) before what is left of it becomes detritus: bigger
     * bodies last longer (a small carcass is gone in minutes, a big one lasts about a day), so scavengers can find them.
     */
    public static int corpseLifetime(float size) {
        return (int) Math.clamp(CORPSE_MIN_TICKS + 22000.0 * size, CORPSE_MIN_TICKS, CORPSE_MAX_TICKS);
    }

    /** What compacted organic matter becomes (see {@link #lithify}). */
    public enum Sediment {
        /** Organic-rich mud laid down without oxygen: black shale. */
        BLACK_SHALE,
        /** Organic mud buried under oxygenated water: mudstone (claystone). */
        MUDSTONE,
        /** Organic matter among carbonate (stromatolite and shell debris): limestone, dolomite in barren worlds. */
        CARBONATE,
        /** Plant matter buried on land, waterlogged and airless: peat. */
        PEAT
    }

    /**
     * What a buried or long-drowned pile of detritus compacts into: among carbonate it binds into limestone; under
     * water short of oxygen it becomes black shale, under oxygenated water mudstone; on land peat.
     */
    public static Sediment lithify(boolean underWater, boolean anoxic, boolean carbonate) {
        if (carbonate) return Sediment.CARBONATE;
        if (!underWater) return Sediment.PEAT;
        return anoxic ? Sediment.BLACK_SHALE : Sediment.MUDSTONE;
    }
}
