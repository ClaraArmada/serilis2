package net.github.claraworlddom.serilis.common.organisms.world;

import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.organisms.Currents;
import net.github.claraworlddom.serilis.common.organisms.Genome;
import net.github.claraworlddom.serilis.common.organisms.Habitat;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.github.claraworlddom.serilis.common.organisms.RegionFitness;
import net.github.claraworlddom.serilis.common.organisms.RegionModel;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The abstract model in the world: which regions are detailed (near a player or an observation station), the handoff
 * between individuals and counts as that changes, each region's environment from the terrain, and the abstract step.
 * <ul>
 *     <li><b>Into detail</b>: a region's counts are owed to the detailed simulation, which spawns them (a few a second,
 *     as its chunks are loaded) at random water positions, with genomes drawn from the species' variants.</li>
 *     <li><b>Out of detail</b>: the living organisms in a region that is no longer detailed (or that have wandered out
 *     of the detailed area) are gathered into counts by species, and the species' genomes refreshed from them; their
 *     corpses become the region's detritus.</li>
 *     <li><b>Environment</b> (sampled once, from the terrain generator, so unloaded regions need no chunks): water
 *     depth on a 4x4 grid of columns, the floor's light, salt water or fresh, and food production estimated from
 *     them.</li>
 * </ul>
 */
final class WorldRegions {
    /** Food made per tick per water column at full light: mats, plants (shallow), floating algae; stock per column. */
    static final float MAT_RATE = 0.00008f, PLANT_RATE = 0.0004f, FLOATING_RATE = 0.00015f;
    static final float MAT_STOCK = 1.5f, PLANT_STOCK = 4, FLOATING_STOCK = 0.6f, DETRITUS_STOCK = 3;
    /** Light falls off with depth over this many blocks. */
    static final double LIGHT_DEPTH = 20;
    /** Individuals spawned per detailed region per second (as owed). */
    static final int SPAWN_PER_SECOND = 24;

    final RegionModel model;
    /** The species each individual spawned from a count belongs to (by genome), so detailed members keep it alive. */
    private final Map<Genome, Integer> spawned = new IdentityHashMap<>();
    private long cost, steps;
    private double lastStepMs;

    WorldRegions(RegionModel model) {
        this.model = model;
    }

    /** Regions' environments from the terrain (SL worlds), else from loaded chunks only. */
    RegionModel.Sampler sampler(ServerLevel level) {
        return (rx, rz) -> sample(level, rx, rz);
    }

