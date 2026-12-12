package net.github.claraworlddom.serilis.common.organisms.world;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.github.claraworlddom.serilis.common.blocks.DetritusBlock;
import net.github.claraworlddom.serilis.common.blocks.FloatingOrganismBlock;
import net.github.claraworlddom.serilis.common.blocks.OrganismBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.organisms.Currents;
import net.github.claraworlddom.serilis.common.organisms.Habitat;
import net.github.claraworlddom.serilis.common.organisms.Habitat.Food;
import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * The world as organisms see it: real blocks, read straight from loaded chunks (an unloaded block freezes whoever
 * reaches it). Food is organic blocks: seaweeds, seagrass, moss, floating mats, detritus, and the microbial mats of
 * hot springs. Each food block holds a store of energy; eaten out, it is gone (a detritus pile loses a layer); mats
 * are grazed but regrow, so they never vanish.
 */
final class WorldHabitat implements Habitat {
    /** Energy units of food a block holds. */
    private static final float SEAWEED = 40, KELP = 60, MOSS = 20, FLOATING = 15, DETRITUS_LAYER = 4;
    /**
     * The share of eaten detritus that becomes energy: it is mostly indigestible remains, and what rots instead feeds
     * plants (see {@link DetritusBlock}).
     */
    static final float DETRITUS_YIELD = 0.35f;
    private final ServerLevel level;
    private final Currents currents;
    /** What is left of partly eaten food blocks (by packed position); forgotten past a bound. */
    private final Long2FloatOpenHashMap eaten = new Long2FloatOpenHashMap();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final float[] scratch = new float[3];
    private float lastPigment;
    /** For measurements: force full ({@code true}) or simplified ({@code false}) body physics everywhere. */
    Boolean detailOverride;
    /** Observation stations: full physics within their radius too. */
    ObservationStations stations;

    Currents currents() {
        return currents;
    }

    WorldHabitat(ServerLevel level) {
        this.level = level;
        this.currents = net.github.claraworlddom.serilis.common.world.WaterChemistry.of(level).currents();
    }

    private LevelChunk chunk(int x, int z) {
        return level.getChunkSource().getChunkNow(x >> 4, z >> 4);
    }

    @Override
    public Medium medium(int x, int y, int z) {
        if (level.isOutsideBuildHeight(y)) return Medium.SOLID;
        LevelChunk chunk = chunk(x, z);
        if (chunk == null) return Medium.UNLOADED;
        pos.set(x, y, z);
        BlockState state = chunk.getBlockState(pos);
        if (state.getFluidState().is(FluidTags.WATER)) return Medium.WATER;
        return state.isAir() ? Medium.AIR : Medium.SOLID;
    }

