package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Calibration of the abstract model against the detailed one: the same starting species in the same sample region
 * (a 24-block tank with mats on the floor, eaten and regrowing at a known rate), run in detail and abstractly. The
 * abstract model's free parameters ({@link RegionFitness.Calibration}) are fitted by grid search to the detailed
 * outcomes; the report gives both, the error and flags large mismatches. Run with {@code ./gradlew perfTest}.
 */
class RegionCalibrationTest {
    record Scenario(String name, String body, boolean sexual, int founders, int predators, float regrow) {}

    static final Scenario[] SCENARIOS = {
            new Scenario("blob, rich mats", "blob", false, 60, 0, 0.004f),
            new Scenario("blob, poor mats", "blob", false, 60, 0, 0.0012f),
            new Scenario("sexual blob", "blob", true, 60, 0, 0.004f),
            new Scenario("worm", "worm", false, 60, 0, 0.004f),
            new Scenario("blob + predators", "blob", false, 60, 8, 0.004f),
            // (3 December 2026) lineages that don't feed through a mouth: an osmotroph digesting the mats under it, a
            // phototroph in the tank's light (0.5), a filter feeder settled in its plankton (0.1 a block)
            new Scenario("osmotroph cluster", "osmotroph", false, 60, 0, 0.004f),
            new Scenario("phototroph cluster", "phototroph", false, 60, 0, 0.004f),
            new Scenario("filter feeder", "filter", false, 60, 0, 0.004f)};

    /** The starting genome of a scenario (the same in both models). */
    static Genome genome(Scenario sc) {
        return switch (sc.body()) {
            case "osmotroph" -> Nucleation.genome(java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(7),
                    new CellProfile(CellProfile.Trophic.OSMOTROPH, CellProfile.Wall.FLEXIBLE, CellProfile.Growth.DETERMINATE), 3, 15);
            case "phototroph" -> Nucleation.genome(java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(7),
                    new CellProfile(CellProfile.Trophic.PHOTOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.DETERMINATE), 3, 15);
            case "filter" -> LifeTest.settlingFilterFeeder();
            default -> Genome.founder(0.3, sc.body(), sc.sexual(), false);
        };
    }

    /** A founder's starting size in the detailed model (a cluster's is its units'). */
    static float startSize(Scenario sc, Genome g) {
        return sc.body().equals("osmotroph") || sc.body().equals("phototroph") ? Nucleation.size(3) : (float) (g.trait(Genome.Trait.MAX_SIZE) * 0.6);
    }
    static final int[] MINUTES = {5, 10, 20};
    static final Population.Rules RULES = new Population.Rules(4, 4000, Genome.Limits.DEFAULT, Population.Control.BOTH, 24, 2, 20000,
            Population.Rules.DEFAULT_COMPATIBILITY);

    /** Detailed outcome: living prey-lineage and predator-lineage organisms at each mark. */
    static double[][] detailed(Scenario sc, long seed) {
        FounderSurvivalTest.Mats tank = new FounderSurvivalTest.Mats(24);
        float regrow = sc.regrow();
        Population p = new Population(seed);
        Genome start = genome(sc);
        float size0 = startSize(sc, start);
        for (int k = 0; k < sc.founders(); k++) {
            double x = 1 + (k * 7.31) % 22, y = 0.5 + (k * 1.7) % 6, z = 1 + (k * 5.3) % 22;
            if (start.profile() == CellProfile.ANIMAL && start.trait(Genome.Trait.FILTER) == 0) p.spawn(x, y, z, k / 60.0, sc.body(), sc.sexual(), false);
            else p.add(x, y, z, size0, Population.capacity(size0) * start.body().phenotype(12).tissue * 0.9f, 0, start, false);
        }
        for (int k = 0; k < sc.predators(); k++) p.spawn(1 + (k * 3.7) % 22, 1 + (k * 2.3) % 6, 1 + (k * 9.1) % 22, 0.9, "blob", false, true);
        double[][] out = new double[MINUTES.length][2];
        int m = 0;
        for (int t = 1; t <= MINUTES[MINUTES.length - 1] * 1200; t++) {
            grow(tank, p.time(), regrow);
            p.tick(tank, RULES);
            if (m < MINUTES.length && t == MINUTES[m] * 1200) {
                java.util.Map<Genome, Boolean> hunts = new java.util.IdentityHashMap<>();
                for (int i = 0; i < p.count(); i++) {
                    if (p.dead(i)) continue;
                    boolean predator = hunts.computeIfAbsent(p.genome(i), g -> RegionFitness.profile(g, RegionFitness.adultSize(g), RULES).predator());
                    out[m][predator ? 1 : 0]++;
                }
                m++;
            }
        }
        return out;
    }

