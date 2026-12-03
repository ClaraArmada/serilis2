package net.github.claraworlddom.serilis.common.organisms;

import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.tectonic.Period;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Locale;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Kinds of life beyond animals (3 December 2026): where and when each arises, kind-gated traits, the genome format
 * -12 lineage, the retired static blocks, and populations of macroalgae, slime moulds and lichens living by their own
 * capabilities.
 */
@org.junit.jupiter.api.Timeout(value = 600)
class KindsTest {
    private static Lineage.Site water(boolean salt, int depth, int light, double t, Organism.Substrate floor, float oxygen, float food) {
        return new Lineage.Site(true, salt, depth, light, t, floor, 0.6, oxygen, food, false);
    }

    private static Lineage.Site land(int light, double t, Organism.Substrate ground, double humidity, boolean detritus) {
        return new Lineage.Site(false, false, 0, light, t, ground, humidity, 1, 0, detritus);
    }

    // ---------------------------------------------------------------- where and when

    @Test
    void noComplexKindsInTheTonian() {
        Lineage.Site shallows = water(true, 4, 12, 15, Organism.Substrate.ROCK, 1, 0.5f);
        Lineage.Site rock = land(15, 15, Organism.Substrate.ROCK, 0.7, false);
        for (Lineage l : Lineage.NATURAL) {
            assertFalse(l.evolvedBy(Period.TONIAN), l + " in the Tonian");
            assertFalse(l.spawnsIn(shallows, Period.TONIAN) || l.spawnsIn(rock, Period.TONIAN), l + " arises in the Tonian");
        }
    }

    @Test
    void earlyEdiacaranHasAlgaeSpongesAndColoniesOnly() {
        Lineage.Site shallows = water(true, 4, 12, 15, Organism.Substrate.ROCK, 1, 0.5f);
        assertTrue(Lineage.GREEN_ALGA.spawnsIn(shallows, Period.EARLY_EDIACARAN));
        assertTrue(Lineage.RED_ALGA.spawnsIn(shallows, Period.EARLY_EDIACARAN));
        assertTrue(Lineage.SPONGE.spawnsIn(shallows, Period.EARLY_EDIACARAN));
        assertTrue(Lineage.CHOANOFLAGELLATE.spawnsIn(shallows, Period.EARLY_EDIACARAN));
        // brown algae are Mesozoic at the earliest; no slime moulds or lichens on the Ediacaran's land
        assertFalse(Lineage.BROWN_ALGA.spawnsIn(shallows, Period.EARLY_EDIACARAN));
        assertTrue(Lineage.BROWN_ALGA.spawnsIn(shallows, Period.CENOZOIC));
        assertFalse(Lineage.LICHEN.spawnsIn(land(15, 15, Organism.Substrate.ROCK, 0.7, false), Period.EARLY_EDIACARAN));
        assertFalse(Lineage.SLIME_MOULD.spawnsIn(land(8, 15, Organism.Substrate.MUD, 0.8, true), Period.EARLY_EDIACARAN));
    }

