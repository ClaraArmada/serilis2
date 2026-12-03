package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The abstract population model: growth on a food budget, starvation, migration, marine snow, evolution, handoff, saving. */
class RegionModelTest {
    static final Population.Rules RULES = new Population.Rules(4, 4000, Genome.Limits.DEFAULT, Population.Control.BOTH, 24, 2, 20000,
            Population.Rules.DEFAULT_COMPATIBILITY);
    static final RegionModel.Flow STILL = (x, z, d, t, o) -> o[0] = o[1] = o[2] = 0;

    static RegionModel.Environment env(float matProduction, double depth) {
        float[] production = new float[RegionModel.FOODS], cap = new float[RegionModel.FOODS];
        production[Habitat.Food.MAT.ordinal()] = matProduction;
        cap[Habitat.Food.MAT.ordinal()] = matProduction * 10_000;
        cap[Habitat.Food.DETRITUS.ordinal()] = matProduction > 0 ? 5000 : 0; // (a barren region has no detritus to start on)
        return new RegionModel.Environment(depth, 4096, 4096 * depth, Math.exp(-depth / 20), 1, Double.NaN, production, cap);
    }

    @Test
    void populationsFollowTheirFood() {
        RegionModel model = new RegionModel(1, new Innovations());
        RegionModel.Region rich = model.put(0, 0, env(8, 16)), barren = model.put(5, 5, env(0, 16));
        Genome g = Genome.founder(0.3);
        RegionModel.Species s = model.newSpecies(g, RegionFitness.adultSize(g), 0);
        rich.counts().put(s.id(), 50.0);
        barren.counts().put(s.id(), 50.0);
        RegionModel.Sampler none = (x, z) -> null;
        for (int k = 0; k < 240; k++) model.step(RULES, STILL, none); // 20 minutes
        assertTrue(rich.total() > 100, "fed, they multiply: " + rich.total());
        assertTrue(barren.total() < 1, "unfed, they die out: " + barren.total());
        double[] stats = model.stats();
        assertTrue(stats[0] > 50 && stats[1] > 50, "births and deaths: " + java.util.Arrays.toString(stats));
        // fitness reads the genome: a species that never splits doesn't grow
        RegionFitness.Profile p = RegionFitness.profile(g, RegionFitness.adultSize(g), RULES);
        assertTrue(p.reproduces() && p.intake() > 0 && p.cost() > 0 && p.lifespan() > 10_000);
    }

    @Test
    void currentsCarryThemAndDetritusSinksDeeper() {
        RegionModel model = new RegionModel(2, new Innovations());
        RegionModel.Sampler sampler = (rx, rz) -> rx == 1 && rz == 0 ? env(4, 60) : rx >= -1 && rx <= 2 && rz == 0 ? env(4, 16) : null;
        RegionModel.Region home = model.regionAt(0, 0, sampler);
        model.regionAt(1, 0, sampler);
        Genome g = Genome.founder(0.3);
        RegionModel.Species s = model.newSpecies(g, RegionFitness.adultSize(g), 0);
        home.counts().put(s.id(), 200.0);
        home.stock[Habitat.Food.DETRITUS.ordinal()] = 4000;
        RegionModel.Flow east = (x, z, d, t, o) -> {
            o[0] = 0.03f;
            o[1] = o[2] = 0;
        };
        for (int k = 0; k < 24; k++) model.step(RULES, east, sampler);
        RegionModel.Region downstream = model.region(1, 0), upstream = model.region(-1, 0);
        assertNotNull(downstream);
        assertTrue(downstream.counts().getOrDefault(s.id(), 0.0) > 1, "carried east");
        assertTrue(upstream == null || upstream.counts().getOrDefault(s.id(), 0.0) < downstream.counts().get(s.id()), "more downstream than up");
        assertTrue(downstream.stock(Habitat.Food.DETRITUS.ordinal()) > 0, "marine snow reaches the deeper region");
        // land stops them
        assertNull(model.regionAt(0, 3, sampler));
    }

    @Test
    void speciesEvolveAndSplit() {
        RegionModel model = new RegionModel(3, new Innovations());
        RegionModel.Region r = model.put(0, 0, env(40, 16));
        Genome g = Genome.founder(0.3);
        RegionModel.Species s = model.newSpecies(g, RegionFitness.adultSize(g), 0);
        r.counts().put(s.id(), 300.0);
        Population.Rules fast = new Population.Rules(4, 4000, new Genome.Limits(Genome.FIXED + 4, 64, 0.2, 0.25), Population.Control.BOTH, 24, 2, 20000, 2f);
        for (int k = 0; k < 1500; k++) model.step(fast, STILL, (x, z) -> null);
        // (the representative moves on, or the founding species is gone altogether, replaced by those split off it)
        assertTrue(model.species(s.id()) == null || model.species(s.id()).representative() != g, "the representative moves on");
        assertTrue(model.stats()[3] >= 1, "a species split off: " + java.util.Arrays.toString(model.stats()));
    }

    @Test
    void handoffSpawnsAndGathersBack() {
        RegionModel model = new RegionModel(4, new Innovations());
        RegionModel.Region r = model.put(0, 0, env(8, 16));
        Genome g = Genome.founder(0.3);
        RegionModel.Species s = model.newSpecies(g, RegionFitness.adultSize(g), 0);
        r.counts().put(s.id(), 12.4);
        model.enterDetail(r);
        assertTrue(r.detailed());
        int[] first = model.takeOwed(r, 5), rest = model.takeOwed(r, 100);
        assertEquals(5, first.length);
        assertTrue(rest.length >= 7 && rest.length <= 8, "the rest: " + rest.length);
        assertSame(g, model.memberGenome(s.id()));
        // back: the individuals become counts, their genomes the species' new variants
        Genome changed = g.mutate(java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(1), Genome.Limits.DEFAULT, new Innovations());
        List<Genome> genomes = new ArrayList<>(List.of(changed, changed, changed, g));
        List<Float> sizes = new ArrayList<>(List.of(0.2f, 0.2f, 0.2f, 0.18f));
        model.leaveDetail(r, genomes, sizes, 4f);
        assertFalse(r.detailed());
        assertEquals(4, r.total(), 1e-9);
        assertSame(changed, model.species(s.id()).representative(), "the most common genome represents the species");
    }

    @Test
    void savesAndLoads() {
        RegionModel model = new RegionModel(5, new Innovations());
        RegionModel.Region r = model.put(2, -3, env(8, 16));
        Genome g = Genome.founder(0.3, "worm");
        RegionModel.Species s = model.newSpecies(g, 0.3f, 0);
        r.counts().put(s.id(), 42.0);
        model.put(9, 9, null);
        RegionModel back = new RegionModel(6, new Innovations());
        back.load(model.save(), Genome.Limits.DEFAULT);
        assertEquals(42.0, back.region(2, -3).counts().get(s.id()), 1e-4);
        assertArrayEquals(g.encode(), back.species(s.id()).representative().encode());
        assertNotNull(back.region(9, 9));
        assertNull(back.region(9, 9).environment(), "land is remembered as land");
    }
}
