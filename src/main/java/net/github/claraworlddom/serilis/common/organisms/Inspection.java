package net.github.claraworlddom.serilis.common.organisms;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the organism inspector shows about one organism (pure; the network payload carries it): fixed fields (the
 * constants below), then for a jointed body one muscle activation per joint, each part's developed size and each
 * part's condition; then for every body each part's tissue damage and the nutrients reaching it; then the organ count
 * and each organ's type and damage; then for each morph switch its category and its number of categories; and a line
 * of text about its genome. {@link #tail} finds the variable sections.
 */
public record Inspection(List<Float> values, String text) {
    public static final int SIZE = 0, ENERGY = 1, CAPACITY = 2, AGE = 3, DAMAGE = 4, GUT = 5, GUT_CAP = 6, FAT = 7, FAT_CAP = 8, SPECIES = 9,
            GAMETES = 10, FEMALE = 11, MORPHS = 12, FEMALE_CHANCE = 13, DRAWN = 14, PARTS = 15, DEAD = 16, BUOYANCY = 17, DIET = 18,
            OUTPUTS = 19, CROWD = OUTPUTS + Genome.OUTPUTS, PREY = CROWD + 1, EFFICIENCY = PREY + 1,
            GUT_TYPE = EFFICIENCY + Habitat.Food.values().length, PHASE = GUT_TYPE + 1, EVERSION = PHASE + 1, BURDEN = EVERSION + 1,
            SUPPRESSION = BURDEN + 1, IMMUNITY = SUPPRESSION + 1, NETWORK_DAMAGE = IMMUNITY + 1, REPAIR = NETWORK_DAMAGE + 1,
            CHAMBERS = REPAIR + 1, INTESTINE = CHAMBERS + 1, HEARTS = INTESTINE + 1, HEART_RATE = HEARTS + 1, FIXED_FIELDS = HEART_RATE + 1;

    /**
     * Where the variable sections start, for a body of {@code parts} parts with {@code organs} organs: {jointed body
     * (muscles, sizes, conditions), tissue damage per part, supply per part, the organ count (then type and damage per
     * organ), morph switches}.
     */
    public static int[] tail(int parts, int organs) {
        int jointed = FIXED_FIELDS, damage = jointed + (parts > 1 ? parts - 1 + 2 * parts : 0), supply = damage + parts, organ = supply + parts;
        return new int[]{jointed, damage, supply, organ, organ + 1 + 2 * organs};
    }

    public static Inspection of(Population p, int i, int maxParts) {
        Genome g = p.genome(i);
        float s = p.size(i), cap = Population.capacity(s);
        BodyState body = p.body(i);
        Phenotype ph = g.body().phenotype(maxParts);
        float fat = 0, fatCap = 0;
        for (float f : p.fat(i)) fat += f;
        for (int k = 0; k < ph.n; k++) fatCap += ph.fatCap[k] * ph.volume[k] * s * s * s * Population.FAT_ENERGY;
        List<Float> v = new ArrayList<>();
        v.add(s);
        v.add(p.energy(i));
        v.add(cap);
        v.add((float) p.age(i));
        v.add(p.damageLevel(i));
        v.add(p.gut(i));
        v.add(p.stomachCapacity(i));
        v.add(fat);
        v.add(fatCap);
        v.add((float) p.census().species(g));
        v.add((float) ((g.makesEggs() ? 1 : 0) + (g.makesSperm() ? 2 : 0)));
        Switches sw = g.switches();
        v.add(p.female(i) ? 1f : 0f);
        v.add((float) sw.morphs());
        v.add((float) g.femaleChance());
        v.add(p.switchesDrawn(i) ? 1f : 0f);
        v.add((float) ph.n);
        v.add(p.dead(i) ? 1f : 0f);
        v.add(p.buoyancy(i));
        v.add(p.diet(i));
        for (int k = 0; k < Genome.OUTPUTS; k++) v.add(p.node(i, Genome.INPUTS + k));
        v.add(p.node(i, Genome.IN_CROWD));
        v.add(p.node(i, Genome.IN_PREY));
        for (float e : g.efficiency()) v.add(e);
        Openings op = g.openings();
        Organs.Anatomy an = g.anatomy(maxParts);
        v.add(an.throughGut() ? 2f : op.canEat() && an.feeds() ? 1f : 0f);
        v.add((float) p.gutPhase(i));
        v.add(p.eversion(i));
        v.add(p.burden(i));
        v.add((float) g.trait(Genome.Trait.SUPPRESSION));
        v.add((float) g.trait(Genome.Trait.IMMUNITY));
        float[] damage = p.damage(i), supply = p.supply(i);
        boolean fits = damage != null && damage.length == 2 * an.parts() + an.organs() + 1;
        v.add(fits ? damage[damage.length - 1] : 0);
        v.add((float) g.trait(Genome.Trait.REPAIR));
        v.add((float) an.chambers().length);
        v.add(an.intestine() >= 0 ? 1f : 0f);
        float rate = 0;
        for (int k : an.hearts()) rate += an.rate(k);
        v.add((float) an.hearts().length);
        v.add(an.hearts().length > 0 ? rate / an.hearts().length : 0);
        if (body != null && ph.n > 1) {
            for (int j = 1; j < ph.n; j++) v.add(body.muscle(j));
            for (int k = 0; k < ph.n; k++) v.add(body.scale(k));
            for (int k = 0; k < ph.n; k++) v.add(body.condition(k));
        }
        for (int k = 0; k < ph.n; k++) v.add(fits && k < an.parts() ? damage[k] : 0);
        for (int k = 0; k < ph.n; k++) v.add(supply != null && k < supply.length ? supply[k] : 1);
        v.add((float) an.organs());
        for (int k = 0; k < an.organs(); k++) {
            v.add((float) an.type(k));
            v.add(fits ? damage[2 * an.parts() + k] : 0);
        }
        for (int m = 0; m < sw.morphs(); m++) {
            v.add((float) p.morph(i, m));
            v.add((float) (sw.thresholds(sw.morphIndex(m)) + 1));
        }
        String text = String.format(Locale.ROOT, "%d nodes, %d links; %s", g.nodes(), g.links(),
                g.body().connectionCount() == 0 ? "one part" : ph.n + " parts from " + g.body().nodeCount() + " body nodes");
        // the cell profile and the state of its breathing, water and temperature (a second line)
        text += "\n" + life(p, i);
        // skin, skeleton, mouth and joints (format -12)
        text += "\n" + skin(p, i, maxParts);
        // its species: name, parent species, split depth, genome generation, how many there are (3 December 2026)
        text = p.census().book().describe(g) + "\n" + text;
        return new Inspection(v, text);
    }

    /**
     * Lines about its cells and condition: "animal-like: phagotroph, flexible, determinate, held", "O2 100%  water 100%",
     * "15.0°C (opt 15, works 100%)".
     */
    public static String life(Population p, int i) {
        Genome g = p.genome(i);
        CellProfile cp = g.profile();
        return String.format(Locale.ROOT, "%s: %s%s\nO2 %.0f%%  water %.0f%%%s\n%.1f°C (opt %.0f, works %.0f%%)", cp.kind(), cp.describe(),
                p.attached(i) ? ", held" : "", 100 * p.oxygenLevel(i), 100 * p.hydration(i),
                p.selfFed(i) > 0.01f ? String.format(Locale.ROOT, "  self-fed %.0f%%", 100 * p.selfFed(i)) : "",
                p.bodyTemperature(i), g.trait(Genome.Trait.THERMAL_OPTIMUM), 100 * p.thermalPerformance(i));
    }

    /**
     * Lines about its skin, skeleton, mouth and joints: "skin: bare 60% cilia 35% mucus 5% | sole: bare 60% ...",
     * "skeleton: bone 0.40 (2 parts), shell 20%, spines 5%, mass 1.12, mineral store 80%", "mouth: toothed, gape 0.50,
     * 12 teeth (0.40), jaw 0.60, bites 2.10 | toolkit: ...", "joints: 1 of 4 broken (healed 40%)".
     */
    public static String skin(Population p, int i, int maxParts) {
        Genome g = p.genome(i);
        Phenotype ph = g.body().phenotype(maxParts);
        float[] c = ph.bodyCovers();
        StringBuilder sb = new StringBuilder("skin: ").append(Integument.describeCovers(c, 0)).append(" | sole: ").append(Integument.describeCovers(c, Integument.COVERS));
        sb.append("\nskeleton: ");
        int[] kinds = new int[Integument.KINDS];
        float[] amount = new float[Integument.KINDS];
        for (int k = 0; k < ph.n; k++) {
            if (ph.mineral[k] <= 0.02f || ph.external[k]) continue;
            kinds[ph.skeleton[k]]++;
            amount[ph.skeleton[k]] += ph.mineral[k];
        }
        boolean any = false;
        for (int k = 0; k < Integument.KINDS; k++) {
            if (kinds[k] == 0) continue;
            sb.append(any ? ", " : "").append(String.format(Locale.ROOT, "%s %.2f (%d part%s)", Integument.KIND_NAMES[k], amount[k] / kinds[k], kinds[k], kinds[k] > 1 ? "s" : ""));
            any = true;
        }
        if (!any) sb.append("none");
        if (ph.shellShare > 0.005f) sb.append(String.format(Locale.ROOT, ", shell %.0f%%", 100 * ph.shellShare));
        if (ph.carbonateVolume > 0 && !Population.silica(g)) sb.append(String.format(Locale.ROOT, " (%.0f%% aragonite, %.0f%% left)",
                100 * g.trait(Genome.Trait.ARAGONITE), 100 * p.shellIntegrity(i)));
        if (ph.spineShare > 0.005f) sb.append(String.format(Locale.ROOT, ", spines %.0f%%", 100 * ph.spineShare));
        sb.append(String.format(Locale.ROOT, ", mass %.2f", ph.heaviness));
        if (ph.calciumStore > 0) sb.append(String.format(Locale.ROOT, ", mineral store %.0f%%", 100 * p.mineralReserve(i)));
        sb.append("\nmouth: ").append(g.mouth(maxParts).describe());
        sb.append(" | toolkit: ").append(Integument.describeToolkit(g.body().toolkit()));
        BodyState b = p.body(i);
        if (b != null && ph.n > 1) {
            int broken = 0;
            float healing = 0;
            for (int k = 1; k < ph.n; k++) {
                if (!b.broken(k)) continue;
                broken++;
                healing += 1 - b.fracture(k);
            }
            sb.append(String.format(Locale.ROOT, "\njoints: %d of %d broken", broken, ph.n - 1));
            if (broken > 0) sb.append(String.format(Locale.ROOT, " (healed %.0f%%)", 100 * healing / broken));
        }
        return sb.toString();
    }

    public float value(int k) {
        return k < values.size() ? values.get(k) : 0;
    }
}
