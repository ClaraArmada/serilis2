package net.github.claraworlddom.serilis.common.organisms;

import java.util.Locale;

/**
 * Skin and skeletons (3 December 2026, genome format -12): what covers each part's surface, what holds it up from
 * inside, and what a lineage has evolved so far (the toolkit that gates the next step). Constants and small pure
 * helpers; the genes live on {@link Body} nodes, the derived numbers on {@link Phenotype}.
 * <ul>
 *     <li><b>Covers</b>: each part's outer surface (top and sides) and its sole (underside) are shared among bare skin,
 *     cilia, shell (mineral plates: an exoskeleton), spines, mucus and photosynthetic symbionts. The genes are weights,
 *     normalised to fractions that sum to 1 per surface, so the covers compete for area.</li>
 *     <li><b>Endoskeletons</b>: hydrostatic (fluid in a closed cavity), cartilage, solid mineral bone, hollow bone, bone
 *     with marrow, sponge-like (trabecular) bone. Each with its mass, stiffness, strength, cost and side roles.</li>
 *     <li><b>Toolkit</b>: bits for what the lineage has expressed (a hydrostatic skeleton, dermal mineral, teeth,
 *     cartilage, bone). Kept in the genome once gained (the developmental genes stay, lost only slowly when unused):
 *     the next kind of skeleton, teeth and jaws can only arise by mutation where the precursors are in the toolkit.</li>
 * </ul>
 */
public final class Integument {
    private Integument() {
    }

    // ---------------------------------------------------------------- covers

    /** Cover kinds, in gene order on each surface. */
    public static final int BARE = 0, CILIA = 1, SHELL = 2, SPINES = 3, MUCUS = 4, SYMBIONTS = 5, COVERS = 6;
    public static final String[] COVER_NAMES = {"bare", "cilia", "shell", "spines", "mucus", "symbionts"};
    /** Surfaces: the outer surface (top and sides) and the sole (the underside, the -y face). */
    public static final int OUTER = 0, SOLE = 1;
    /**
     * Founders' covers (weights; normalised they are fractions): mostly bare skin with a ciliated share and a little
     * mucus, more mucus underneath (gliding, holding on). Genomes saved before format -12 get these.
     */
    static final float[] OUTER_DEFAULT = {0.6f, 0.35f, 0, 0, 0.05f, 0}, SOLE_DEFAULT = {0.6f, 0.3f, 0, 0, 0.1f, 0};
    /**
     * How freely gases and dissolved matter pass each cover (bare skin 1): ciliated epithelium is thin and its beating
     * refreshes the water at it; mucus slows diffusion a little; spines leave most of the skin between them open; a
     * symbiont layer takes room; shell blocks it.
     */
    static final float[] PERMEABILITY = {1, 0.8f, 0, 0.6f, 0.6f, 0.5f};
    /** Upkeep of each cover per share of the surface (× basal): mucus is costly to secrete (gastropods spend a fifth of their energy on it), symbionts and spines a little. */
    static final float[] COVER_UPKEEP = {0, 0, 0, 0.02f, 0.15f, 0.05f};
    /** Shell thickness of reference (in units of the organism's size): a cube under a full shell is a fifth mineral, as the old outer skeleton was. */
    static final float SHELL_REF = 1 / 30f;
    /** Spines' mineral per area against a shell's of the same thickness (they are sparse). */
    static final float SPINE_MINERAL = 0.3f;

    /** A surface's normalised fractions (into {@code out} at {@code at}) from the genes at {@code field} of node {@code n}. */
    static void fractions(Body body, int n, int field, float[] out, int at) {
        float sum = 0;
        for (int k = 0; k < COVERS; k++) sum += Math.max(0, body.node(n, field + k));
        if (sum <= 1e-6f) {
            out[at] = 1;
            for (int k = 1; k < COVERS; k++) out[at + k] = 0;
            return;
        }
        for (int k = 0; k < COVERS; k++) out[at + k] = Math.max(0, body.node(n, field + k)) / sum;
    }

    /** The founders' value of a per-surface sum of fractions × weights, area-weighted for a cube (5 faces outer, 1 sole). */
    static float founder(float[] weights) {
        float o = 0, s = 0, so = 0, ss = 0;
        for (int k = 0; k < COVERS; k++) {
            so += OUTER_DEFAULT[k];
            ss += SOLE_DEFAULT[k];
        }
        for (int k = 0; k < COVERS; k++) {
            o += OUTER_DEFAULT[k] / so * weights[k];
            s += SOLE_DEFAULT[k] / ss * weights[k];
        }
        return (5 * o + s) / 6;
    }