    private static void grow(FounderSurvivalTest.Mats tank, long time, float regrow) {
        if (time == tank.lastGrow) return;
        float g = regrow * (time - tank.lastGrow);
        tank.lastGrow = time;
        for (int k = 0; k < tank.stock.length; k++) tank.stock[k] = Math.min(FounderSurvivalTest.Mats.STOCK, tank.stock[k] + g);
    }

    /** The tank as an abstract region. */
    static RegionModel.Environment environment(float regrow) {
        int columns = 24 * 24;
        float[] production = new float[RegionModel.FOODS], cap = new float[RegionModel.FOODS];
        production[Habitat.Food.MAT.ordinal()] = regrow * columns;
        cap[Habitat.Food.MAT.ordinal()] = FounderSurvivalTest.Mats.STOCK * columns;
        // (the tank: the default light, 0.5, and a little plankton, 0.1 a block, which filtering never runs down)
        return new RegionModel.Environment(24, columns, 24 * 24 * 24, 0.5, 1, Double.NaN, production, cap, Habitat.SUSPENDED, 0, 0);
    }

    /** Abstract outcome for the same start. */
    static double[][] abstracted(Scenario sc, RegionFitness.Calibration c, long seed) {
        RegionModel model = new RegionModel(seed, new Innovations());
        model.setCalibration(c);
        RegionModel.Region r = model.put(0, 0, environment(sc.regrow()));
        r.stock[Habitat.Food.MAT.ordinal()] = r.env.stockCap()[Habitat.Food.MAT.ordinal()]; // the tank starts full
        Genome g = genome(sc);
        RegionModel.Species s = model.newSpecies(g, RegionFitness.adultSize(g) * 0.75f, 0);
        r.counts.put(s.id(), (double) sc.founders());
        int predatorId = -1;
        if (sc.predators() > 0) {
            Genome pg = Genome.founder(0.9, "blob", false, true);
            RegionModel.Species ps = model.newSpecies(pg, RegionFitness.adultSize(pg) * 0.75f, 0);
            r.counts.put(ps.id(), (double) sc.predators());
            predatorId = ps.id();
        }
        RegionModel.Flow still = (x, z, d, t, o) -> o[0] = o[1] = o[2] = 0;
        RegionModel.Sampler none = (x, z) -> null;
        double[][] out = new double[MINUTES.length][2];
        int m = 0;
        for (int step = 1; m < MINUTES.length; step++) {
            model.step(RULES, still, none);
            if (step * RegionModel.STEP == MINUTES[m] * 1200) {
                for (var e : r.counts.entrySet()) {
                    RegionModel.Species sp = model.species(e.getKey());
                    boolean predator = sp != null && RegionFitness.profile(sp.representative(), sp.size(), RULES).predator();
                    out[m][predator ? 1 : 0] += e.getValue();
                }
                m++;
            }
        }
        return out;
    }

    static double error(double[][] detailed, double[][] abstracted) {
        double e = 0;
        for (int m = 0; m < MINUTES.length; m++) {
            for (int k = 0; k < 2; k++) {
                double a = Math.log(1 + detailed[m][k]), b = Math.log(1 + abstracted[m][k]);
                e += (a - b) * (a - b);
            }
        }
        return e;
    }

