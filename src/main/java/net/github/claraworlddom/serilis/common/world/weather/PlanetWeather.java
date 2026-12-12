package net.github.claraworlddom.serilis.common.world.weather;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.network.WeatherPayload;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.temperature.TemperatureModel;
import net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature;
import net.github.claraworlddom.serilis.mixin.weather.ServerLevelWeatherInvoker;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The planetary weather of a Serilis dimension (server side): an {@link Atmosphere} over the whole planet, saved with
 * the level, stepped every {@link Atmosphere#STEP_TICKS} ticks on a worker thread (the server thread only swaps in the
 * finished state), moving through unloaded regions as well as loaded ones. Vanilla's global rain cycle is switched
 * off in these worlds (see the weather mixins); everything that asks whether it rains somewhere asks this.
 * <ul>
 *     <li><b>Start</b>: the grid's surface (terrain heights, the climate's temperature, humidity and wind per cell) is
 *     sampled on the worker when the level is first ticked (seconds; until then the sky is clear), then the saved
 *     state is restored, or a fresh one spun up for {@link #SPIN_UP_STEPS} steps.</li>
 *     <li><b>Players</b> get the cells round them ({@link WeatherSnapshot}) after each step and when they move into
 *     another cell; the snow line in it is corrected to the temperature model at the player's own column, so the
 *     client's rain and snow agree with where snow settles.</li>
 *     <li><b>Lightning</b> strikes near players under thunderstorms (deep cloud and strong instability), rarely: the
 *     strike chance follows the storm's strength.</li>
 * </ul>
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class PlanetWeather extends SavedData {
    /** Save format: 1, the first. */
    public static final int FORMAT = 1;
    public static final SavedDataType<PlanetWeather> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(Serilis.MODID, "planet_weather"),
            PlanetWeather::new, CompoundTag.CODEC.xmap(PlanetWeather::load, PlanetWeather::save));
    /** Below this rain rate at the ground (mm/h) nothing falls. */
    public static final double RAIN_MIN = 0.1;
    static final int SPIN_UP_STEPS = 72;
    /** Snapshots: how far round a player (blocks), how often checked (ticks). */
    static final int SNAPSHOT_RADIUS = 4096, SNAPSHOT_INTERVAL = 20;
    /** Lightning: checked every this many ticks per player, within this range (blocks), at most this chance at full storm. */
    static final int LIGHTNING_INTERVAL = 10, LIGHTNING_RANGE = 320;
    static final double STRIKE_CHANCE = 0.1;

    private static final Map<ServerLevel, PlanetWeather> LEVELS = new WeakHashMap<>();
    private static final Map<ServerLevel, Boolean> MODELLED = new WeakHashMap<>();
    private static final Map<ServerLevel, List<Force>> FORCED = new WeakHashMap<>();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Serilis weather");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    private record Force(BoundingBox box, double rain) {
    }

    private record Built(Atmosphere atmosphere, Atmosphere.State state, double millis) {
    }

    private @Nullable ServerLevel level;
    private @Nullable CompoundTag saved;
    private @Nullable Atmosphere atmosphere;
    private volatile Atmosphere.@Nullable State state;
    private @Nullable CompletableFuture<Built> building;
    private @Nullable CompletableFuture<Atmosphere.State> stepping;
    private long nextStep;
    /** Costs: the last step on the worker (ms), a running mean, the server thread's per-tick time (ns, running mean). */
    private double stepMillis, meanStepMillis, buildMillis;
    private double meanTickNanos;
    private final LocalWeather local = new LocalWeather();
    private final Map<UUID, long[]> sent = new HashMap<>();

    public PlanetWeather() {
    }

    // ---------------------------------------------------------------- access

    /** The weather of a Serilis dimension, or null (other dimensions keep vanilla's weather). */
    public static @Nullable PlanetWeather of(ServerLevel level) {
        PlanetWeather w = LEVELS.get(level);
        if (w != null) return w;
        Boolean modelled = MODELLED.get(level);
        if (modelled == null) {
            modelled = level.getChunkSource().getGenerator() instanceof SLChunkGenerator;
            MODELLED.put(level, modelled);
        }
        if (!modelled) return null;
        w = level.getDataStorage().computeIfAbsent(TYPE);
        w.level = level;
        LEVELS.put(level, w);
        return w;
    }

    public static @Nullable PlanetWeather of(Level level) {
        return level instanceof ServerLevel s ? of(s) : null;
    }

    public boolean ready() {
        return state != null && atmosphere != null;
    }

    public Atmosphere.@Nullable State state() {
        return state;
    }

    public @Nullable Atmosphere atmosphere() {
        return atmosphere;
    }

    // ---------------------------------------------------------------- queries (server thread)

    /**
     * Rain or snow reaching the ground at a column (mm/h of water; 0 while the weather is starting), NaN where the
     * planetary weather doesn't govern (other dimensions, outside tests' boxes).
     */
    public static double rainAt(ServerLevel level, BlockPos pos) {
        List<Force> forced = FORCED.get(level);
        if (forced != null) for (Force f : forced) if (f.box.isInside(pos.getX(), f.box.minY(), pos.getZ())) return f.rain;
        PlanetWeather w = of(level);
        return w == null ? Double.NaN : w.rain(pos.getX(), pos.getZ());
    }

    public double rain(double x, double z) {
        LocalWeather.Air air = local.at(x,z);
        return air == null ? sample(s -> s.rain, x, z) : air.rain();
    }

    /** Cloud cover 0..1. */
    public double cloud(double x, double z) {
        LocalWeather.Air air = local.at(x,z);
        return air == null ? sample(s -> s.cover, x, z) : air.cloud();
    }

    /** The weather's temperature anomaly (°C over the temperature model's). */
    public double anomaly(double x, double z) {
        LocalWeather.Air air = local.at(x,z);
        return sample(s -> s.t, x, z) + (air == null ? 0 : air.front());
    }

    /** Thunderstorm strength 0..1. */
    public double storm(double x, double z) {
        LocalWeather.Air air = local.at(x,z);
        return air == null ? sample(s -> s.storm, x, z) : air.storm();
    }

    public void seedLocal(double x, double z, int radius, double rain, double storm) {
        if (atmosphere == null || state == null || !LocalWeather.needed(atmosphere.grid)) return;
        local.seed(state.step, x, z, radius, rain, storm);
        sent.clear();
    }

    /** The wind (m/s): the climate's plus the pressure-driven (storm) part. */
    public ClimateModel.@Nullable Wind wind(double x, double z) {
        Atmosphere.State s = state;
        Atmosphere a = atmosphere;
        if (s == null || a == null) return null;
        return new ClimateModel.Wind(a.grid.sample(s.windX, x, z), a.grid.sample(s.windZ, x, z));
    }

    private double sample(java.util.function.Function<Atmosphere.State, float[]> field, double x, double z) {
        Atmosphere.State s = state;
        Atmosphere a = atmosphere;
        if (s == null || a == null) return 0;
        return a.grid.sample(field.apply(s), x, z);
    }

    /**
     * The wind at a place in a level: the planetary weather's where there is one (the climate's with storms' winds
     * on top), else the climate's; null outside Serilis worlds.
     */
    public static ClimateModel.@Nullable Wind windAt(ServerLevel level, double x, double z) {
        PlanetWeather w = of(level);
        ClimateModel.Wind wind = w == null ? null : w.wind(x, z);
        if (wind != null) return wind;
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator g) return g.climate(level.getChunkSource().randomState()).wind(x, z);
        return null;
    }

    // ---------------------------------------------------------------- tests

    /** For tests: inside {@code box} (all heights), {@code rain} mm/h falls, whatever the dimension. */
    public static void force(ServerLevel level, BoundingBox box, double rain) {
        List<Force> list = FORCED.computeIfAbsent(level, l -> new ArrayList<>());
        list.removeIf(f -> f.box.equals(box));
        list.add(new Force(box, rain));
    }

    public static void clearForce(ServerLevel level, BoundingBox box) {
        List<Force> list = FORCED.get(level);
        if (list != null) list.removeIf(f -> f.box.equals(box));
    }

    // ---------------------------------------------------------------- ticking

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        PlanetWeather w = of(level);
        if (w == null) return;
        long start = System.nanoTime();
        w.tick(level);
        w.meanTickNanos += (System.nanoTime() - start - w.meanTickNanos) * 0.01;
    }

    private void tick(ServerLevel level) {
        if (atmosphere == null) {
            if (building == null) startBuilding(level);
            else if (building.isDone()) {
                Built b = building.join();
                atmosphere = b.atmosphere;
                state = b.state;
                buildMillis = b.millis;
                saved = null;
                building = null;
                nextStep = level.getGameTime() + Atmosphere.STEP_TICKS;
                Serilis.LOGGER.info("Planetary weather for {}: {}x{} cells of {} blocks, ready in {} ms", level.dimension().identifier(),
                        atmosphere.grid.nx(), atmosphere.grid.nz(), Math.round(atmosphere.grid.cellX()), Math.round(buildMillis));
            }
            return;
        }
        if (stepping != null && stepping.isDone()) {
            state = stepping.join();
            stepping = null;
            setDirty();
        }
        long now = level.getGameTime();
        // (the weather stands still with the weather config off or the advance_weather game rule false, as vanilla's does)
        if (stepping == null && SerilisConfig.weather() && level.getGameRules().get(GameRules.ADVANCE_WEATHER) && now >= nextStep) {
            refreshParams();
            Atmosphere a = atmosphere;
            Atmosphere.State from = state;
            double clock = WorldTemperature.of(level).ticks();
            nextStep = now + Atmosphere.STEP_TICKS;
            stepping = CompletableFuture.supplyAsync(() -> {
                long t0 = System.nanoTime();
                Atmosphere.State next = a.step(from, Atmosphere.STEP_TICKS, clock);
                recordStep((System.nanoTime() - t0) / 1e6);
                return next;
            }, WORKER);
        }
        lightning(level);
        snapshots(level);
    }

    private synchronized void recordStep(double millis) {
        stepMillis = millis;
        meanStepMillis = meanStepMillis == 0 ? millis : meanStepMillis + (millis - meanStepMillis) * 0.1;
    }

    private static Atmosphere.Params params() {
        return new Atmosphere.Params(SerilisConfig.weatherWindScale() / 20, SerilisConfig.weatherStormRate(), true, true);
    }

    /** Config changes take effect at the next step. */
    private void refreshParams() {
        Atmosphere a = atmosphere;
        if (a != null && !a.params().equals(params())) atmosphere = a.withParams(params());
    }

    private void startBuilding(ServerLevel level) {
        if (!(level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return;
        TerrainSections sections = generator.terrainSections(level.getChunkSource().randomState());
        int seaLevel = level.getSeaLevel();
        // its own climate model (the same values) so sampling the whole planet doesn't evict the cells chunk generation
        // and the server thread keep using from the shared one's caches
        ClimateModel climate = new ClimateModel(sections.terrain(), seaLevel);
        TemperatureModel.Settings settings = WorldTemperature.of(level).settings();
        Atmosphere.Grid grid = Atmosphere.Grid.forShape(sections.terrain().shape());
        long seed = sections.terrain().seed();
        double clock = WorldTemperature.of(level).ticks();
        CompoundTag tag = saved;
        Atmosphere.Params params = params();
        building = CompletableFuture.supplyAsync(() -> {
            long t0 = System.nanoTime();
            Atmosphere.Surface surface = Atmosphere.Surface.build(grid, seaLevel, Atmosphere.climateSampler(climate, seaLevel));
            Atmosphere a = new Atmosphere(grid, surface, settings, seed, params);
            Atmosphere.State s = restore(a, tag);
            if (s != null) s = a.step(s, 1, clock); // fills the derived fields
            else s = a.run(a.initial(clock - SPIN_UP_STEPS * Atmosphere.STEP_TICKS), SPIN_UP_STEPS);
            return new Built(a, s, (System.nanoTime() - t0) / 1e6);
        }, WORKER);
    }

    /** Waits for a running step (commands that change the state). */
    private void settle() {
        if (stepping != null) {
            state = stepping.join();
            stepping = null;
        }
    }

    // ---------------------------------------------------------------- commands and debugging

    /** Replaces the state (commands), after any running step. */
    public void edit(java.util.function.UnaryOperator<Atmosphere.State> change) {
        settle();
        Atmosphere.State s = state;
        if (s == null) return;
        state = change.apply(s);
        sent.clear();
        local.reset();
        setDirty();
    }

    /** Runs {@code steps} steps now, on the server thread; returns the mean ms a step. */
    public double fastForward(int steps) {
        settle();
        Atmosphere a = atmosphere;
        Atmosphere.State s = state;
        if (a == null || s == null) return Double.NaN;
        long t0 = System.nanoTime();
        state = a.run(s, steps);
        setDirty();
        return (System.nanoTime() - t0) / 1e6 / Math.max(1, steps);
    }

    public String costs() {
        Atmosphere a = atmosphere;
        if (a == null) return building != null ? "starting (sampling the planet's surface)" : "not started";
        return String.format(Locale.ROOT, "%dx%d cells of %.0fx%.0f blocks, step %d; a step %.2f ms (mean %.2f) on the weather thread; server thread %.4f ms/tick; built in %.0f ms",
                a.grid.nx(), a.grid.nz(), a.grid.cellX(), a.grid.cellZ(), state == null ? 0 : state.step, stepMillis, meanStepMillis,
                meanTickNanos / 1e6, buildMillis);
    }

    // ---------------------------------------------------------------- lightning

    private void lightning(ServerLevel level) {
        if (!SerilisConfig.weatherLightning() || level.getGameTime() % LIGHTNING_INTERVAL != 0) return;
        for (ServerPlayer player : level.players()) {
            var random = level.getRandom();
            double angle = random.nextDouble() * 2 * Math.PI, r = Math.sqrt(random.nextDouble()) * LIGHTNING_RANGE;
            double x = player.getX() + Math.cos(angle) * r, z = player.getZ() + Math.sin(angle) * r;
            double storm = storm(x, z);
            if (storm <= 0.02 || random.nextDouble() > storm * STRIKE_CHANCE) continue;
            BlockPos at = BlockPos.containing(x, player.getY(), z);
            if (!level.hasChunkAt(at)) continue;
            BlockPos target = ((ServerLevelWeatherInvoker) level).serilis$findLightningTargetAround(at);
            if (rain(target.getX(), target.getZ()) < RAIN_MIN) continue;
            LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.EVENT);
            if (bolt == null) continue;
            bolt.snapTo(Vec3.atBottomCenterOf(target));
            level.addFreshEntity(bolt);
        }
    }

    // ---------------------------------------------------------------- snapshots

    private void snapshots(ServerLevel level) {
        Atmosphere.State s = state;
        Atmosphere a = atmosphere;
        if (s == null || a == null || level.getGameTime() % SNAPSHOT_INTERVAL != 0) return;
        boolean refine = LocalWeather.needed(a.grid);
        if (refine) local.update(a,s,level.players().stream().map(p ->
                new LocalWeather.Window(LocalWeather.cell(p.getX()), LocalWeather.cell(p.getZ()))).toList(),level.getSeed());
        for (ServerPlayer player : level.players()) {
            int ix = (int) Math.floor((player.getX() - a.grid.x0()) / a.grid.cellX()), iz = (int) Math.floor((player.getZ() - a.grid.z0()) / a.grid.cellZ());
            if (refine) { ix = LocalWeather.cell(player.getX()); iz = LocalWeather.cell(player.getZ()); }
            long[] last = sent.get(player.getUUID());
            if (last != null && last[0] == s.step && Math.abs(last[1] - ix) < 2 && Math.abs(last[2] - iz) < 2) continue;
            PacketDistributor.sendToPlayer(player, new WeatherPayload(snapshot(level, a, s, player.getX(), player.getZ(), refine ? local : null).encode()));
            sent.put(player.getUUID(), new long[]{s.step, ix, iz});
        }
        if (sent.size() > 4 * Math.max(4, level.players().size())) sent.clear();
    }

    /** The cells round a position, with the snow line set by the temperature model at that column. */
    public static WeatherSnapshot snapshot(ServerLevel level, Atmosphere a, Atmosphere.State s, double px, double pz) {
        return snapshot(level,a,s,px,pz,null);
    }

    private static WeatherSnapshot snapshot(ServerLevel level, Atmosphere a, Atmosphere.State s,
                                            double px, double pz, @Nullable LocalWeather local) {
        Atmosphere.Grid g = a.grid;
        int rx = Math.clamp((int) Math.ceil(SNAPSHOT_RADIUS / g.cellX()), 2, 12), rz = Math.clamp((int) Math.ceil(SNAPSHOT_RADIUS / g.cellZ()), 2, 12);
        int cx = (int) Math.floor((px - g.x0()) / g.cellX()), cz = (int) Math.floor((pz - g.z0()) / g.cellZ());
        int w = 2 * rx + 1, h = 2 * rz + 1, n = w * h;
        // the snow line where the player is, from the temperature model (exact there), as an offset for the cells round
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        double air = WorldTemperature.of(level).air(bx, surface, bz).total();
        double localSnow = surface + (air - net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects.SNOW_BELOW) / ClimateModel.LAPSE_RATE;
        double offset = Math.clamp(localSnow - g.sample(s.snowY, px, pz), -400, 400);
        if (local != null) return local.snapshot(a,s,LocalWeather.cell(px),LocalWeather.cell(pz),offset);
        float[] cover = new float[n], rain = new float[n], storm = new float[n], inst = new float[n], base = new float[n], top = new float[n],
                snow = new float[n], wx = new float[n], wz = new float[n];
        for (int j = 0; j < h; j++) {
            int row = g.iz(cz - rz + j) * g.nx();
            for (int i = 0; i < w; i++) {
                int c = row + g.ix(cx - rx + i), k = j * w + i;
                cover[k] = s.cover[c];
                rain[k] = s.rain[c];
                storm[k] = s.storm[c];
                inst[k] = s.instability[c];
                base[k] = s.base[c];
                top[k] = s.top[c];
                snow[k] = (float) (s.snowY[c] + offset);
                wx[k] = s.windX[c];
                wz[k] = s.windZ[c];
            }
        }
        return new WeatherSnapshot(cx - rx, cz - rz, w, h, g.x0(), g.z0(), g.cellX(), g.cellZ(), Atmosphere.STEP_TICKS, a.params().windScale(), s.step,
                cover, rain, storm, inst, base, top, snow, wx, wz);
    }

    /** The whole planet for the debug map, or null while starting. */
    public byte @Nullable [] encodeMap() {
        Atmosphere.State s = state;
        Atmosphere a = atmosphere;
        return s == null || a == null ? null : WeatherSnapshot.encodeMap(a.grid, s);
    }

    // ---------------------------------------------------------------- saving

    private static PlanetWeather load(CompoundTag tag) {
        PlanetWeather w = new PlanetWeather();
        if (tag.getIntOr("format", 0) == FORMAT) w.saved = tag.copy(); // restored once the grid is built
        return w;
    }

    private static CompoundTag save(PlanetWeather w) {
        Atmosphere.State s = w.state;
        Atmosphere a = w.atmosphere;
        if (s == null || a == null) return w.saved != null ? w.saved.copy() : new CompoundTag();
        CompoundTag tag = new CompoundTag();
        tag.putInt("format", FORMAT);
        tag.putInt("nx", a.grid.nx());
        tag.putInt("nz", a.grid.nz());
        tag.putLong("step", s.step);
        tag.putDouble("ticks", s.ticks);
        tag.put("q", bits(s.q));
        tag.put("c", bits(s.c));
        tag.put("t", bits(s.t));
        tag.put("p", bits(s.p));
        long[] lows = new long[s.lows.size() * 5];
        for (int i = 0; i < s.lows.size(); i++) {
            Atmosphere.Low l = s.lows.get(i);
            double[] v = {l.x(), l.z(), l.depth(), l.radius(), l.age()};
            for (int k = 0; k < 5; k++) lows[i * 5 + k] = Double.doubleToLongBits(v[k]);
        }
        tag.put("lows", new LongArrayTag(lows));
        return tag;
    }

    private static IntArrayTag bits(float[] values) {
        int[] out = new int[values.length];
        for (int i = 0; i < values.length; i++) out[i] = Float.floatToIntBits(values[i]);
        return new IntArrayTag(out);
    }

    /** A saved state for this grid, or null (none, or saved for another grid: the planet's size or the rules changed). */
    static Atmosphere.@Nullable State restore(Atmosphere a, @Nullable CompoundTag tag) {
        if (tag == null || tag.getIntOr("format", 0) != FORMAT) return null;
        if (tag.getIntOr("nx", 0) != a.grid.nx() || tag.getIntOr("nz", 0) != a.grid.nz()) return null;
        int n = a.grid.cells();
        int[] q = tag.getIntArray("q").orElse(new int[0]), c = tag.getIntArray("c").orElse(new int[0]),
                t = tag.getIntArray("t").orElse(new int[0]), p = tag.getIntArray("p").orElse(new int[0]);
        if (q.length != n || c.length != n || t.length != n || p.length != n) return null;
        long[] lowBits = tag.getLongArray("lows").orElse(new long[0]);
        List<Atmosphere.Low> lows = new ArrayList<>();
        for (int i = 0; i + 4 < lowBits.length; i += 5)
            lows.add(new Atmosphere.Low(Double.longBitsToDouble(lowBits[i]), Double.longBitsToDouble(lowBits[i + 1]), Double.longBitsToDouble(lowBits[i + 2]),
                    Double.longBitsToDouble(lowBits[i + 3]), Double.longBitsToDouble(lowBits[i + 4])));
        Atmosphere.State s = a.restored(lows, tag.getLongOr("step", 0), tag.getDoubleOr("ticks", 0));
        for (int i = 0; i < n; i++) {
            s.q[i] = Float.intBitsToFloat(q[i]);
            s.c[i] = Float.intBitsToFloat(c[i]);
            s.t[i] = Float.intBitsToFloat(t[i]);
            s.p[i] = Float.intBitsToFloat(p[i]);
        }
        return s;
    }

    /** For tests: the state written and read back as it would be saved (null while starting). */
    public Atmosphere.@Nullable State roundTrip() {
        Atmosphere a = atmosphere;
        return a == null ? null : restore(a, save(this));
    }
}
