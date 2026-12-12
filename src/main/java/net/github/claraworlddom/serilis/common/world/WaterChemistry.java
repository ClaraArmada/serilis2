package net.github.claraworlddom.serilis.common.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.blocks.DetritusBlock;
import net.github.claraworlddom.serilis.common.blocks.FloatingOrganismBlock;
import net.github.claraworlddom.serilis.common.blocks.OrganismBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.organisms.Currents;
import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The water chemistry of a dimension (server side): a {@link WaterSolver} over the world's water, saved with the level.
 * This class tells the solver what each 4-block cell holds (its census: water, open surface, light, producers,
 * consumers, floor, temperature, salinity, wind), and offers the static API blocks use. Organisms use it through
 * {@code Habitat} ({@code WorldHabitat}).
 * <p>
 * Producers, at full light (net g of oxygen a day per block; real kelp beds and seagrass meadows make roughly 5-15 g
 * per square metre a day): kelp 12, sea lettuce 10, seagrass 8, red seaweed 6 (shade-tolerant), moss 3, a waterlogged
 * microbial crust 2; floating mats (sargassum 6, blooms 8, red tides 6) into the water under them; a living stromatolite
 * 5 and an algal mat 4 under water. Polymetallic nodules release 0.1 g a day even in the dark: "dark oxygen", reported
 * by Sweetman et al. (2024, Nature Geoscience 17, 737) from abyssal nodule fields and still contested, so kept small.
 * Consumers: rotting detritus (1.5 g a day per pile, more for deeper piles, three times as much when mouldy: sediment
 * oxygen demand), sponges 1, iron-oxidising ochre mats 1.
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class WaterChemistry extends SavedData implements WaterSolver.World {
    /**
     * Save format: 2 (3 December 2026: each cell also carries DIC, alkalinity and loose carbonate); 1, the first (loaded
     * with the carbon set to background water's at the cells' first census).
     */
    public static final int FORMAT = 3;
    public static final SavedDataType<WaterChemistry> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "water_chemistry"),
            WaterChemistry::new, CompoundTag.CODEC.xmap(WaterChemistry::load, WaterChemistry::save));
    /** Deep water's temperature and the depth scale it is reached over (as in {@link HeatField}). */
    static final double DEEP_WATER = HeatField.DEEP_WATER, THERMOCLINE = HeatField.THERMOCLINE;
    /** Wind where the world has no climate model (m/s). */
    static final double DEFAULT_WIND = 5;
    private static final Map<ServerLevel, WaterChemistry> FIELDS = new WeakHashMap<>();

    private final WaterSolver solver;
    private ServerLevel level;
    private Currents currents;
    /** The world's period (its air's CO2 and its sea's alkalinity) and the metres a block of depth stands for. */
    private net.github.claraworlddom.serilis.common.world.tectonic.Period period = net.github.claraworlddom.serilis.common.world.tectonic.Period.CENOZOIC;
    private double metresPerBlock = 1;
    /** Per column of cells: {surface air temperature °C, salinity ‰, wind m/s}. */
    private final Long2ObjectOpenHashMap<float[]> columns = new Long2ObjectOpenHashMap<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(), other = new BlockPos.MutableBlockPos();
    private final BlockState[] states = new BlockState[6];

    public WaterChemistry() {
        solver = new WaterSolver(this, SerilisConfig.waterChemistryMaxCells());
    }

    public static WaterChemistry of(ServerLevel level) {
        WaterChemistry field = FIELDS.get(level);
        if (field == null) {
            field = level.getDataStorage().computeIfAbsent(TYPE);
            field.level = level;
            field.currents = new Currents(level.getSeed(), level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator
                    ? net.github.claraworlddom.serilis.common.organisms.OceanCirculation.climate(
                            generator.terrainSections(level.getChunkSource().randomState()).climate()) : null);
            field.period = level.getChunkSource().getGenerator() instanceof SLChunkGenerator g ? g.period() : net.github.claraworlddom.serilis.common.world.tectonic.Period.CENOZOIC;
            field.metresPerBlock = 1 / net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.of(level).settings().blocksPerMetre();
            FIELDS.put(level, field);
        }
        return field;
    }

    public Currents currents() { return currents; }

    public WaterSolver solver() {
        return solver;
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !SerilisConfig.waterChemistry()) return;
        WaterChemistry field = of(level);
        if (field.solver.size() == 0 && field.solver.requestedCount() == 0) return;
        field.solver.setSpeed(SerilisConfig.waterChemistrySpeed());
        field.solver.tick(level.getGameTime());
        field.setDirty();
    }

    // ---------------------------------------------------------------- saving

    private static WaterChemistry load(CompoundTag tag) {
        WaterChemistry field = new WaterChemistry();
        int format = tag.getIntOr("format", 0);
        if (format < 1 || format > FORMAT) return field; // unknown: start afresh (a lost field only means a settling period)
        long[] keys = tag.getLongArray("cells").orElse(new long[0]);
        int[] bits = tag.getIntArray("values").orElse(new int[0]);
        float[] values = new float[bits.length];
        for (int k = 0; k < bits.length; k++) values[k] = Float.intBitsToFloat(bits[k]);
        field.solver.load(keys, values, format == 1 ? 4 : format == 2 ? 7 : WaterSolver.SAVED);
        return field;
    }

    private static CompoundTag save(WaterChemistry field) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("format", FORMAT);
        tag.put("cells", new LongArrayTag(field.solver.savedKeys()));
        float[] values = field.solver.savedValues();
        int[] bits = new int[values.length];
        for (int k = 0; k < values.length; k++) bits[k] = Float.floatToIntBits(values[k]);
        tag.put("values", new IntArrayTag(bits));
        return tag;
    }

    /** For tests: the field written and read back as it would be saved. */
    public static WaterChemistry roundTrip(WaterChemistry field) {
        return load(save(field));
    }

    // ---------------------------------------------------------------- the static API for blocks (server thread)

    private static long cell(BlockPos pos) {
        return WaterSolver.cellOf(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Oxygen at a position, as a share of saturation (background water and anything not water: 1). */
    public static float oxygen(ServerLevel level, BlockPos pos) {
        return (float) of(level).solver.oxygen(cell(pos));
    }

    /** Adds oxygen (g) to the water at a position (from a producer the census doesn't count, a bubble bursting...). */
    public static void produce(ServerLevel level, BlockPos pos, float o2) {
        if (SerilisConfig.waterChemistry()) of(level).solver.addO2(cell(pos), o2);
    }

    /**
     * The net oxygen production of the producers in the cell holding a position (g a tick: census producers at their
     * light, plus what {@link #produce} added lately). Asking materialises the cell if it isn't yet, so a producer that
     * is asked about starts to count.
     */
    public static float production(ServerLevel level, BlockPos pos) {
        WaterSolver solver = of(level).solver;
        long c = cell(pos);
        if (!solver.has(c)) solver.request(c);
        return (float) solver.production(c);
    }

    /**
     * One block's own net oxygen production (g a tick) if it is a producer in water: a submerged plant or alga, a
     * living stromatolite, algal mat or nodule with water over it, a floating mat on water. 0 for anything else. Asking
     * makes sure the cell its oxygen goes into is part of the field.
     */
    public static float blockProduction(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        double perDay = 0;
        if (state.getFluidState().is(FluidTags.WATER)) {
            perDay = waterBlockRate(state, level.getBrightness(LightLayer.SKY, pos));
        } else if (level.getFluidState(pos.above()).is(FluidTags.WATER)) {
            perDay = bedRate(state, level.getBrightness(LightLayer.SKY, pos.above()));
            if (perDay > 0 && SerilisConfig.waterChemistry()) of(level).solver.request(cell(pos.above()));
            return (float) (Math.max(0, perDay) * SerilisConfig.waterChemistrySpeed() / WaterSolver.DAY);
        } else if (state.getBlock() instanceof FloatingOrganismBlock f && level.getFluidState(pos.below()).is(FluidTags.WATER)) {
            perDay = floatingRate(f.organism(), level.getBrightness(LightLayer.SKY, pos));
            if (SerilisConfig.waterChemistry()) of(level).solver.request(cell(pos.below()));
            return (float) (perDay * SerilisConfig.waterChemistrySpeed() / WaterSolver.DAY);
        }
        if (perDay > 0 && SerilisConfig.waterChemistry()) of(level).solver.request(cell(pos));
        return (float) (Math.max(0, perDay) * SerilisConfig.waterChemistrySpeed() / WaterSolver.DAY);
    }

    /** Releases dissolved organic matter (energy units) into the water at a position. */
    public static void release(ServerLevel level, BlockPos pos, float dom) {
        if (SerilisConfig.waterChemistry()) of(level).solver.addDom(cell(pos), dom);
    }

    /** A block in the water changed (a corpse settled, a producer placed): its cell is counted again and woken. */
    public static void changed(ServerLevel level, BlockPos pos) {
        if (!SerilisConfig.waterChemistry()) return;
        WaterSolver solver = of(level).solver;
        long c = cell(pos);
        if (solver.has(c)) solver.touch(c, true);
        else solver.request(c);
    }

    /** Makes sure the cell holding a position is part of the field (asked for if it isn't; nothing else). */
    public static void touch(ServerLevel level, BlockPos pos) {
        if (!SerilisConfig.waterChemistry()) return;
        WaterSolver solver = of(level).solver;
        long c = cell(pos);
        if (!solver.has(c)) solver.request(c);
    }

    // ---------------------------------------------------------------- debugging

    /** What the probe shows for the water at a position (empty if it isn't water). */
    public static java.util.List<String> report(ServerLevel level, BlockPos pos) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (!level.getFluidState(pos).is(FluidTags.WATER)) return out;
        WaterChemistry field = of(level);
        WaterSolver solver = field.solver;
        long c = cell(pos);
        String where = String.format(java.util.Locale.ROOT, "Water chemistry, cell %d, %d, %d (blocks %d..%d, %d..%d, %d..%d)",
                WaterSolver.cx(c), WaterSolver.cy(c), WaterSolver.cz(c), WaterSolver.cx(c) * 4, WaterSolver.cx(c) * 4 + 3,
                WaterSolver.cy(c) * 4, WaterSolver.cy(c) * 4 + 3, WaterSolver.cz(c) * 4, WaterSolver.cz(c) * 4 + 3);
        if (!SerilisConfig.waterChemistry()) {
            out.add(where + ": off (waterChemistry in the server config)");
            return out;
        }
        if (!solver.has(c)) {
            LevelChunk chunk = level.getChunkAt(pos);
            double depth = Math.max(0, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX() & 15, pos.getZ() & 15) - 1 - pos.getY());
            out.add(String.format(java.util.Locale.ROOT, "%s: background water (not in the field; materialising it now). "
                    + "Oxygen 100%% of saturation; suspended food %.4f, DOM %.4f per block at %.0f deep", where, WaterSolver.profileFood(depth), WaterSolver.profileDom(depth), depth));
            double[] st = new double[Carbonate.STATE];
            if (carbonate(level, pos, st)) out.add(String.format(java.util.Locale.ROOT, "Carbonate (background, %s): pH %.2f, calcite saturation %.2f, aragonite %.2f, pCO2 %.0f µatm%s",
                    field.period.serializedName(), st[0], st[1], st[2], st[3], st[1] < 1 ? " (corrosive to calcite shells)" : st[2] < 1 ? " (corrosive to aragonite shells)" : ""));
            solver.request(c);
            return out;
        }
        double[] nutrients = solver.nutrients(c);
        out.add(String.format(java.util.Locale.ROOT, "Dissolved nitrate %.3f, phosphate %.3f, iron %.5f (model units)",
                nutrients[0], nutrients[1], nutrients[2]));
        double[] d = solver.describe(c), b = solver.budget(c);
        double o2 = solver.oxygenMgL(c), sat = d[9];
        out.add(String.format(java.util.Locale.ROOT, "%s, %s: oxygen %.1f%% of saturation (%.2f mg/L of %.2f at %.1f °C); suspended food %.4f, DOM %.4f (labile %.4f) per block; floor sediment %.2f",
                where, solver.awake(c) ? "awake" : "asleep", 100 * o2 / sat, o2, sat, d[8], solver.food(c, 0), solver.dom(c, 0), solver.labile(c, 0), solver.sediment(c)));
        double day = WaterSolver.DAY;
        out.add(String.format(java.util.Locale.ROOT, "Net oxygen %+.3f mg/L a day: producers and plankton %+.3f, respiration and decay %+.3f, the air %+.3f, transport %+.3f",
                b[0] * day, b[1] * day, -b[2] * day, b[3] * day, b[4] * day));
        out.add(String.format(java.util.Locale.ROOT, "%.0f water blocks, %.1f open surface, %.0f on a floor, %.1f deep; light %.2f; producers %.2f g O2 a day (%.0f plants), consumers %.2f g a day; gas transfer %.2f m a day",
                d[0], d[1], d[6], d[7], d[2], d[3], d[5], d[4], d[10]));
        out.addAll(carbonateReport(solver, c));
        return out;
    }

    /** The probe's carbonate lines for a materialised cell. */
    private static java.util.List<String> carbonateReport(WaterSolver solver, long c) {
        java.util.List<String> out = new java.util.ArrayList<>();
        double[] st = new double[Carbonate.STATE];
        if (!solver.carbonate(c, st)) return out;
        double[] cb = solver.carbonBudget(c), src = solver.carbonSources(c);
        double day = WaterSolver.DAY;
        out.add(String.format(java.util.Locale.ROOT, "Carbonate: pH %.2f, calcite saturation %.2f, aragonite %.2f%s; DIC %.0f, alkalinity %.0f µmol/kg, pCO2 %.0f µatm; loose carbonate on the floor %.2f mol",
                st[0], st[1], st[2], st[1] < 1 ? " (corrosive to calcite shells)" : st[2] < 1 ? " (corrosive to aragonite shells)" : "",
                solver.dic(c), solver.alkalinity(c), st[3], solver.looseCarbonate(c)));
        out.add(String.format(java.util.Locale.ROOT, "DIC %+.1f µmol/kg a day: the air %+.1f, life %+.1f, carbonate %+.1f, vents %+.1f; %.0f m down, %.0f carbonate floor blocks, %.2f lit calcifiers, vents %.0f µmol/kg CO2 a day",
                (cb[0] + cb[1] + cb[2] + cb[3]) * day, cb[0] * day, cb[1] * day, cb[2] * day, cb[3] * day, src[4], src[2], src[3], src[0]));
        return out;
    }

    /** The {@code /serilis water} report. */
    public static String stats(ServerLevel level) {
        WaterSolver s = of(level).solver;
        double[] cost = s.cost(), totals = s.totals(), counters = s.counters();
        double meanO2 = totals[4] > 0 ? totals[0] / totals[4] : 0;
        return String.format(java.util.Locale.ROOT,
                "Water chemistry%s: %d cells (%d awake, %d asleep; cap %d), %d waiting to be materialised; %.0f blocks of water. "
                        + "Last tick: %d updated, %d counted; cost %.3f ms/tick mean, %.3f worst (last 100 ticks). "
                        + "Totals: oxygen %.1f kg (mean %.2f mg/L), suspended food %.1f, DOM %.1f, floor sediment %.1f (energy units). "
                        + "Since start: %.0f cells materialised, %.0f requests dropped (no water or unloaded), %.0f refused at the cap; "
                        + "oxygen %.1f kg carried out to and %.1f kg mixed in from background water; %.0f chances for plants to spread. "
                        + "Carbonate: mean DIC %.0f, alkalinity %.0f µmol/kg, loose carbonate %.1f mol (%s: air %.0f µatm CO2).",
                SerilisConfig.waterChemistry() ? "" : " (off)", s.size(), s.awakeCount(), s.size() - s.awakeCount(), s.cap(), s.requestedCount(), totals[4],
                s.updatedLastTick(), s.censusLastTick(), cost[0], cost[1], totals[0] / 1000, meanO2, totals[1], totals[2], totals[3],
                counters[0], counters[1], counters[2], counters[3] / 1000, counters[4] / 1000, counters[5],
                totals[4] > 0 ? totals[5] / totals[4] : 0, totals[4] > 0 ? totals[6] / totals[4] : 0, totals[7], of(level).period.serializedName(), of(level).period.co2());
    }

    // ---------------------------------------------------------------- temperature

    /**
     * Water temperature (°C) under {@code depth} blocks of water with this surface air temperature: the surface water
     * (not below freezing) falling off towards 4 °C with depth. A simple stand-in kept for callers without a world; the
     * census reads the real water temperature ({@code WorldTemperature}: seasons, lag, thermocline, vents).
     */
    public static double waterTemperature(double surfaceAirC, double depth) {
        double warm = Math.max(0, surfaceAirC);
        return DEEP_WATER + (warm - DEEP_WATER) * Math.exp(-Math.max(0, depth) / THERMOCLINE);
    }

    /** {surface air temperature, salinity, wind} for a column of cells (cached). */
    private float[] column(int x, int z, int surfaceY) {
        long k = (long) (x >> 2) << 32 | ((z >> 2) & 0xFFFFFFFFL);
        float[] c = columns.get(k);
        if (c != null) return c;
        if (columns.size() > 32768) columns.clear();
        double t, wind;
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator g) {
            TerrainSections sections = g.terrainSections(level.getChunkSource().randomState());
            t = sections.climate().temperature(sections.terrain().shape().canonicalX(x), z, surfaceY);
            wind = sections.climate().wind(x, z).speed();
        } else {
            t = level.getBiome(other.set(x, surfaceY, z)).value().getBaseTemperature() * 25 - 3;
            wind = DEFAULT_WIND;
        }
        boolean salt = BiotaActivity.salty(level, other.set(x, Math.min(surfaceY - 1, level.getSeaLevel()), z));
        c = new float[]{(float) t, salt ? 35 : 0, (float) wind};
        columns.put(k, c);
        return c;
    }

    // ---------------------------------------------------------------- the world as the solver sees it

    private LevelChunk chunk(int x, int z) {
        return level.getChunkSource().getChunkNow(x >> 4, z >> 4);
    }

    @Override
    public boolean loaded(long cell) {
        return level != null && chunk(WaterSolver.cx(cell) << 2, WaterSolver.cz(cell) << 2) != null;
    }

    /** Whether a block is water ({@code near}: a chunk that likely holds it). */
    private boolean water(LevelChunk near, int x, int y, int z) {
        LevelChunk chunk = (x >> 4) == near.getPos().x() && (z >> 4) == near.getPos().z() ? near : chunk(x, z);
        return chunk != null && !level.isOutsideBuildHeight(y) && chunk.getFluidState(other.set(x, y, z)).is(FluidTags.WATER);
    }

    @Override
    public boolean census(long cell, WaterSolver.Census c) {
        if (level == null) return false;
        int x0 = WaterSolver.cx(cell) << 2, y0 = WaterSolver.cy(cell) << 2, z0 = WaterSolver.cz(cell) << 2;
        LevelChunk chunk = chunk(x0, z0);
        if (chunk == null) return false;
        double lightSum = 0;
        int lava = 0;
        for (int dx = 0; dx < 4; dx++) {
            for (int dz = 0; dz < 4; dz++) {
                int x = x0 + dx, z = z0 + dz;
                // the column, from the block under the cell to the one over it, read once
                for (int k = 0; k < 6; k++) {
                    int y = y0 - 1 + k;
                    states[k] = level.isOutsideBuildHeight(y) ? null : chunk.getBlockState(pos.set(x, y, z));
                }
                // top down, so sky light is looked up once per run of water and dimmed a level a block below it
                int sky = -1;
                for (int dy = 3; dy >= 0; dy--) {
                    int y = y0 + dy;
                    BlockState state = states[dy + 1];
                    if (state == null) continue;
                    pos.set(x, y, z);
                    if (!state.getFluidState().is(FluidTags.WATER)) {
                        sky = -1;
                        continue;
                    }
                    c.volume++;
                    if (!state.getFluidState().isSource()) c.flowing++;
                    sky = sky < 0 ? level.getBrightness(LightLayer.SKY, pos) : Math.max(0, sky - 1);
                    lightSum += WaterSolver.lightFactor(sky);
                    // the block itself: a submerged producer or consumer (a lit living stromatolite also precipitates carbonate)
                    double own = waterBlockRate(state, sky);
                    if (own > 0 && state.getBlock() instanceof net.github.claraworlddom.serilis.common.blocks.StromatoliteBlock) c.calcifiers += WaterSolver.lightFactor(sky);
                    if (own > 0) {
                        c.produce += own;
                        if (state.getBlock() instanceof OrganismBlock) c.plants++;
                    } else c.demand -= own;
                    // above: more water, the open surface, a floating mat, or a lid (ice, rock)
                    BlockState above = states[dy + 2];
                    pos.set(x, y + 1, z);
                    if (above != null && above.getFluidState().is(FluidTags.WATER)) {
                        if (dy == 3) c.faces[WaterSolver.UP]++;
                    } else if (above != null && above.getBlock() instanceof FloatingOrganismBlock f) {
                        c.surface += 0.2;
                        c.produce += floatingRate(f.organism(), level.getBrightness(LightLayer.SKY, pos));
                        c.plants++;
                    } else if (above == null || above.isAir() || !above.isFaceSturdy(level, pos, Direction.DOWN)) {
                        c.surface += 1;
                    }
                    if (above != null && hot(above)) lava++;
                    // below: more water, or the floor (where marine snow settles, and stromatolites, mats and nodules live)
                    BlockState below = states[dy];
                    if (below != null && below.getFluidState().is(FluidTags.WATER)) {
                        if (dy == 0) c.faces[WaterSolver.DOWN]++;
                    } else {
                        c.floor++;
                        if (below != null) {
                            double bed = bedRate(below, sky);
                            if (bed > 0) c.produce += bed;
                            else c.demand -= bed;
                            // carbonate chemistry: a carbonate floor (buffers), lit mats precipitating, lava (CO2, acid)
                            if (DetritusBlock.carbonate(below)) c.carbonateFloor++;
                            c.calcifiers += calcifier(below, sky);
                            if (hot(below)) lava++;
                        }
                    }
                    // sideways faces at the cell's edges
                    if (dx == 0 && water(chunk, x - 1, y, z)) c.faces[WaterSolver.WEST]++;
                    if (dx == 3 && water(chunk, x + 1, y, z)) c.faces[WaterSolver.EAST]++;
                    if (dz == 0 && water(chunk, x, y, z - 1)) c.faces[WaterSolver.NORTH]++;
                    if (dz == 3 && water(chunk, x, y, z + 1)) c.faces[WaterSolver.SOUTH]++;
                }
            }
        }
        if (c.volume == 0) return true;
        c.light = lightSum / c.volume;
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, (x0 + 2) & 15, (z0 + 2) & 15);
        c.depth = Math.max(0, top - 1 - (y0 + 1.5));
        float[] col = column(x0 + 2, z0 + 2, top);
        c.temperature = net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.of(level).water(x0 + 2, y0 + 1, z0 + 2).total();
        c.salinity = col[1];
        c.transfer = WaterSolver.transfer(col[2]);
        // carbonate chemistry: the period's air and sea, vents (hot water) and lava under or over the water
        c.pco2 = period.co2();
        c.alkalinity = c.salinity >= 5 ? period.seaAlkalinity() : Carbonate.FRESH_ALKALINITY;
        c.metres = c.depth * metresPerBlock;
        double source = net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.of(level).hydrothermal(x0 + 2, y0 + 1, z0 + 2);
        double hot = Double.isNaN(source) ? 0 : Math.min(VENT_SPAN, source - VENT_WATER);
        if (hot > 0) {
            c.ventCo2 += VENT_CO2 * hot;
            c.ventAcid += VENT_ACID * VENT_CO2 * hot;
        }
        if (lava > 0) {
            c.ventCo2 += LAVA_CO2 * lava / c.volume;
            c.ventAcid += LAVA_ACID * lava / c.volume;
        }
        return true;
    }

    @Override
    public double metresPerBlock() {
        return metresPerBlock;
    }

    @Override
    public void current(long cell, double depth, long time, float[] out) {
        if (currents == null) {
            out[0] = out[1] = out[2] = 0;
            return;
        }
        int x = (WaterSolver.cx(cell) << 2) + 2, z = (WaterSolver.cz(cell) << 2) + 2;
        currents.at(x, z, depth, time, out);
        LevelChunk loaded = chunk(x, z);
        if (loaded == null) return;
        var at = other.set(x, (WaterSolver.cy(cell) << 2) + 2, z);
        var fluid = loaded.getFluidState(at);
        if (fluid.is(FluidTags.WATER) && !fluid.isSource()) {
            var flow = fluid.getFlow(level, at);
            out[0] += 0.06f * flow.x;
            out[1] += 0.06f * flow.y;
            out[2] += 0.06f * flow.z;
        }
    }

    @Override
    public void fertilise(long cell, int chances) {
        if (level == null) return;
        BlockPos centre = new BlockPos((WaterSolver.cx(cell) << 2) + 2, (WaterSolver.cy(cell) << 2) + 2, (WaterSolver.cz(cell) << 2) + 2);
        for (int k = 0; k < chances; k++) BiotaActivity.fertilise(level, centre, level.getRandom());
    }

    // ---------------------------------------------------------------- producers and consumers (g of oxygen a day per block; negative: used)

    /** A block holding water: a submerged producer (positive) or consumer (negative). */
    static double waterBlockRate(BlockState state, int sky) {
        Block block = state.getBlock();
        if (block instanceof OrganismBlock o) {
            double lf = WaterSolver.lightFactor(sky);
            return switch (o.organism()) {
                case KELP -> 12 * lf;
                case SEA_LETTUCE -> 10 * lf;
                case RED_SEAWEED -> 6 * Math.clamp(sky / 7.0, 0, 1); // phycoerythrin: works in dim blue-green light
                case SEAGRASS -> 8 * lf;
                case MOSS -> 3 * lf;
                case MICROBIAL_CRUST -> 2 * lf;
                case SEA_SPONGE -> -1;
                default -> 0;
            };
        }
        // a shaped living stromatolite stands in the water (waterlogged): its mat makes oxygen where it is open on top
        if (block instanceof net.github.claraworlddom.serilis.common.blocks.StromatoliteBlock) {
            return state.getValue(net.github.claraworlddom.serilis.common.blocks.StromatoliteBlock.UP) ? 0 : 5 * WaterSolver.lightFactor(sky);
        }
        if (block instanceof DetritusBlock) {
            return -1.5 * (0.5 + state.getValue(DetritusBlock.LAYERS) / 8.0) * (state.getValue(DetritusBlock.MOULDY) ? 3 : 1);
        }
        return 0;
    }

    /** A solid block under water (the light is the water's above it). */
    static double bedRate(BlockState state, int sky) {
        var deposits = SerilisBlocks.DEPOSITS;
        if (state.is(deposits.get(Deposit.STROMATOLITE).get()) || state.is(deposits.get(Deposit.THROMBOLITE).get())) return 5 * WaterSolver.lightFactor(sky);
        if (state.is(deposits.get(Deposit.ALGAL_MAT).get())) return 4 * WaterSolver.lightFactor(sky);
        if (state.is(deposits.get(Deposit.POLYMETALLIC_NODULE).get())) return 0.1; // dark oxygen (contested)
        if (state.is(deposits.get(Deposit.OCHRE_MAT).get())) return -1; // iron oxidation uses oxygen
        if (state.getBlock() instanceof DetritusBlock) return waterBlockRate(state, sky);
        return 0;
    }

    // ---------------------------------------------------------------- carbonate chemistry (3 December 2026)

    /**
     * Water heated from below (a vent, a hot spring, a hot block beside it: {@code WorldTemperature.hydrothermal}, not
     * the sun) carries {@code VENT_CO2} µmol/kg of CO2 a day per degree its source is over {@code VENT_WATER} °C (up to
     * {@code VENT_SPAN} degrees: 3 mmol/kg a day; hot springs' and black smokers' fluids carry tens of mmol/kg of CO2 and
     * are acid), with {@code VENT_ACID} of that as acid.
     * Each block of lava or magma under or over the water degasses {@code LAVA_CO2} mmol of CO2 a day and
     * {@code LAVA_ACID} mmol of acid (sulfur dioxide, hydrogen chloride).
     */
    static final double VENT_WATER = 20, VENT_SPAN = 60, VENT_CO2 = 50, VENT_ACID = 0.2, LAVA_CO2 = 30000, LAVA_ACID = 10000;

    /** Lava or magma: degassing CO2 and acid into water touching it. */
    private static boolean hot(BlockState state) {
        return state.getFluidState().is(FluidTags.LAVA) || state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK);
    }

    /** A lit microbial carbonate builder under water: a living stromatolite, half as much for an algal mat (by light). */
    static double calcifier(BlockState state, int sky) {
        var deposits = SerilisBlocks.DEPOSITS;
        if (state.is(deposits.get(Deposit.STROMATOLITE).get()) || state.is(deposits.get(Deposit.THROMBOLITE).get())) return WaterSolver.lightFactor(sky);
        if (state.is(deposits.get(Deposit.ALGAL_MAT).get())) return 0.5 * WaterSolver.lightFactor(sky);
        return 0;
    }

    /**
     * The water's carbonate chemistry at a position into {@code out} ({@link Carbonate#STATE}: pH, Ω of calcite and
     * aragonite, pCO2 in µatm): its cell's, or for background water worked out on the spot from the period, the
     * temperature, salt and depth (and the cell asked for, so the next answer is the field's). False if it isn't water
     * or isn't loaded; with the chemistry off, today's surface sea water.
     */
    public static boolean carbonate(ServerLevel level, BlockPos pos, double[] out) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || level.isOutsideBuildHeight(pos.getY()) || !chunk.getFluidState(pos).is(FluidTags.WATER)) return false;
        WaterChemistry field = of(level);
        long c = cell(pos);
        if (SerilisConfig.waterChemistry() && field.solver.carbonate(c, out)) return true;
        double depth = Math.max(0, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX() & 15, pos.getZ() & 15) - 1 - pos.getY());
        boolean salt = BiotaActivity.salty(level, pos);
        double t = SerilisConfig.waterChemistry() ? net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.of(level).water(pos.getX(), pos.getY(), pos.getZ()).total() : 15;
        double[] k = new double[Carbonate.CONSTANTS], bg = new double[2];
        double m = SerilisConfig.waterChemistry() ? depth * field.metresPerBlock : 0;
        Carbonate.constants(t, salt ? 35 : 0, m, k);
        net.github.claraworlddom.serilis.common.world.tectonic.Period p = SerilisConfig.waterChemistry() ? field.period : net.github.claraworlddom.serilis.common.world.tectonic.Period.CENOZOIC;
        Carbonate.background(k, p.co2(), salt ? p.seaAlkalinity() : Carbonate.FRESH_ALKALINITY, m, bg);
        Carbonate.state(bg[0], bg[1], k, out);
        if (SerilisConfig.waterChemistry()) field.solver.request(c);
        return true;
    }

    /** Calcium carbonate dissolved into the water at a position (mol; negative: taken from it, a shell growing). */
    public static void dissolveCarbonate(ServerLevel level, BlockPos pos, double mol) {
        if (SerilisConfig.waterChemistry()) of(level).solver.addCarbonate(cell(pos), mol);
    }

    /** Shells laid on the floor at a position (mol of calcium carbonate). */
    public static void depositCarbonate(ServerLevel level, BlockPos pos, double mol) {
        if (SerilisConfig.waterChemistry()) of(level).solver.addLooseCarbonate(cell(pos), mol);
    }

    /** Calcium carbonate lying loose on the floor of the cell holding a position (mol). */
    public static double looseCarbonate(ServerLevel level, BlockPos pos) {
        return SerilisConfig.waterChemistry() ? of(level).solver.looseCarbonate(cell(pos)) : 0;
    }

    /** A floating mat, into the water under it. */
    static double floatingRate(Organism organism, int sky) {
        double lf = WaterSolver.lightFactor(sky);
        return switch (organism) {
            case GREEN_BLOOM -> 8 * lf;
            case SARGASSUM, RED_TIDE -> 6 * lf;
            default -> 0;
        };
    }
}
