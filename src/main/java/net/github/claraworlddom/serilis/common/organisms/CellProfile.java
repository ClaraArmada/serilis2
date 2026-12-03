package net.github.claraworlddom.serilis.common.organisms;

import java.util.Locale;
import java.util.random.RandomGenerator;

/**
 * What a lineage's cells are like, fixed for the lineage (stored in its genome, never mutated): how they get energy,
 * what bounds them and how they grow. Many early multicellular lineages fit neither plants, fungi nor animals, so the
 * three are independent and any combination can arise (by nucleation from microbial mats, in worlds whose period
 * allows it); most combinations fail on their own, by the rules each one changes.
 * <ul>
 *     <li><b>Trophic mode</b>: {@link Trophic#PHAGOTROPH} takes in whole particles and chunks (a mouth, a stomach,
 *     engulfing, filtering: animals); {@link Trophic#OSMOTROPH} digests outside the body and absorbs what dissolves
 *     (enzymes from the underside into the mat or detritus under it, dissolved organic matter through the whole skin:
 *     fungi, perhaps the vendobionts); {@link Trophic#PHOTOTROPH} lives on light falling on its upper surface (algae,
 *     plants); {@link Trophic#CHEMOTROPH} on reduced chemicals where they seep out (vents, hot springs, nodule
 *     fields), with oxygen to burn them.</li>
 *     <li><b>Wall</b>: {@link Wall#FLEXIBLE} (a membrane: muscles, stretching, cilia and engulfing work; fast, mobile;
 *     dries out) or {@link Wall#RIGID} (a turgor wall, as plants, fungi and most algae have: no contraction, no cilia,
 *     no engulfing; bears load, holds fast against currents, loses water slowly on land).</li>
 *     <li><b>Growth</b>: {@link Growth#DETERMINATE} (towards a body plan, under the network's {@code grow} output:
 *     animals) or {@link Growth#MODULAR} (adds tissue and units whenever nutrients allow, beyond any fixed plan:
 *     plants, mycelial mats, fractal fronds).</li>
 * </ul>
 * Every organism before format -11 is a phagotroph with a flexible membrane and determinate growth. Since format -12 the
 * profile also carries the lineage's {@link Lineage} (the kind of life beyond animals: macroalgae, sponges, slime moulds,
 * lichens...); {@link Lineage#UNSPECIFIED} for animals and nucleated clusters.
 */
public record CellProfile(Trophic trophic, Wall wall, Growth growth, Lineage lineage) {
    public enum Trophic { PHAGOTROPH, OSMOTROPH, PHOTOTROPH, CHEMOTROPH }

    public enum Wall { FLEXIBLE, RIGID }

    public enum Growth { DETERMINATE, MODULAR }

    public CellProfile {
        if (lineage == null) lineage = Lineage.UNSPECIFIED;
    }

    public CellProfile(Trophic trophic, Wall wall, Growth growth) {
        this(trophic, wall, growth, Lineage.UNSPECIFIED);
    }

    /** Animals: what every organism was before cell profiles. */
    public static final CellProfile ANIMAL = new CellProfile(Trophic.PHAGOTROPH, Wall.FLEXIBLE, Growth.DETERMINATE);
    /** Encoded length (floats): format -11 had three (no lineage), -12 four. */
    static final int FIELDS = 4, V11_FIELDS = 3;
    /** Distinct {@link #key}s: 16 profiles for each lineage. */
    public static final int KEYS = 16 * Lineage.values().length;

    public boolean rigid() {
        return wall == Wall.RIGID;
    }

    public boolean modular() {
        return growth == Growth.MODULAR;
    }

    /** Whether it can take in particles at all (a mouth, filtering, engulfing): a phagotroph with a flexible membrane. */
    public boolean ingests() {
        return trophic == Trophic.PHAGOTROPH && wall == Wall.FLEXIBLE;
    }

    /** A uniformly random profile (nucleation). */
    public static CellProfile random(RandomGenerator random) {
        return new CellProfile(Trophic.values()[random.nextInt(Trophic.values().length)], Wall.values()[random.nextInt(2)],
                Growth.values()[random.nextInt(2)]);
    }

    float[] encode() {
        return new float[]{trophic.ordinal(), wall.ordinal(), growth.ordinal(), lineage.ordinal()};
    }

    /** Reads {@link #encode} at {@code at} ({@code fields}: 3 for format -11, 4 since -12); {@link #ANIMAL} if missing or malformed. */
    static CellProfile decode(float[] in, int at, int fields) {
        if (at < 0 || at + fields > in.length) return ANIMAL;
        int t = (int) in[at], w = (int) in[at + 1], g = (int) in[at + 2], l = fields > 3 ? (int) in[at + 3] : 0;
        if (t < 0 || t >= Trophic.values().length || w < 0 || w > 1 || g < 0 || g > 1 || l < 0 || l >= Lineage.values().length) return ANIMAL;
        CellProfile p = new CellProfile(Trophic.values()[t], Wall.values()[w], Growth.values()[g], Lineage.values()[l]);
        return p.equals(ANIMAL) ? ANIMAL : p;
    }

    /** Whether a trait can evolve in lineages of this profile ({@link Lineage#allows}). */
    public boolean allows(Genome.Trait trait) {
        return Lineage.allows(this, trait);
    }

    /**
     * The kind it resembles, for reports: animal-like (a flexible phagotroph), plant-like (a phototroph), fungus-like
     * (an osmotroph), chemotroph, or walled phagotroph (which can't feed: a dead end).
     */
    public String kind() {
        if (lineage != Lineage.UNSPECIFIED) return lineage.label;
        return switch (trophic) {
            case PHAGOTROPH -> rigid() ? "walled phagotroph" : "animal-like";
            case PHOTOTROPH -> "plant-like";
            case OSMOTROPH -> "fungus-like";
            case CHEMOTROPH -> "chemotroph";
        };
    }

    /** A short description: "phototroph, rigid, modular". */
    public String describe() {
        return (lineage == Lineage.UNSPECIFIED ? "" : lineage.label + ": ") + trophic.name().toLowerCase(Locale.ROOT) + ", " + wall.name().toLowerCase(Locale.ROOT) + ", " + growth.name().toLowerCase(Locale.ROOT);
    }

    /** A small key 0..{@link #KEYS} (lineage × 16 + trophic × 4 + wall × 2 + growth: 0..15 as before for unspecified lineages), for counting. */
    public int key() {
        return lineage.ordinal() * 16 + trophic.ordinal() * 4 + wall.ordinal() * 2 + growth.ordinal();
    }

    public static CellProfile ofKey(int key) {
        int l = Math.clamp(key >> 4, 0, Lineage.values().length - 1);
        return new CellProfile(Trophic.values()[(key >> 2) & 3], Wall.values()[(key >> 1) & 1], Growth.values()[key & 1], Lineage.values()[l]);
    }
}
