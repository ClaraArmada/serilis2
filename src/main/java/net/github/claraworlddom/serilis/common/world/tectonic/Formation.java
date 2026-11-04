package net.github.claraworlddom.serilis.common.world.tectonic;

/** Compact provenance, separate from material. Orders are relative generation events, not geological dates.
 * One packed long per interval retains identity through facies changes and thermal alteration. */
public final class Formation {
    public enum Origin { UNKNOWN, SEDIMENTARY, BASEMENT, INTRUSIVE, VOLCANIC, MINERALIZED }
    private Formation() {}

    static long id(long province, Origin origin, int order, int unit) {
        long hash = TerrainNoise.mix(province ^ unit * 0x9E3779B97F4A7C15L) & 0x000FFFFFFFFFFFFFL;
        return ((long) order & 255) << 56 | (long) origin.ordinal() << 52 | hash;
    }

    public static Origin origin(long id) { return Origin.values()[(int) (id >>> 52 & 15)]; }
    public static int order(long id) { return (int) (id >>> 56); }
}
