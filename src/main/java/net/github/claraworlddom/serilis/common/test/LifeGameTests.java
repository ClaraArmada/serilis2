package net.github.claraworlddom.serilis.common.test;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.DetritusBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.organisms.Genome;
import net.github.claraworlddom.serilis.common.organisms.Habitat;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.github.claraworlddom.serilis.common.organisms.world.MatNucleation;
import net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld;
import net.github.claraworlddom.serilis.common.world.WaterChemistry;
import net.github.claraworlddom.serilis.common.world.WaterSolver;
import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * GameTests for organisms in the real world (3 December 2026): a filter feeder in a plankton-rich pool, mats grazed
 * bare and growing back, a stranded organism drying out on a beach (and waves throwing floaters up it), a hypoxic pit
 * killing what is in it, and clusters nucleating on a matground. Each runs its own population against the real blocks
 * and water chemistry, so the dimension's organisms are untouched.
 */
public final class LifeGameTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Serilis.MODID);
    private static final List<String> TESTS = List.of("organisms_filter_plankton", "organisms_graze_mats_bare", "organisms_dry_out_on_a_beach",
            "organisms_die_in_a_hypoxic_pit", "organisms_nucleate_on_mats");

    static {
        FUNCTIONS.register("organisms_filter_plankton", () -> LifeGameTests::filterPlankton);
        FUNCTIONS.register("organisms_graze_mats_bare", () -> LifeGameTests::grazeMatsBare);
        FUNCTIONS.register("organisms_dry_out_on_a_beach", () -> LifeGameTests::dryOutOnABeach);
        FUNCTIONS.register("organisms_die_in_a_hypoxic_pit", () -> LifeGameTests::hypoxicPit);
        FUNCTIONS.register("organisms_nucleate_on_mats", () -> LifeGameTests::nucleateOnMats);
    }

    private LifeGameTests() {
    }

    public static void register(IEventBus modBus) {
        FUNCTIONS.register(modBus);
        modBus.addListener(LifeGameTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("life"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (String test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(test));
            event.registerTest(id(test), new FunctionGameTestInstance(function, new TestData<>(environment, id("test_empty"), 1200, 0, true)));
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Serilis.MODID, path);
    }

    private static final Population.Rules RULES = new Population.Rules(4, 100000, Genome.Limits.DEFAULT, Population.Control.HARD, 24, 2);

    private static void log(String report) {
        org.slf4j.LoggerFactory.getLogger("serilis").info(report);
    }

    /** A pool (relative coordinates): stone walls and floor round water from (x0, y0, z0) to (x1, y1, z1), open above. */
    private static void pool(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1, BlockState floor) {
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) for (int y = y0 - 1; y <= y1 + 1; y++) {
            boolean inside = x >= x0 && x <= x1 && z >= z0 && z <= z1;
            BlockPos at = new BlockPos(x, y, z);
            if (inside && y == y0 - 1) helper.setBlock(at, floor);
            else if (inside && y <= y1) helper.setBlock(at, Blocks.WATER);
            else if (inside) helper.setBlock(at, Blocks.AIR);
            else if (y <= y1) helper.setBlock(at, Blocks.STONE);
        }
    }

    /** Living energy (with the stomach) of the organisms of a genome's lineage (by hue). */
    private static float lineage(Population p, double hue) {
        float e = 0;
        for (int i = 0; i < p.count(); i++) {
            if (!p.dead(i) && Math.abs(p.genome(i).trait(Genome.Trait.HUE) - hue) < 0.05) e += p.energy(i) + p.gut(i);
        }
        return e;
    }

    /**
     * A filter feeder (plankton enzymes, a filter, a holdfast, settling on touch) in a sunlit pool of plankton gains
     * energy, where founders with nothing on the floor only lose it.
     */
    private static void filterPlankton(GameTestHelper helper) {
        pool(helper, 2, 2, 2, 9, 6, 9, Blocks.STONE.defaultBlockState());
        helper.runAfterDelay(5, () -> {
            ServerLevel level = helper.getLevel();
            Habitat habitat = OrganismWorld.habitatFor(level);
            Population p = new Population(1);
            Genome feeder = Genome.founder(0.2).withTrait(Genome.Trait.DIET_SUSPENDED, 1).withTrait(Genome.Trait.FILTER, 1)
                    .withTrait(Genome.Trait.HOLDFAST, 1).withLink(Genome.IN_TOUCH, Genome.OUT_ATTACH, 1, 0);
            Genome founder = Genome.founder(0.7);
            for (int k = 0; k < 8; k++) {
                BlockPos at = helper.absolutePos(new BlockPos(3 + k % 6, 2 + k % 4, 3 + k / 2));
                for (Genome g : new Genome[]{feeder, founder}) {
                    float s = 0.15f;
                    int i = p.add(at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, s, Population.capacity(s) * 0.5f, 0, g, false);
                    // (acclimated to the test world's water, as founders seeded by command are)
                    p.acclimate(i, habitat.temperature(p.x(i), p.y(i), p.z(i)));
                }
            }
            BlockPos centre = helper.absolutePos(new BlockPos(5, 4, 5));
            float plankton = habitat.suspended(centre.getX(), centre.getY(), centre.getZ());
            float before = lineage(p, 0.2), beforeFounders = lineage(p, 0.7);
            for (int t = 0; t < 3600; t++) p.tick(habitat, RULES);
            float after = lineage(p, 0.2), afterFounders = lineage(p, 0.7);
            String report = String.format(Locale.ROOT, "filter feeding in the world: plankton %.2f units a block; filter feeders' energy %.2f -> %.2f, founders' %.2f -> %.2f; "
                    + "filtered %.2f units, held fast %d times", plankton, before, after, beforeFounders, afterFounders, p.surfaceFood()[0], p.lifeStats()[0]);
            log(report);
            helper.assertTrue(p.surfaceFood()[0] > 0, "they filter: " + report);
            helper.assertTrue(after > before && after > afterFounders * 1.3, "filter feeders gain on plankton: " + report);
            helper.succeed();
        });
    }

    /** A living stromatolite (a matground) is grazed bare and grows back. */
    private static void grazeMatsBare(GameTestHelper helper) {
        BlockState stromatolite = SerilisBlocks.DEPOSITS.get(Deposit.STROMATOLITE).get().defaultBlockState();
        pool(helper, 2, 2, 2, 4, 4, 4, stromatolite);
        helper.runAfterDelay(5, () -> {
            Habitat habitat = OrganismWorld.habitatFor(helper.getLevel());
            BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
            float[] e = Genome.founder(0.1).efficiency();
            helper.assertTrue(habitat.food(at.getX(), at.getY(), at.getZ(), e) > 0, "a stromatolite under water is food");
            float eaten = 0;
            int bites = 0;
            // graze every mat within reach bare
            while (habitat.food(at.getX(), at.getY(), at.getZ(), e) > 0 && bites < 1000) {
                eaten += habitat.eat(at.getX(), at.getY(), at.getZ(), 0.5f, e);
                bites++;
            }
            helper.assertTrue(bites < 1000 && habitat.food(at.getX(), at.getY(), at.getZ(), e) == 0, "grazed bare after " + bites + " bites");
            float got = eaten;
            int took = bites;
            helper.runAfterDelay(1000, () -> {
                boolean back = habitat.food(at.getX(), at.getY(), at.getZ(), e) > 0;
                log(String.format(Locale.ROOT, "mats: %d bites (%.1f units of food) grazed the stromatolites bare; growing back after 1000 ticks: %s", took, got, back));
                helper.assertTrue(back, "the mat grows back");
                helper.succeed();
            });
        });
    }

    /**
     * A founder left on a beach dries out and dies (one with a cuticle lasts longer); floaters at the surface beside the
     * beach are thrown up on it by the waves.
     */
    private static void dryOutOnABeach(GameTestHelper helper) {
        // water x 2..6, the beach x 7..10 level with the water's top (y 6), open sky; all on a stone base (sand over
        // the test world's air falls, the beach collapsed and the pool drained over its edge: the floaters rode that
        // flow out, which is what looked like 28 of 30 climbing out)
        for (int x = 0; x <= 11; x++) for (int z = 0; z <= 11; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        pool(helper, 2, 2, 2, 6, 5, 9, Blocks.SAND.defaultBlockState());
        for (int x = 7; x <= 10; x++) for (int z = 1; z <= 10; z++) for (int y = 1; y <= 5; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.SAND);
        for (int x = 7; x <= 10; x++) for (int z = 1; z <= 10; z++) for (int y = 6; y <= 8; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        // (and a rim round it all above the water's level, open to the sky, so nothing about it flows in or out)
        for (int x = 1; x <= 11; x++) for (int z = 0; z <= 11; z++) for (int y = 6; y <= 8; y++) {
            boolean rim = x == 1 || x == 11 || z == 0 || z == 11;
            if (rim) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
            else if (x > 6 || z < 2 || z > 9) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int z = 0; z <= 11; z++) for (int y = 1; y <= 5; y++) helper.setBlock(new BlockPos(11, y, z), Blocks.STONE);
        for (int x = 7; x <= 11; x++) for (int y = 1; y <= 5; y++) {
            helper.setBlock(new BlockPos(x, y, 0), Blocks.STONE);
            helper.setBlock(new BlockPos(x, y, 11), Blocks.STONE);
        }
        // a temperate day (20 °C air, 15 °C water): the test world's biome where the test lands can be a 43 °C desert,
        // where heat kills before drying does and a cuticle can't help
        net.minecraft.world.level.levelgen.structure.BoundingBox box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(
                helper.absolutePos(BlockPos.ZERO), helper.absolutePos(new BlockPos(12, 10, 12)));
        net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.override(helper.getLevel(), box, 20, 15);
        helper.runAfterDelay(5, () -> {
            try {
                Habitat habitat = OrganismWorld.habitatFor(helper.getLevel());
                BlockPos beach = helper.absolutePos(new BlockPos(9, 6, 5));
                int[] died = new int[2];
                float[] water = new float[2];
                BlockPos sea = helper.absolutePos(new BlockPos(4, 4, 5));
                float celsius = habitat.temperature(sea.getX(), sea.getY(), sea.getZ());
                for (int c = 0; c < 2; c++) {
                    Population p = new Population(2 + c);
                    Genome g = Genome.founder(0.3).withTrait(Genome.Trait.CUTICLE, c).withTrait(Genome.Trait.THERMAL_OPTIMUM, celsius);
                    int i = p.add(beach.getX() + 0.5, beach.getY() + 0.02, beach.getZ() + 0.5, 0.15f, Population.capacity(0.15f) * 0.9f, 0, g, false);
                    p.strand(i);
                    died[c] = -1;
                    for (int t = 0; t < 30000 && died[c] < 0; t++) {
                        p.tick(habitat, RULES);
                        if (p.dead(0)) {
                            died[c] = t;
                            water[c] = p.hydration(0);
                        }
                    }
                }
                // floaters near the shore
                Population f = new Population(5);
                Genome floater = Genome.founder(0.5).withTrait(Genome.Trait.BUOYANCY, 1).withTrait(Genome.Trait.THERMAL_OPTIMUM, celsius);
                for (int k = 0; k < 30; k++) {
                    BlockPos at = helper.absolutePos(new BlockPos(5 + k % 2, 5, 2 + k % 8));
                    f.add(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 0.15f, Population.capacity(0.15f) * 0.9f, 0, floater, false);
                }
                for (int t = 0; t < 6000; t++) f.tick(habitat, RULES);
                int out = 0;
                for (int i = 0; i < f.count(); i++) if (!f.dead(i) && f.outOfWater(i)) out++;
                String report = String.format(Locale.ROOT, "beach (water %.0f °C): a stranded founder died after %d ticks (body water %.0f%%), one with a full cuticle after %d (%.0f%%); "
                                + "waves %.2f threw %d of 30 floaters ashore in 5 minutes (%d carried back), %d climbed out over the edge, %d out of the water at the end, "
                                + "%d died out of the water", celsius, died[0], 100 * water[0], died[1],
                        100 * water[1], habitat.waves(beach.getX(), beach.getZ()), f.lifeStats()[2], f.lifeStats()[3], f.climbedOut(), out, f.strandedDeaths());
                log(report);
                // (leaving the water is the waves' doing, not floaters pressed against the edge climbing it diagonally)
                helper.assertTrue(f.climbedOut() == 0, "floaters don't climb out over the shore's edge: " + report);
                helper.assertTrue(died[0] >= 0 && died[0] < 8000, "a stranded founder dries out within minutes: " + report);
                helper.assertTrue(died[1] < 0 || died[1] > died[0] * 2, "a cuticle keeps it alive longer: " + report);
                helper.assertTrue(f.lifeStats()[2] > 0, "waves throw floaters ashore: " + report);
            } finally {
                // (the override goes even if the test fails: test positions are reused)
                net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.clearOverride(helper.getLevel(), box);
            }
            helper.succeed();
        });
    }

    /** Founders in a covered pit gone anoxic die; the same in an open pool beside it live. */
    private static void hypoxicPit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        // two pools aligned to the field's 4-block cells: one open, one under a stone lid with mouldy detritus on its floor
        int ax = Math.floorDiv(origin.getX() + 4, 4) * 4, ay = Math.floorDiv(origin.getY() + 5, 4) * 4, az = Math.floorDiv(origin.getZ() + 4, 4) * 4;
        BlockState detritus = SerilisBlocks.DETRITUS.get().defaultBlockState().setValue(DetritusBlock.LAYERS, 8).setValue(DetritusBlock.MOULDY, true)
                .setValue(DetritusBlock.WATERLOGGED, true);
        // (interiors within one cell each: the pit 3 wide, its wall inside its cell, as in the water chemistry test)
        int[][] boxes = {{ax, ax + 3, az, az + 3}, {ax + 5, ax + 7, az, az + 3}};
        for (int p = 0; p < 2; p++) {
            int[] box = boxes[p];
            for (int x = box[0] - 1; x <= box[1] + 1; x++) for (int z = box[2] - 1; z <= box[3] + 1; z++) for (int y = ay - 1; y <= ay + 4; y++) {
                boolean inside = x >= box[0] && x <= box[1] && z >= box[2] && z <= box[3];
                BlockPos at = new BlockPos(x, y, z);
                if (inside && y >= ay && y <= ay + 3) level.setBlock(at, p == 0 || y > ay ? Blocks.WATER.defaultBlockState() : detritus, 3);
                else if (y < ay + 4 || p == 1) level.setBlock(at, Blocks.STONE.defaultBlockState(), 3);
                else if (!inside) level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        helper.runAfterDelay(20, () -> {
            WaterSolver solver = WaterChemistry.of(level).solver();
            long open = WaterSolver.cellOf(ax, ay, az), pit = WaterSolver.cellOf(ax + 5, ay, az);
            solver.materialise(open);
            solver.materialise(pit);
            // (only this test's pools: the field is the level's, and other tests' water must not run 8 days ahead)
            solver.advance(8 * (long) WaterSolver.DAY, WaterSolver.cellsWithin(ax - 1, ay - 1, az - 1, ax + 8, ay + 4, az + 4));
            Habitat habitat = OrganismWorld.habitatFor(level);
            Population p = new Population(7);
            float celsius = habitat.temperature(ax + 1.5, ay + 1.5, az + 1.5);
            for (int k = 0; k < 10; k++) {
                p.acclimate(p.spawn(ax + 0.5 + k % 4, ay + 0.5 + (k % 3) * 0.6, az + 0.5 + k / 4, 0.2), celsius);
                p.acclimate(p.spawn(ax + 5.5 + k % 3, ay + 1.5 + (k % 3) * 0.6, az + 0.5 + k / 4, 0.8), celsius);
            }
            for (int t = 0; t < 6000; t++) p.tick(habitat, RULES);
            int openAlive = 0, pitAlive = 0;
            for (int i = 0; i < p.count(); i++) {
                if (p.dead(i)) continue;
                if (p.x(i) < ax + 4.5) openAlive++;
                else pitAlive++;
            }
            String report = String.format(Locale.ROOT, "hypoxic pit: oxygen %.0f%% open, %.0f%% in the pit; after 5 minutes %d living in the open pool, %d in the pit "
                    + "(%d deaths short of oxygen)", 100 * solver.oxygen(open), 100 * solver.oxygen(pit), openAlive, pitAlive, p.lifeStats()[4]);
            log(report);
            helper.assertTrue(solver.oxygen(pit) < 0.2, "the pit goes anoxic: " + report);
            helper.assertTrue(pitAlive == 0 && p.lifeStats()[4] > 0, "the pit kills them: " + report);
            helper.assertTrue(openAlive >= 8, "the open pool keeps them: " + report);
            helper.succeed();
        });
    }

    /** On a dense matground under oxygenated water, sampling a mat starts a colonial cluster (nucleation forced on). */
    private static void nucleateOnMats(GameTestHelper helper) {
        BlockState stromatolite = SerilisBlocks.DEPOSITS.get(Deposit.STROMATOLITE).get().defaultBlockState();
        pool(helper, 2, 2, 2, 8, 4, 8, stromatolite);
        helper.runAfterDelay(5, () -> {
            ServerLevel level = helper.getLevel();
            Population p = new Population(9);
            BlockPos centre = helper.absolutePos(new BlockPos(5, 2, 5)), edge = helper.absolutePos(new BlockPos(0, 2, 0));
            MatNucleation.forced = true;
            int made = -1, offMat;
            try {
                for (int k = 0; k < 20 && made < 0; k++) made = MatNucleation.tryAt(level, p, centre.getX(), centre.getZ(), 1);
                offMat = MatNucleation.tryAt(level, p, edge.getX(), edge.getZ(), 1);
            } finally {
                MatNucleation.forced = false;
            }
            String report = made < 0 ? "no cluster: " + MatNucleation.lastMiss : String.format(Locale.ROOT, "nucleation: a cluster of %s (%s) at %.1f %.1f %.1f, size %.3f",
                    p.genome(made).profile().describe(), p.genome(made).profile().kind(), p.x(made), p.y(made), p.z(made), p.size(made));
            log(report);
            helper.assertTrue(made >= 0, "a cluster starts on the matground: " + report);
            helper.assertTrue(offMat < 0, "nothing starts off the mats");
            helper.succeed();
        });
    }
}
