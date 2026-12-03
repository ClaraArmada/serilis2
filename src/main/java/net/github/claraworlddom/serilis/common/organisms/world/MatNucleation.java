package net.github.claraworlddom.serilis.common.organisms.world;

import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Nucleation in the world (periods whose {@code nucleation()} is true: the Early Ediacaran): every second, a few sea
 * floor columns near each player are sampled; where the floor is a microbial mat (a living stromatolite, an algal or
 * ochre mat) among dense mats, under water with oxygen and food in it, a sampled mat starts a colonial cluster with the
 * configured chance ({@link Population#nucleate}). Cheap: a handful of block reads a second per player. Off with
 * {@code organismNucleation}.
 */
public final class MatNucleation {
    /** Columns sampled per player each time, how often (ticks), how far from the player (blocks). */
    static final int SAMPLES = 4, INTERVAL = 20, RANGE = 48;
    /** Mats among the eight around the sampled one, oxygen (share of saturation) and food (suspended plus dissolved, units per block) needed. */
    static final int DENSE = 5;
    static final float OXYGEN = 0.6f, FOOD = 0.2f;
    /** For tests: nucleation regardless of the world's period. */
    public static volatile boolean forced;

    private MatNucleation() {
    }

    /** Whether clusters may arise in this level at all. */
    static boolean possible(ServerLevel level) {
        if (!SerilisConfig.organismNucleation()) return false;
        return forced || level.getChunkSource().getGenerator() instanceof SLChunkGenerator g && g.period().nucleation();
    }

    static void tick(ServerLevel level, Population population, WorldHabitat habitat) {
        if (level.getGameTime() % INTERVAL != 0 || !possible(level)) return;
        double rate = SerilisConfig.organismNucleationRate();
        if (rate <= 0) return;
        RandomSource random = level.getRandom();
        for (ServerPlayer player : level.players()) {
            for (int k = 0; k < SAMPLES; k++) {
                int x = player.getBlockX() + random.nextInt(2 * RANGE + 1) - RANGE, z = player.getBlockZ() + random.nextInt(2 * RANGE + 1) - RANGE;
                tryAt(level, population, habitat, x, z, rate, random);
            }
        }
    }

    /**
     * One sampled column: the floor under the water there, and whether it starts a cluster. Returns the new organism's
     * index, or -1.
     */
    public static int tryAt(ServerLevel level, Population population, int x, int z, double rate) {
        return tryAt(level, population, OrganismWorld.of(level).habitat(), x, z, rate, level.getRandom());
    }

    /** Why the last sample started nothing (for tests and debugging). */
    public static volatile String lastMiss = "";

    private static int miss(String why) {
        lastMiss = why;
        return -1;
    }

    static int tryAt(ServerLevel level, Population population, WorldHabitat habitat, int x, int z, double rate, RandomSource random) {
        if (!level.hasChunkAt(new BlockPos(x, 0, z))) return miss("not loaded");
        // the floor under the water: down from the top to the water (past a roof or air, at most 24 blocks), then
        // through the water (at most 64)
        int floorY = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        BlockPos.MutableBlockPos down = new BlockPos.MutableBlockPos(x, floorY, z);
        for (int k = 0; k < 24 && !level.getFluidState(down).is(FluidTags.WATER); k++) down.move(0, -1, 0);
        for (int k = 0; k < 64 && level.getFluidState(down).is(FluidTags.WATER); k++) down.move(0, -1, 0);
        floorY = down.getY();
        BlockPos floor = new BlockPos(x, floorY, z);
        if (!WorldHabitat.isMat(level.getBlockState(floor)) || !level.getFluidState(floor.above()).is(FluidTags.WATER)) {
            return miss("no mat under water at y " + floorY + ": " + level.getBlockState(floor));
        }
        int mats = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if ((dx != 0 || dz != 0) && WorldHabitat.isMat(level.getBlockState(floor.offset(dx, 0, dz)))) mats++;
        }
        if (mats < DENSE) return miss("sparse mats: " + mats);
        double px = x + 0.5, py = floorY + 1.1, pz = z + 0.5;
        if (habitat.oxygen(px, py, pz) < OXYGEN) return miss("oxygen " + habitat.oxygen(px, py, pz));
        float food = habitat.suspended(px, py, pz) + habitat.dissolved(px, py, pz) / (float) net.github.claraworlddom.serilis.common.world.WaterSolver.DOM_UPTAKE;
        if (food < FOOD) return miss("food " + food);
        if (random.nextDouble() >= rate) return miss("chance");
        if (population.count() >= SerilisConfig.organismRules().maxPopulation()) return miss("population cap");
        return population.nucleate(px, py, pz, habitat.temperature(px, py, pz));
    }
}