    @Test
    void eachKindArisesOnlyWhereItLives() {
        Period now = Period.CENOZOIC;
        // kelp: cool, rocky, lit sea; not warm water, sand, fresh water or the dark
        assertTrue(Lineage.BROWN_ALGA.spawnsIn(water(true, 8, 7, 12, Organism.Substrate.ROCK, 1, 0.1f), now));
        assertFalse(Lineage.BROWN_ALGA.spawnsIn(water(true, 8, 7, 25, Organism.Substrate.ROCK, 1, 0.1f), now));
        assertFalse(Lineage.BROWN_ALGA.spawnsIn(water(true, 8, 7, 12, Organism.Substrate.SAND, 1, 0.1f), now));
        assertFalse(Lineage.BROWN_ALGA.spawnsIn(water(false, 8, 7, 12, Organism.Substrate.ROCK, 1, 0.1f), now));
        assertFalse(Lineage.BROWN_ALGA.spawnsIn(water(true, 14, 1, 12, Organism.Substrate.ROCK, 1, 0.1f), now));
        // red algae live deepest: dim light at 30 deep, where green algae can't
        Lineage.Site deep = water(true, 30, 2, 10, Organism.Substrate.GRAVEL, 1, 0.1f);
        assertTrue(Lineage.RED_ALGA.spawnsIn(deep, now));
        assertFalse(Lineage.GREEN_ALGA.spawnsIn(deep, now));
        // green algae in bright fresh shallows too
        assertTrue(Lineage.GREEN_ALGA.spawnsIn(water(false, 2, 13, 18, Organism.Substrate.MUD, 1, 0.1f), now));
        // sponges need oxygen and food in the water, and a hard floor
        assertTrue(Lineage.SPONGE.spawnsIn(water(true, 10, 5, 10, Organism.Substrate.ROCK, 0.9f, 0.2f), now));
        assertFalse(Lineage.SPONGE.spawnsIn(water(true, 10, 5, 10, Organism.Substrate.ROCK, 0.1f, 0.2f), now));
        assertFalse(Lineage.SPONGE.spawnsIn(water(true, 10, 5, 10, Organism.Substrate.ROCK, 0.9f, 0.0f), now));
        // lichens on bare rock in the open; not in water, not on soil
        assertTrue(Lineage.LICHEN.spawnsIn(land(15, 5, Organism.Substrate.ROCK, 0.4, false), now));
        assertFalse(Lineage.LICHEN.spawnsIn(land(15, 5, Organism.Substrate.MUD, 0.4, false), now));
        assertFalse(Lineage.LICHEN.spawnsIn(water(false, 1, 14, 5, Organism.Substrate.ROCK, 1, 0), now));
        // slime moulds on damp, shaded ground with rotting matter or soil; not in the dry or the full sun
        assertTrue(Lineage.SLIME_MOULD.spawnsIn(land(10, 18, Organism.Substrate.MUD, 0.8, true), now));
        assertFalse(Lineage.SLIME_MOULD.spawnsIn(land(10, 18, Organism.Substrate.MUD, 0.3, true), now));
        assertFalse(Lineage.SLIME_MOULD.spawnsIn(land(15, 18, Organism.Substrate.MUD, 0.8, true), now));
    }

    // ---------------------------------------------------------------- kind-gated traits and the genome

    @Test
    void kindGatedTraitsEvolveOnlyWhereTheyApply() {
        SplittableRandom random = new SplittableRandom(3);
        Genome.Limits limits = new Genome.Limits(Genome.FIXED + 4, 64, 0.2, 0.25);
        Genome animal = Genome.founder(0.3).withTrait(Genome.Trait.MUTATION_RATE, 0.25);
        Genome kelp = Lineage.BROWN_ALGA.founder(random, 12).withTrait(Genome.Trait.MUTATION_RATE, 0.25);
        Genome mould = Lineage.SLIME_MOULD.founder(random, 15).withTrait(Genome.Trait.MUTATION_RATE, 0.25);
        Genome fungus = Nucleation.genome(random, new CellProfile(CellProfile.Trophic.OSMOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.MODULAR), 3, 15)
                .withTrait(Genome.Trait.MUTATION_RATE, 0.25);
        Genome.Trait[] kinds = {Genome.Trait.PIGMENT, Genome.Trait.GAS_BLADDER, Genome.Trait.SPORES, Genome.Trait.DROUGHT, Genome.Trait.AGGREGATION,
                Genome.Trait.DISPERSAL, Genome.Trait.HYPHAE, Genome.Trait.ENZYMES};
        Genome a = animal, k = kelp, m = mould, f = fungus;
        for (int n = 0; n < 300; n++) {
            a = a.mutate(random, limits);
            k = k.mutate(random, limits);
            m = m.mutate(random, limits);
            f = f.mutate(random, limits);
        }
        for (Genome.Trait t : kinds) assertEquals(t.initial, a.trait(t), 1e-6, "an animal's " + t + " never evolves");
        assertNotEquals(kelp.trait(Genome.Trait.PIGMENT), k.trait(Genome.Trait.PIGMENT), "kelp's pigment evolves");
        assertNotEquals(kelp.trait(Genome.Trait.GAS_BLADDER), k.trait(Genome.Trait.GAS_BLADDER), "kelp's gas bladders evolve");
        assertEquals(Genome.Trait.DROUGHT.initial, k.trait(Genome.Trait.DROUGHT), 1e-6, "kelp has no drought tolerance to evolve");
        assertEquals(Genome.Trait.HYPHAE.initial, k.trait(Genome.Trait.HYPHAE), 1e-6);
        assertNotEquals(mould.trait(Genome.Trait.AGGREGATION), m.trait(Genome.Trait.AGGREGATION), "a slime mould's aggregation threshold evolves");
        assertNotEquals(mould.trait(Genome.Trait.DISPERSAL), m.trait(Genome.Trait.DISPERSAL), "and its dispersal");
        assertEquals(Genome.Trait.PIGMENT.initial, m.trait(Genome.Trait.PIGMENT), 1e-6, "a slime mould has no pigment for depth");
        assertNotEquals(fungus.trait(Genome.Trait.HYPHAE), f.trait(Genome.Trait.HYPHAE), "an osmotroph's hyphae evolve");
        assertNotEquals(fungus.trait(Genome.Trait.ENZYMES), f.trait(Genome.Trait.ENZYMES), "and its enzymes");
        // the lineage is inherited, never mutated
        assertEquals(Lineage.BROWN_ALGA, k.profile().lineage());
        assertEquals(Lineage.SLIME_MOULD, m.profile().lineage());
    }