    @Test
    @Tag("perf")
    void calibrate() {
        System.out.println("calibration: detailed runs (20 minutes each) ...");
        List<double[][]> reference = new ArrayList<>();
        for (Scenario sc : SCENARIOS) {
            reference.add(detailed(sc, 21));
            System.out.flush();
        }
        RegionFitness.Calibration start = RegionFitness.Calibration.DEFAULT, best = start;
        double bestError = Double.MAX_VALUE;
        for (double search = 0.4; search <= 2.01; search += 0.2) {
            for (double birth : new double[]{0.7, 1, 1.5, 2.2, 3.2, 4.5, 6.5}) {
                for (double starve : new double[]{0.1, 0.25, 1}) {
                    for (double maturity : new double[]{0.12, 0.25, 0.5, 1}) {
                        RegionFitness.Calibration c = start.withSearch(search).withBirthCost(birth).withStarve(starve).withMaturity(maturity);
                        double e = 0;
                        // (the predator scenario alone fits the encounter rate, below)
                        for (int k = 0; k < SCENARIOS.length; k++) if (SCENARIOS[k].predators() == 0) e += error(reference.get(k), abstracted(SCENARIOS[k], c, 5));
                        if (e < bestError) {
                            bestError = e;
                            best = c;
                        }
                    }
                }
            }
        }
        double bestEncounter = best.encounter(), encounterError = Double.MAX_VALUE;
        for (double encounter : new double[]{1, 2.5, 5, 10, 20, 40, 80, 160, 320, 640}) {
            double e = total(reference, best.withEncounter(encounter));
            if (e < encounterError) {
                encounterError = e;
                bestEncounter = encounter;
            }
        }
        best = best.withEncounter(bestEncounter);
        System.out.printf(Locale.ROOT, "fitted: search %.2f, birth cost %.3f, starve %.2f, maturity x%.1f, encounter %.1f (error %.3f; default's %.3f)%n",
                best.search(), best.birthCost(), best.starve(), best.maturity(), best.encounter(), total(reference, best), total(reference, start));
        System.out.println("scenario            | minute | detailed (prey / predators) | abstract, default | abstract, fitted | mismatch");
        int flagged = 0;
        for (int k = 0; k < SCENARIOS.length; k++) {
            double[][] d = reference.get(k), a = abstracted(SCENARIOS[k], start, 5), f = abstracted(SCENARIOS[k], best, 5);
            for (int m = 0; m < MINUTES.length; m++) {
                String flag = "";
                for (int j = 0; j < 2; j++) {
                    boolean extinctD = d[m][j] < 0.5, extinctF = f[m][j] < 0.5;
                    double ratio = (f[m][j] + 1) / (d[m][j] + 1);
                    if (extinctD != extinctF && (j == 0 || SCENARIOS[k].predators() > 0)) flag += (j == 0 ? " prey" : " predators") + " extinction differs";
                    else if (ratio > 1.5 || ratio < 1 / 1.5) flag += String.format(Locale.ROOT, " %s off x%.2f", j == 0 ? "prey" : "predators", ratio);
                }
                if (!flag.isEmpty()) flagged++;
                System.out.printf(Locale.ROOT, "%-19s | %6d | %6.0f / %4.0f | %6.0f / %4.0f | %6.0f / %4.0f |%s%n", SCENARIOS[k].name(), MINUTES[m], d[m][0], d[m][1],
                        a[m][0], a[m][1], f[m][0], f[m][1], flag.isEmpty() ? " ok" : " LARGE:" + flag);
            }
        }
        System.out.println(flagged + " large mismatches (more than 1.5x apart, or extinction in one model only)");
    }

    private static double total(List<double[][]> reference, RegionFitness.Calibration c) {
        double e = 0;
        for (int k = 0; k < SCENARIOS.length; k++) e += error(reference.get(k), abstracted(SCENARIOS[k], c, 5));
        return e;
    }
}
