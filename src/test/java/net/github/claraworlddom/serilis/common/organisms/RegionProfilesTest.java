package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The abstract model judges lineages by how they live (3 December 2026): phototrophs by the light, osmotrophs by the
 * floor food under them and dissolved matter, filter feeders by the plankton, chemotrophs by the vents; only those with
 * a mouth eat through one; settled adults don't migrate.
 */
class RegionProfilesTest {
    static final Population.Rules RULES = RegionModelTest.RULES;

    static Genome cluster(CellProfile.Trophic t, CellProfile.Wall w) {
        return Nucleation.genome(RandomGeneratorFactory.of("L64X128MixRandom").create(3), new CellProfile(t, w, CellProfile.Growth.DETERMINATE), 3, 15);
    }

    /** A region: {@code depth} deep, light falling over 20 blocks, mats and detritus as given, the water's chemistry. */
    static RegionModel.Environment env(double depth, float mats, float detritus, double suspended, double dissolved, double chemicals) {
        float[] production = new float[RegionModel.FOODS], cap = new float[RegionModel.FOODS];
        production[Habitat.Food.MAT.ordinal()] = mats;
        cap[Habitat.Food.MAT.ordinal()] = mats * 10_000;
        production[Habitat.Food.DETRITUS.ordinal()] = detritus;
        cap[Habitat.Food.DETRITUS.ordinal()] = detritus * 10_000;
        return new RegionModel.Environment(depth, 4096, 4096 * depth, Math.exp(-depth / 20), 1, Double.NaN, production, cap, suspended, dissolved, chemicals);
    }

    /** Living after 20 minutes from 50 in a region. */
    static double grow(Genome g, RegionModel.Environment e) {
        RegionModel model = new RegionModel(1, new Innovations());
        RegionModel.Region r = model.put(0, 0, e);
        for (int k = 0; k < RegionModel.FOODS; k++) r.stock[k] = e.stockCap()[k];
        RegionModel.Species s = model.newSpecies(g, RegionFitness.adultSize(g) * 0.75f, 0);
        r.counts().put(s.id(), 50.0);
        for (int k = 0; k < 240; k++) model.step(RULES, RegionModelTest.STILL, (x, z) -> null);
        return r.total();
    }

    @Test
    void onlyLineagesWithAMouthEatThroughOne() {
        RegionFitness.Profile animal = RegionFitness.profile(Genome.founder(0.3), 0, RULES);
        assertTrue(animal.mouth && animal.intake > 0, "an animal eats through its mouth");
        for (CellProfile.Trophic t : new CellProfile.Trophic[]{CellProfile.Trophic.OSMOTROPH, CellProfile.Trophic.PHOTOTROPH, CellProfile.Trophic.CHEMOTROPH}) {
            RegionFitness.Profile p = RegionFitness.profile(cluster(t, CellProfile.Wall.FLEXIBLE), 0, RULES);
            assertFalse(p.mouth, t + " has no mouth");
            assertEquals(0, p.intake, t + " takes nothing in through one");
        }
        RegionFitness.Profile walled = RegionFitness.profile(cluster(CellProfile.Trophic.PHAGOTROPH, CellProfile.Wall.RIGID), 0, RULES);
        assertFalse(walled.mouth, "a walled phagotroph can't take particles in");
        assertEquals(0, walled.swim, "nor beat cilia");
        RegionFitness.Profile osmotroph = RegionFitness.profile(cluster(CellProfile.Trophic.OSMOTROPH, CellProfile.Wall.FLEXIBLE), 0, RULES);
        assertTrue(osmotroph.sole > 0 && osmotroph.soleEfficiency[Habitat.Food.DETRITUS.ordinal()] > 0, "an osmotroph digests the detritus under it");
        RegionFitness.Profile phototroph = RegionFitness.profile(cluster(CellProfile.Trophic.PHOTOTROPH, CellProfile.Wall.RIGID), 0, RULES);
        assertTrue(phototroph.photo > 0 && phototroph.sole == 0, "a phototroph lives on light");
        RegionFitness.Profile filter = RegionFitness.profile(LifeTest.settlingFilterFeeder(), 0, RULES);
        assertTrue(filter.filterVolume > 0 && filter.settles, "a filter feeder strains the water and settles");
    }