    /** Cells an organism can reach food in: its own, under and above it, and the four beside it. */
    private static final int[][] REACH = {{0, 0, 0}, {0, -1, 0}, {0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    /** The food block an organism at a cell can reach (see {@link #REACH}), or null. */
    private BlockPos foodAt(int x, int y, int z) {
        return foodAt(x, y, z, null);
    }

    /** The kind of the food found by the last {@link #foodAt}, and its efficiency for the eater. */
    private Food foundKind = Food.PLANT, lastFood = Food.PLANT;
    private float foundEfficiency;

    /**
     * The food block within reach the eater digests best ({@code efficiency} in {@link Food} order; null: the first
     * food found), or null.
     */
    private BlockPos foodAt(int x, int y, int z, float[] efficiency) {
        BlockPos best = null;
        float bestEfficiency = 0;
        for (int[] d : REACH) {
            LevelChunk chunk = chunk(x + d[0], z + d[2]);
            if (chunk == null) continue;
            pos.set(x + d[0], y + d[1], z + d[2]);
            BlockState state = chunk.getBlockState(pos);
            if (store(state) <= 0) continue;
            if (mat(state) && matLeft(pos.asLong()) < MAT_BARE) continue; // grazed bare
            Food kind = kind(state);
            float e = efficiency == null ? 1 : efficiency[kind.ordinal()];
            if (best == null && efficiency == null || e > bestEfficiency) {
                best = pos.immutable();
                bestEfficiency = e;
                foundKind = kind;
                if (efficiency == null) break;
            }
        }
        foundEfficiency = bestEfficiency;
        return best;
    }

    /** What kind of food a food block is. */
    private static Food kind(BlockState state) {
        if (state.getBlock() instanceof DetritusBlock) return Food.DETRITUS;
        if (state.getBlock() instanceof FloatingOrganismBlock) return Food.FLOATING;
        if (state.getBlock() instanceof OrganismBlock) return Food.PLANT;
        return Food.MAT;
    }

    @Override
    public float food(int x, int y, int z, float[] efficiency) {
        return foodAt(x, y, z, efficiency) != null ? foundEfficiency : 0;
    }

    @Override
    public float eat(int x, int y, int z, float amount, float[] efficiency) {
        BlockPos at = foodAt(x, y, z, efficiency);
        if (at == null) return 0;
        lastFood = foundKind;
        return eatAt(at, amount);
    }

    @Override
    public Food lastFood() {
        return lastFood;
    }

    private static float store(BlockState state) {
        if (state.getBlock() instanceof DetritusBlock) return DETRITUS_LAYER * state.getValue(DetritusBlock.LAYERS);
        if (state.getBlock() instanceof FloatingOrganismBlock) return FLOATING;
        if (state.getBlock() instanceof OrganismBlock o) {
            return switch (o.organism()) {
                case KELP -> KELP;
                case MOSS -> MOSS;
                case SEA_SPONGE, MICROBIAL_CRUST -> 0;
                default -> SEAWEED;
            };
        }
        if (mat(state)) return MAT;
        return 0;
    }

    // ---------------------------------------------------------------- microbial mats: grazed bare, growing back (3 December 2026)

    /**
     * Energy units of food a microbial mat block holds when fully grown, the share of what is grazed that is food (the
     * rest is sediment and slime), and how fast it grows back (full in about a game day: cyanobacterial mats double in
     * a day or so). A mat grazed to under {@code MAT_BARE} is bare (no food) until it grows back. In memory only, as
     * the rest of the eaten bookkeeping.
     */
    private static final float MAT = 8, MAT_YIELD = 0.5f, MAT_REGROWTH = MAT / 24000f, MAT_BARE = 0.2f;
    private final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap grazedAt = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();

    /** Microbial mats organisms graze: hot springs' algal and ochre mats, and living stromatolites (the shallow seas' matgrounds). */
    private static boolean mat(BlockState state) {
        return state.is(SerilisBlocks.DEPOSITS.get(Deposit.ALGAL_MAT).get()) || state.is(SerilisBlocks.DEPOSITS.get(Deposit.OCHRE_MAT).get())
                || state.is(SerilisBlocks.DEPOSITS.get(Deposit.STROMATOLITE).get())
                || state.is(SerilisBlocks.DEPOSITS.get(Deposit.THROMBOLITE).get());
    }

    /** What is left on a mat block now, grown back since it was last grazed. */
    private float matLeft(long key) {
        if (!eaten.containsKey(key)) return MAT;
        float left = eaten.get(key) + MAT_REGROWTH * (level.getGameTime() - grazedAt.get(key));
        if (left >= MAT) {
            eaten.remove(key);
            grazedAt.remove(key);
            return MAT;
        }
        return left;
    }

    /** Grazes a mat block: takes up to {@code amount} of it; returns the food in what was taken. */
    private float graze(long key, float amount) {
        float left = matLeft(key), bite = Math.min(amount, left);
        if (eaten.size() > 200_000) {
            eaten.clear();
            grazedAt.clear();
        }
        eaten.put(key, left - bite);
        grazedAt.put(key, level.getGameTime());
        return bite * MAT_YIELD;
    }

    /** Whether a mat block has been grazed bare (for tests and the probe). */
    boolean grazedBare(BlockPos at) {
        return matLeft(at.asLong()) < MAT_BARE;
    }

    @Override
    public float food(int x, int y, int z) {
        return foodAt(x, y, z) != null ? 1 : 0;
    }

    @Override
    public float eat(int x, int y, int z, float amount) {
        BlockPos at = foodAt(x, y, z);
        if (at == null) return 0;
        lastFood = foundKind;
        return eatAt(at, amount);
    }

    private float eatAt(BlockPos at, float amount) {
        BlockState state = level.getBlockState(at);
        float store = store(state);
        lastPigment = pigment(state);
        long key = at.asLong();
        if (mat(state)) return graze(key, amount); // a microbial mat: grazed, regrowing
        float left = eaten.containsKey(key) ? eaten.get(key) : store;
        float bite = Math.min(amount, left);
        left -= bite;
        float gained = state.getBlock() instanceof DetritusBlock ? bite * DETRITUS_YIELD : bite;
        if (left > 0.001f) {
            if (eaten.size() > 200_000) eaten.clear();
            eaten.put(key, left);
            // a detritus pile shrinks layer by layer as it is eaten
            if (state.getBlock() instanceof DetritusBlock) {
                int layers = (int) Math.ceil(left / DETRITUS_LAYER);
                if (layers < state.getValue(DetritusBlock.LAYERS)) level.setBlock(at, state.setValue(DetritusBlock.LAYERS, Math.max(1, layers)), 3);
            }
        } else {
            eaten.remove(key);
            boolean wet = state.getFluidState().is(FluidTags.WATER) && state.getFluidState().isSource();
            level.setBlock(at, wet ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        }
        return gained;
    }

    // ---------------------------------------------------------------- the water's chemistry (WaterChemistry)

    private net.github.claraworlddom.serilis.common.world.WaterSolver water;

    private net.github.claraworlddom.serilis.common.world.WaterSolver water() {
        if (water == null) water = net.github.claraworlddom.serilis.common.world.WaterChemistry.of(level).solver();
        return water;
    }

    private static long cell(double x, double y, double z) {
        return net.github.claraworlddom.serilis.common.world.WaterSolver.cellOf((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }

    /** Depth under the water's surface at a point in loaded water, or -1 (not in water, or not loaded). */
    private double waterDepth(double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        if (level.isOutsideBuildHeight(by)) return -1;
        LevelChunk chunk = chunk(bx, bz);
        if (chunk == null || !chunk.getFluidState(pos.set(bx, by, bz)).is(FluidTags.WATER)) return -1;
        return Math.max(0, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, bx & 15, bz & 15) - 1 - y);
    }

    private static boolean chemistry() {
        return net.github.claraworlddom.serilis.common.SerilisConfig.waterChemistry();
    }

    @Override
    public float oxygen(double x, double y, double z) {
        return chemistry() ? (float) water().oxygen(cell(x, y, z)) : 1;
    }

    @Override
    public float breathe(double x, double y, double z, float demand) {
        if (!chemistry()) return demand;
        long c = cell(x, y, z);
        if (!water().has(c) && waterDepth(x, y, z) < 0) return demand; // air: not the water's business
        return (float) water().breathe(c, demand);
    }

    @Override
    public float suspended(double x, double y, double z) {
        if (!chemistry()) return SUSPENDED;
        long c = cell(x, y, z);
        if (water().has(c)) return (float) water().food(c, 0);
        double depth = waterDepth(x, y, z);
        return depth < 0 ? 0 : (float) water().food(c, depth);
    }

    @Override
    public float filter(double x, double y, double z, float waterVolume, float efficiency) {
        if (!chemistry()) return Habitat.super.filter(x, y, z, waterVolume, efficiency);
        long c = cell(x, y, z);
        double depth = water().has(c) ? 0 : waterDepth(x, y, z);
        return depth < 0 ? 0 : (float) water().filter(c, depth, waterVolume, efficiency);
    }

    @Override
    public float dissolved(double x, double y, double z) {
        if (!chemistry()) return 0;
        long c = cell(x, y, z);
        double depth = water().has(c) ? 0 : waterDepth(x, y, z);
        return depth < 0 ? 0 : (float) (water().labile(c, depth) * net.github.claraworlddom.serilis.common.world.WaterSolver.DOM_UPTAKE);
    }

    @Override
    public float absorb(double x, double y, double z, float demand) {
        if (!chemistry()) return 0;
        long c = cell(x, y, z);
        double depth = water().has(c) ? 0 : waterDepth(x, y, z);
        return depth < 0 ? 0 : (float) water().absorb(c, depth, demand);
    }

    @Override
    public void release(double x, double y, double z, float dom) {
        if (!(dom > 0)) return;
        long c = cell(x, y, z);
        if (chemistry() && (water().has(c) || waterDepth(x, y, z) >= 0)) water().addDom(c, dom);
        else excrete((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), dom);
    }

    @Override
    public void excrete(int x, int y, int z, float amount) {
        if (chunk(x, z) == null) return;
        net.github.claraworlddom.serilis.common.world.Nutrients.add(level, new BlockPos(x, y, z), amount);
    }

    // ---------------------------------------------------------------- acidity (3 December 2026)

    private final double[] carbonateState = new double[net.github.claraworlddom.serilis.common.world.Carbonate.STATE];

    /** The water's carbonate chemistry (the cell's, or background water's at this depth, temperature and salt). */
    @Override
    public boolean carbonate(double x, double y, double z, float[] out) {
        if (!net.github.claraworlddom.serilis.common.SerilisConfig.waterAcidity()) return Habitat.super.carbonate(x, y, z, out);
        long c = cell(x, y, z);
        double[] st = carbonateState;
        if (!chemistry() || !water().carbonate(c, st)) {
            pos.set((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
            if (!net.github.claraworlddom.serilis.common.world.WaterChemistry.carbonate(level, pos, st)) return false;
        }
        out[0] = (float) st[0];
        out[1] = (float) st[1];
        out[2] = (float) st[2];
        return true;
    }

    @Override
    public void calcify(double x, double y, double z, float mol) {
        if (!chemistry() || !net.github.claraworlddom.serilis.common.SerilisConfig.waterAcidity() || mol == 0) return;
        long c = cell(x, y, z);
        if (water().has(c) || waterDepth(x, y, z) >= 0) water().addCarbonate(c, mol);
    }

    @Override
    public void depositShell(int x, int y, int z, float mol) {
        if (!chemistry() || !(mol > 0)) return;
        long c = net.github.claraworlddom.serilis.common.world.WaterSolver.cellOf(x, y, z);
        if (water().has(c) || waterDepth(x + 0.5, y + 0.5, z + 0.5) >= 0) water().addLooseCarbonate(c, mol);
    }

    /** Full body physics within the configured range of a player (in this level). */
    @Override
    public boolean detailed(double x, double y, double z) {
        if (detailOverride != null) return detailOverride;
        double r = net.github.claraworlddom.serilis.common.SerilisConfig.organismFullPhysicsRange();
        for (var player : level.players()) {
            if (player.distanceToSqr(x, y, z) <= r * r) return true;
        }
        return stations != null && stations.covers(x, z);
    }

    @Override
    public float lastPigment() {
        return lastPigment;
    }

    /** Food pigment: chlorophyll green (-1) .. carotenoid orange-red (1). */
    private static float pigment(BlockState state) {
        if (state.getBlock() instanceof DetritusBlock) return 0;
        if (state.is(SerilisBlocks.DEPOSITS.get(Deposit.OCHRE_MAT).get())) return 0.4f;
        if (state.is(SerilisBlocks.DEPOSITS.get(Deposit.ALGAL_MAT).get())) return -0.6f;
        if (state.is(SerilisBlocks.DEPOSITS.get(Deposit.STROMATOLITE).get())
                || state.is(SerilisBlocks.DEPOSITS.get(Deposit.THROMBOLITE).get())) return -0.4f;
        Organism o = state.getBlock() instanceof OrganismBlock b ? b.organism()
                : state.getBlock() instanceof FloatingOrganismBlock f ? f.organism() : null;
        if (o == null) return 0;
        return switch (o) {
            case RED_SEAWEED, RED_TIDE -> 1f;
            case KELP, SARGASSUM -> 0.6f; // brown algae: fucoxanthin
            case SEA_LETTUCE, GREEN_BLOOM, SEAGRASS, MOSS -> -1f;
            default -> 0;
        };
    }

    /**
     * The temperature here: the water's in water, the air's elsewhere, from the world's temperature model
     * ({@code WorldTemperature}: the climate's annual mean with the season, the time of day, the weather, the water's
     * lag behind the air and its thermocline, hot springs and vents; the biome's outside Serilis worlds).
     */
    @Override
    public float temperature(double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        if (chunk(bx, bz) == null) return 15;
        return (float) net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.of(level).at(bx, by, bz);
    }

    /** Mud, clay, sand, silt and soft deposits are smooth; gravel and rubble rough; bare rock in between. */
    @Override
    public float floorRoughness(int x, int y, int z) {
        LevelChunk chunk = chunk(x, z);
        if (chunk == null) return 0;
        pos.set(x, y, z);
        BlockState state = chunk.getBlockState(pos);
        if (state.getBlock() instanceof DetritusBlock || state.getBlock() instanceof OrganismBlock || state.is(Blocks.MUD) || state.is(Blocks.CLAY)) return 0;
        if (state.is(BlockTags.SAND) || state.is(BlockTags.DIRT)) return 0.1f;
        if (state.is(Blocks.GRAVEL) || state.is(Blocks.COBBLESTONE)) return 0.9f;
        return 0.6f;
    }

    /** The water's depth over a column (top of the water to the floor; 0 on land, open water where not loaded). */
    private final Currents.Column column = (cx, cz) -> {
        int bx = (int) Math.floor(cx), bz = (int) Math.floor(cz);
        LevelChunk c = chunk(bx, bz);
        if (c == null) return 64;
        return c.getHeight(Heightmap.Types.WORLD_SURFACE, bx & 15, bz & 15) - c.getHeight(Heightmap.Types.OCEAN_FLOOR, bx & 15, bz & 15);
    };

    @Override
    public void current(double x, double y, double z, long time, float[] out) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        LevelChunk chunk = chunk(bx, bz);
        if (chunk == null) {
            out[0] = out[1] = out[2] = 0;
            return;
        }
        int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, bx & 15, bz & 15);
        currents.at(x, z, surface - y, time, out, column);
        // flowing water (rivers, falls) carries them along its own flow
        pos.set(bx, by, bz);
        FluidState fluid = chunk.getFluidState(pos);
        if (fluid.is(FluidTags.WATER) && !fluid.isSource()) {
            Vec3 flow = fluid.getFlow(level, pos);
            out[0] += (float) flow.x * 0.06f;
            out[1] += (float) flow.y * 0.06f;
            out[2] += (float) flow.z * 0.06f;
        }
    }

    /**
     * A settled corpse adds a detritus layer, in the water only: one stranded on land dries and scatters (it leaves
     * nothing). The layer settles to the floor and then slides down the slope to a lower neighbour while the pile there
     * is more than two layers lower, so piles spread out across the floor instead of heaping up against the shore.
     */
    @Override
    public void deposit(int x, int y, int z, float size) {
        // bigger bodies leave more; small ones only sometimes add a layer
        if (level.getRandom().nextFloat() > Math.min(1, 0.25f + size * 2)) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, y, z);
        if (!open(at) || !land(at)) return;
        for (int step = 0; step < 8; step++) {
            int here = height(at), best = here - 2;
            BlockPos lower = null;
            int turn = level.getRandom().nextInt(4);
            for (int d = 0; d < 4; d++) {
                int dir = (d + turn) & 3;
                BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos(at.getX() + (dir == 0 ? 1 : dir == 1 ? -1 : 0), at.getY(), at.getZ() + (dir == 2 ? 1 : dir == 3 ? -1 : 0));
                if (!open(n) || !land(n)) continue;
                int h = height(n);
                if (h < best) {
                    best = h;
                    lower = n.immutable();
                }
            }
            if (lower == null) break;
            at.set(lower);
        }
        BlockState state = level.getBlockState(at);
        if (state.getBlock() instanceof DetritusBlock) {
            level.setBlock(at, state.setValue(DetritusBlock.LAYERS, state.getValue(DetritusBlock.LAYERS) + 1), 3);
        } else {
            level.setBlock(at, SerilisBlocks.DETRITUS.get().defaultBlockState().setValue(DetritusBlock.WATERLOGGED, true), 3);
        }
        eaten.remove(at.asLong());
        // a new sink for the water's oxygen: its cell counts its blocks again
        net.github.claraworlddom.serilis.common.world.WaterChemistry.changed(level, at);
    }

    /** Room for a layer under water: a water source, or a waterlogged pile that isn't full (loaded chunks only). */
    private boolean open(BlockPos at) {
        if (level.isOutsideBuildHeight(at) || chunk(at.getX(), at.getZ()) == null) return false;
        BlockState state = level.getBlockState(at);
        if (state.getBlock() instanceof DetritusBlock) return state.getValue(DetritusBlock.WATERLOGGED) && state.getValue(DetritusBlock.LAYERS) < 8;
        return state.is(Blocks.WATER) && state.getFluidState().isSource();
    }

    /** Moves an open cell down to where a layer would rest (on a sturdy floor or a full pile); false if none near. */
    private boolean land(BlockPos.MutableBlockPos at) {
        for (int k = 0; k < 64; k++) {
            if (level.getBlockState(at).getBlock() instanceof DetritusBlock) return true; // tops up this pile
            BlockPos below = at.below();
            if (level.isOutsideBuildHeight(below)) return false;
            BlockState under = level.getBlockState(below);
            if (under.getBlock() instanceof DetritusBlock) {
                if (under.getValue(DetritusBlock.LAYERS) < 8) at.move(0, -1, 0);
                return true;
            }
            if (under.isFaceSturdy(level, below, net.minecraft.core.Direction.UP)) return true;
            if (!open(below)) return false;
            at.move(0, -1, 0);
        }
        return false;
    }

    /** The top of what lies in a landing cell, in layers (8 per block). */
    private int height(BlockPos at) {
        BlockState state = level.getBlockState(at);
        return at.getY() * 8 + (state.getBlock() instanceof DetritusBlock ? state.getValue(DetritusBlock.LAYERS) : 0);
    }

    // ---------------------------------------------------------------- light, air, the shore, chemicals (3 December 2026)

    /** Daylight here: the block's sky light (water dims it a level a block), nothing at 2 or less, full from 12. */
    @Override
    public float light(double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        if (chunk(bx, bz) == null || level.isOutsideBuildHeight(by)) return 0;
        return (float) net.github.claraworlddom.serilis.common.world.WaterSolver.lightFactor(
                level.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos.set(bx, by, bz)));
    }

    /** Soil microbes under a body on land: dirt, mud, clay or moss under it, open air above (not in water). */
    @Override
    public float soil(double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        LevelChunk chunk = chunk(bx, bz);
        if (chunk == null || level.isOutsideBuildHeight(by - 1)) return 0;
        if (chunk.getFluidState(pos.set(bx, by, bz)).is(FluidTags.WATER)) return 0;
        BlockState under = chunk.getBlockState(pos.set(bx, by - 1, bz));
        if (under.is(BlockTags.DIRT) || under.is(Blocks.MUD) || under.is(Blocks.CLAY)) return 1;
        BlockState here = chunk.getBlockState(pos.set(bx, by, bz));
        return here.getBlock() instanceof OrganismBlock o && o.organism() == Organism.MOSS ? 0.6f : 0;
    }

    /** Full sun: open sky (sky light 14+), day, no rain. */
    @Override
    public float sun(double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        if (chunk(bx, bz) == null || level.isOutsideBuildHeight(by) || level.getSkyDarken() >= 4) return 0;
        pos.set(bx, by, bz);
        if (level.isRainingAt(pos)) return 0;
        return Math.clamp((level.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos) - 11) / 4f, 0f, 1f);
    }

    /**
     * The air's drying power: about doubling every 11 degrees C (vapour pressure) from 15, faster in wind; rain re-wets
     * (-1).
     */
    @Override
    public float drying(double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        if (chunk(bx, bz) == null || level.isOutsideBuildHeight(by)) return 1;
        if (level.isRainingAt(pos.set(bx, by + 1, bz))) return -1;
        float t = temperature(x, y, z);
        return (float) Math.exp(0.063 * (t - 15)) * (1 + feltWind(bx, by, bz) / 5);
    }

    /** The wind an organism ashore feels (m/s): the free wind, sheltered by the blocks around (see wind/WindShelter). */
    private float feltWind(int bx, int by, int bz) {
        var free = net.github.claraworlddom.serilis.common.world.wind.WindExposure.freeWind(level, bx, bz);
        if (free == null) return wind(bx, bz);
        return (float) (free.speed() * net.github.claraworlddom.serilis.common.world.wind.WindExposure.exposure(level, bx, by, bz, free.x(), free.z()));
    }

    /** Wave action: storms 1, rain 0.6, else 0.25; more in wind. */
    @Override
    public float waves(double x, double z) {
        float base = level.isThundering() ? 1 : level.isRaining() ? 0.6f : 0.25f;
        return Math.clamp(base * (0.5f + wind((int) Math.floor(x), (int) Math.floor(z)) / 10), 0f, 1f);
    }

    /** Wind speed (m/s) per 16-block column, from the climate (5 elsewhere); forgotten past a bound. */
    private final Long2FloatOpenHashMap windSpeed = new Long2FloatOpenHashMap();

    private float wind(int bx, int bz) {
        long key = (long) (bx >> 4) << 32 | (bz >> 4) & 0xFFFFFFFFL;
        if (windSpeed.containsKey(key)) return windSpeed.get(key);
        if (windSpeed.size() > 4096) windSpeed.clear();
        float w = 5;
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator g) {
            w = (float) g.terrainSections(level.getChunkSource().randomState()).climate().wind(bx, bz).speed();
        }
        windSpeed.put(key, w);
        return w;
    }

