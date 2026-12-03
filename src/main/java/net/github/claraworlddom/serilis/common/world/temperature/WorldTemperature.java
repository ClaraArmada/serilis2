package net.github.claraworlddom.serilis.common.world.temperature;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.BiotaActivity;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.VentKind;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.github.claraworlddom.serilis.common.world.weather.PlanetWeather;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The environment's temperature in a running world (server thread): {@link TemperatureModel} with each column's climate
 * cached, read against the world's blocks (where the ground and water surface are, how deep the water is, whether it
 * is sea), the shared clock, the weather and the world's hydrothermal vents. The one source every system reads:
 * organisms ({@code Habitat.temperature}), the water's chemistry, the heat field's surroundings, plants' growth,
 * freezing, melting and snow, the probes and {@code /serilis temperature}.
 * <p>
 * Outside Serilis worlds there are no seasons or days: the biome's temperature, as before.
 */
public final class WorldTemperature {
    private static final Map<ServerLevel, WorldTemperature> LEVELS = new WeakHashMap<>();
    /** Hot water (°C at the vent, before mixing) and how far it reaches sideways (blocks, plus the vent's size). */
    static final double HOT_SPRING = 80, GEYSER = 95, LAKE_VENT = 35, BLACK_SMOKER = 350, FUMAROLE = 95;

    private final ServerLevel level;
    private final @Nullable SLChunkGenerator generator;
    private final @Nullable TerrainSections sections;
    private final @Nullable ClimateModel climate;
    private final int seaLevel;
    /** Per block column: the climate's part (rebuilt when the surface moves). */
    private final Long2ObjectOpenHashMap<TemperatureModel.Column> columns = new Long2ObjectOpenHashMap<>();
    /** Per chunk: the vents within reach ({x, z, sourceY, °C, reach} each), from the 3×3 chunks round it. */
    private final Long2ObjectOpenHashMap<double[]> vents = new Long2ObjectOpenHashMap<>();
    /** Test overrides: boxes with a fixed air and surface-water temperature. */
    private final List<Override> overrides = new ArrayList<>();

    private record Override(BoundingBox box, double air, double water) {
    }

    private WorldTemperature(ServerLevel level) {
        this.level = level;
        this.seaLevel = level.getSeaLevel();
        if (level.getChunkSource().getGenerator() instanceof SLChunkGenerator g) {
            generator = g;
            sections = g.terrainSections(level.getChunkSource().randomState());
            climate = sections.climate();
        } else {
            generator = null;
            sections = null;
            climate = null;
        }
    }

    public static WorldTemperature of(ServerLevel level) {
        return LEVELS.computeIfAbsent(level, WorldTemperature::new);
    }

    /** Whether this world has the full model (seasons, days): a Serilis world. */
    public boolean modelled() {
        return climate != null;
    }

    /** Whether the model governs freezing, melting and snow at a position (a Serilis world, or a test's box). */
    public boolean governs(BlockPos pos) {
        if (!overrides.isEmpty() && override(pos) != null) return true;
        return climate != null && SerilisConfig.temperatureWeathering();
    }

    public TemperatureModel.Settings settings() {
        double year = 365.2422, tilt = 23.44;
        if (SerilisConfig.SPEC.isLoaded()) {
            year = SerilisConfig.SKY_YEAR_DAYS.getAsDouble();
            tilt = SerilisConfig.SKY_AXIAL_TILT.getAsDouble();
        }
        return new TemperatureModel.Settings(year, tilt, generator != null ? generator.verticalScale() : 4);
    }

    /** The shared clock (ticks). */
    public double ticks() {
        return level.getDefaultClockTime();
    }

    /** Cloud and rain, 0..1 (vanilla's rain strength; see {@link #cloud(int, int)} for a place). */
    public double cloud() {
        return level.getRainLevel(1);
    }