    @Test
    void eachIsJudgedByWhatItLivesOn() {
        Genome phototroph = cluster(CellProfile.Trophic.PHOTOTROPH, CellProfile.Wall.RIGID);
        Genome osmotroph = cluster(CellProfile.Trophic.OSMOTROPH, CellProfile.Wall.FLEXIBLE);
        Genome chemotroph = cluster(CellProfile.Trophic.CHEMOTROPH, CellProfile.Wall.RIGID);
        Genome filter = LifeTest.settlingFilterFeeder();
        double lit = grow(phototroph, env(4, 1, 0, 0.1, 0, 0)), dark = grow(phototroph, env(120, 1, 0, 0.1, 0, 0));
        double detritus = grow(osmotroph, env(60, 0, 1, 0.1, 0, 0)), bare = grow(osmotroph, env(60, 0, 0, 0.1, 0, 0));
        double vents = grow(chemotroph, env(60, 1, 1, 0.1, 0, 0.05)), noVents = grow(chemotroph, env(60, 1, 1, 0.1, 0, 0));
        double plankton = grow(filter, env(20, 0, 0, 1, 0, 0)), clear = grow(filter, env(20, 0, 0, 0, 0, 0));
        System.out.printf(Locale.ROOT, "regions (living after 20 minutes from 50): phototroph lit %.0f / dark %.0f; osmotroph on detritus %.0f / bare %.0f; "
                + "chemotroph at vents %.0f / none %.0f; filter feeder in plankton %.0f / clear water %.0f%n", lit, dark, detritus, bare, vents, noVents, plankton, clear);
        assertTrue(lit > 50 && dark < 1, "phototrophs grow in the light and die in the dark");
        assertTrue(detritus > 50 && bare < 1, "osmotrophs live on detritus");
        assertTrue(vents > 50 && noVents < 1, "chemotrophs live at vents (mats and detritus don't feed them)");
        assertTrue(plankton > 50 && clear < plankton / 4, "filter feeders live on plankton");
    }

    @Test
    void settledAdultsStayPut() {
        RegionModel.Flow east = (x, z, d, t, o) -> {
            o[0] = 0.03f;
            o[1] = o[2] = 0;
        };
        double[] moved = new double[2];
        Genome[] genomes = {LifeTest.settlingFilterFeeder(), LifeTest.traits(Genome.founder(0.5), Genome.Trait.DIET_SUSPENDED, 1, Genome.Trait.FILTER, 1)};
        for (int c = 0; c < 2; c++) {
            RegionModel model = new RegionModel(2, new Innovations());
            RegionModel.Environment e = env(20, 0, 0, 0.5, 0, 0);
            RegionModel.Sampler sampler = (rx, rz) -> rx >= 0 && rx <= 3 && rz == 0 ? e : null;
            RegionModel.Region home = model.regionAt(0, 0, sampler);
            RegionModel.Species s = model.newSpecies(genomes[c], RegionFitness.adultSize(genomes[c]), 0);
            home.counts().put(s.id(), 200.0);
            for (int k = 0; k < 6; k++) model.step(RULES, east, sampler);
            RegionModel.Region next = model.region(1, 0);
            moved[c] = next == null ? 0 : next.counts().getOrDefault(s.id(), 0.0);
        }
        System.out.printf(Locale.ROOT, "regions: carried east in 30 s, settled filter feeders %.1f, drifting ones %.1f%n", moved[0], moved[1]);
        assertTrue(moved[0] < moved[1] / 4, "held fast, adults don't drift: only the young do");
    }
}
