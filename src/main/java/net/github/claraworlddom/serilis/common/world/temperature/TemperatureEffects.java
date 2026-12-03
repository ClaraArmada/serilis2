package net.github.claraworlddom.serilis.common.world.temperature;

import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.weather.PlanetWeather;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * Blocks and fluids changing with the temperature, where {@link WorldTemperature} governs (Serilis worlds, with
 * {@code temperatureWeathering} on). Everything happens on ticks vanilla already makes, at rates from real physics:
 * <ul>
 *     <li><b>Freezing</b> (vanilla's precipitation pass, a random column of each chunk now and then): surface water
 *     freezes when its own temperature (the model's, lagging the air: lakes freeze weeks after the first frosts, the
 *     sea later still) is below its freezing point (fresh 0 °C, sea water -1.9 °C). Thin ice needs about 17 degree-days
 *     of frost (Stefan's law, h² = a·FDD with a = 6 cm²/°C/day, for 10 cm). Near the freezing point ice grows out from
 *     the shores and existing ice; in hard frost (3 °C below) anywhere. Under block light 10 or more it doesn't, as in
 *     vanilla.</li>
 *     <li><b>Thickening</b> (an ice block's random tick): the water under the lowest ice block freezes as Stefan's law
 *     has the ice grow, dh/dt = a·ΔT / 2h (a metre in about 80 days at -10 °C), never to the bottom.</li>
 *     <li><b>Melting</b> (an ice block's random tick): above the melting point (of the water it floats on) ice melts at
 *     1.5 cm per degree-day, from the air above it, the water over it, or the ground's temperature if buried. Vanilla's
 *     melting by block light stays.</li>
 *     <li><b>Snow</b> (the precipitation pass, where the planetary weather has rain or snow falling, as often as it is
 *     heavy; elsewhere while vanilla's global rain lasts): snow instead of rain where the air is at or below 1 °C,
 *     settling layer on layer up to {@code temperatureSnowLayers} (or the game rule, whichever is more); below -15 °C,
 *     on old snow, as loose powder snow. Snow layers melt at 2.5 cm of snow per degree-day; powder snow slumps into
 *     layers above 0 °C. Dry places (climate humidity under 0.2) get no snow or rain.</li>
 *     <li><b>Heat</b> (a random tick of lava, molten rock, a magma block or crystal mush): the water beside it heats,
 *     and where its surface is within a few blocks (a puddle, a trickle, a shallow pool; not the body of a deep lake
 *     or the sea) boils away in steam at the rate the heat flux allows ({@link WaterHeating}); mud beside it dries to
 *     dirt, a wet sponge dries, ice melts, snow vanishes.</li>
 * </ul>
 */
public final class TemperatureEffects {
    private TemperatureEffects() {
    }

    /** Stefan's law coefficient (cm² per °C per day, about 0.7² of the bare-ice value for a little snow cover). */
    static final double STEFAN = 6;
    /** Thin ice (cm) that makes a block of ice on the surface; a block of ice (cm, at vertical scale 4). */
    static final double SKIN = 10, BLOCK = 100;
    /** Degree-day melt rates (cm per °C per day): ice, snow. */
    static final double ICE_MELT = 1.5, SNOW_MELT = 2.5;
    /** Snow falls at or below this air temperature (°C); powder snow below this. */
    public static final double SNOW_BELOW = 1, POWDER_BELOW = -15;
    /** Frost (°C below freezing) at which open water freezes anywhere, not only from the shore. */
    static final double HARD_FROST = 3;
    /** No snow or rain where the climate's humidity is below this. */
    static final double DRY = 0.2;
    /** Rain or snow this heavy (mm/h of water) or more settles a snow layer, fills a cauldron... every visit. */
    static final double HEAVY = 2;
    /** Most blocks of ice grown downward in the running world. */
    static final int MAX_ICE = 6;

    private static int tickSpeed(ServerLevel level) {
        return level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
    }

    /** Days between visits of the precipitation pass to one column. */
    static double columnDays(ServerLevel level) {
        int speed = tickSpeed(level);
        return speed <= 0 ? 0 : 48.0 * 256 / speed / TemperatureModel.DAY_TICKS;
    }

    /** Days between random ticks of one block. */
    static double blockDays(ServerLevel level) {
        int speed = tickSpeed(level);
        return speed <= 0 ? 0 : 4096.0 / speed / TemperatureModel.DAY_TICKS;
    }

    private static double blockCm(WorldTemperature t) {
        return BLOCK / t.settings().blocksPerMetre();
    }

    // ---------------------------------------------------------------- the precipitation pass

    /**
     * Replaces vanilla's precipitation pass (ice and snow by biome temperature) at a random column. Returns false where
     * the model doesn't govern, so vanilla's runs.
     */
    public static boolean precipitationTick(ServerLevel level, BlockPos column, RandomSource random) {
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
        WorldTemperature t = WorldTemperature.of(level);
        if (!t.governs(top)) return false;
        BlockPos below = top.below();
        if (!level.isAreaLoaded(below, 1)) return true;
        double days = columnDays(level);
        BlockState belowState = level.getBlockState(below);
        if (isWater(belowState, level.getFluidState(below)) && level.getBrightness(LightLayer.BLOCK, below) < 10) freeze(level, t, below, days, random);
        BlockState topState = level.getBlockState(top);
        double air = Double.NaN;
        if (topState.is(Blocks.POWDER_SNOW)) {
            air = t.airTemperature(top);
            if (air > 0) level.setBlockAndUpdate(top, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4));
        }
        // the planetary weather's rain or snow at this column (settling as often as it is heavy: a layer a visit in 2 mm/h
        // or more), else vanilla's global rain
        double rain = PlanetWeather.rainAt(level, top);
        boolean falls = Double.isNaN(rain) ? level.isRaining() && precipitates(t, top)
                : rain >= PlanetWeather.RAIN_MIN && random.nextDouble() < rain / HEAVY;
        if (falls) {
            if (Double.isNaN(air)) air = t.airTemperature(top);
            Biome.Precipitation kind = air <= SNOW_BELOW ? Biome.Precipitation.SNOW : Biome.Precipitation.RAIN;
            if (kind == Biome.Precipitation.SNOW) snow(level, top, air);
            BlockState under = level.getBlockState(below);
            under.getBlock().handlePrecipitation(under, level, below, kind);
        }
        return true;
    }

    private static boolean isWater(BlockState state, FluidState fluid) {
        return fluid.is(Fluids.WATER) && state.getBlock() instanceof LiquidBlock;
    }

    private static boolean precipitates(WorldTemperature t, BlockPos pos) {
        TemperatureModel.Column c = t.column(pos.getX(), pos.getZ());
        return c == null || c.humidity() >= DRY;
    }

    /** Surface water at {@code pos} freezing over (a source block of water with open sky above). */
    static void freeze(ServerLevel level, WorldTemperature t, BlockPos pos, double days, RandomSource random) {
        TemperatureModel.Water w = t.water(pos.getX(), pos.getY(), pos.getZ());
        double frost = w.freezing() - w.surface();
        if (frost <= 0) return;
        if (frost < HARD_FROST && surroundedByWater(level, pos)) return; // near freezing, ice grows from the edges
        double p = frost * days * STEFAN / (SKIN * SKIN);
        if (random.nextDouble() < p) level.setBlockAndUpdate(pos, Blocks.ICE.defaultBlockState());
    }

    private static boolean surroundedByWater(ServerLevel level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (!level.getFluidState(pos.relative(d)).is(FluidTags.WATER)) return false;
        return true;
    }

    /** Snow settling at {@code pos} (the first block above the ground) in air at {@code air} °C. */
    public static void snow(ServerLevel level, BlockPos pos, double air) {
        if (level.isOutsideBuildHeight(pos.getY()) || level.getBrightness(LightLayer.BLOCK, pos) >= 10) return;
        BlockState state = level.getBlockState(pos);
        int limit = Math.min(8, Math.max(SerilisConfig.temperatureSnowLayers(), level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT)));
        if (state.is(Blocks.SNOW)) {
            int layers = state.getValue(SnowLayerBlock.LAYERS);
            if (layers < limit) {
                BlockState more = state.setValue(SnowLayerBlock.LAYERS, layers + 1);
                Block.pushEntitiesUp(state, more, level, pos);
                level.setBlockAndUpdate(pos, more);
            }
            return;
        }
        if (!state.isAir() || !Blocks.SNOW.defaultBlockState().canSurvive(level, pos)) return;
        BlockState under = level.getBlockState(pos.below());
        boolean oldSnow = under.is(Blocks.SNOW_BLOCK) || under.is(Blocks.SNOW) && under.getValue(SnowLayerBlock.LAYERS) == 8;
        level.setBlockAndUpdate(pos, air < POWDER_BELOW && oldSnow ? Blocks.POWDER_SNOW.defaultBlockState() : Blocks.SNOW.defaultBlockState());
    }

    // ---------------------------------------------------------------- random ticks

    /** An ice block's random tick: melting above the melting point, or the water under it freezing in hard cold. */
    public static void iceTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        WorldTemperature t = WorldTemperature.of(level);
        if (!t.governs(pos)) return;
        double days = blockDays(level);
        boolean salt = t.salty(pos);
        double melt = TemperatureModel.freezing(salt);
        BlockPos above = pos.above();
        BlockState aboveState = level.getBlockState(above);
        double temperature;
        if (aboveState.getFluidState().is(FluidTags.WATER)) temperature = t.water(above.getX(), above.getY(), above.getZ()).surface();
        else if (aboveState.isAir() || !aboveState.isSolidRender()) temperature = t.airTemperature(above);
        else if (aboveState.is(Blocks.ICE)) temperature = Double.NaN; // inside a stack: the top melts first
        else temperature = t.airTemperature(pos);
        if (Double.isNaN(temperature)) {
            if (level.getBlockState(pos.below()).getFluidState().is(FluidTags.WATER)) thicken(level, t, pos, melt, days, random);
            return;
        }
        if (temperature > melt) {
            double p = ICE_MELT * (temperature - melt) * days / blockCm(t);
            if (random.nextDouble() < p) melt(level, pos, state);
        } else {
            thicken(level, t, pos, melt, days, random);
        }
    }

    /** The water under the lowest block of an ice cover at {@code pos} freezes, at Stefan's rate. */
    private static void thicken(ServerLevel level, WorldTemperature t, BlockPos pos, double melt, double days, RandomSource random) {
        BlockPos below = pos.below();
        if (!isWater(level.getBlockState(below), level.getFluidState(below)) || !level.getFluidState(below.below()).is(FluidTags.WATER)) return;
        int thickness = 1;
        BlockPos.MutableBlockPos m = pos.mutable();
        while (thickness <= MAX_ICE && level.getBlockState(m.move(Direction.UP)).is(Blocks.ICE)) thickness++;
        if (thickness >= MAX_ICE) return;
        double frost = melt - t.airTemperature(m); // the air over the ice cover's top
        if (frost <= 0) return;
        double h = thickness * blockCm(t);
        double grow = STEFAN * frost / (2 * h) * days; // cm in the time since the last tick
        if (random.nextDouble() < grow / blockCm(t)) level.setBlockAndUpdate(below, Blocks.ICE.defaultBlockState());
    }

    private static void melt(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlockAndUpdate(pos, IceBlock.meltsInto());
        level.neighborChanged(pos, IceBlock.meltsInto().getBlock(), null);
        level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(state));
    }

    /** A snow layer's random tick: melting above 0 °C, a layer at a time. */
    public static void snowTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        WorldTemperature t = WorldTemperature.of(level);
        if (!t.governs(pos)) return;
        double air = t.airTemperature(pos);
        if (air <= 0) return;
        double layerCm = BLOCK / 8 / t.settings().blocksPerMetre();
        if (random.nextDouble() >= SNOW_MELT * air * blockDays(level) / layerCm) return;
        int layers = state.getValue(SnowLayerBlock.LAYERS);
        if (layers > 1) level.setBlockAndUpdate(pos, state.setValue(SnowLayerBlock.LAYERS, layers - 1));
        else {
            level.removeBlock(pos, false);
            level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(state));
        }
    }

    /** Lava's temperature (°C), the default for {@link #heatTick(ServerLevel, BlockPos, RandomSource)}. */
    public static final double LAVA_C = 1150;
    /** A magma block's temperature (°C; as the heat field has it). */
    public static final double MAGMA_BLOCK_C = 900;

    /** A lava block's random tick (see {@link #heatTick(ServerLevel, BlockPos, RandomSource, double)}). */
    public static void heatTick(ServerLevel level, BlockPos pos, RandomSource random) {
        heatTick(level, pos, random, LAVA_C);
    }

    /**
     * A hot block's random tick (lava, molten rock, a magma block, crystal mush), its surface at {@code sourceC}:
     * <ul>
     *     <li>the water beside it heats ({@link WaterHeating}): at the boil where it touches, a plume above it warming
     *     the water up to {@link WaterHeating#REACH} blocks over it (the temperature model's water there, so
     *     organisms, the water's chemistry and the probe feel it);</li>
     *     <li>where that water's surface lies within reach (a puddle, a trickle, a shallow pool; not the body of a
     *     deep lake or the sea), the top block boils off in steam at the rate the heat flux allows;</li>
     *     <li>one random neighbour feels the rest of its heat: mud dries to dirt, a wet sponge dries, ice melts, snow
     *     vanishes.</li>
     * </ul>
     */
    public static void heatTick(ServerLevel level, BlockPos pos, RandomSource random, double sourceC) {
        WorldTemperature t = WorldTemperature.of(level);
        if (!t.governs(pos)) return;
        double seconds = blockDays(level) * 86400;
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (d == Direction.DOWN || !level.isLoaded(n)) continue; // (heat rises: water under it is barely stirred)
            BlockState s = level.getBlockState(n);
            if (isBoilable(s)) heatWater(level, t, n, sourceC, seconds, random);
        }
        BlockPos n = pos.relative(Direction.getRandom(random));
        if (!level.isLoaded(n)) return;
        BlockState s = level.getBlockState(n);
        BlockState after;
        if (s.is(Blocks.MUD)) after = Blocks.DIRT.defaultBlockState();
        else if (s.is(Blocks.WET_SPONGE)) after = Blocks.SPONGE.defaultBlockState();
        else if (s.is(Blocks.ICE) || s.is(Blocks.FROSTED_ICE)) after = Blocks.WATER.defaultBlockState();
        else if (s.is(Blocks.SNOW) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.SNOW_BLOCK)) after = Blocks.AIR.defaultBlockState();
        else return;
        level.setBlockAndUpdate(n, after);
        steam(level, n, random);
    }

    /** Water a hot block can heat and boil off: water blocks and bubble columns (water over a magma block). */
    static boolean isBoilable(BlockState state) {
        return state.getFluidState().is(FluidTags.WATER) && (state.getBlock() instanceof LiquidBlock || state.is(Blocks.BUBBLE_COLUMN));
    }

    /** The water at {@code n}, beside a hot block, heated: its plume warmed and its surface, if within reach, boiled. */
    private static void heatWater(ServerLevel level, WorldTemperature t, BlockPos n, double sourceC, double seconds, RandomSource random) {
        BlockPos.MutableBlockPos m = n.mutable();
        int above = 0;
        boolean open = false;
        while (true) {
            double ambient = t.modelWater(m.getX(), m.getY(), m.getZ()).total();
            t.heat(m, WaterHeating.plume(ambient, above));
            BlockState next = level.getBlockState(m.move(Direction.UP));
            if (above < WaterHeating.REACH && isBoilable(next)) {
                above++;
                continue;
            }
            open = next.isAir();
            m.move(Direction.DOWN);
            break;
        }
        if (!open) return; // under a lid, or the body of deep water: the heat stays in the water
        double ambient = t.modelWater(m.getX(), m.getY(), m.getZ()).total();
        double chance = WaterHeating.boilChance(sourceC, ambient, above, seconds, 1 / t.settings().blocksPerMetre());
        if (random.nextDouble() >= chance) return;
        BlockPos surface = m.immutable();
        level.setBlockAndUpdate(surface, Blocks.AIR.defaultBlockState());
        steam(level, surface, random);
    }

    private static void steam(ServerLevel level, BlockPos pos, RandomSource random) {
        level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.02);
        level.playSound(null, pos, net.github.claraworlddom.serilis.common.ModSounds.LAVA.get("hiss").get(), SoundSource.BLOCKS, 0.5F,
                0.9F + (random.nextFloat() - random.nextFloat()) * 0.2F);
    }
}
