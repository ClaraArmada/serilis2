package net.github.claraworlddom.serilis.common.organisms.world;

import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.blocks.DetritusBlock;
import net.github.claraworlddom.serilis.common.blocks.OrganismBlock;
import net.github.claraworlddom.serilis.common.organisms.Lineage;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.github.claraworlddom.serilis.common.world.BiotaActivity;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.WaterSolver;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.tectonic.Period;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Kinds of life arising in the world (3 December 2026): macroalgae, sponges, choanoflagellate colonies, slime moulds and
 * lichens ({@link Lineage}) settle where they plausibly would, as spores and larvae arriving from elsewhere colonise bare
 * suitable ground. In Serilis worlds only, by the world's period ({@link Lineage#evolvedBy}: none in the Tonian; in the
 * Early Ediacaran only beside dense microbial mats, as nucleation does).
 * <ul>
 *     <li><b>Colonisation</b>: every second a few columns near each player are sampled; the place (in the water on the
 *     floor, or on dry ground) is judged ({@link Lineage#spawnsIn}) and a kind that suits it is picked at random by its
 *     weight; it starts a founder with the configured chance ({@code organismNaturalSpawnRate}).</li>
 *     <li><b>First visit</b>: the first time a player comes near a 64-block cell, up to {@code organismNaturalSeed}
 *     founders are seeded in it at once (sampled columns, no chance roll), so seas aren't barren where the static
 *     seaweeds no longer generate. The cells seeded are saved.</li>
 *     <li><b>Caps</b>: none past {@code organismNaturalCap} of a kind in the dimension, nor past {@link #LOCAL} of a kind
 *     within 16 blocks, nor past the population cap.</li>
 * </ul>
 * Cheap: a handful of block reads per sample, a few samples a second per player. Off with {@code organismNaturalSpawning}.
 */
public final class NaturalSpawning {
    /** Columns sampled per player each time, how often (ticks), how far from the player (blocks). */
    static final int SAMPLES = 3, INTERVAL = 20, RANGE = 64;
    /** The first-visit cell (blocks) and how many columns are sampled there. */
    static final int CELL = 64, CELL_SAMPLES = 32;
    /** Most of a kind within {@link #NEAR} blocks of a new founder. */
    static final int LOCAL = 6, NEAR = 16;
    /** For tests: the period to judge by in any world (null: the world's own; off outside Serilis worlds). */
    public static volatile Period forced;
    /** Why the last sample started nothing (tests, debugging). */
    public static volatile String lastMiss = "";

    private NaturalSpawning() {
    }

    /** The period kinds of life arise by here, or null if none arise (off, or not a Serilis world). */
    static Period period(ServerLevel level) {
        if (!SerilisConfig.organismNaturalSpawning()) return null;
        if (forced != null) return forced;
        return level.getChunkSource().getGenerator() instanceof SLChunkGenerator g ? g.period() : null;
    }

    static boolean possible(ServerLevel level) {
        Period p = period(level);
        return p != null && p != Period.TONIAN;
    }

    static void tick(ServerLevel level, Population population, WorldHabitat habitat, OrganismWorld world) {
        if (level.getGameTime() % INTERVAL != 0 || level.players().isEmpty()) return;
        Period period = period(level);
        if (period == null || period == Period.TONIAN) return;
        double rate = SerilisConfig.organismNaturalSpawnRate();
        RandomSource random = level.getRandom();
        for (ServerPlayer player : level.players()) {
            int px = player.getBlockX(), pz = player.getBlockZ();
            long cell = (long) Math.floorDiv(px, CELL) << 32 | Math.floorDiv(pz, CELL) & 0xFFFFFFFFL;
            int seed = SerilisConfig.organismNaturalSeed();
            if (seed > 0 && !world.seeded.contains(cell)) {
                world.seeded.add(cell);
                int made = 0;
                int x0 = Math.floorDiv(px, CELL) * CELL, z0 = Math.floorDiv(pz, CELL) * CELL;
                for (int k = 0; k < CELL_SAMPLES && made < seed; k++) {
                    if (tryAt(level, population, habitat, x0 + random.nextInt(CELL), Integer.MIN_VALUE, z0 + random.nextInt(CELL), 1, period, random) >= 0) made++;
                }
            }
            if (rate <= 0) continue;
            for (int k = 0; k < SAMPLES; k++) {
                int x = px + random.nextInt(2 * RANGE + 1) - RANGE, z = pz + random.nextInt(2 * RANGE + 1) - RANGE;
                tryAt(level, population, habitat, x, Integer.MIN_VALUE, z, rate, period, random);
            }
        }
    }

    /** One sampled column, for tests: returns the new founder's index, or -1 ({@link #lastMiss} says why). */
    public static int tryAt(ServerLevel level, Population population, int x, int z, double chance, Period period) {
        return tryAt(level, population, OrganismWorld.of(level).habitat(), x, Integer.MIN_VALUE, z, chance, period, level.getRandom());
    }

    /** As {@link #tryAt(ServerLevel, Population, int, int, double, Period)}, looking down the column from {@code fromY} (tests). */
    public static int tryAt(ServerLevel level, Population population, int x, int fromY, int z, double chance, Period period) {
        return tryAt(level, population, OrganismWorld.of(level).habitat(), x, fromY, z, chance, period, level.getRandom());
    }

    private static int miss(String why) {
        lastMiss = why;
        return -1;
    }

    /** The place at the top of a column (on the floor under its water, or on its dry ground) as kinds of life see it. */
    public record Place(BlockPos spot, Lineage.Site site) {
    }

    /** The place at the top of column {@code x, z}, or null if it is unloaded or there is no ground. */
    public static Place place(ServerLevel level, int x, int z) {
        return place(level, OrganismWorld.of(level).habitat(), x, Integer.MIN_VALUE, z);
    }

    /** The place in column {@code x, z}, looking down from {@code fromY} (Integer.MIN_VALUE: from the top of the column). */
    static Place place(ServerLevel level, WorldHabitat habitat, int x, int fromY, int z) {
        if (!level.hasChunkAt(new BlockPos(x, 0, z))) return null;
        int top = fromY == Integer.MIN_VALUE ? level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1 : fromY;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, top, z);
        boolean water = level.getFluidState(m).is(FluidTags.WATER);
        int depth = 0;
        if (water) {
            while (depth < 64 && level.getFluidState(m).is(FluidTags.WATER)) {
                m.move(0, -1, 0);
                depth++;
            }
        } else {
            // the ground: past plants, leaves and snow to something solid (at most 12 blocks)
            for (int k = 0; k < 12; k++) {
                BlockState s = level.getBlockState(m);
                if (!s.isAir() && !s.canBeReplaced() && !s.is(net.minecraft.tags.BlockTags.LEAVES)) break;
                m.move(0, -1, 0);
            }
        }
        BlockPos ground = m.immutable(), spot = ground.above();
        if (level.isOutsideBuildHeight(spot)) return null;
        if (!water && !(level.getBlockState(spot).isAir() || level.getBlockState(spot).canBeReplaced() && level.getFluidState(spot).isEmpty())) return null;
        Organism.Substrate substrate = BiotaActivity.groundAt(level, ground);
        double px = spot.getX() + 0.5, py = spot.getY() + 0.1, pz = spot.getZ() + 0.5;
        int light = level.getBrightness(LightLayer.SKY, spot);
        double temperature = habitat.temperature(px, py, pz);
        double humidity = BiotaActivity.conditions(level, spot, Organism.MICROBIAL_CRUST).humidity();
        boolean salt = water && BiotaActivity.salty(level, spot);
        float oxygen = water ? habitat.oxygen(px, py, pz) : 1;
        float food = water ? habitat.suspended(px, py, pz) + habitat.dissolved(px, py, pz) / (float) WaterSolver.DOM_UPTAKE : 0;
        boolean detritus = false;
        for (int dx = -1; dx <= 1 && !detritus; dx++) for (int dz = -1; dz <= 1 && !detritus; dz++) {
            BlockState s = level.getBlockState(spot.offset(dx, 0, dz)), under = level.getBlockState(ground.offset(dx, 0, dz));
            detritus = s.getBlock() instanceof DetritusBlock || under.getBlock() instanceof DetritusBlock
                    || s.getBlock() instanceof OrganismBlock o && o.organism() == Organism.MOSS;
        }
        return new Place(spot, new Lineage.Site(water, salt, depth, light, temperature, substrate, humidity, oxygen, food, detritus));
    }

    static int tryAt(ServerLevel level, Population population, WorldHabitat habitat, int x, int fromY, int z, double chance, Period period, RandomSource random) {
        Place place = place(level, habitat, x, fromY, z);
        if (place == null) return miss("no place");
        Lineage.Site site = place.site();
        // a kind that suits it, by weight
        double total = 0;
        double[] weights = new double[Lineage.NATURAL.length];
        for (int k = 0; k < weights.length; k++) {
            Lineage l = Lineage.NATURAL[k];
            if (l.terrestrial() == site.water() || !l.spawnsIn(site, period)) continue;
            total += weights[k] = l.weight();
        }
        // The named body plans represent the broader Ediacaran assemblage in our
        // single Ediacaran time slice. Use the same settlement and density gates.
        String animal = period == Period.EARLY_EDIACARAN ? Lineage.animalPlan(site, period, random.nextDouble()) : null;
        double animalWeight = animal == null ? 0 : 0.65;
        total += animalWeight;
        if (total <= 0) return miss("no kind suits " + site);
        double r = random.nextDouble() * total;
        boolean founder = r < animalWeight;
        r -= animalWeight;
        Lineage pick = Lineage.UNSPECIFIED;
        for (int k = 0; !founder && k < weights.length; k++) {
            if (weights[k] <= 0) continue;
            pick = Lineage.NATURAL[k];
            if ((r -= weights[k]) < 0) break;
        }
        // in the Early Ediacaran, only beside dense microbial mats (life arising where the mats are)
        BlockPos spot = place.spot();
        if (period == Period.EARLY_EDIACARAN && !matsNear(level, spot.below())) return miss("no mats near (Early Ediacaran)");
        if (random.nextDouble() >= chance) return miss("chance");
        if (population.count() >= SerilisConfig.organismRules().maxPopulation()) return miss("population cap");
        int ofKind = 0, near = 0;
        for (int i = 0; i < population.count(); i++) {
            if (population.dead(i) || population.genome(i).profile().lineage() != pick) continue;
            ofKind++;
            double dx = population.x(i) - spot.getX(), dz = population.z(i) - spot.getZ();
            if (dx * dx + dz * dz < NEAR * NEAR) near++;
        }
        if (ofKind >= SerilisConfig.organismNaturalCap()) return miss("cap for " + pick.id());
        if (near >= LOCAL) return miss("crowded with " + pick.id());
        double px = spot.getX() + 0.3 + random.nextDouble() * 0.4, pz = spot.getZ() + 0.3 + random.nextDouble() * 0.4;
        double py = spot.getY() + 0.05;
        // choanoflagellate colonies swim in the open water above the floor
        if (pick == Lineage.CHOANOFLAGELLATE && site.depth() > 2) py += random.nextDouble() * (site.depth() - 2);
        lastMiss = "";
        if (founder) return population.spawn(px, py, pz, random.nextDouble(), animal);
        return population.seed(pick, px, py, pz, (float) site.temperature(), !site.water());
    }

    /** At least three microbial mats in the 3 × 3 floor around {@code floor}. */
    private static boolean matsNear(ServerLevel level, BlockPos floor) {
        int mats = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (WorldHabitat.isMat(level.getBlockState(floor.offset(dx, 0, dz)))) mats++;
        return mats >= 3;
    }
}
