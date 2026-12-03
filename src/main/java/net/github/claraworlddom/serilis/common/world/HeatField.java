package net.github.claraworlddom.serilis.common.world;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.HeatBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.fluids.MoltenComposition;
import net.github.claraworlddom.serilis.common.fluids.MoltenRockBlock;
import net.github.claraworlddom.serilis.common.world.HeatSolver.Cell;
import net.github.claraworlddom.serilis.common.world.HeatSolver.Kind;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.github.claraworlddom.serilis.common.world.tectonic.ColumnProfile;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The shared heat field of a dimension (server side): a {@link HeatSolver} over the world's blocks. Members are the
 * temperature test's conductors and molten rock; everything else is a reservoir at the temperature the world gives it:
 * <ul>
 *     <li><b>air</b> and <b>water</b>: the temperature model's ({@code WorldTemperature}: the climate with seasons, the
 *     day, weather, altitude, the water's lag and thermocline, hot springs and vents), read when the cell is met;</li>
 *     <li><b>rock</b>: the surface temperature, warming 30 °C a kilometre (block) below it; crystal mush left by world
 *     generation is at its composition's solidus;</li>
 *     <li><b>lava and magma</b>: hot sources (vanilla lava 1150 °C, magma blocks 900 °C, and molten rock that world
 *     generation placed;</li>
 *     <li><b>rock round magma</b> (world-generated melt or crystal mush, below the near surface): heat flowing out from
 *     depth, the magma's temperature at the contact falling off towards the geothermal gradient over a few blocks, so a
 *     chamber or conduit is held hot by its surroundings while melt that reaches the surface cools;</li>
 *     <li>heaters, coolers and insulators of the temperature test.</li>
 * </ul>
 * The world is touched only when what shows a temperature changes: a conductor's colour step, a melt's heat step, or
 * melt freezing into rock. Kept in memory: after a reload, conductors and melt start from their block states' steps.
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class HeatField implements HeatSolver.Surroundings, HeatSolver.Listener {
    public static final float HOT = 100, COLD = -100, AMBIENT = 15;
    /** Hot sources: vanilla lava, magma blocks (°C). */
    static final float LAVA = 1150, MAGMA_BLOCK = 900;
    /** Lapse rate in air, geothermal gradient in rock (°C per block), deep water's temperature, its depth scale. */
    static final double LAPSE = 0.0065, GEOTHERMAL = 0.03, DEEP_WATER = 4, THERMOCLINE = 50;
    /** Rock this far below the floor is looked at for magma nearby; how far out the magma's heat is felt (blocks). */
    static final int MAGMA_DEPTH = 6, HALO_REACH = 3;
    /** The falloff of the magma's heat into the rock round it (blocks). */
    static final double HALO = 2.5;
    private static final Map<ServerLevel, HeatField> FIELDS = new WeakHashMap<>();

    private final ServerLevel level;
    private final HeatSolver solver;
    /** Shown steps (conductor colour, melt heat), and temperatures waiting for members about to be placed. */
    private final Long2ByteOpenHashMap step = new Long2ByteOpenHashMap();
    private final Long2FloatOpenHashMap pending = new Long2FloatOpenHashMap();
    /** World-generation columns (for magma plumbing and crystal mush), most recent kept. */
    private final Long2ObjectLinkedOpenHashMap<ColumnProfile> columns = new Long2ObjectLinkedOpenHashMap<>();
    private int changed;

    private HeatField(ServerLevel level) {
        this.level = level;
        this.solver = new HeatSolver(this, this);
    }

    public static HeatField of(ServerLevel level) {
        return FIELDS.computeIfAbsent(level, HeatField::new);
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        HeatField field = FIELDS.get(level);
        if (field != null) field.tick(level);
    }

    public HeatSolver solver() {
        return solver;
    }

    // ---------------------------------------------------------------- hooks

    /** A heat block or melt placed (or met again): described afresh and woken. */
    public void placed(BlockPos pos, BlockState state) {
        long key = HeatSolver.key(pos.getX(), pos.getY(), pos.getZ());
        if (solver.kindAt(key).member && memberKind(state) == solver.kindAt(key)) {
            solver.wake(key);
            return;
        }
        solver.removed(key);
        solver.kindAt(key);
    }

    /** Melt met by a random tick (melt from before the shared field, or after a reload): joins the field. */
    public void meet(BlockPos pos) {
        long key = HeatSolver.key(pos.getX(), pos.getY(), pos.getZ());
        if (!solver.kindAt(key).member) solver.invalidate(key);
        else solver.wake(key);
    }

    /** New melt about to flow in at {@code pos}, carrying its feeder's temperature. */
    public void pendingTemperature(BlockPos pos, double temperature) {
        if (pending.size() > 10_000) pending.clear();
        pending.put(HeatSolver.key(pos.getX(), pos.getY(), pos.getZ()), (float) temperature);
    }

    /** A member gone. */
    public void removed(BlockPos pos) {
        long key = HeatSolver.key(pos.getX(), pos.getY(), pos.getZ());
        solver.removed(key);
        step.remove(key);
    }

    /** Something changed beside a member: its neighbours are looked at again. */
    public void neighbourChanged(BlockPos pos) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) solver.invalidate(key(pos.relative(d)));
        solver.wake(HeatSolver.key(pos.getX(), pos.getY(), pos.getZ()));
    }

    /** Wakes the field around a position. */
    public void wake(BlockPos pos) {
        solver.wake(HeatSolver.key(pos.getX(), pos.getY(), pos.getZ()));
    }

    /** The temperature at a block (a member's own, else what surrounds it; NaN for insulators or unloaded). */
    public double temperatureAt(BlockPos pos) {
        return solver.temperature(HeatSolver.key(pos.getX(), pos.getY(), pos.getZ()));
    }

    /** A conductor's temperature (the environment's elsewhere). */
    public float temperature(ServerLevel level, BlockPos pos) {
        double t = solver.temperature(HeatSolver.key(pos.getX(), pos.getY(), pos.getZ()));
        return Double.isNaN(t) ? AMBIENT : (float) t;
    }

    public int active() {
        return solver.active();
    }

    public int updated() {
        return solver.updated();
    }

    public int changed() {
        return changed;
    }

    public long spentNanos() {
        return solver.spentNanos();
    }

    public void tick(ServerLevel level) {
        changed = 0;
        solver.tick();
        if (level.getGameTime() % 1200 == 0) solver.trim();
    }

    // ---------------------------------------------------------------- the world as the solver sees it

    private static Kind memberKind(BlockState state) {
        if (state.getBlock() instanceof HeatBlock h && h.role() == HeatBlock.Role.CONDUCTOR) return Kind.CONDUCTOR;
        if (state.getBlock() instanceof MoltenRockBlock) return Kind.MELT;
        return null;
    }

    @Override
    public Cell describe(long key) {
        BlockPos pos = pos(key);
        if (level.isOutsideBuildHeight(pos)) return Cell.of(Kind.INSULATOR, 0);
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        BlockState state = chunk.getBlockState(pos);
        if (state.getBlock() instanceof HeatBlock h) {
            return switch (h.role()) {
                case HEATER -> Cell.of(Kind.HEATER, HOT);
                case COOLER -> Cell.of(Kind.COOLER, COLD);
                case INSULATOR -> Cell.of(Kind.INSULATOR, 0);
                case CONDUCTOR -> {
                    float t = pending.containsKey(key) ? pending.remove(key) : HeatBlock.temperatureOf(state.getValue(HeatBlock.STEP));
                    step.put(key, (byte) (int) state.getValue(HeatBlock.STEP));
                    yield Cell.of(Kind.CONDUCTOR, t);
                }
            };
        }
        if (state.getBlock() instanceof MoltenRockBlock) {
            MagmaComposition c = state.getValue(MoltenRockBlock.COMPOSITION).magma();
            int heat = state.getValue(MoltenRockBlock.HEAT);
            step.put(key, (byte) heat);
            // (melt from before the shared field starts at its heat step's temperature)
            float t = pending.containsKey(key) ? pending.remove(key) : c.temperature(heat);
            return new Cell(Kind.MELT, t, c.ordinal());
        }
        FluidState fluid = state.getFluidState();
        if (fluid.is(FluidTags.LAVA)) return Cell.of(Kind.LAVA, LAVA);
        if (state.is(Blocks.MAGMA_BLOCK)) return Cell.of(Kind.MAGMA, MAGMA_BLOCK);
        for (var e : SerilisBlocks.CRYSTAL_MUSH.entrySet()) {
            if (state.is(e.getValue().get())) return Cell.of(Kind.MAGMA, e.getKey().solidus); // crystal mush: at its solidus
        }
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15), floor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
        var environment = net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.of(level);
        if (fluid.is(FluidTags.WATER)) return Cell.of(Kind.WATER, (float) environment.water(x, y, z).total());
        if (state.isAir() || !state.isSolidRender()) return Cell.of(Kind.AIR, (float) environment.air(x, y, z).total());
        double surface = surfaceTemperature(x, z, floor);
        // rock: the geothermal gradient below the floor, and the heat flowing out of magma nearby
        double depth = floor - 1 - y, geothermal = surface + GEOTHERMAL * Math.max(0, depth);
        if (depth > MAGMA_DEPTH) {
            double[] magma = nearestMagma(x, y, z);
            if (magma != null) {
                double t = geothermal + (magma[1] - geothermal) * Math.exp(-(magma[0] - 1) / HALO);
                return Cell.of(Kind.ROCK, (float) Math.max(geothermal, t));
            }
        }
        return Cell.of(Kind.ROCK, (float) geothermal);
    }

    /**
     * The nearest magma world generation placed within {@link #HALO_REACH} blocks (melt or crystal mush): {distance,
     * its temperature}, or null.
     */
    private double[] nearestMagma(int x, int y, int z) {
        double best = Double.MAX_VALUE, temperature = 0;
        for (int dx = -HALO_REACH; dx <= HALO_REACH; dx++) {
            for (int dz = -HALO_REACH; dz <= HALO_REACH; dz++) {
                for (int dy = -HALO_REACH; dy <= HALO_REACH; dy++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d >= best || d > HALO_REACH + 0.5) continue;
                    int material = generated(x + dx, y + dy, z + dz);
                    if (material < 0) return null; // not a Serilis world
                    var kind = TerrainSections.Material.kind(material);
                    int variant = TerrainSections.Material.variant(material);
                    if (kind == TerrainSections.Material.MOLTEN) {
                        best = d;
                        temperature = MagmaComposition.ofVariant(variant).temperature(MagmaComposition.heatOfVariant(variant));
                    } else if (kind == TerrainSections.Material.MUSH) {
                        best = d;
                        temperature = MagmaComposition.values()[Math.min(3, variant & 3)].solidus;
                    }
                }
            }
        }
        return best == Double.MAX_VALUE ? null : new double[]{best, temperature};
    }

    /** What world generation put at a position (-1 if not a Serilis world). */
    private int generated(int x, int y, int z) {
        if (!(level.getChunkSource().getGenerator() instanceof SLChunkGenerator g)) return -1;
        long column = (long) x << 32 | (z & 0xFFFFFFFFL);
        ColumnProfile profile = columns.getAndMoveToLast(column);
        if (profile == null) {
            profile = g.terrainSections(level.getChunkSource().randomState()).column(x, z);
            columns.put(column, profile);
            if (columns.size() > 8192) columns.removeFirst();
        }
        return profile.material(y);
    }

    /** Surface air temperature at a column (climate model, else the biome). */
    private double surfaceTemperature(int x, int z, int surfaceY) {
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator g) {
            TerrainSections sections = g.terrainSections(level.getChunkSource().randomState());
            return sections.climate().temperature(sections.terrain().shape().canonicalX(x), z, surfaceY);
        }
        return level.getBiome(new BlockPos(x, surfaceY, z)).value().getBaseTemperature() * 25 - 3;
    }

    // ---------------------------------------------------------------- what shows

    @Override
    public void updated(long key, Kind kind, double t) {
        byte now;
        if (kind == Kind.CONDUCTOR) now = (byte) HeatBlock.stepOf((float) t);
        else {
            BlockState state = level.getBlockState(pos(key));
            if (!(state.getBlock() instanceof MoltenRockBlock)) {
                solver.removed(key); // replaced without telling us
                return;
            }
            now = (byte) heatStep(state.getValue(MoltenRockBlock.COMPOSITION).magma(), t);
        }
        if (step.get(key) == now) return;
        step.put(key, now);
        BlockPos pos = pos(key);
        BlockState state = level.getBlockState(pos);
        if (kind == Kind.CONDUCTOR && state.getBlock() instanceof HeatBlock) level.setBlock(pos, state.setValue(HeatBlock.STEP, (int) now), 2 | 16);
        else if (kind == Kind.MELT && state.getBlock() instanceof MoltenRockBlock) level.setBlock(pos, state.setValue(MoltenRockBlock.HEAT, (int) now), 2 | 16);
        else return;
        changed++;
    }

    /** A melt's heat step at a temperature: four even steps from the solidus to the liquidus. */
    public static int heatStep(MagmaComposition c, double t) {
        return (int) Math.clamp(Math.floor((t - c.solidus) / (c.liquidus - c.solidus) * MagmaComposition.HEAT_STEPS), 0, MagmaComposition.HEAT_STEPS - 1);
    }

    @Override
    public void solidified(long key, MagmaComposition c, HeatSolver.Product product, boolean wet) {
        BlockPos pos = pos(key);
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof MoltenRockBlock)) return;
        boolean source = state.getFluidState().isSource();
        // how it met the water decides what quenched melt becomes (MeltWater)
        int depth = wet ? MeltWaterEffects.depth(level, pos) : 0;
        MeltWater.Outcome outcome = MeltWater.quench(c, product, wet, !source, depth);
        product = outcome.product();
        var rocks = SerilisBlocks.ROCKS;
        BlockState rock = switch (product) {
            case OBSIDIAN -> Blocks.OBSIDIAN.defaultBlockState();
            case GLASSY -> SerilisBlocks.GLASSY_BASALT.get().defaultBlockState();
            case PILLOW -> SerilisBlocks.PILLOW_BASALT.get().defaultBlockState();
            case HYALOCLASTITE -> SerilisBlocks.HYALOCLASTITE.get().defaultBlockState();
            case EXTRUSIVE -> (source ? rocks.get(c.extrusive).stone() : rocks.get(c.extrusive).cobblestone()).get().defaultBlockState();
            case INTRUSIVE -> rocks.get(c.intrusive).stone().get().defaultBlockState();
        };
        step.remove(key);
        level.setBlock(pos, rock, 3);
        if (wet) MeltWaterEffects.quenched(level, pos, product, outcome.burstChance(), depth);
        else level.levelEvent(1501, pos, 0); // fizz
    }

    /** For the probe: the kind of cell at a position. */
    public Kind kindAt(BlockPos pos) {
        return solver.kindAt(HeatSolver.key(pos.getX(), pos.getY(), pos.getZ()));
    }

    static long key(BlockPos pos) {
        return HeatSolver.key(pos.getX(), pos.getY(), pos.getZ());
    }

    static BlockPos pos(long key) {
        return new BlockPos(HeatSolver.x(key), HeatSolver.y(key), HeatSolver.z(key));
    }

    static MoltenComposition composition(BlockState state) {
        return state.getValue(MoltenRockBlock.COMPOSITION);
    }
}