    /**
     * Reduced chemicals within two blocks: massive sulfide and sulfur (vents), sinter and travertine (hot springs),
     * ochre mats (iron seeps), polymetallic nodules; per 4-block cell, counted again every 6000 ticks.
     */
    @Override
    public float chemicals(double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        long key = net.github.claraworlddom.serilis.common.world.WaterSolver.cellOf(bx, by, bz);
        long now = level.getGameTime();
        if (chemicalAt.containsKey(key) && now - chemicalTime.get(key) < 6000) return chemicalAt.get(key);
        if (chemicalAt.size() > 16384) {
            chemicalAt.clear();
            chemicalTime.clear();
        }
        int found = 0;
        for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) {
            LevelChunk c = chunk(bx + dx, bz + dz);
            if (c == null || level.isOutsideBuildHeight(by + dy)) continue;
            BlockState state = c.getBlockState(pos.set(bx + dx, by + dy, bz + dz));
            if (seep(state)) found++;
        }
        float v = Math.min(1, found / 8f);
        chemicalAt.put(key, v);
        chemicalTime.put(key, now);
        return v;
    }

    private final Long2FloatOpenHashMap chemicalAt = new Long2FloatOpenHashMap();
    private final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap chemicalTime = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();

    private static boolean seep(BlockState state) {
        for (Deposit d : SEEPS) if (state.is(SerilisBlocks.DEPOSITS.get(d).get())) return true;
        return false;
    }

    private static final Deposit[] SEEPS = {Deposit.SULFIDE, Deposit.SULFUR, Deposit.SINTER, Deposit.TRAVERTINE, Deposit.OCHRE_MAT, Deposit.POLYMETALLIC_NODULE};

    @Override
    public void photosynthesise(double x, double y, double z, float grams) {
        if (!(grams > 0) || !chemistry()) return;
        BlockPos at = BlockPos.containing(x, y, z);
        if (chunk(at.getX(), at.getZ()) == null) return;
        net.github.claraworlddom.serilis.common.world.WaterChemistry.produce(level, at, grams);
    }

    /** Whether a block is a microbial mat organisms graze (and clusters nucleate on). */
    static boolean isMat(BlockState state) {
        return mat(state);
    }

    /** For tests: what organisms count as food. */
    static boolean isFood(BlockState state) {
        return store(state) > 0;
    }

    static Organism organismOf(BlockState state) {
        return state.getBlock() instanceof OrganismBlock o ? o.organism() : null;
    }
}
