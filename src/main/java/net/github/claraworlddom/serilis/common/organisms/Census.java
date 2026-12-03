package net.github.claraworlddom.serilis.common.organisms;

import java.util.ArrayList;
import java.util.List;

/**
 * Who reproduces how, and how many species there are, every {@value #INTERVAL} ticks.
 * <ul>
 *     <li><b>Reproduction modes</b>, by genetic sex: asexual only (makes no gametes), eggs only, sperm only,
 *     hermaphrodite (both). Every organism can also split; which way they actually breed shows in the births by
 *     splitting and by fertilisation.</li>
 *     <li><b>Species</b>, as in NEAT, kept incrementally with stable IDs, a phylogeny and population history by
 *     {@link SpeciesBook}: a new genome joins its parent's species within the compatibility threshold
 *     ({@link Genome#distance}) of its representative, else the nearest living one, else founds an incipient variety
 *     that becomes a species split from its parent's once it has lasted.</li>
 * </ul>
 * The last {@value #HISTORY} censuses are kept for the report.
 */
public final class Census {
    public static final int INTERVAL = 200, HISTORY = 512;
    /** Species, the phylogeny and population history ({@link SpeciesBook}). */
    private final SpeciesBook book = new SpeciesBook();
    /** The abstract regional model of the same dimension, folded into the species (null: none). */
    private RegionModel regions;
    private final List<Entry> history = new ArrayList<>();

    /**
     * One census: time, living by genetic sex (asexual only, eggs, sperm, hermaphrodite), gametes in the water (eggs,
     * sperm), species, births so far by splitting and by fertilisation, the largest species' share of the living, and
     * the living by cell profile ({@link CellProfile#key}: 16 counts).
     */
    public record Entry(long time, int asexual, int eggs, int sperm, int hermaphrodite, int eggsInWater, int spermInWater,
                        int species, long splitBirths, long sexualBirths, float largestShare, int[] profiles) {
        /** The living by kind ({@link #KINDS}): animal-like, plant-like, fungus-like, chemotroph, walled phagotroph, then the kinds of life. */
        public int[] kinds() {
            // (KINDS follows SpeciesBook.kind)
            int[] k = new int[KINDS.length];
            for (int key = 0; key < profiles.length; key++) {
                CellProfile p = CellProfile.ofKey(key);
                for (int j = 0; j < KINDS.length; j++) if (KINDS[j].equals(p.kind())) k[j] += profiles[key];
            }
            return k;
        }
    }

    /**
     * The kinds the census reports ({@link CellProfile#kind}): the five profile kinds, then (3 December 2026) the kinds of
     * life ({@link Lineage}, in its order after {@link Lineage#UNSPECIFIED}).
     */
    public static final String[] KINDS = kinds();

    private static String[] kinds() {
        String[] profiles = {"animal-like", "plant-like", "fungus-like", "chemotroph", "walled phagotroph"};
        String[] all = java.util.Arrays.copyOf(profiles, profiles.length + Lineage.values().length - 1);
        for (int k = 1; k < Lineage.values().length; k++) all[profiles.length + k - 1] = Lineage.values()[k].label;
        return all;
    }

    /** How many of {@link #KINDS} come from the cell profile alone (the rest are lineages). */
    public static final int PROFILE_KINDS = 5;

    public List<Entry> history() {
        return history;
    }

    public Entry latest() {
        return history.isEmpty() ? null : history.getLast();
    }

    /** The species a genome was counted in at the last census (0 if not counted). */
    public int species(Genome g) {
        return book.speciesOf(g);
    }

    public SpeciesBook book() {
        return book;
    }

    /** The living of a population, as the species book reads them. */
    public static SpeciesBook.Members members(Population p) {
        return new SpeciesBook.Members() {
            public int count() { return p.count(); }
            public boolean alive(int i) { return !p.dead(i); }
            public Genome genome(int i) { return p.genome(i); }
            public double x(int i) { return p.x(i); }
            public double z(int i) { return p.z(i); }
            public float size(int i) { return p.size(i); }
        };
    }

    /** The regional model folded in (null: none). */
    public RegionModel regions() {
        return regions;
    }

    /** Folds this regional model's populations into the species at each census. */
    public void attach(RegionModel regions) {
        this.regions = regions;
    }

    /** An organism of this population died (the cause inferred from its state; {@code eaten}: engulfed). */
    void died(Population p, int i, boolean eaten) {
        int cause;
        if (eaten) cause = SpeciesBook.EATEN;
        else if (p.outOfWater(i) && !p.genome(i).profile().lineage().terrestrial()) cause = SpeciesBook.STRANDED;
        else if (p.burden(i) >= 1) cause = SpeciesBook.CANCER;
        else if (p.energy(i) <= 0) cause = p.oxygenLevel(i) < 0.3f ? SpeciesBook.SUFFOCATED : SpeciesBook.STARVED;
        else cause = SpeciesBook.DAMAGE;
        book.died(p.genome(i), cause);
    }

    void take(Population p, float threshold, long time) {
        int asexual = 0, eggs = 0, sperm = 0, both = 0;
        for (int i = 0; i < p.count(); i++) {
            if (p.dead(i)) continue;
            Genome g = p.genome(i);
            boolean e = g.makesEggs(), s = g.makesSperm();
            if (e && s) both++;
            else if (e) eggs++;
            else if (s) sperm++;
            else asexual++;
        }
        // species (incremental, stable IDs: see SpeciesBook)
        int[] sp = book.update(members(p), regions, threshold, time);
        int species = sp[0], largest = sp[1], living = asexual + eggs + sperm + both;
        int eggsInWater = p.gametes().eggs();
        history.add(new Entry(time, asexual, eggs, sperm, both, eggsInWater, p.gametes().count - eggsInWater, species,
                p.splitBirths(), p.sexualBirths(), living == 0 ? 0 : largest / (float) living, p.profileCounts()));
        if (history.size() > HISTORY) history.removeFirst();
    }
}
