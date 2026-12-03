package net.github.claraworlddom.serilis.common.organisms.world;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.organisms.Genome;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The organisms of one dimension: a {@link Population} ticked with the dimension, saved with it. Saved as flat
 * arrays (and each distinct genome once), so a thousand organisms are a handful of tags, not a thousand entities.
 */
public final class OrganismWorld extends SavedData {
    public static final SavedDataType<OrganismWorld> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "organisms"),
            OrganismWorld::new, CompoundTag.CODEC.xmap(OrganismWorld::load, OrganismWorld::save));

    private final Population population;
    private WorldHabitat habitat;
    private final ObservationStations stations = new ObservationStations();
    /** The abstract model beyond the detailed areas. */
    private final net.github.claraworlddom.serilis.common.organisms.RegionModel regionModel;
    private final WorldRegions regions;
    /** Rolling cost of the last ticks (nanoseconds), for {@code /serilis organisms stats}. */
    private final long[] cost = new long[100];
    private int costIndex;
    /** 64-block cells (packed x, z) already seeded with kinds of life on a player's first visit ({@link NaturalSpawning}). */
    final it.unimi.dsi.fastutil.longs.LongOpenHashSet seeded = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    public OrganismWorld() {
        this(new Population(System.nanoTime()));
    }

    private OrganismWorld(Population population) {
        this.population = population;
        this.regionModel = new net.github.claraworlddom.serilis.common.organisms.RegionModel(population.nextId() ^ 0x5EED, population.innovations());
        this.regions = new WorldRegions(regionModel);
        population.census().attach(regionModel); // species count the abstract populations too
    }

    public ObservationStations stations() {
        return stations;
    }

    public net.github.claraworlddom.serilis.common.organisms.RegionModel regionModel() {
        return regionModel;
    }

    /**
     * {regions, with water, detailed, species, individuals counted abstractly, mean regional cost ms/tick, last abstract
     * step ms}.
     */
    public double[] regionSummary() {
        return regions.summary();
    }

    public static OrganismWorld of(ServerLevel level) {
        OrganismWorld world = level.getDataStorage().computeIfAbsent(TYPE);
        if (world.habitat == null) {
            world.habitat = new WorldHabitat(level);
            world.habitat.stations = world.stations;
        }
        return world;
    }

    /** A habitat on this level's real blocks for a separate population (tests and measurements). */
    public static net.github.claraworlddom.serilis.common.organisms.Habitat habitatFor(ServerLevel level) {
        return new WorldHabitat(level);
    }

    WorldHabitat habitat() {
        return habitat;
    }

    public Population population() {
        return population;
    }

    /** One tick of every organism; returns its cost in nanoseconds. */
    public long tick(ServerLevel level) {
        stations.ensure(level);
        boolean abstractRegions = SerilisConfig.organismRegions() && !regionModel.regions().isEmpty() || SerilisConfig.organismRegions() && population.count() > 0;
        if (population.count() == 0 && !abstractRegions && !MatNucleation.possible(level) && !NaturalSpawning.possible(level)) return 0;
        long start = System.nanoTime();
        net.github.claraworlddom.serilis.common.organisms.BodyPhysics.partCollisions = SerilisConfig.organismPartCollisions();
        population.setMaxCorpses(SerilisConfig.organismMaxCorpses());
        population.census().book().criteria(SerilisConfig.speciesCriteria());
        if (population.count() > 0) population.tick(habitat, SerilisConfig.organismRules());
        // multicellular clusters arising from microbial mats, where the period allows it
        MatNucleation.tick(level, population, habitat);
        // kinds of life (macroalgae, sponges, slime moulds, lichens...) arising where they suit
        NaturalSpawning.tick(level, population, habitat, this);
        long organisms = System.nanoTime() - start;
        stations.account(population, organisms, level.getGameTime());
        if (abstractRegions) regions.tick(level, population, stations, habitat.currents());
        long spent = System.nanoTime() - start;
        cost[costIndex++ % cost.length] = spent;
        setDirty();
        return spent;
    }

    /** The water's temperature at a point (deg C), as organisms feel it (for acclimating founders). */
    public float temperature(double x, double y, double z) {
        return habitat.temperature(x, y, z);
    }

    /** Mean and worst tick cost over the last 100 ticks (ms). */
    public double[] cost() {
        int n = Math.min(costIndex, cost.length);
        long sum = 0, worst = 0;
        for (int k = 0; k < n; k++) {
            sum += cost[k];
            worst = Math.max(worst, cost[k]);
        }
        return new double[]{n == 0 ? 0 : sum / 1e6 / n, worst / 1e6};
    }

    /**
     * Measures the tick cost of {@code count} organisms in the real world: a separate population (the world's own is
     * untouched) spawned in water inside a box, ticked against the real blocks; also the cost of encoding one player's
     * snapshot of them. Returns {mean tick ms, worst tick ms, mean snapshot ms, organisms alive at the end}.
     */
    public static double[] measure(ServerLevel level, net.minecraft.core.BlockPos min, net.minecraft.core.BlockPos max, int count, int ticks) {
        return measure(level, min, max, count, ticks, "blob", null);
    }

    /**
     * As {@link #measure(ServerLevel, net.minecraft.core.BlockPos, net.minecraft.core.BlockPos, int, int)}, with founders of a
     * body plan ({@code Body.preset}) and the physics forced full ({@code true}) or simplified ({@code false}) for every
     * jointed organism ({@code null}: by distance to players, as in play).
     */
    public static double[] measure(ServerLevel level, net.minecraft.core.BlockPos min, net.minecraft.core.BlockPos max, int count, int ticks,
                                   String bodyPlan, Boolean detail) {
        return measure(level, min, max, count, ticks, bodyPlan, detail, false);
    }

    /**
     * As above; {@code sexual}: hermaphrodite broadcast-spawning founders (gametes in the water). The result gains the
     * mean number of gametes in the water while measuring.
     */
    public static double[] measure(ServerLevel level, net.minecraft.core.BlockPos min, net.minecraft.core.BlockPos max, int count, int ticks,
                                   String bodyPlan, Boolean detail, boolean sexual) {
        Population p = new Population(count);
        WorldHabitat habitat = new WorldHabitat(level);
        habitat.detailOverride = detail;
        var random = level.getRandom();
        for (int tries = 0; p.count() < count && tries < count * 200; tries++) {
            double x = min.getX() + random.nextDouble() * (max.getX() - min.getX() + 1), y = min.getY() + random.nextDouble() * (max.getY() - min.getY() + 1);
            double z = min.getZ() + random.nextDouble() * (max.getZ() - min.getZ() + 1);
            if (habitat.medium((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)) == net.github.claraworlddom.serilis.common.organisms.Habitat.Medium.WATER) {
                p.spawn(x, y, z, random.nextDouble(), bodyPlan, sexual);
            }
        }
        // the hard cap at the count holds splitting there; spawners get headroom (spawning stops at the cap, as splitting does)
        Population.Rules rules = new Population.Rules(Population.Rules.DEFAULT.thinkInterval(), sexual ? count * 4 : count, Population.Rules.DEFAULT.limits());
        for (int t = 0; t < 100; t++) p.tick(habitat, rules); // warm up
        long sum = 0, worst = 0, encode = 0, gametes = 0;
        for (int t = 0; t < ticks; t++) {
            long s = System.nanoTime();
            p.tick(habitat, rules);
            long e = System.nanoTime() - s;
            gametes += p.gameteCount();
            sum += e;
            worst = Math.max(worst, e);
            if (t % OrganismEvents.SYNC_INTERVAL == 0) {
                long s2 = System.nanoTime();
                OrganismEvents.encode(p, min.getX(), min.getY(), min.getZ(), 96);
                encode += System.nanoTime() - s2;
            }
        }
        int alive = 0;
        for (int i = 0; i < p.count(); i++) if (!p.dead(i)) alive++;
        return new double[]{sum / 1e6 / ticks, worst / 1e6, encode / 1e6 / Math.max(1, ticks / OrganismEvents.SYNC_INTERVAL), alive, gametes / (double) ticks};
    }

    // ---------------------------------------------------------------- saving

    private CompoundTag save() {
        Population p = population;
        int n = p.count();
        CompoundTag tag = new CompoundTag();
        tag.putLong("time", p.time());
        tag.putLong("nextId", p.nextId());
        tag.putLong("births", p.births());
        tag.putLong("deaths", p.deaths());
        tag.putLong("deposits", p.deposits());
        tag.putLong("splitBirths", p.splitBirths());
        tag.putLong("sexualBirths", p.sexualBirths());
        tag.putIntArray("innovations", p.innovations().save());
        Map<Genome, Integer> index = new IdentityHashMap<>();
        ListTag genomes = new ListTag();
        long[] position = new long[n * 3];
        int[] body = new int[n * 8], genomeOf = new int[n];
        int nodeTotal = 0;
        for (int i = 0; i < n; i++) nodeTotal += p.genome(i).nodes() + 1;
        int[] activity = new int[nodeTotal], orientation = new int[n * 4], gut = new int[n];
        int fatTotal = 0;
        for (int i = 0; i < n; i++) fatTotal += p.fat(i).length + 1;
        int[] fat = new int[fatTotal];
        int f = 0;
        // moving state: per organism a count, then its body state (jointed) and motion, as float bits
        java.util.List<float[]> moving = new java.util.ArrayList<>(), organStates = new java.util.ArrayList<>();
        int movingTotal = 0, organTotal = 0;
        int a = 0;
        for (int i = 0; i < n; i++) {
            Genome g = p.genome(i);
            Integer gi = index.get(g);
            if (gi == null) {
                index.put(g, gi = genomes.size());
                float[] encoded = g.encode();
                int[] bits = new int[encoded.length];
                for (int k = 0; k < bits.length; k++) bits[k] = Float.floatToRawIntBits(encoded[k]);
                genomes.add(new IntArrayTag(bits));
            }
            genomeOf[i] = gi;
            position[i * 3] = Double.doubleToRawLongBits(p.x(i));
            position[i * 3 + 1] = Double.doubleToRawLongBits(p.y(i));
            position[i * 3 + 2] = Double.doubleToRawLongBits(p.z(i));
            float[] h = p.heading(i);
            int b = i * 8;
            body[b] = Float.floatToRawIntBits(p.size(i));
            body[b + 1] = Float.floatToRawIntBits(p.energy(i));
            body[b + 2] = p.age(i);
            body[b + 3] = p.dead(i) ? 1 : 0;
            body[b + 4] = p.timer(i);
            body[b + 5] = Float.floatToRawIntBits(h[0]);
            body[b + 6] = Float.floatToRawIntBits(h[1]);
            body[b + 7] = Float.floatToRawIntBits(h[2]);
            var state = p.body(i);
            float[] q = state == null ? new float[]{1, 0, 0, 0} : state.orientation();
            for (int k = 0; k < 4; k++) orientation[i * 4 + k] = Float.floatToRawIntBits(q[k]);
            float[] bodyState = state == null ? new float[0] : state.save(), motion = p.motion(i);
            float[] both = new float[bodyState.length + motion.length + 1];
            both[0] = bodyState.length;
            System.arraycopy(bodyState, 0, both, 1, bodyState.length);
            System.arraycopy(motion, 0, both, 1 + bodyState.length, motion.length);
            moving.add(both);
            movingTotal += both.length + 1;
            float[] organState = p.organState(i);
            organStates.add(organState);
            organTotal += organState.length + 1;
            gut[i] = Float.floatToRawIntBits(p.gut(i));
            float[] partFat = p.fat(i);
            fat[f++] = partFat.length; // each organism's fat per part, prefixed by how many
            for (float v : partFat) fat[f++] = Float.floatToRawIntBits(v);
            activity[a++] = g.nodes(); // each organism's activities, prefixed by how many
            for (int k = 0; k < g.nodes(); k++) activity[a++] = Float.floatToRawIntBits(p.node(i, k));
        }
        tag.put("genomes", genomes);
        tag.putLongArray("position", position);
        tag.putIntArray("body", body);
        tag.putIntArray("genome", genomeOf);
        tag.putIntArray("activity", activity);
        tag.putIntArray("orientation", orientation);
        tag.putIntArray("gut", gut);
        int[] movingBits = new int[movingTotal];
        int mb = 0;
        for (float[] m : moving) {
            movingBits[mb++] = m.length;
            for (float v : m) movingBits[mb++] = Float.floatToRawIntBits(v);
        }
        tag.putIntArray("moving", movingBits);
        // damage and the later stomach chambers, per organism prefixed by length
        int[] organBits = new int[organTotal];
        int ob = 0;
        for (float[] s : organStates) {
            organBits[ob++] = s.length;
            for (float v : s) organBits[ob++] = Float.floatToRawIntBits(v);
        }
        tag.putIntArray("organs", organBits);
        // (3 December 2026) attachment, body water and oxygen per organism, and the network layout of the activities
        // (3 December 2026, format -12: a fourth value, the skeleton's mineral reserve; a fifth since acidity, the shell
        // left; "lifeStride" says how many, and older saves load with the rest at their defaults)
        int lifeStride = 5;
        int[] lifeBits = new int[n * lifeStride];
        for (int i = 0; i < n; i++) {
            float[] life = p.lifeState(i);
            for (int k = 0; k < lifeStride; k++) lifeBits[i * lifeStride + k] = Float.floatToRawIntBits(life[k]);
        }
        tag.putIntArray("life", lifeBits);
        tag.putInt("lifeStride", lifeStride);
        tag.putInt("layout", Genome.FIXED);
        tag.putIntArray("fat", fat);
        tag.putIntArray("stations", stations.save());
        tag.putLongArray("seededCells", seeded.toLongArray());
        ListTag regionTags = new ListTag();
        for (float[] entry : regionModel.save()) {
            int[] bits = new int[entry.length];
            for (int k = 0; k < bits.length; k++) bits[k] = Float.floatToRawIntBits(entry[k]);
            regionTags.add(new IntArrayTag(bits));
        }
        tag.put("regions", regionTags);
        // (3 December 2026) species, the phylogeny and population history
        ListTag speciesTags = new ListTag();
        for (int[] entry : p.census().book().save(index)) speciesTags.add(new IntArrayTag(entry));
        tag.put("speciesBook", speciesTags);
        return tag;
    }

    private static OrganismWorld load(CompoundTag tag) {
        Population p = new Population(tag.getLongOr("nextId", 1) ^ System.nanoTime());
        Genome.Limits limits = SerilisConfig.organismRules().limits();
        p.innovations().load(tag.getIntArray("innovations").orElse(new int[0]));
        ListTag list = tag.getListOrEmpty("genomes");
        Genome[] genomes = new Genome[list.size()];
        for (int k = 0; k < genomes.length; k++) {
            Tag t = list.get(k);
            int[] bits = t instanceof IntArrayTag ints ? ints.getAsIntArray() : new int[0];
            float[] encoded = new float[bits.length];
            for (int j = 0; j < bits.length; j++) encoded[j] = Float.intBitsToFloat(bits[j]);
            genomes[k] = Genome.decode(encoded, limits, p.innovations());
        }
        long[] position = tag.getLongArray("position").orElse(new long[0]);
        int[] body = tag.getIntArray("body").orElse(new int[0]), genomeOf = tag.getIntArray("genome").orElse(new int[0]);
        int[] activity = tag.getIntArray("activity").orElse(new int[0]);
        int[] orientation = tag.getIntArray("orientation").orElse(new int[0]);
        int[] gut = tag.getIntArray("gut").orElse(new int[0]), fat = tag.getIntArray("fat").orElse(new int[0]);
        int[] moving = tag.getIntArray("moving").orElse(new int[0]), organBits = tag.getIntArray("organs").orElse(new int[0]);
        int[] lifeBits = tag.getIntArray("life").orElse(new int[0]);
        int lifeStride = Math.max(3, tag.getIntOr("lifeStride", 3));
        // activities saved before the oxygen and touch sensors and the attach output sit at the old indices
        boolean oldLayout = tag.getIntOr("layout", 0) != Genome.FIXED;
        int f = 0, mv = 0, ob = 0;
        int n = Math.min(genomeOf.length, Math.min(position.length / 3, body.length / 8)), a = 0;
        for (int i = 0; i < n; i++) {
            Genome g = genomeOf[i] >= 0 && genomeOf[i] < genomes.length ? genomes[genomeOf[i]] : null;
            int b = i * 8;
            int stored = a < activity.length ? activity[a++] : 0;
            float[] nodes = new float[g == null ? 0 : g.nodes()];
            for (int j = 0; j < stored && a < activity.length; j++, a++) {
                int at = oldLayout ? Genome.remapActivity(j) : j;
                if (at < nodes.length) nodes[at] = Float.intBitsToFloat(activity[a]);
            }
            float[] partFat = null;
            if (f < fat.length) {
                int parts = fat[f++];
                partFat = new float[Math.max(0, parts)];
                for (int j = 0; j < parts && f < fat.length; j++) partFat[j] = Float.intBitsToFloat(fat[f++]);
            }
            float[] movingState = null;
            if (mv < moving.length) {
                int len = moving[mv++];
                movingState = new float[Math.max(0, Math.min(len, moving.length - mv))];
                for (int j = 0; j < movingState.length; j++) movingState[j] = Float.intBitsToFloat(moving[mv++]);
            }
            float[] organState = null;
            if (ob < organBits.length) {
                int len = organBits[ob++];
                organState = new float[Math.max(0, Math.min(len, organBits.length - ob))];
                for (int j = 0; j < organState.length; j++) organState[j] = Float.intBitsToFloat(organBits[ob++]);
            }
            if (g == null) continue;
            int k = p.add(Double.longBitsToDouble(position[i * 3]), Double.longBitsToDouble(position[i * 3 + 1]), Double.longBitsToDouble(position[i * 3 + 2]),
                    Float.intBitsToFloat(body[b]), Float.intBitsToFloat(body[b + 1]), body[b + 2], g, body[b + 3] != 0);
            p.restore(k, new float[]{Float.intBitsToFloat(body[b + 5]), Float.intBitsToFloat(body[b + 6]), Float.intBitsToFloat(body[b + 7])},
                    (short) body[b + 4], nodes);
            p.restoreOrgans(k, i < gut.length ? Float.intBitsToFloat(gut[i]) : 0, partFat);
            if (movingState != null && movingState.length > 0) {
                int bodyLength = (int) movingState[0];
                if (bodyLength >= 0 && 1 + bodyLength <= movingState.length) {
                    var restored = p.body(k);
                    if (restored != null && bodyLength > 0) restored.load(java.util.Arrays.copyOfRange(movingState, 1, 1 + bodyLength));
                    p.restoreMotion(k, java.util.Arrays.copyOfRange(movingState, 1 + bodyLength, movingState.length));
                }
            }
            p.restoreOrganState(k, organState);
            if (lifeBits.length >= (i + 1) * lifeStride) {
                float[] life = new float[lifeStride];
                for (int lf = 0; lf < lifeStride; lf++) life[lf] = Float.intBitsToFloat(lifeBits[i * lifeStride + lf]);
                p.restoreLife(k, life);
            }
            if (orientation.length >= (i + 1) * 4) {
                p.setOrientation(k, Float.intBitsToFloat(orientation[i * 4]), Float.intBitsToFloat(orientation[i * 4 + 1]),
                        Float.intBitsToFloat(orientation[i * 4 + 2]), Float.intBitsToFloat(orientation[i * 4 + 3]));
            }
        }
        long[] migrated = Genome.ageMigration();
        if (migrated[0] > 0) {
            net.github.claraworlddom.serilis.Serilis.LOGGER.info("Organisms: {} genomes had links from the old age sensor: {} moved to size, {} to damage",
                    migrated[0], migrated[1], migrated[2]);
        }
        p.setTime(tag.getLongOr("time", 0));
        long births = tag.getLongOr("births", 0);
        p.restoreCounters(tag.getLongOr("nextId", 1), births, tag.getLongOr("deaths", 0), tag.getLongOr("deposits", 0),
                tag.getLongOr("splitBirths", births), tag.getLongOr("sexualBirths", 0));
        OrganismWorld world = new OrganismWorld(p);
        world.stations.load(tag.getIntArray("stations").orElse(new int[0]));
        for (long cell : tag.getLongArray("seededCells").orElse(new long[0])) world.seeded.add(cell);
        java.util.List<float[]> regionData = new java.util.ArrayList<>();
        for (Tag t : tag.getListOrEmpty("regions")) {
            int[] bits = t instanceof IntArrayTag ints ? ints.getAsIntArray() : new int[0];
            float[] entry = new float[bits.length];
            for (int k = 0; k < bits.length; k++) entry[k] = Float.intBitsToFloat(bits[k]);
            regionData.add(entry);
        }
        world.regionModel.load(regionData, limits);
        java.util.List<int[]> book = new java.util.ArrayList<>();
        for (Tag t : tag.getListOrEmpty("speciesBook")) book.add(t instanceof IntArrayTag ints ? ints.getAsIntArray() : new int[0]);
        p.census().book().load(book, genomes, limits, p.innovations());
        return world;
    }
}
