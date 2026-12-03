package net.github.claraworlddom.serilis.common.organisms;

/**
 * Postzygotic isolation (3 December 2026): how well a cross between two genomes {@code d} apart
 * ({@link Genome#distance}) does, against the compatibility threshold {@code T} (beyond which gametes don't fuse at
 * all). Real hybrids lose fertility, then viability, as their parents diverge: Dobzhansky-Muller incompatibilities,
 * gene pairs that work in their own lineage but clash when brought together, accumulate faster than linearly with
 * divergence (Orr 1995, "the snowball effect"), and hybrid sterility arises before hybrid inviability (Coyne and Orr
 * 1989; Haldane's rule). Both curves are flat for close relatives and fall steeply towards the threshold, where they
 * reach zero: the line where reproduction fails is the same line {@link SpeciesBook} counts species by.
 * <ul>
 *     <li><b>Fertility</b> of the offspring: {@code 1 - (d/T)^4}: 0.94 at half the threshold, 0.68 at three
 *     quarters, 0 at the threshold. A hybrid's gametes fuse successfully only with this chance (an asexual
 *     descendant keeps it).</li>
 *     <li><b>Viability</b> of the zygote: {@code 1 - (d/T)^8}: 1.0 at half the threshold, 0.90 at three quarters;
 *     a zygote that fails dies at once, its energy to the water.</li>
 * </ul>
 */
public final class Hybrids {
    private Hybrids() {
    }

    /** The share of a hybrid's gametes that work, for parents {@code d} apart (threshold {@code t}). */
    public static float fertility(float d, float t) {
        if (t <= 0 || d >= t) return 0;
        float x = d / t, x2 = x * x;
        return 1 - x2 * x2;
    }

    /** The chance a zygote from gametes {@code d} apart develops at all. */
    public static float viability(float d, float t) {
        if (t <= 0 || d >= t) return 0;
        float x = d / t, x2 = x * x, x4 = x2 * x2;
        return 1 - x4 * x4;
    }
}