    static final float PERMEABLE_REF = founder(PERMEABILITY);
    static final float CILIA_REF = founder(new float[]{0, 1, 0, 0, 0, 0});
    static final float MUCUS_REF = founder(new float[]{0, 0, 0, 0, 1, 0});
    static final float UPKEEP_REF = founder(COVER_UPKEEP);
    static final float SOLE_MUCUS_REF = SOLE_DEFAULT[MUCUS] / sum(SOLE_DEFAULT);
    /** The sole's uptake (bare skin, mucus film, half for cilia) for founders, so they digest through it as before. */
    static final float SOLE_UPTAKE_REF = (SOLE_DEFAULT[BARE] + SOLE_DEFAULT[MUCUS] + 0.5f * SOLE_DEFAULT[CILIA]) / sum(SOLE_DEFAULT);

    private static float sum(float[] a) {
        float s = 0;
        for (float v : a) s += v;
        return s;
    }

    // ---------------------------------------------------------------- endoskeletons

    /** Endoskeleton kinds (the node's skeleton gene; the amount is the node's mineral gene). */
    public static final int HYDROSTATIC = 0, CARTILAGE = 1, BONE = 2, HOLLOW = 3, MARROW = 4, TRABECULAR = 5, KINDS = 6;
    public static final String[] KIND_NAMES = {"hydrostatic", "cartilage", "bone", "hollow bone", "marrow bone", "spongy bone"};
    /**
     * Per kind, per unit of the mineral gene (solid bone 1): excess density (a fluid skeleton weighs nothing in water,
     * cartilage a little, hollow and spongy bone much less than solid), bending stiffness, joint strength, cost to grow
     * and keep, labile mineral store (spongy bone turns over fastest: the body's calcium reservoir), and whether its
     * elements articulate (joint limits). Hollow bone keeps most of solid bone's stiffness at half its mass (a tube's
     * second moment of area), marrow bone carries fat and blood-forming tissue in its cavity.
     */
    static final float[] EXCESS = {0, 0.1f, 1, 0.5f, 0.65f, 0.6f},
            STIFFNESS = {0.08f, 0.3f, 1, 0.85f, 0.85f, 0.6f},
            STRENGTH = {0.15f, 0.5f, 1, 0.85f, 0.9f, 0.65f},
            COST = {0.1f, 0.4f, 1, 0.9f, 1.1f, 0.8f},
            STORE = {0, 0, 0.2f, 0.1f, 0.2f, 1};
    static boolean articulates(int kind) {
        return kind != HYDROSTATIC;
    }

    // ---------------------------------------------------------------- toolkit

    /** Toolkit bits: what the lineage has expressed (see the class comment). */
    public static final int T_HYDRO = 1, T_DERMAL = 2, T_TEETH = 4, T_CARTILAGE = 8, T_BONE = 16;

    /**
     * Whether an endoskeleton of this kind can arise with this toolkit: hydrostatic always; cartilage after a
     * hydrostatic skeleton (a stiffened fluid-filled rod: the notochord route); mineral bone after cartilage and
     * mineral in the skin or teeth (vertebrates mineralised their skin and teeth before their inner skeleton:
     * odontodes, conodont elements and dermal armour come first in the fossil record); hollow, marrow and spongy bone
     * only by remodelling solid bone.
     */
    public static boolean allowed(int kind, int toolkit) {
        return switch (kind) {
            case HYDROSTATIC -> true;
            case CARTILAGE -> (toolkit & T_HYDRO) != 0;
            case BONE -> (toolkit & T_CARTILAGE) != 0 && (toolkit & (T_DERMAL | T_TEETH)) != 0;
            default -> (toolkit & T_BONE) != 0;
        };
    }

    /** Teeth need mineral in the skin first (teeth are odontodes, skin denticles moved into the mouth). */
    public static boolean teethAllowed(int toolkit) {
        return (toolkit & (T_DERMAL | T_TEETH)) != 0;
    }

    /** Jaws need a skeletal tissue that can carry a hinge: cartilage or bone in the lineage. */
    public static boolean jawAllowed(int toolkit) {
        return (toolkit & (T_CARTILAGE | T_BONE)) != 0;
    }

    /** The toolkit bit a skeleton of this kind expresses. */
    static int bit(int kind) {
        return switch (kind) {
            case HYDROSTATIC -> T_HYDRO;
            case CARTILAGE -> T_CARTILAGE;
            default -> T_BONE;
        };
    }

    /** A toolkit's bits, for describing. */
    public static String describeToolkit(int toolkit) {
        StringBuilder sb = new StringBuilder();
        String[] names = {"hydrostatic", "dermal mineral", "teeth", "cartilage", "bone"};
        for (int k = 0; k < names.length; k++) {
            if ((toolkit & 1 << k) == 0) continue;
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(names[k]);
        }
        return sb.isEmpty() ? "none" : sb.toString();
    }

    /** Percentages of a surface's covers, the non-zero ones, e.g. "bare 60% cilia 35% mucus 5%". */
    public static String describeCovers(float[] fractions, int at) {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < COVERS; k++) {
            float f = fractions[at + k];
            if (f < 0.005f) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(String.format(Locale.ROOT, "%s %.0f%%", COVER_NAMES[k], 100 * f));
        }
        return sb.toString();
    }
}