    @Test
    void lineageIsSavedAndOldGenomesLoadUnspecified() {
        SplittableRandom random = new SplittableRandom(5);
        for (Lineage l : Lineage.NATURAL) {
            Genome g = l.founder(random, 14);
            Genome back = Genome.decode(g.encode(), Genome.Limits.DEFAULT);
            assertNotNull(back, l + " decodes");
            assertEquals(g.profile(), back.profile(), l + " keeps its profile and lineage");
            assertEquals(g.body().nodeCount(), back.body().nodeCount());
        }
        // a genome of format -12 (the body as today, the profile without a lineage): loads as unspecified, same profile otherwise
        Genome cluster = Nucleation.genome(random, new CellProfile(CellProfile.Trophic.PHOTOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.MODULAR), 3, 15);
        float[] enc = cluster.encode();
        float[] old = Arrays.copyOf(enc, enc.length - 1);
        old[0] = -12;
        // (the trait count says how many traits it had: format -12 had fewer, but extra ones read as stored is fine)
        Genome loaded = Genome.decode(old, Genome.Limits.DEFAULT);
        assertNotNull(loaded);
        assertEquals(Lineage.UNSPECIFIED, loaded.profile().lineage());
        assertEquals(CellProfile.Trophic.PHOTOTROPH, loaded.profile().trophic());
        // kinds are separate species, and counted apart
        assertTrue(Genome.distance(Lineage.GREEN_ALGA.founder(random, 14), Lineage.RED_ALGA.founder(random, 14)) > Population.Rules.DEFAULT_COMPATIBILITY);
        assertEquals("brown alga", Lineage.BROWN_ALGA.profile().kind());
        assertEquals(Census.KINDS.length, Census.PROFILE_KINDS + Lineage.values().length - 1);
        for (Lineage l : Lineage.NATURAL) assertEquals(l.label, Census.KINDS[SpeciesBook.kind(l.profile())]);
        assertEquals(Lineage.LICHEN.profile(), CellProfile.ofKey(Lineage.LICHEN.profile().key()));
    }

    @Test
    void staticMacroLifeIsRetiredButMatsAndBloomsStay() {
        for (Organism o : Organism.values()) {
            boolean expected = switch (o) {
                case SEA_LETTUCE, KELP, RED_SEAWEED, SEAGRASS, SEA_SPONGE, SARGASSUM -> true;
                default -> false;
            };
            assertEquals(expected, o.retired(), o.id());
        }
    }

    // ---------------------------------------------------------------- populations

    /** A sunlit sea pool, light fading with depth (e^(-0.25 × depth)), oxygen and DOM bookkeeping. */
    static class Sea extends LifeTest.Pool {
        float surfaceLight = 1;
        double released;

        Sea() {
            size = 24;
            waterTop = 10;
            temperature = 12;
        }

        @Override
        public float light(double x, double y, double z) {
            return y >= waterTop ? surfaceLight : surfaceLight * (float) Math.exp(-0.25 * (waterTop - y));
        }

        @Override
        public void release(double x, double y, double z, float dom) {
            released += dom;
        }
    }