    /** Cloud over a column, 0..1: the planetary weather's cover on Serilis worlds, else vanilla's rain strength. */
    public double cloud(int x, int z) {
        PlanetWeather w = climate == null ? null : PlanetWeather.of(level);
        return w != null && w.ready() ? w.cloud(x, z) : cloud();
    }

    /** The planetary weather's warm or cold spell over a column (°C; 0 outside Serilis worlds and while it starts). */
    public double weather(int x, int z) {
        PlanetWeather w = climate == null ? null : PlanetWeather.of(level);
        return w != null && w.ready() ? w.anomaly(x, z) : 0;
    }

    // ---------------------------------------------------------------- test overrides

    /** For tests: inside {@code box}, air at {@code air} °C and surface water at {@code water} °C (before freezing caps it). */
    public static void override(ServerLevel level, BoundingBox box, double air, double water) {
        WorldTemperature t = of(level);
        t.overrides.removeIf(o -> o.box.equals(box));
        t.overrides.add(new Override(box, air, water));
    }

    public static void clearOverride(ServerLevel level, BoundingBox box) {
        of(level).overrides.removeIf(o -> o.box.equals(box));
    }

    private @Nullable Override override(BlockPos pos) {
        for (Override o : overrides) if (o.box.isInside(pos)) return o;
        return null;
    }

    // ---------------------------------------------------------------- columns

    private @Nullable LevelChunk chunk(int x, int z) {
        return level.getChunkSource().getChunkNow(x >> 4, z >> 4);
    }

    /** The first block above the ground or water (leaves ignored), or sea level where not loaded. */
    private int surfaceY(int x, int z) {
        LevelChunk chunk = chunk(x, z);
        return chunk == null ? seaLevel : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
    }

    /** A column's climate (cached; null outside Serilis worlds). */
    public TemperatureModel.@Nullable Column column(int x, int z) {
        if (climate == null) return null;
        int surface = surfaceY(x, z);
        long key = BlockPos.asLong(x, 0, z);
        TemperatureModel.Column c = columns.get(key);
        if (c != null && (int) c.surfaceY() == surface) return c;
        if (columns.size() > 1 << 16) columns.clear();
        WorldShape shape = sections.terrain().shape();
        int cx = shape.canonicalX(x);
        double mean = climate.temperature(cx, z, surface - 1);
        boolean sea = surface - 1 <= seaLevel && level.getFluidState(new BlockPos(x, surface - 1, z)).is(FluidTags.WATER)
                && BiotaActivity.salty(level, new BlockPos(x, surface - 1, z));
        c = new TemperatureModel.Column(mean, shape.latitude(cx, z), longitude(shape, cx), climate.humidity(cx, z), sea, surface);
        columns.put(key, c);
        return c;
    }

    /** Longitude (degrees, east positive) as the sky has it. */
    public static double longitude(WorldShape shape, double x) {
        double period = shape.projection() == WorldShape.Projection.FLAT && !shape.bounded() ? WorldShape.UNBOUNDED_CLIMATE_PERIOD : shape.width();
        return ((x / period * 360) % 360 + 540) % 360 - 180;
    }

    /** The biome's temperature (°C) outside Serilis worlds. */
    private double biomeTemperature(int x, int y, int z) {
        Biome biome = level.getBiome(new BlockPos(x, y, z)).value();
        return biome.getBaseTemperature() * 25 - 3;
    }

    // ---------------------------------------------------------------- air

