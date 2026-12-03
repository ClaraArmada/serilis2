package net.github.claraworlddom.serilis.common.organisms;

import java.util.Arrays;
import java.util.Locale;

/**
 * What an organism's mouth can do (3 December 2026, genome format -12), worked out once per genome from its body's
 * mouth genes ({@link Body}: kind, gape, teeth and their size, jaw) and the skeleton at its first mouth.
 * <ul>
 *     <li><b>Kinds</b>: ciliated (cilia drive particles in: filtering, small food whole; founders), suction (a muscular
 *     pharynx drawing in detritus and soft prey), rasping (a toothed ribbon scraping mats and plants, as the molluscs'
 *     radula; it can graze bigger organisms), toothed (mineralised teeth biting chunks off plants, prey and corpses).</li>
 *     <li><b>Handling</b>: how fast each food goes in through this mouth (×, ciliated 1 for all), so a rasping grazer
 *     strips a mat faster and a toothed one bites seaweed, while both filter poorly.</li>
 *     <li><b>Gape</b> sets the largest prey engulfed whole (half its size at 0.5, as before).</li>
 *     <li><b>Biting</b> (rasping and toothed mouths): chunks off organisms too big to swallow, damage against their
 *     armour, force from the teeth and the jaw. A jaw works only where the mouth's part has a skeleton that can carry a
 *     hinge (cartilage, bone or shell).</li>
 * </ul>
 */
public record Mouth(int kind, float gape, int teeth, float toothSize, float jaw, float[] handling, float carrion, float filter, float engulfRatio,
                    float engulfChance, boolean bites, float biteRatio, float biteForce, float penetration, float upkeep) {
    public static final int CILIATED = 0, SUCTION = 1, RASPING = 2, TOOTHED = 3, KINDS = 4;
    public static final String[] NAMES = {"ciliated", "suction", "rasping", "toothed"};
    /** Founders' gape (the old engulfing limit: half its size). */
    static final float GAPE_DEFAULT = 0.5f;
    /** Handling per kind, per food ({@link Habitat.Food} order: mat, plant, floating, detritus, prey, suspended). */
    private static final float[][] HANDLING = {
            {1, 1, 1, 1, 1, 1},
            {0.8f, 0.7f, 1.1f, 1.3f, 1, 0.8f},
            {1.8f, 1.5f, 1, 1, 1, 0.5f},
            {0.7f, 1, 1, 0.8f, 1, 0.3f}};
    /** The founders' mouth. */
    static final Mouth FOUNDER = of(CILIATED, GAPE_DEFAULT, 0, 0, 0, 0);

    /** A mouth from its genes and the skeletal support (0..1: cartilage, bone or shell) of the part carrying it. */
    static Mouth of(int kind, float gape, int teeth, float toothSize, float jaw, float support) {
        kind = Math.clamp(kind, 0, KINDS - 1);
        float jawWorks = jaw * Math.clamp(support / 0.3f, 0f, 1f);
        float toothy = kind == TOOTHED ? Math.min(1, teeth / 8f) * toothSize : 0;
        float[] h = HANDLING[kind].clone();
        if (kind == TOOTHED) h[Habitat.Food.PLANT.ordinal()] *= 1 + 0.6f * toothy;
        // a jaw closing on food takes bigger bites of anything solid
        h[Habitat.Food.PLANT.ordinal()] *= 1 + 0.5f * jawWorks;
        h[Habitat.Food.PREY.ordinal()] *= 1 + 0.5f * jawWorks;
        float carrion = switch (kind) {
            case SUCTION -> 1.2f;
            case RASPING -> 1.5f;
            case TOOTHED -> 1.5f + toothy + jawWorks;
            default -> 1;
        };
        float engulfRatio = Math.clamp(Population.ENGULF_RATIO * gape / GAPE_DEFAULT + (kind == SUCTION ? 0.1f : 0), 0.15f, 0.8f);
        float engulfChance = switch (kind) {
            case SUCTION -> 1.25f;
            case RASPING -> 0.7f;
            case TOOTHED -> 0.8f;
            default -> 1;
        };
        boolean bites = kind == RASPING || kind == TOOTHED;
        float biteRatio = kind == RASPING ? 3 : kind == TOOTHED ? 2 + 2 * jawWorks : 0;
        float biteForce = bites ? (0.2f + toothy + (kind == RASPING ? 0.5f : 0)) * (1 + 2 * jawWorks) : 0;
        float penetration = kind == TOOTHED ? 0.5f * toothy + 0.3f * jawWorks : 0.1f;
        // (beyond the founders' mouth, which their basal metabolism already pays)
        float upkeep = 0.02f * (gape - GAPE_DEFAULT) + 0.002f * teeth * toothSize + 0.05f * jaw;
        return new Mouth(kind, gape, teeth, toothSize, jawWorks, h, carrion, h[Habitat.Food.SUSPENDED.ordinal()], engulfRatio, engulfChance, bites,
                biteRatio, biteForce, Math.min(0.9f, penetration), upkeep);
    }

    /** A genome's mouth (its body's mouth genes, the skeleton at its first mouth). */
    static Mouth of(Body body, Phenotype ph, Openings op) {
        int mouth = op.firstMouth();
        int part = mouth >= 0 ? ph.partOf(op.node(mouth)) : 0;
        float support = part < ph.n ? ph.support[part] : 0;
        return of(Math.round(body.hard(Body.MOUTH)), body.hard(Body.GAPE), Math.round(body.hard(Body.TEETH)), body.hard(Body.TOOTH_SIZE),
                body.hard(Body.JAW), support);
    }

    /** Whether this mouth handles every food as the founders' does (its efficiencies need no change). */
    public boolean plain() {
        for (float v : handling) if (v != 1) return false;
        return true;
    }

    /** The efficiencies a mouth chooses food by: digestion × handling (the same array when the mouth is plain). */
    float[] choose(float[] efficiency) {
        if (plain()) return efficiency;
        float[] out = Arrays.copyOf(efficiency, efficiency.length);
        for (int k = 0; k < out.length && k < handling.length; k++) out[k] *= handling[k];
        return out;
    }

    public String describe() {
        StringBuilder sb = new StringBuilder(NAMES[kind]);
        sb.append(String.format(Locale.ROOT, ", gape %.2f", gape));
        if (teeth > 0) sb.append(String.format(Locale.ROOT, ", %d teeth (%.2f)", teeth, toothSize));
        if (jaw > 0.01f) sb.append(String.format(Locale.ROOT, ", jaw %.2f", jaw));
        if (bites) sb.append(String.format(Locale.ROOT, ", bites %.2f", biteForce));
        return sb.toString();
    }
}