    @Test
    void macroalgaePersistAndMakeOxygen() {
        Sea sea = new Sea();
        sea.waterTop = 6; // (6 deep: a quarter of the surface light on the floor)
        Population p = new Population(11);
        SplittableRandom random = new SplittableRandom(11);
        for (int k = 0; k < 24; k++) {
            Lineage l = k % 3 == 0 ? Lineage.GREEN_ALGA : k % 3 == 1 ? Lineage.BROWN_ALGA : Lineage.RED_ALGA;
            p.seed(l, 2 + random.nextDouble() * 20, 0.05, 2 + random.nextDouble() * 20, sea.temperature, false);
        }
        int[] start = p.lineageCounts();
        double madeAt5 = 0;
        int ticks = 24000; // 20 minutes
        for (int t = 0; t < ticks; t++) {
            p.tick(sea, LifeTest.RULES);
            if (t == 6000) madeAt5 = sea.made;
        }
        int[] end = p.lineageCounts();
        int held = 0, algae = 0;
        for (int i = 0; i < p.count(); i++) {
            if (p.dead(i) || !p.genome(i).profile().lineage().alga()) continue;
            algae++;
            if (p.attached(i)) held++;
            if (algae <= 6) System.out.printf(Locale.ROOT, "  %s size %.3f (max %.3f) energy %.2f of capacity, y %.2f%n", p.genome(i).profile().lineage().id(), p.size(i),
                    Population.modularMaxSize(p.genome(i)), p.energy(i) / p.capacityOf(i), p.y(i));
        }
        long[] stats = p.kindStats();
        System.out.printf(Locale.ROOT, "macroalgae: start green/brown/red %d/%d/%d, after 20 min %d/%d/%d (held %d of %d); oxygen into the water %.1f g (%.1f in the last 15 min), DOM exuded %.2f; spores %d%n",
                start[1], start[2], start[3], end[1], end[2], end[3], held, algae, sea.made, sea.made - madeAt5, sea.released, stats[0]);
        assertTrue(algae >= 24, "macroalgae persist: " + algae);
        for (int k = 1; k <= 3; k++) assertTrue(end[k] >= start[k], Lineage.values()[k] + " holds its own: " + end[k]);
        assertTrue(held > algae / 2, "most are held fast: " + held + " of " + algae);
        assertTrue(sea.made - madeAt5 > 0, "they keep making oxygen");
        assertTrue(sea.released > 0, "and exude dissolved organic matter");
    }

    @Test
    void pigmentPaysInTheDeepAndCostsInTheShallows() {
        // two red algae differing only in pigment, at 8 blocks deep and at the surface: energy gained by light
        double[] deep = new double[2], shallow = new double[2];
        for (int depth = 0; depth < 2; depth++) {
            for (int pig = 0; pig < 2; pig++) {
                Sea sea = new Sea();
                sea.waterTop = depth == 0 ? 9 : 1;
                Population p = new Population(7);
                int i = p.seed(Lineage.RED_ALGA, 12, 0.05, 12, sea.temperature, false);
                p.genome[i] = p.genome(i).withTrait(Genome.Trait.PIGMENT, pig == 0 ? 0 : 1).withTrait(Genome.Trait.SPORES, 0)
                        .withTrait(Genome.Trait.MAX_SIZE, 0.2);
                for (int t = 0; t < 2000; t++) p.tick(sea, LifeTest.RULES);
                (depth == 0 ? deep : shallow)[pig] = sea.made;
            }
        }
        System.out.printf(Locale.ROOT, "oxygen made in 100 s, without / with pigment: 8 deep %.3f / %.3f g, at the surface %.3f / %.3f g%n",
                deep[0], deep[1], shallow[0], shallow[1]);
        assertTrue(deep[1] > deep[0] * 1.3, "pigment pays in dim deep light");
        assertTrue(shallow[1] < shallow[0], "and costs in bright shallows");
    }

    @Test
    void grazersEatLivingAlgae() {
        Sea sea = new Sea();
        sea.waterTop = 4;
        Population p = new Population(21);
        for (int k = 0; k < 12; k++) p.seed(Lineage.GREEN_ALGA, 4 + k, 0.05, 8, sea.temperature, false);
        for (int t = 0; t < 400; t++) p.tick(sea, LifeTest.RULES); // (settle)
        for (int k = 0; k < 12; k++) p.acclimate(p.spawn(4 + k + 0.2, 0.3, 8.2, 0.1), sea.temperature);
        for (int t = 0; t < 3000; t++) p.tick(sea, LifeTest.RULES);
        long bites = p.kindStats()[2];
        System.out.printf(Locale.ROOT, "grazers took %d bites off living sea lettuce in 150 s%n", bites);
        assertTrue(bites > 0, "founders graze living algae");
    }

    /** Land: rock or soil to y 4, open air above; the pool's sea elsewhere not used. */
    static class Land extends LifeTest.Pool {
        boolean soil;

        Land() {
            size = 16;
            waterTop = 0;
            temperature = 15;
        }

        @Override
        public Medium medium(int x, int y, int z) {
            if (x < 0 || z < 0 || y < 0 || x >= size || z >= size || y >= 40) return Medium.SOLID;
            return y < 4 ? Medium.SOLID : Medium.AIR;
        }