    /** The air (or ground) temperature at a block, with its parts. */
    public TemperatureModel.Air air(int x, int y, int z) {
        if (!overrides.isEmpty()) {
            Override o = override(new BlockPos(x, y, z));
            if (o != null) return new TemperatureModel.Air(o.air, 0, 0, 0, o.air);
        }
        TemperatureModel.Column c = column(x, z);
        if (c == null) {
            double t = biomeTemperature(x, y, z);
            return new TemperatureModel.Air(t, 0, 0, 0, t);
        }
        TemperatureModel.Air a = TemperatureModel.air(settings(), c, ticks(), y, cloud(x, z));
        // the weather's warm and cold spells (fronts) ride on the day's part, in the air only
        double spell = y >= c.surfaceY() ? weather(x, z) : 0;
        if (spell != 0) a = new TemperatureModel.Air(a.mean(), a.season(), a.day() + spell, a.altitude(), a.total() + spell);
        double vent = ventHeat(x, y, z, false);
        if (vent > a.total()) {
            double add = vent - a.total();
            return new TemperatureModel.Air(a.mean(), a.season(), a.day(), a.altitude() + add, vent);
        }
        return a;
    }

    public double airTemperature(BlockPos pos) {
        return air(pos.getX(), pos.getY(), pos.getZ()).total();
    }

    // ---------------------------------------------------------------- water

    /** Whether the water at a block is sea water. */
    public boolean salty(BlockPos pos) {
        return BiotaActivity.salty(level, pos);
    }

    /**
     * The water's temperature at a block (as if water were there: for a block of ice, the water it froze from), with
     * its parts. {@code surface} is the surface water's temperature before freezing caps it.
     */
    public TemperatureModel.Water water(int x, int y, int z) {
        TemperatureModel.Water w = modelWater(x, y, z);
        if (heated.isEmpty()) return w;
        double hot = heated(x, y, z, w.total());
        return hot > w.total() ? new TemperatureModel.Water(Math.max(w.surface(), hot), w.mean(), w.season(), w.day(), w.deep(), w.freezing(), hot) : w;
    }

