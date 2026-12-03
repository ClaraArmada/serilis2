package net.github.claraworlddom.serilis.common.world.geology;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The growth form of a living stromatolite block, and the shapes each form takes from what it connects to (another
 * stromatolite above, below and beside it). Pure Java: the block's collision shapes and the asset generator's models
 * come from the same boxes. One form per group: a reef's heads share a form, as real ones do (it reflects the water,
 * sediment supply and the mat community they grew under).
 * <ul>
 *     <li>{@link #MASSIVE}: a full block, as stromatolites were before forms (old saves load as this).</li>
 *     <li>{@link #COLUMNAR}: straight, round-topped columns standing apart (like <i>Kussiella</i>).</li>
 *     <li>{@link #CONICAL}: steep cones with a sharp crest (<i>Conophyton</i>: laminae stacked as nested cones,
 *     grown in quiet, fairly deep water).</li>
 *     <li>{@link #BRANCHING}: columns dividing upwards into two (<i>Baicalia</i>).</li>
 *     <li>{@link #DOMAL}: low, broad domes that merge with their neighbours into laminated mounds
 *     (<i>Collenia</i>, and the domes of Shark Bay today).</li>
 *     <li>{@link #STEMMED}: club- and mushroom-shaped heads on narrow stems, joined to their
 *     neighbours only by a ridge at their feet (a cap can't reach across open water): an homage to the intertidal heads of Hamelin Pool, Shark Bay (Logan 1961; Playford et al. 2013),
 *     where waves and tides scour the base of each head while its mat keeps growing on top. Not drawn at random:
 *     chosen per head where such reefs stand in the intertidal zone ({@link #forHead}).</li>
 * </ul>
 * Boxes are in pixels (0..16), {x0, y0, z0, x1, y1, z1}; side pieces are given for the north side and turned for the
 * others.
 */
public enum StromatoliteForm {
    MASSIVE, COLUMNAR, CONICAL, BRANCHING, DOMAL, STEMMED;

    /** The forms a living reef is drawn from at random (not {@link #MASSIVE}; {@link #STEMMED} comes from where a head stands). */
    public static final StromatoliteForm[] GROWN = {COLUMNAR, CONICAL, BRANCHING, DOMAL};
    /** Every shaped form (models, shapes). */
    public static final StromatoliteForm[] SHAPED = {COLUMNAR, CONICAL, BRANCHING, DOMAL, STEMMED};
    /** Warmer than this (°C at sea level) and drier than {@link #ARID} (climate humidity): Shark Bay-like reefs. */
    public static final double WARM = 21, ARID = 0.5;
    /** Net oxygen a living stromatolite's mat makes at full light, g a day (as {@code WaterChemistry} has it). */
    public static final double PRODUCTION = 5;
    /** Bubble particles per client display tick, at most, from a stromatolite making oxygen at full rate. */
    public static final double MAX_BUBBLE_CHANCE = 0.2;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Head shapes per form: a few, picked by position (the blockstate's weighted models) so neighbouring heads differ. */
    public static final int VARIANTS = 3;

    /**
     * The core piece. {@code up}: another stromatolite above (this is part of a shaft and its top is hidden);
     * {@code down}: another below (no base). Variant 0 (also the collision shape).
     */
    public double[][] core(boolean up, boolean down) {
        return core(up, down, 0);
    }

    /**
     * The core piece in one of {@link #VARIANTS} head shapes (shafts are the same in all). Since 3 December 2026 the
     * heads are soft and convex, built of thin rounded (octagonal) layers stepping in by a pixel or so, the way real
     * heads are domed or clubbed by their convex-up laminae, not stepped like a wedding cake: rounded domes on columns
     * and domes, a rounded tip on cones, knobs on branches, a club or mushroom cap on stems. The variants lean the top
     * a pixel or change its height, so a field of heads is not a grid of copies.
     */
    public double[][] core(boolean up, boolean down, int variant) {
        List<double[]> b = new ArrayList<>();
        int v = Math.floorMod(variant, VARIANTS);
        switch (this) {
            case MASSIVE -> b.add(box(0, 0, 0, 16, 16, 16));
            case COLUMNAR -> {
                if (!down) disc(b, 8, 8, 6, 0, 2); // a flared foot of trapped sediment
                if (up) disc(b, 8, 8, 5, 0, 16);
                else {
                    // a round dome on the column (Kussiella), sometimes a little bulbous, leaning a pixel
                    switch (v) {
                        case 0 -> profile(b, 8, 8, 0, 0, 0, rows(new double[][]{{5, 7}}, cap(5, 1.5, 7, 7, 2)));
                        case 1 -> profile(b, 8, 8, 1, 0, 4, rows(new double[][]{{5, 6}}, cap(5, 2, 6, 7, 2.6)));
                        default -> profile(b, 8, 8, 0, 1, 4, rows(new double[][]{{5, 5}, {5.5, 6.5}}, cap(6, 1.5, 6.5, 7, 2)));
                    }
                }
            }
            case CONICAL -> {
                if (!down) disc(b, 8, 8, 8, 0, 2); // a wide skirt
                if (up) disc(b, 8, 8, 7, 0, 16);
                else {
                    // nested cones (Conophyton): steep, a little convex, with a rounded tip
                    switch (v) {
                        case 0 -> profile(b, 8, 8, 0, 0, 0, cap(7, 1, 0, 14, 1.3));
                        case 1 -> profile(b, 8, 8, 0, 0, 0, cap(7, 1, 0, 15, 1.2));
                        default -> profile(b, 8, 8, 1, 1, 7, cap(7, 1.5, 0, 13, 1.45));
                    }
                }
            }
            case BRANCHING -> {
                // a trunk at the base dividing into two branches (Baicalia), each with its own rounded knob
                int start = down ? 0 : 6;
                if (!down) {
                    disc(b, 8, 8, 4, 0, 2);
                    disc(b, 8, 8, 3, 0, 7);
                }
                if (up) {
                    disc(b, 4.5, 4.5, 2.5, start, 16);
                    disc(b, 11.5, 11.5, 2.5, start, 16);
                } else {
                    // knobs a little wider than the branch (clubbed tips), the two branches at different heights
                    double[][] tall = knob(10), low = knob(8), mid = knob(9);
                    profileFrom(b, 4.5, 4.5, start, 0, 0, 0, v == 1 ? low : tall);
                    profileFrom(b, 11.5, 11.5, start, 0, 0, 0, v == 1 ? tall : v == 2 ? mid : low);
                }
            }
            case DOMAL -> {
                if (up) b.add(box(0, 0, 0, 16, 16, 16));
                else {
                    // a low, broad dome (Collenia; Shark Bay's subtidal domes): steep at its rim, flat on top
                    switch (v) {
                        case 0 -> profile(b, 8, 8, 0, 0, 0, cap(8, 3, 0, 11, 2.2));
                        case 1 -> profile(b, 8, 8, 1, 0, 5, cap(8, 2.5, 0, 12, 2));
                        default -> profile(b, 8, 8, 0, 1, 5, cap(8, 3.5, 0, 10, 2.6));
                    }
                }
            }
            case STEMMED -> {
                // a narrow stem (scoured by the waves) widening upwards into a club, under a broad rounded cap
                if (up) {
                    if (down) {
                        disc(b, 8, 8, 3, 0, 8);
                        disc(b, 8, 8, 4, 8, 16);
                    } else {
                        disc(b, 8, 8, 4, 0, 2); // a flared foot
                        disc(b, 8, 8, 3, 0, 16);
                    }
                } else if (down) {
                    // the club's top on a stem block: flaring into the cap, then domed
                    switch (v) {
                        case 0 -> profile(b, 8, 8, 0, 0, 0, rows(new double[][]{{4, 2}, {4.5, 3}, {5, 4}, {5.5, 4.5}}, cap(6, 2, 4.5, 7.5, 2.2)));
                        case 1 -> profile(b, 8, 8, 1, 0, 5, rows(new double[][]{{4, 1.5}, {5, 2.5}, {6, 3.5}, {6.5, 4}}, cap(7, 2.5, 4, 6.5, 2.8)));
                        default -> profile(b, 8, 8, 0, 1, 5, rows(new double[][]{{4, 3}, {4.5, 4.5}, {5, 5.5}}, cap(5.5, 1.5, 5.5, 7.5, 2)));
                    }
                } else {
                    disc(b, 8, 8, 4, 0, 1.5); // a flared foot
                    // a lone mushroom: the stem, the cap's rounded underside, its domed top
                    switch (v) {
                        case 0 -> profile(b, 8, 8, 0, 0, 0, rows(new double[][]{{3, 4}, {4, 5}, {5, 5.5}, {5.5, 6}}, cap(6.5, 2, 6, 6.5, 2.2)));
                        case 1 -> profile(b, 8, 8, 1, 0, 5, rows(new double[][]{{3, 3.5}, {4, 4.5}, {5.5, 5}, {6.5, 5.5}}, cap(7, 2.5, 5.5, 5.5, 2.8)));
                        default -> profile(b, 8, 8, 0, 1, 5, rows(new double[][]{{3, 5}, {3.5, 6}, {4, 7}, {4.5, 8}}, cap(5, 1.5, 8, 6, 2)));
                    }
                }
            }
        }
        return b.toArray(double[][]::new);
    }

    /** A branch (half-width 2.5) up to {@code top}, under a slightly wider rounded knob. */
    private static double[][] knob(double top) {
        return rows(new double[][]{{2.5, top - 1}, {3, top}}, cap(3, 1, top, 3.5, 2));
    }

    /**
     * Rows {half-width, top} of a rounded cap: from half-width {@code r0} at {@code y0} narrowing in half-pixel steps
     * to {@code rMin} at {@code y0 + h}, along a superellipse of exponent {@code p} ((r/r0)^p + (y/h)^p = 1: 2 a
     * quarter circle, steep at the rim and flat on top; nearer 1 a cone with a rounded tip). Tops are rounded to half
     * pixels, and each step is at least half a pixel thick (the cap may end a little higher).
     */
    static double[][] cap(double r0, double rMin, double y0, double h, double p) {
        List<double[]> rows = new ArrayList<>();
        double last = y0;
        for (double r = r0; r >= rMin - 1e-9; r -= 0.5) {
            double next = r - 0.5;
            double top = next < rMin - 1e-9 ? y0 + h : y0 + h * Math.pow(1 - Math.pow(next / r0, p), 1 / p);
            // at least half a pixel thick, so no step is wider than half a pixel a side
            top = Math.min(16, Math.max(last + 0.5, Math.round(top * 2) / 2.0));
            rows.add(new double[]{r, top});
            last = top;
        }
        return rows.toArray(double[][]::new);
    }

    private static double[][] rows(double[][] a, double[][] c) {
        double[][] r = java.util.Arrays.copyOf(a, a.length + c.length);
        System.arraycopy(c, 0, r, a.length, c.length);
        return r;
    }
    /** {@link #profileFrom} from the floor. */
    private static void profile(List<double[]> b, double cx, double cz, double dx, double dz, int leanFrom, double[][] rows) {
        profileFrom(b, cx, cz, 0, dx, dz, leanFrom, rows);
    }

    /**
     * Stacks rounded layers from {@code y}: rows of {half-width, top}, each from the previous top; layers from row
     * {@code leanFrom} on are shifted (dx, dz) (a head leaning a pixel), kept inside the block.
     */
    private static void profileFrom(List<double[]> b, double cx, double cz, double y, double dx, double dz, int leanFrom, double[][] rows) {
        for (int k = 0; k < rows.length; k++) {
            double r = rows[k][0], x = cx, z = cz;
            if (k >= leanFrom) {
                x = Math.clamp(cx + dx, r, 16 - r);
                z = Math.clamp(cz + dz, r, 16 - r);
            }
            disc(b, x, z, r, y, rows[k][1]);
            y = rows[k][1];
        }
    }

    /**
     * A rounded layer: a square of half-width {@code r} with its corners cut (two crossed boxes, an octagon seen from
     * above), so columns and heads read round rather than boxy.
     */
    private static void disc(List<double[]> b, double cx, double cz, double r, double y0, double y1) {
        if (y1 <= y0) return;
        double c = r >= 6 ? 2 : r >= 4 ? 1.5 : r >= 2.5 ? 1 : 0;
        if (c == 0) {
            b.add(box(cx - r, y0, cz - r, cx + r, y1, cz + r));
            return;
        }
        b.add(box(cx - r, y0, cz - r + c, cx + r, y1, cz + r - c));
        b.add(box(cx - r + c, y0, cz - r, cx + r - c, y1, cz + r));
    }

    /**
     * What joins this block to a stromatolite on its north side (turn for the others), or none. Columns, cones,
     * branches and stems share a low ridge of trapped sediment at their feet; domes merge into one mound through a
     * saddle lower than their tops (only where the top is open: under another block a dome is already full). Drawn only
     * where {@link #joins} allows: a join is always grown up from a full floor, never a lintel over open water.
     */
    public double[][] side(boolean up) {
        return switch (this) {
            case MASSIVE -> new double[0][];
            case COLUMNAR -> new double[][]{box(4, 0, 0, 12, 2, 8), box(5, 2, 0, 11, 4, 7)};
            case CONICAL -> new double[][]{box(2, 0, 0, 14, 2, 8), box(4, 2, 0, 12, 4, 8), box(6, 4, 0, 10, 5, 7)};
            case BRANCHING -> new double[][]{box(6, 0, 0, 10, 3, 8)};
            case DOMAL -> up ? new double[0][] : new double[][]{box(0, 0, 0, 16, 4, 8), box(2, 4, 0, 14, 6, 8),
                    box(4, 6, 0, 12, 8, 7), box(6, 8, 0, 10, 9, 6)};
            case STEMMED -> new double[][]{box(5, 0, 0, 11, 2, 8)};
        };
    }

    /** What a block's own half of a sideways join would stand on: the block below it. */
    public enum Floor {
        /** Water, air or anything without a full top: a join here would be a lintel over open water. */
        OPEN,
        /** A stromatolite column below that doesn't fill its block (a shaft): only the core stands on it. */
        SHAFT,
        /** The ground (a block with a full top), an old full stromatolite, or a dome's filled shaft. */
        FULL
    }

    /** Whether a shaft of this form (with another block above it) fills its whole block: a join above it stands on it. */
    public boolean fillsUnder() {
        return this == MASSIVE || this == DOMAL;
    }

    /**
     * The floor under a block: {@code below} the form of a stromatolite under it (null if none), else whether what is
     * under it has a full, solid top.
     */
    public static Floor floor(StromatoliteForm below, boolean solidTop) {
        if (below != null) return below.fillsUnder() ? Floor.FULL : Floor.SHAFT;
        return solidTop ? Floor.FULL : Floor.OPEN;
    }

    /**
     * Whether two side-by-side stromatolites join (each draws its half of the joining piece in its own block).
     * Stromatolites grow upwards, layer on layer, from what is under them (a mat traps and binds grains and
     * precipitates carbonate on its own top): neighbours can merge at their feet, or grow together sideways where
     * both have grown up solid beneath, but never build a lintel across open water. So both halves must stand on a
     * {@link Floor#FULL full floor}: the ground (base merging), or the filled block below (domes grown together).
     * Two columns side by side join at their feet and stay apart above; a block put over the gap between two columns
     * joins neither. An old full (massive) neighbour counts as standing full.
     */
    public static boolean joins(Floor self, Floor neighbour) {
        return self == Floor.FULL && neighbour == Floor.FULL;
    }

    /** A north-side box turned to face {@code quarter} quarter turns clockwise seen from above (1 east, 2 south, 3 west). */
    public static double[] turn(double[] b, int quarter) {
        double[] r = b.clone();
        for (int q = 0; q < (quarter & 3); q++) {
            // (x, z) -> (16 - z, x): north to east
            double x0 = 16 - r[5], x1 = 16 - r[2], z0 = r[0], z1 = r[3];
            r[0] = x0;
            r[3] = x1;
            r[2] = z0;
            r[5] = z1;
        }
        return r;
    }

    /** The highest point of a piece, in pixels (for tests and placement checks). */
    public static double top(double[][] boxes) {
        double top = 0;
        for (double[] b : boxes) top = Math.max(top, b[4]);
        return top;
    }

    /**
     * The form of the reef a column belongs to: one per 24-block cell of the world (and seed), never massive. Heads are
     * a few blocks apart, so a cell holds a group of them, all of one form.
     */
    public static StromatoliteForm forRegion(int x, int z, long seed) {
        long h = seed * 0x9E3779B97F4A7C15L ^ Math.floorDiv(x, 24) * 0xC2B2AE3D27D4EB4FL ^ Math.floorDiv(z, 24) * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return GROWN[(int) Math.floorMod(h, GROWN.length)];
    }

    /**
     * The form of one head (a column of living stromatolite) in a reef of form {@code regional}: in warm ({@link #WARM}),
     * arid ({@link #ARID}) settings (hypersaline lagoons, saline crater lakes) a columnar or domal reef's heads that reach
     * the water's surface ({@code intertidal}) grow as {@link #STEMMED} clubs and mushrooms, as at Hamelin Pool, where the
     * intertidal heads are club- and mushroom-shaped and the subtidal ones columns and domes. Elsewhere the reef's own form.
     */
    public static StromatoliteForm forHead(StromatoliteForm regional, boolean intertidal, double temperature, double humidity) {
        if (!intertidal || (regional != COLUMNAR && regional != DOMAL)) return regional;
        return temperature > WARM && humidity < ARID ? STEMMED : regional;
    }

    /**
     * Net oxygen a living stromatolite makes, g a day, from the sky light reaching its mat: nothing unless it is living
     * (its mat open to the water, not covered by another stromatolite) and submerged. As {@code WaterChemistry}.
     */
    public static double production(boolean living, boolean submerged, double skyLight) {
        if (!living || !submerged) return 0;
        return PRODUCTION * Math.clamp((skyLight - 2) / 10, 0, 1);
    }

    /**
     * Chance, per client display tick of the block, of an oxygen bubble rising from its mat: in proportion to its
     * production, at most {@link #MAX_BUBBLE_CHANCE} (photosynthesising mats really do shed streams of oxygen bubbles
     * in bright light: pinnacle mats in Antarctic lakes, the Shark Bay heads at midday).
     */
    public static double bubbleChance(double productionPerDay) {
        return Math.clamp(productionPerDay / PRODUCTION, 0, 1) * MAX_BUBBLE_CHANCE;
    }

    private static double[] box(double x0, double y0, double z0, double x1, double y1, double z1) {
        return new double[]{x0, y0, z0, x1, y1, z1};
    }
}