        @Override
        public float soil(double x, double y, double z) {
            return soil ? 1 : 0;
        }
    }

    @Test
    void lichensSurviveDroughtDormantAndGrowWhenWet() {
        // a dry spell (no rain) then rain: a lichen with drought tolerance lives through the dry spell dormant; one
        // without dries out and wears away
        int[] alive = new int[2];
        for (int tolerant = 0; tolerant < 2; tolerant++) {
            Land land = new Land();
            land.light = 1;
            land.sun = 1;
            land.drying = 1.5f;
            Population p = new Population(31);
            int n = 10;
            for (int k = 0; k < n; k++) {
                int i = p.seed(Lineage.LICHEN, 2 + k, 4.02, 6, land.temperature, true);
                p.genome[i] = p.genome(i).withTrait(Genome.Trait.DROUGHT, tolerant == 0 ? 0 : 0.9);
            }
            for (int t = 0; t < 12000; t++) p.tick(land, LifeTest.RULES); // 10 minutes dry
            land.drying = -1; // rain
            for (int t = 0; t < 6000; t++) p.tick(land, LifeTest.RULES);
            int[] counts = p.lineageCounts();
            alive[tolerant] = counts[Lineage.LICHEN.ordinal()];
        }
        System.out.printf(Locale.ROOT, "lichens alive after a 10-minute drought and 5 minutes of rain: intolerant %d, tolerant %d (of 10)%n", alive[0], alive[1]);
        assertTrue(alive[1] >= 8, "drought-tolerant lichens survive dormant");
        assertTrue(alive[1] > alive[0], "better than intolerant ones");
    }

    @Test
    void slimeMouldsFeedOnSoilAndFruitWhenStarved() {
        Land land = new Land();
        land.soil = true;
        land.light = 0.3f;
        land.drying = -1; // damp
        Population p = new Population(41);
        for (int k = 0; k < 6; k++) p.seed(Lineage.SLIME_MOULD, 3 + 2 * k, 4.02, 8, land.temperature, true);
        double before = 0;
        for (int i = 0; i < p.count(); i++) before += p.energy(i);
        for (int t = 0; t < 4000; t++) p.tick(land, LifeTest.RULES);
        int fed = p.lineageCounts()[Lineage.SLIME_MOULD.ordinal()];
        land.soil = false; // the food runs out
        for (int t = 0; t < 30000; t++) p.tick(land, LifeTest.RULES);
        long fruitings = p.kindStats()[1];
        System.out.printf(Locale.ROOT, "slime moulds: %d alive after 200 s on damp soil (from 6), then %d fruitings once the food ran out; spores %d%n",
                fed, fruitings, p.kindStats()[0]);
        assertTrue(fed >= 6, "they live on soil microbes");
        assertTrue(fruitings > 0, "starved, they fruit");
    }

    @Test
    void costOfKinds() {
        // ms per tick of 300 macroalgae (100 of each: 2- and 5-part thalli, full physics) and 100 sponges in a sunlit
        // sea, against 400 founder blobs in the same water
        double[] ms = new double[2];
        for (int run = 0; run < 2; run++) {
            Sea sea = new Sea();
            sea.size = 48;
            sea.waterTop = 6;
            sea.plankton = 0.3f;
            Population p = new Population(51);
            SplittableRandom random = new SplittableRandom(51);
            for (int k = 0; k < 400; k++) {
                double x = 2 + random.nextDouble() * 44, z = 2 + random.nextDouble() * 44;
                if (run == 0) p.seed(k < 300 ? Lineage.values()[1 + k % 3] : Lineage.SPONGE, x, 0.05, z, sea.temperature, false);
                else p.acclimate(p.spawn(x, 1, z, random.nextDouble()), sea.temperature);
            }
            for (int t = 0; t < 400; t++) p.tick(sea, LifeTest.RULES);
            long start = System.nanoTime();
            int ticks = 2000;
            for (int t = 0; t < ticks; t++) p.tick(sea, LifeTest.RULES);
            ms[run] = (System.nanoTime() - start) / 1e6 / ticks;
            int[] c = p.lineageCounts();
            System.out.printf(Locale.ROOT, "%s: %.3f ms/tick (%d living: %s)%n", run == 0 ? "300 macroalgae and 100 sponges" : "400 blobs", ms[run],
                    Arrays.stream(c).sum(), Arrays.toString(c));
        }
        assertTrue(ms[0] < 40, "kinds of life stay cheap enough: " + ms[0]);
    }
}