    /** The water's temperature at a block without the heating by hot blocks beside it ({@link #heat}). */
    public TemperatureModel.Water modelWater(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        boolean salt = salty(pos);
        double freezing = TemperatureModel.freezing(salt);
        if (!overrides.isEmpty()) {
            Override o = override(pos);
            if (o != null) return new TemperatureModel.Water(o.water, o.water, 0, 0, o.water, freezing, Math.max(freezing, o.water));
        }
        TemperatureModel.Column c = column(x, z);
        LevelChunk chunk = chunk(x, z);
        if (c == null || chunk == null) {
            // outside Serilis worlds: the biome's temperature, at least 0, towards 4 °C with depth (as before)
            int top = chunk == null ? y : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) - 1;
            double surface = biomeTemperature(x, top, z);
            double t = 4 + (Math.max(0, surface) - 4) * Math.exp(-Math.max(0, top - y) / 50.0);
            return new TemperatureModel.Water(surface, surface, 0, 0, 4, freezing, Math.max(freezing, t));
        }
        int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) - 1;
        int floor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
        TemperatureModel.Water w;
        if (y < floor || y > top) {
            // water in the ground (a cave pool, an aquifer): the ground's temperature, liquid
            TemperatureModel.Air g = TemperatureModel.air(settings(), c, ticks(), y, cloud(x, z));
            w = new TemperatureModel.Water(g.total(), g.mean(), g.season(), g.day(), g.total(), freezing, Math.max(freezing, g.total()));
        } else {
            w = TemperatureModel.water(settings(), c, ticks(), y, top, floor - 1, salt, cloud(x, z));
        }
        double vent = ventHeat(x, y, z, true);
        if (vent > w.total()) w = new TemperatureModel.Water(Math.max(w.surface(), vent), w.mean(), w.season(), w.day(), w.deep(), freezing, vent);
        return w;
    }

    public double waterTemperature(BlockPos pos) {
        return water(pos.getX(), pos.getY(), pos.getZ()).total();
    }

    /** The temperature something at a block feels: the water's in water, else the air's (or the ground's). */
    public double at(int x, int y, int z) {
        LevelChunk chunk = chunk(x, z);
        if (chunk != null && !level.isOutsideBuildHeight(y) && chunk.getFluidState(x, y, z).is(FluidTags.WATER)) return water(x, y, z).total();
        return air(x, y, z).total();
    }

    public double at(BlockPos pos) {
        return at(pos.getX(), pos.getY(), pos.getZ());
    }

    // ---------------------------------------------------------------- water heated by hot blocks

    /**
     * Water a hot block heats (see {@link TemperatureEffects#heatTick}, {@link WaterHeating}): per block, the
     * temperature it was heated to and when. It holds while the hot block keeps heating it (its random ticks come
     * about one {@link #heatInterval} apart) and then relaxes to the model's temperature over another interval as it
     * mixes away. Sparse and bounded: only water beside and over hot blocks.
     */
    private final it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap heated = new it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap();
    private final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap heatedAt = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
    /** The most heated water blocks kept per dimension. */
    static final int MAX_HEATED = 16384;

    /** Ticks between random ticks of one block (the hot blocks' heating comes this often). */
    double heatInterval() {
        int speed = level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.RANDOM_TICK_SPEED);
        return speed <= 0 ? Double.POSITIVE_INFINITY : 4096.0 / speed;
    }

    /** A hot block heats the water at a block to {@code temperature} °C (kept if hotter than what it holds now). */
    public void heat(BlockPos pos, double temperature) {
        long key = pos.asLong(), now = level.getGameTime();
        if (heated.size() >= MAX_HEATED && !heated.containsKey(key)) trimHeated(now);
        if (heated.size() >= MAX_HEATED) return;
        double held = heated.containsKey(key) ? heatedNow(key, now, Double.NEGATIVE_INFINITY) : Double.NEGATIVE_INFINITY;
        if (temperature < held) return;
        heated.put(key, (float) temperature);
        heatedAt.put(key, now);
    }

    /** The heated water's temperature at a block in water otherwise at {@code modelC} (-infinity: not heated). */
    /**
     * The temperature (°C) of the hot source heating the water at a block, if any: a vent or hot spring's water, or a
     * hot block beside it (lava, molten rock); NaN where the water is only the climate's. For the water's carbonate
     * chemistry (3 December 2026): hot water from below carries CO2 and acid.
     */
    public double hydrothermal(int x, int y, int z) {
        double source = Math.max(ventHeat(x, y, z, true), heated.isEmpty() ? Double.NEGATIVE_INFINITY : heated(x, y, z, Double.NEGATIVE_INFINITY));
        return source == Double.NEGATIVE_INFINITY ? Double.NaN : source;
    }

    private double heated(int x, int y, int z, double modelC) {
        long key = BlockPos.asLong(x, y, z);
        if (!heated.containsKey(key)) return Double.NEGATIVE_INFINITY;
        return heatedNow(key, level.getGameTime(), modelC);
    }

    private double heatedNow(long key, long now, double modelC) {
        double t = heated.get(key), interval = heatInterval(), age = now - heatedAt.get(key);
        if (age <= interval || Double.isInfinite(modelC)) return t;
        double f = Math.exp(-(age - interval) / interval);
        return modelC + (t - modelC) * f;
    }

    /** Drops heated water that has had time to mix away (five intervals unheated). */
    private void trimHeated(long now) {
        double old = 5 * heatInterval();
        var it = heatedAt.long2LongEntrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (now - e.getLongValue() > old) {
                heated.remove(e.getLongKey());
                it.remove();
            }
        }
    }

    // ---------------------------------------------------------------- vents

    /**
     * The temperature hydrothermal vents give a block (°C; -infinity: none near): hot springs, geysers, lake vents and
     * black smokers in the water over their throats, fumaroles' steam in the air, mixing away with distance.
     */
    private double ventHeat(int x, int y, int z, boolean water) {
        if (sections == null || !sections.terrain().hasVolcanism()) return Double.NEGATIVE_INFINITY;
        long key = (long) (x >> 4) << 32 | ((z >> 4) & 0xFFFFFFFFL);
        double[] near = vents.get(key);
        if (near == null) {
            if (vents.size() > 4096) vents.clear();
            near = nearVents(x >> 4, z >> 4);
            vents.put(key, near);
        }
        double best = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < near.length; i += 6) {
            boolean steam = near[i + 5] != 0;
            if (steam == water || y < near[i + 2]) continue;
            double dx = x + 0.5 - near[i], dz = z + 0.5 - near[i + 1];
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > 4 * near[i + 4]) continue;
            best = Math.max(best, near[i + 3] * Math.exp(-d / near[i + 4]));
        }
        return best;
    }

    private double[] nearVents(int cx, int cz) {
        List<double[]> list = new ArrayList<>();
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (TerrainSections.VentSite site : sections.ventSites(cx + dx, cz + dz)) {
                    double t = switch (site.kind()) {
                        case HOT_SPRING -> HOT_SPRING;
                        case GEYSER -> GEYSER;
                        case LAKE_VENT -> LAKE_VENT;
                        case BLACK_SMOKER -> BLACK_SMOKER;
                        case FUMAROLE -> FUMAROLE;
                    };
                    double reach = site.kind() == VentKind.BLACK_SMOKER ? 1 : 1.5 + site.size();
                    list.add(new double[]{site.x() + 0.5, site.z() + 0.5, site.sourceY(), t, reach, site.kind() == VentKind.FUMAROLE ? 1 : 0});
                }
            }
        }
        double[] out = new double[list.size() * 6];
        for (int i = 0; i < list.size(); i++) System.arraycopy(list.get(i), 0, out, i * 6, 6);
        return out;
    }

    // ---------------------------------------------------------------- reports

    /** For the probe and the command: the air and water at a block, with their parts. */
    public List<String> describe(BlockPos pos) {
        List<String> lines = new ArrayList<>();
        TemperatureModel.Air a = air(pos.getX(), pos.getY(), pos.getZ());
        TemperatureModel.Column c = column(pos.getX(), pos.getZ());
        if (c == null) {
            lines.add(String.format(Locale.ROOT, "Air %.1f °C (the biome's; no seasons outside Serilis worlds)", a.total()));
        } else {
            double days = ticks() / TemperatureModel.DAY_TICKS;
            double dayOfYear = ((days % settings().yearDays()) + settings().yearDays()) % settings().yearDays();
            lines.add(String.format(Locale.ROOT, "Air %.1f °C = annual mean %.1f %+.1f season %+.1f day/weather %+.1f %s (day %.0f of %.0f, %.1f°%s, %s, cloud %.0f%%, weather %+.1f)",
                    a.total(), a.mean(), a.season(), a.day(), a.altitude(), pos.getY() >= c.surfaceY() ? "altitude" : "ground/depth",
                    dayOfYear, settings().yearDays(), Math.abs(c.latitude()), c.latitude() >= 0 ? "N" : "S", c.sea() ? "over the sea" : "land, continentality "
                            + String.format(Locale.ROOT, "%.2f", TemperatureModel.continentality(c.humidity())), 100 * cloud(pos.getX(), pos.getZ()),
                    weather(pos.getX(), pos.getZ())));
        }
        BlockPos w = pos;
        if (!level.getFluidState(w).is(FluidTags.WATER) && level.getFluidState(pos.below()).is(FluidTags.WATER)) w = pos.below();
        if (level.getFluidState(w).is(FluidTags.WATER) || level.getBlockState(w).is(net.minecraft.world.level.block.Blocks.ICE)) {
            TemperatureModel.Water t = water(w.getX(), w.getY(), w.getZ());
            lines.add(String.format(Locale.ROOT, "Water %.1f °C here; surface %.1f = mean %.1f %+.1f season %+.1f day; deep water %.1f; freezes at %.1f (%s)%s",
                    t.total(), t.surface(), t.mean(), t.season(), t.day(), t.deep(), t.freezing(), salty(w) ? "sea water" : "fresh",
                    t.freezes() ? ", freezing over" : ""));
        }
        return lines;
    }
}
