package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.common.world.HeatSolver.Product;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;

/**
 * Molten rock meeting water (pure: the world gives the facts, {@code MeltWaterEffects} acts on the answer). The heat
 * field decides <i>whether</i> melt was quenched (its cooling rate as it froze, {@link HeatSolver#product}); this decides
 * <i>what</i> quenched melt becomes from how it met the water, as at real lava-water contacts:
 * <ul>
 *     <li><b>Silicic melt</b> (dacitic, rhyolitic) quenches to obsidian, in water or air.</li>
 *     <li><b>In air</b>, quenched mafic and intermediate melt is a glassy rind: glassy basalt (tachylite).</li>
 *     <li><b>Gentle entry under water</b> (melt that stands still: a source, an oozing toe) at least a block down:
 *     basaltic melt buds <b>pillows</b>, rounded lobes with glassy rims (as on every mid-ocean ridge and off Hawaii's
 *     submarine flows, where lava arrives slowly and the water's weight holds the steam film down). Viscous
 *     andesitic melt cracks into fragments instead (subaqueous andesite flows are mostly autobreccia and
 *     hyaloclastite).</li>
 *     <li><b>At the surface</b> (water beside it but not over it), gentle melt gets a glassy rind.</li>
 *     <li><b>Fast entry</b> (advancing, flowing melt) shatters as it is chilled: <b>hyaloclastite</b>, a pile of glass
 *     shards and granules (quench fragmentation: the rind cools, contracts and spalls faster than it can form;
 *     Hawaiian lava deltas are built of it).</li>
 *     <li><b>Littoral explosions</b>: fast melt pouring into shallow water (at most {@link #SHALLOW} blocks over the
 *     contact) now and then traps water, flashes it to steam and bursts, throwing out fragments (the bench collapses
 *     and "littoral cones" of Kilauea's ocean entries; Mattox and Mangan 1997). Deeper water's weight suppresses it.
 *     Runny, hot basaltic melt bursts most; stiffer, cooler andesitic melt half as often; silicic melt in this
 *     model doesn't flow fast enough to.</li>
 * </ul>
 * Runtime behaviour only: world generation and its checksums are untouched.
 */
public final class MeltWater {
    /** Water this deep (blocks over the contact) or shallower lets a burst of steam out: littoral explosions. */
    public static final int SHALLOW = 2;
    /** Chance a block of fast basaltic melt quenching in shallow water bursts (andesitic: half). */
    public static final double BURST_CHANCE = 0.2;

    private MeltWater() {
    }

    /** What quenched melt becomes, and the chance it bursts in a littoral explosion. */
    public record Outcome(Product product, double burstChance) {
    }

    /**
     * @param c       the melt's composition
     * @param product what the heat field made of it by its cooling rate
     * @param wet     water touches it
     * @param flowing it was advancing (flowing melt, not a standing source)
     * @param depth   water over the contact (blocks above the melt's top in the water beside or over it; 0 at the surface)
     */
    public static Outcome quench(MagmaComposition c, Product product, boolean wet, boolean flowing, int depth) {
        boolean quenched = product == Product.OBSIDIAN || product == Product.GLASSY || product == Product.PILLOW
                || product == Product.HYALOCLASTITE;
        if (!quenched) return new Outcome(product, 0);
        if (silicic(c)) return new Outcome(Product.OBSIDIAN, 0);
        if (!wet) return new Outcome(Product.GLASSY, 0);
        if (flowing) return new Outcome(Product.HYALOCLASTITE, depth <= SHALLOW ? BURST_CHANCE * fluidity(c) : 0);
        if (depth < 1) return new Outcome(Product.GLASSY, 0);
        return new Outcome(c == MagmaComposition.BASALTIC ? Product.PILLOW : Product.HYALOCLASTITE, 0);
    }

    public static boolean silicic(MagmaComposition c) {
        return c == MagmaComposition.DACITIC || c == MagmaComposition.RHYOLITIC;
    }

    /** How readily a composition flows fast and hot enough to burst: basaltic 1, andesitic 0.5, silicic 0. */
    static double fluidity(MagmaComposition c) {
        return switch (c) {
            case BASALTIC -> 1;
            case ANDESITIC -> 0.5;
            default -> 0;
        };
    }
}