    static RegionModel.Environment sample(ServerLevel level, int rx, int rz) {
        int n = 4, step = RegionModel.SIZE / n;
        double columns = 0, volume = 0, light = 0, salt = 0, depthSum = 0;
        net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections sections = level.getChunkSource().getGenerator() instanceof SLChunkGenerator g
                ? g.terrainSections(level.getChunkSource().randomState()) : null;
        TectonicTerrain terrain = sections == null ? null : sections.terrain();
        int sea = level.getSeaLevel();
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                int x = rx * RegionModel.SIZE + step / 2 + i * step, z = rz * RegionModel.SIZE + step / 2 + j * step;
                int floor, surface;
                if (terrain != null) {
                    int[] c = terrain.lodColumnAt(x, z);
                    floor = c[0];
                    surface = c[1] == TectonicTerrain.NO_WATER ? Integer.MIN_VALUE : c[1];
                } else {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                    if (chunk == null) continue;
                    floor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
                    int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
                    surface = level.getFluidState(new BlockPos(x, top - 1, z)).is(FluidTags.WATER) ? top : Integer.MIN_VALUE;
                }
                if (surface == Integer.MIN_VALUE || surface <= floor + 1) continue;
                double depth = surface - floor - 1, area = step * step;
                columns += area;
                volume += depth * area;
                depthSum += depth * area;
                light += Math.exp(-depth / LIGHT_DEPTH) * area;
                if (Math.abs(surface - sea) <= 1) salt += area;
            }
        }
        if (columns <= 0) return null;
        double depth = depthSum / columns, floorLight = light / columns;
        float[] production = new float[4], cap = new float[4];
        production[Habitat.Food.MAT.ordinal()] = (float) (MAT_RATE * columns * floorLight);
        production[Habitat.Food.PLANT.ordinal()] = (float) (PLANT_RATE * columns * floorLight * (depth < 30 ? 1 : 0.2));
        production[Habitat.Food.FLOATING.ordinal()] = (float) (FLOATING_RATE * columns);
        cap[Habitat.Food.MAT.ordinal()] = (float) (MAT_STOCK * columns * floorLight);
        cap[Habitat.Food.PLANT.ordinal()] = (float) (PLANT_STOCK * columns * floorLight);
        cap[Habitat.Food.FLOATING.ordinal()] = (float) (FLOATING_STOCK * columns);
        cap[Habitat.Food.DETRITUS.ordinal()] = (float) (DETRITUS_STOCK * columns);
        // the water's chemistry (3 December 2026): the background plankton and labile dissolved matter at half the mean
        // depth (the water field's equilibrium profile), and the floor where vents seep reduced chemicals
        double suspended = net.github.claraworlddom.serilis.common.world.WaterSolver.profileFood(depth / 2);
        double dissolved = Math.max(0, net.github.claraworlddom.serilis.common.world.WaterSolver.profileDom(depth / 2)
                - net.github.claraworlddom.serilis.common.world.WaterSolver.REFRACTORY);
        return new RegionModel.Environment(depth, columns, volume, floorLight, salt / columns, Double.NaN, production, cap, suspended, dissolved,
                sections == null ? 0 : Math.min(1, ventFloor(sections, rx, rz) / columns));
    }

    /**
     * Floor (blocks²) where vents under water seep reduced chemicals in a region: each lake vent, black smoker or hot
     * spring reaches about two blocks round its throat per size (as the habitat's chemicals are counted within two
     * blocks of sulfide, sinter and travertine).
     */
    static double ventFloor(net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections sections, int rx, int rz) {
        double area = 0;
        int chunks = RegionModel.SIZE / 16;
        for (int cx = 0; cx < chunks; cx++) {
            for (int cz = 0; cz < chunks; cz++) {
                for (var v : sections.ventSites(rx * chunks + cx, rz * chunks + cz)) {
                    switch (v.kind()) {
                        case LAKE_VENT, BLACK_SMOKER, HOT_SPRING -> {
                            int reach = 2 * v.size() + 1;
                            area += reach * reach;
                        }
                        default -> {
                        }
                    }
                }
            }
        }
        return area;
    }

    /** Whether a point is within the detailed area: near a player, or inside an active observation station. */
    static boolean nearPlayer(ServerLevel level, double x, double z, double range) {
        for (var player : level.players()) {
            double dx = player.getX() - x, dz = player.getZ() - z;
            if (dx * dx + dz * dz <= range * range) return true;
        }
        return false;
    }

    /** The regions that should be detailed now (within range of a player, or of a station's radius). */
    private Set<Long> wanted(ServerLevel level, ObservationStations stations, int range) {
        Set<Long> out = new HashSet<>();
        for (var player : level.players()) add(out, player.getX(), player.getZ(), range);
        for (var e : stations.activeStations()) add(out, e.getKey().getX() + 0.5, e.getKey().getZ() + 0.5, e.getValue());
        return out;
    }

    private static void add(Set<Long> out, double x, double z, double r) {
        int x0 = RegionModel.regionOf(x - r), x1 = RegionModel.regionOf(x + r), z0 = RegionModel.regionOf(z - r), z1 = RegionModel.regionOf(z + r);
        for (int rx = x0; rx <= x1; rx++) for (int rz = z0; rz <= z1; rz++) out.add(RegionModel.key(rx, rz));
    }

    /** Every tick (cheap unless it is a handoff second or a step tick). */
    void tick(ServerLevel level, Population p, ObservationStations stations, Currents currents) {
        long start = System.nanoTime();
        long time = level.getGameTime();
        Population.Rules rules = SerilisConfig.organismRules();
        RegionModel.Sampler sampler = sampler(level);
        if (time % 20 == 0) handoff(level, p, stations, rules, sampler);
        if (time % RegionModel.STEP == 0) {
            long s = System.nanoTime();
            protect(p);
            model.step(rules, currents::at, sampler);
            lastStepMs = (System.nanoTime() - s) / 1e6;
        }
        cost += System.nanoTime() - start;
        steps++;
    }

    private void protect(Population p) {
        model.protectedSpecies.clear();
        Map<Genome, Integer> still = new IdentityHashMap<>();
        for (int i = 0; i < p.count(); i++) {
            if (p.dead(i)) continue;
            Integer id = spawned.get(p.genome(i));
            if (id != null) {
                model.protectedSpecies.add(id);
                still.put(p.genome(i), id);
            }
        }
        spawned.clear();
        spawned.putAll(still);
    }

    private void handoff(ServerLevel level, Population p, ObservationStations stations, Population.Rules rules, RegionModel.Sampler sampler) {
        int range = SerilisConfig.organismDetailRange();
        Set<Long> want = wanted(level, stations, range), keep = wanted(level, stations, range + 32);
        for (long k : want) {
            RegionModel.Region r = model.regionAt((int) (k >> 32), (int) k, sampler);
            if (r != null && !r.detailed()) model.enterDetail(r);
        }
        // gather: organisms in regions not (or no longer) detailed
        Map<RegionModel.Region, List<Integer>> gathered = new HashMap<>();
        List<RegionModel.Region> leaving = new ArrayList<>();
        for (RegionModel.Region r : model.regions()) if (r.detailed() && !keep.contains(RegionModel.key(r.rx(), r.rz()))) leaving.add(r);
        for (int i = 0; i < p.count(); i++) {
            int rx = RegionModel.regionOf(p.x(i)), rz = RegionModel.regionOf(p.z(i));
            long k = RegionModel.key(rx, rz);
            if (keep.contains(k)) continue;
            RegionModel.Region r = model.region(rx, rz);
            if (r == null) r = model.regionAt(rx, rz, sampler);
            if (r == null || r.environment() == null) continue; // no water region to hold it: it stays an individual
            if (r.detailed() && !leaving.contains(r)) continue;
            gathered.computeIfAbsent(r, x -> new ArrayList<>()).add(i);
        }
        float threshold = rules.compatibility();
        for (RegionModel.Region r : leaving) gathered.computeIfAbsent(r, x -> new ArrayList<>());
        for (var e : gathered.entrySet()) {
            RegionModel.Region r = e.getKey();
            List<Genome> genomes = new ArrayList<>();
            List<Float> sizes = new ArrayList<>();
            float detritus = 0;
            for (int i : e.getValue()) {
                if (p.dead(i)) detritus += p.size(i);
                else {
                    genomes.add(p.genome(i));
                    sizes.add(p.size(i));
                }
                p.withdraw(i);
            }
            if (r.detailed()) model.leaveDetail(r, genomes, sizes, threshold);
            else model.absorb(r, genomes, sizes, threshold);
            model.addDetritus(r, detritus);
        }
        // spawn what detailed regions are owed
        var random = level.getRandom();
        for (RegionModel.Region r : model.regions()) {
            if (!r.detailed() || !r.hasOwed()) continue;
            int[] owed = model.takeOwed(r, SPAWN_PER_SECOND);
            for (int id : owed) {
                Genome g = model.memberGenome(id);
                RegionModel.Species s = model.species(id);
                if (g == null || s == null) continue;
                boolean placed = false;
                for (int tries = 0; tries < 6 && !placed; tries++) {
                    int x = r.rx() * RegionModel.SIZE + random.nextInt(RegionModel.SIZE), z = r.rz() * RegionModel.SIZE + random.nextInt(RegionModel.SIZE);
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                    if (chunk == null) continue;
                    int floor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15), top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
                    if (top <= floor + 1) continue;
                    double y = floor + 0.5 + random.nextDouble() * (top - floor - 1);
                    if (!level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER)) continue;
                    float size = s.size() * (0.6f + random.nextFloat() * 0.4f);
                    p.add(x + random.nextDouble(), y, z + random.nextDouble(), size, Population.capacity(size) * 0.6f, 0, g, false);
                    spawned.put(g, id);
                    placed = true;
                }
                if (!placed) model.owe(r, id, 1);
            }
        }
    }

    /** {regions, with water, detailed, species, individuals counted abstractly, mean handoff+step cost ms/tick, last step ms}. */
    double[] summary() {
        int regions = 0, water = 0, detailed = 0;
        double individuals = 0;
        for (RegionModel.Region r : model.regions()) {
            regions++;
            if (r.environment() != null) water++;
            if (r.detailed()) detailed++;
            individuals += r.total();
        }
        return new double[]{regions, water, detailed, model.allSpecies().size(), individuals, steps == 0 ? 0 : cost / 1e6 / steps, lastStepMs};
    }
}
