package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.common.blocks.FloatingOrganismBlock;
import net.github.claraworlddom.serilis.common.blocks.LooseBlock;
import net.github.claraworlddom.serilis.common.blocks.DetritusBlock;
import net.github.claraworlddom.serilis.common.blocks.MatBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.minecraft.world.level.block.Block;
import net.github.claraworlddom.serilis.common.blocks.OrganismBlock;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.temperature.OrganismTemperature;
import net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Organisms in the running world: on each random tick an organism checks where it is ({@link #conditions}, judged as
 * generation judges it). Where it doesn't {@link Organism#thrives thrive} it dies, soon; where it does, once in a long
 * while ({@link Organism#spreadOdds}, an hour or more for most) it spreads to a neighbouring spot where it would also
 * thrive, and kelp grows a little taller. Both go at the pace the temperature of the moment allows
 * ({@link OrganismTemperature}: dormant in the cold, killed by heat). Works in any world: a barren world never generated sponges, moss or plants,
 * but ones brought in live and spread by the same rules.
 */
public final class BiotaActivity {
    /** Per level: whether a column's natural water is sea ({x, z} packed), from the terrain (cheap after the first look). */
    private static final Map<ServerLevel, Map<Long, Boolean>> SEA = new WeakHashMap<>();
    /** Per level: the climate's temperature per 8-block cell (see {@link #temperature}). */
    private static final Map<ServerLevel, Map<Long, Double>> TEMPERATURE = new WeakHashMap<>();

    private BiotaActivity() {
    }

    public static void tick(ServerLevel level, BlockPos pos, BlockState state, Organism organism, RandomSource random) {
        // a producer (or sponge) in water is part of the water's chemistry: its cell joins the field
        if (organism.form == Organism.Form.FLOATING) WaterChemistry.touch(level, pos.below());
        else if (state.getFluidState().is(FluidTags.WATER)) WaterChemistry.touch(level, pos);
        if (organism.retired()) {
            // (3 December 2026) the static macroalgae, seagrass and sponges no longer spread: they rot away
            if (random.nextInt(Organism.RETIRED_ROT_ODDS) == 0) rot(level, pos, state, organism);
            return;
        }
        if (!organism.thrives(conditions(level, pos, organism))) {
            if (random.nextInt(3) == 0) die(level, pos, state);
            return;
        }
        // the temperature of the moment: heat (or, for tropical mats, cold) kills; growth follows its curve
        double now = temperatureNow(level, pos, organism);
        if (OrganismTemperature.lethal(organism, now)) {
            if (random.nextInt(4) == 0) die(level, pos, state);
            return;
        }
        double growth = OrganismTemperature.growth(organism, now);
        if (growth <= 0) return; // dormant
        if (organism == Organism.KELP && random.nextInt(16) == 0 && random.nextDouble() < growth) {
            // grows up towards the light, staying under the surface
            BlockPos above = pos.above();
            if (source(level.getBlockState(above), level.getFluidState(above)) && level.getFluidState(above.above()).is(FluidTags.WATER)
                    && organism.thrives(conditions(level, above, organism))) {
                level.setBlock(above, state.setValue(OrganismBlock.WATERLOGGED, true), 3);
            }
        }
        if (random.nextInt(spreadOdds(organism, detritusNear(level, pos, random))) != 0 || random.nextDouble() >= growth) return;
        spread(level, pos, state, organism, random);
    }

    /** The temperature an organism at {@code pos} feels now: the water's (under a floating one), else the air's. */
    public static double temperatureNow(ServerLevel level, BlockPos pos, Organism organism) {
        BlockPos at = organism.form == Organism.Form.FLOATING ? pos.below() : pos;
        return WorldTemperature.of(level).at(at);
    }

    // ---------------------------------------------------------------- benthic: fertilising, mats on walls, helpers

    /** How much more often an organism spreads with rotting detritus beside or under it (its nutrients, at the root). */
    public static final int DETRITUS_BOOST = 2;
    /** Tries {@link #fertilise} makes to find an organism near the nutrients (was 6: most chances were lost). */
    public static final int FERTILISE_TRIES = 12;

    /** The odds (1 in this) of spreading on a random tick, with or without detritus next to it. */
    public static int spreadOdds(Organism organism, boolean detritus) {
        return detritus ? Math.max(1, organism.spreadOdds / DETRITUS_BOOST) : organism.spreadOdds;
    }

    /**
     * Detritus under the organism or around it (one of the eight blocks around looked at, at random, on its level and
     * the one below): cheap, and the more of it around, the more often it is found.
     */
    public static boolean detritusNear(ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockState(pos.below()).getBlock() instanceof DetritusBlock) return true;
        int k = random.nextInt(8);
        if (k >= 4) k++; // (skip the centre)
        BlockPos side = pos.offset(k % 3 - 1, 0, k / 3 - 1);
        return level.isLoaded(side) && (level.getBlockState(side).getBlock() instanceof DetritusBlock
                || level.getBlockState(side.below()).getBlock() instanceof DetritusBlock);
    }

    /** The climate's temperature (°C) at a position, as organisms judge it (the biome's outside Serilis worlds). */
    public static double temperature(ServerLevel level, BlockPos pos) {
        // the temperature model (seasons, day, water) where it governs; otherwise the climate's mean
        WorldTemperature model = WorldTemperature.of(level);
        if (model.modelled()) return model.at(pos);
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator) {
            // cached per 8-block cell: the climate is smooth and costly to sample (detritus asks on every random tick)
            Map<Long, Double> cache;
            synchronized (TEMPERATURE) {
                cache = TEMPERATURE.computeIfAbsent(level, l -> new ConcurrentHashMap<>());
            }
            if (cache.size() > 50000) cache.clear();
            return cache.computeIfAbsent(BlockPos.asLong(pos.getX() >> 3, pos.getY() >> 3, pos.getZ() >> 3), k -> {
                TerrainSections sections = generator.terrainSections(level.getChunkSource().randomState());
                return sections.climate().temperature(sections.terrain().shape().canonicalX(pos.getX() & ~7 | 4), pos.getZ() & ~7 | 4, pos.getY() & ~7 | 4);
            });
        }
        return level.getBiome(pos).value().getBaseTemperature() * 25 - 3;
    }

    /** Whether the world's period is barren (no plants, animals or fungi ever: no peat, microbial carbonate). */
    public static boolean barren(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator
                && generator.terrainSections(level.getChunkSource().randomState()).terrain().barren();
    }

    /**
     * A mat's random tick ({@link MatBlock}: crusts and moss, on the floor and on walls): each face it holds is judged
     * as a floor organism is, on what it grows on; on a wall it also needs wetness (submerged, or damp air: humidity
     * {@link #WALL_HUMIDITY}+) and, like any phototroph, light. A face where it does not thrive dies back; where it
     * does, it spreads now and then ({@link #spreadMat}).
     */
    public static void tickMat(ServerLevel level, BlockPos pos, BlockState state, Organism organism, RandomSource random) {
        if (state.getFluidState().is(FluidTags.WATER)) WaterChemistry.touch(level, pos);
        Direction face = MatBlock.randomFace(state, random);
        if (face == null) return;
        if (!faceThrives(level, pos, organism, face)) {
            if (random.nextInt(3) == 0) {
                BlockState left = MatBlock.without(state, face);
                level.setBlock(pos, left != null ? left : state.getValue(OrganismBlock.WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
            }
            return;
        }
        if (random.nextInt(spreadOdds(organism, detritusNear(level, pos, random))) != 0) return;
        if (organism == Organism.MICROBIAL_CRUST && !crustActive(level, pos, random)) return;
        spreadMat(level, pos, state, organism, face, random);
    }

    /** The chance, at humidity 1, that dew or fog wets a dry crust enough to grow at a given moment. */
    public static final double CRUST_DEW = 0.25;

    /**
     * Whether a crust is wet enough to grow now (4 December 2026). Desert cyanobacteria are dormant when dry and
     * photosynthesise only for the hours after rain or a heavy dew (Lange 2003; Belnap 2006): so in a Serilis world a
     * crust grows while it rains on it (the planetary weather) and otherwise only with a chance that rises with the
     * humidity (dew, fog: {@code CRUST_DEW} x humidity²: 3% in a desert at 0.35, 12% at 0.7). Elsewhere (other
     * worlds) it grows as before.
     */
    public static boolean crustActive(ServerLevel level, BlockPos pos, RandomSource random) {
        double rain = net.github.claraworlddom.serilis.common.world.weather.PlanetWeather.rainAt(level, pos);
        if (Double.isNaN(rain)) return true;
        if (rain >= net.github.claraworlddom.serilis.common.world.weather.PlanetWeather.RAIN_MIN) return true;
        double humidity = humidity(level, pos);
        return random.nextDouble() < CRUST_DEW * humidity * humidity;
    }

    /** The climate's humidity at a column, interpolated between its cells (0.6 outside Serilis worlds). */
    public static double humidity(ServerLevel level, BlockPos pos) {
        if (!(level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return 0.6;
        TerrainSections sections = generator.terrainSections(level.getChunkSource().randomState());
        return sections.climate().smoothHumidity(sections.terrain().shape().canonicalX(pos.getX()), pos.getZ());
    }

    /**
     * Whether a crust may cover the floor at {@code pos}: in a Serilis world with life, only inside the patches
     * generation would put it in (from revision 13 these follow moisture), so spreading fills gaps in its patches but
     * doesn't carpet a whole desert, nor run along the edge of the loaded chunks.
     */
    static boolean crustRoom(ServerLevel level, BlockPos pos) {
        if (!(level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return true;
        TerrainSections sections = generator.terrainSections(level.getChunkSource().randomState());
        return sections.lifePatch(Organism.MICROBIAL_CRUST, sections.terrain().shape().canonicalX(pos.getX()), pos.getZ()) > 0;
    }

    /** Humidity at which bare walls stay damp enough for mats in the open air (spray, seepage, dew). */
    public static final double WALL_HUMIDITY = 0.55;

    /** Whether a mat on one face of {@code pos} (DOWN: the floor; a side: the wall that way) thrives. */
    public static boolean faceThrives(ServerLevel level, BlockPos pos, Organism organism, Direction face) {
        Organism.Conditions c = conditionsOn(level, pos, organism, face);
        if (face != Direction.DOWN && !c.water() && c.humidity() < WALL_HUMIDITY) return false;
        return organism.thrives(c);
    }

    /** {@link #conditions}, with what it grows on read from the block on that face (a wall, or the floor below). */
    static Organism.Conditions conditionsOn(ServerLevel level, BlockPos pos, Organism organism, Direction face) {
        Organism.Conditions c = conditions(level, pos, organism);
        if (face == Direction.DOWN) return c;
        Organism.Substrate wall = substrateAt(level, pos.relative(face), organism, face.getOpposite());
        // a crust grips a damp rock face as it does gravel (epilithic cyanobacteria: the dark streaks on wet cliffs)
        if (organism == Organism.MICROBIAL_CRUST && wall == Organism.Substrate.ROCK) wall = Organism.Substrate.GRAVEL;
        return new Organism.Conditions(c.water(), c.salt(), c.depth(), c.light(), c.temperature(), wall, c.humidity());
    }

    /**
     * One attempt for a mat to spread from one of its faces. Real mats and biofilms creep over every wet surface,
     * walls included, but only along it: to reach the top of a block above it, a mat has to climb its side first.
     * <ul>
     *     <li>From the floor: onto the floor beside it (or a step down), or up onto the wall of a block beside it.</li>
     *     <li>From a wall: up the wall, along it, down it, or over its top edge onto the floor on top of the wall
     *     block once it has climbed that far.</li>
     * </ul>
     * Never from a floor straight onto the top of the next block up.
     */
    public static void spreadMat(ServerLevel level, BlockPos pos, BlockState state, Organism organism, Direction face, RandomSource random) {
        Direction d = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        if (face == Direction.DOWN) {
            BlockPos side = pos.relative(d);
            if (!level.isLoaded(side)) return;
            if (MatBlock.supports(level, side, d.getOpposite())) {
                growFace(level, pos, organism, d); // a wall beside it: onto its face, here
            } else if (MatBlock.supports(level, side.below(), Direction.UP)) {
                growFace(level, side, organism, Direction.DOWN);
            } else if (MatBlock.supports(level, side.below(2), Direction.UP)) {
                growFace(level, side.below(), organism, Direction.DOWN); // a step down
            }
            return;
        }
        // on a wall (the wall block is pos + face)
        BlockPos wall = pos.relative(face);
        switch (random.nextInt(4)) {
            case 0, 1 -> {
                BlockPos up = pos.above();
                if (!level.isLoaded(up)) return;
                if (MatBlock.supports(level, wall.above(), face.getOpposite())) growFace(level, up, organism, face); // further up the wall
                else if (MatBlock.supports(level, wall, Direction.UP)) growFace(level, wall.above(), organism, Direction.DOWN); // over the top
            }
            case 2 -> {
                Direction along = random.nextBoolean() ? face.getClockWise() : face.getCounterClockWise();
                BlockPos next = pos.relative(along);
                if (level.isLoaded(next) && MatBlock.supports(level, next.relative(face), face.getOpposite())) growFace(level, next, organism, face);
            }
            default -> {
                BlockPos down = pos.below();
                if (MatBlock.supports(level, down.relative(face), face.getOpposite())) growFace(level, down, organism, face);
                else growFace(level, pos, organism, Direction.DOWN); // reached the floor at the foot of the wall
            }
        }
    }

    /** Adds a face to the mat at {@code pos} (making one in open air or water) if it would thrive there. */
    public static boolean growFace(ServerLevel level, BlockPos pos, Organism organism, Direction face) {
        if (!level.isLoaded(pos)) return false;
        BlockState there = level.getBlockState(pos);
        Block mat = SerilisBlocks.ORGANISMS.get(organism).get();
        BlockState placed;
        if (there.is(mat)) {
            if (MatBlock.has(there, face)) return false;
            placed = MatBlock.with(there, face);
        } else {
            boolean wet = source(there, level.getFluidState(pos));
            if (!wet && !there.isAir()) return false;
            placed = MatBlock.only(mat.defaultBlockState(), face).setValue(OrganismBlock.WATERLOGGED, wet);
        }
        if (!MatBlock.supports(level, pos.relative(face), face.getOpposite()) || !faceThrives(level, pos, organism, face)) return false;
        if (organism == Organism.MICROBIAL_CRUST && face == Direction.DOWN && !there.is(mat) && !crustRoom(level, pos)) return false;
        level.setBlock(pos, placed, 3);
        return true;
    }

    /**
     * Rotting detritus at {@code pos} feeds what grows nearby: one organism block within three blocks (if any, and if
     * it thrives where it is) gets a chance to spread, as if its slow odds had come up.
     */
    public static void fertilise(ServerLevel level, BlockPos pos, RandomSource random) {
        for (int k = 0; k < FERTILISE_TRIES; k++) {
            BlockPos at = pos.offset(random.nextInt(7) - 3, random.nextInt(5) - 2, random.nextInt(7) - 3);
            if (!level.isLoaded(at)) continue;
            BlockState state = level.getBlockState(at);
            Organism organism = state.getBlock() instanceof OrganismBlock o ? o.organism()
                    : state.getBlock() instanceof FloatingOrganismBlock f ? f.organism() : null;
            if (organism == null || organism.retired()) continue;
            if (organism.thrives(conditions(level, at, organism))
                    && random.nextDouble() < OrganismTemperature.growth(organism, temperatureNow(level, at, organism))) spread(level, at, state, organism, random);
            return;
        }
    }

    /** One attempt to spread to a random neighbouring spot where the organism would also thrive. */
    private static void spread(ServerLevel level, BlockPos pos, BlockState state, Organism organism, RandomSource random) {
        if (state.getBlock() instanceof MatBlock) {
            Direction face = MatBlock.randomFace(state, random);
            if (face != null) spreadMat(level, pos, state, organism, face, random);
            return;
        }
        BlockPos target = organism.form == Organism.Form.FLOATING
                ? pos.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1)
                : pos.offset(random.nextInt(3) - 1, random.nextInt(3) - 1, random.nextInt(3) - 1);
        if (target.equals(pos)) return;
        BlockState there = level.getBlockState(target);
        BlockState placed;
        if (organism.form == Organism.Form.FLOATING) {
            if (!there.isAir()) return;
            placed = state;
        } else {
            boolean wet = source(there, level.getFluidState(target));
            if (!wet && !there.isAir()) return;
            placed = state.setValue(OrganismBlock.WATERLOGGED, wet);
        }
        if (!placed.canSurvive(level, target) || !organism.thrives(conditions(level, target, organism))) return;
        level.setBlock(target, placed, 3);
    }

    /**
     * A retired organism block rots (3 December 2026): a rooted one becomes a layer of detritus where it stood (which
     * falls to the floor if nothing holds it up: a kelp column comes down as a pile), a floating mat sinks as nutrients
     * into the water under it.
     */
    public static void rot(ServerLevel level, BlockPos pos, BlockState state, Organism organism) {
        if (organism.form == Organism.Form.FLOATING) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            Nutrients.add(level, pos.below(), 4 /* (a detritus layer's worth, as rotting detritus gives) */);
            return;
        }
        boolean wet = state.hasProperty(OrganismBlock.WATERLOGGED) && state.getValue(OrganismBlock.WATERLOGGED);
        BlockState detritus = SerilisBlocks.DETRITUS.get().defaultBlockState().setValue(DetritusBlock.WATERLOGGED, wet);
        level.setBlock(pos, detritus, 3);
        level.scheduleTick(pos, SerilisBlocks.DETRITUS.get(), 1);
    }

    private static boolean source(BlockState state, FluidState fluid) {
        return state.is(Blocks.WATER) && fluid.isSource();
    }

    private static void die(ServerLevel level, BlockPos pos, BlockState state) {
        boolean wet = state.hasProperty(OrganismBlock.WATERLOGGED) && state.getValue(OrganismBlock.WATERLOGGED);
        level.setBlock(pos, wet ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
    }

    /** Where an organism at {@code pos} is (for a floating one, {@code pos} is the open block above the water). */
    public static Organism.Conditions conditions(ServerLevel level, BlockPos pos, Organism organism) {
        boolean floating = organism.form == Organism.Form.FLOATING;
        BlockPos waterPos = floating ? pos.below() : pos;
        boolean water = level.getFluidState(waterPos).is(FluidTags.WATER);
        int depth = 0;
        if (water) {
            BlockPos.MutableBlockPos m = waterPos.mutable();
            Direction step = floating ? Direction.DOWN : Direction.UP;
            while (depth < 64 && level.getFluidState(m).is(FluidTags.WATER)) {
                depth++;
                m.move(step);
            }
        }
        int light = level.getBrightness(LightLayer.SKY, pos);
        double temperature, humidity;
        boolean salt;
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator) {
            TerrainSections sections = generator.terrainSections(level.getChunkSource().randomState());
            int x = sections.terrain().shape().canonicalX(pos.getX());
            temperature = sections.climate().temperature(x, pos.getZ(), pos.getY());
            // (interpolated between the climate's cells since 4 December 2026, so where organisms live and die doesn't
            // step at the 128-block cell edges)
            humidity = sections.climate().smoothHumidity(x, pos.getZ());
            salt = water && pos.getY() <= generator.getSeaLevel() && sea(level, sections, x, pos.getZ(), generator.getSeaLevel());
        } else {
            Holder<Biome> biome = level.getBiome(pos);
            temperature = biome.value().getBaseTemperature() * 25 - 3;
            humidity = 0.6;
            salt = water && (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH));
        }
        return new Organism.Conditions(water, salt, depth, light, temperature, substrate(level, pos, organism), humidity);
    }

    /** Whether water at {@code pos} is sea water (as {@link #conditions} judges it; cached per column). */
    public static boolean salty(ServerLevel level, BlockPos pos) {
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator) {
            TerrainSections sections = generator.terrainSections(level.getChunkSource().randomState());
            int x = sections.terrain().shape().canonicalX(pos.getX());
            return pos.getY() <= generator.getSeaLevel() && sea(level, sections, x, pos.getZ(), generator.getSeaLevel());
        }
        Holder<Biome> biome = level.getBiome(pos);
        return biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH);
    }

    private static boolean sea(ServerLevel level, TerrainSections sections, int x, int z, int seaLevel) {
        Map<Long, Boolean> cache;
        synchronized (SEA) {
            cache = SEA.computeIfAbsent(level, l -> new ConcurrentHashMap<>());
        }
        if (cache.size() > 50000) cache.clear();
        // (per 4 x 4 columns: a loaded area has ~160,000 columns, more than the cache keeps, so per column it was
        // forever recomputing them)
        return cache.computeIfAbsent((long) (x >> 2) << 32 | ((z >> 2) & 0xFFFFFFFFL), k -> seaColumn(sections.terrain(), x, z, seaLevel));
    }

    /** How far from a column the cheap columns look for the sea where they see none at the column itself (blocks). */
    static final int SHORE_REACH = 8;

    /**
     * Whether a column's natural water is sea (at or below sea level), from the terrain's cheap distant-view columns
     * (4 December 2026). The exact column cost ~45 ms on an Earth-sized planet, asked on the server thread for every
     * new water column the precipitation pass and organisms visited (multi-second ticks while flying over the sea);
     * the cheap one ~60 µs, and it agreed on 298 of 300 columns. Where it disagrees (the shoreline, which it smooths
     * away), it sees no water at the column: then sea within {@link #SHORE_REACH} blocks counts.
     */
    static boolean seaColumn(net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain terrain, int x, int z, int seaLevel) {
        int[] g = terrain.lodColumnAt(x, z);
        if (g[1] > g[0]) return g[1] <= seaLevel;
        for (int k = 0; k < 4; k++) {
            int[] n = terrain.lodColumnAt(x + (k == 0 ? SHORE_REACH : k == 1 ? -SHORE_REACH : 0), z + (k == 2 ? SHORE_REACH : k == 3 ? -SHORE_REACH : 0));
            if (n[1] > n[0] && n[1] <= seaLevel) return true;
        }
        return false;
    }

    /** What the block below offers to grow on. */
    static Organism.Substrate substrate(ServerLevel level, BlockPos pos, Organism organism) {
        if (organism.form == Organism.Form.FLOATING) return Organism.Substrate.NONE;
        return substrateAt(level, pos.below(), organism, Direction.UP);
    }

    /** What the ground block at {@code below} offers to grow on (its top), for organisms arising there. */
    public static Organism.Substrate groundAt(ServerLevel level, BlockPos below) {
        return substrateAt(level, below, Organism.MICROBIAL_CRUST, Direction.UP);
    }

    /** What the block at {@code below} offers to grow on, on its {@code face}. */
    static Organism.Substrate substrateAt(ServerLevel level, BlockPos below, Organism organism, Direction face) {
        BlockState state = level.getBlockState(below);
        if (state.getBlock() instanceof OrganismBlock o && o.organism() == organism) return Organism.Substrate.SAME;
        if (state.is(BlockTags.SAND)) return Organism.Substrate.SAND;
        if (state.is(BlockTags.DIRT) || state.is(Blocks.CLAY) || state.is(Blocks.MUD)) return Organism.Substrate.MUD;
        if (state.is(Blocks.GRAVEL) || state.getBlock() instanceof LooseBlock) return Organism.Substrate.GRAVEL;
        return state.isFaceSturdy(level, below, face) ? Organism.Substrate.ROCK : Organism.Substrate.NONE;
    }
}
