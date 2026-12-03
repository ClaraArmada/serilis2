package net.github.claraworlddom.serilis.common.fluids;

import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.InsideBlockEffectType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;

/**
 * Molten rock: Serilis's own melt, separate from vanilla lava so its behaviour carries no vanilla assumptions. One
 * fluid for every composition: each state carries its {@link #COMPOSITION} and a {@link #HEAT} step, and buckets carry
 * both as a data component ({@link MoltenContents}).
 * <ul>
 *     <li><b>Composition</b> sets how it flows (silica-rich melt is slow and stops short) and what it freezes into.
 *     Vanilla asks a fluid for its flow step, spread distance and drop-off without saying which state, so these are
 *     read from the state being ticked.</li>
 *     <li><b>Heat</b> sets its colour and light, slows its flow as it cools, and decides when it freezes. Flowing
 *     melt takes the heat and composition of the hottest melt feeding it.</li>
 *     <li>Its temperature lives in the shared heat field ({@code HeatField}): it heats what it touches and loses heat by
 *     its surroundings (fast to water, slowly to air, very slowly to rock), lingers near its solidus while it
 *     crystallises, and freezes into a rock that depends on its composition and cooling rate. The heat step shows that
 *     temperature (and is where melt from before the shared field takes its temperature from).</li>
 * </ul>
 */
public abstract class MoltenRockFluid extends BaseFlowingFluid {
    public static final EnumProperty<MoltenComposition> COMPOSITION = EnumProperty.create("composition", MoltenComposition.class);
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, MagmaComposition.HEAT_STEPS - 1);
    private static final Direction[] FEEDERS = {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
    /** The composition of the melt being ticked, for vanilla's state-blind flow queries. */
    private static final ThreadLocal<MagmaComposition> TICKING = new ThreadLocal<>();

    protected MoltenRockFluid(Properties properties) {
        super(properties);
    }

    public static MagmaComposition composition(FluidState state) {
        return state.hasProperty(COMPOSITION) ? state.getValue(COMPOSITION).magma() : MoltenComposition.DEFAULT.magma();
    }

    @Override
    protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
        super.createFluidStateDefinition(builder);
        builder.add(COMPOSITION, HEAT);
    }

    private static MagmaComposition ticking() {
        MagmaComposition c = TICKING.get();
        return c == null ? MoltenComposition.DEFAULT.magma() : c;
    }

    @Override
    public void tick(ServerLevel level, BlockPos pos, BlockState blockState, FluidState fluidState) {
        MagmaComposition previous = TICKING.get();
        TICKING.set(composition(fluidState));
        try {
            super.tick(level, pos, blockState, fluidState);
        } finally {
            TICKING.set(previous);
        }
    }

    @Override
    public int getTickDelay(LevelReader level) {
        return ticking().tickDelay;
    }

    @Override
    protected int getSlopeFindDistance(LevelReader level) {
        return ticking().slopeFind;
    }

    @Override
    protected int getDropOff(LevelReader level) {
        return ticking().dropOff;
    }

    /**
     * New melt takes the heat and composition of the hottest melt feeding it: from above, a source beside it, or
     * deeper flowing melt beside it. Only melt upstream counts, so two flowing blocks cannot keep each other hot once
     * their source cools.
     */
    @Override
    protected FluidState getNewLiquid(ServerLevel level, BlockPos pos, BlockState state) {
        FluidState result = super.getNewLiquid(level, pos, state);
        if (!isSame(result.getType())) return result;
        FluidState feeder = null;
        BlockPos feederPos = null;
        for (Direction d : FEEDERS) {
            FluidState neighbour = level.getFluidState(pos.relative(d));
            if (!isSame(neighbour.getType())) continue;
            if (d == Direction.UP || neighbour.isSource() || neighbour.getAmount() > result.getAmount()) {
                if (feeder == null || neighbour.getValue(HEAT) > feeder.getValue(HEAT)) {
                    feeder = neighbour;
                    feederPos = pos.relative(d);
                }
            }
        }
        if (feeder == null) return result;
        // it carries its feeder's exact temperature into the heat field
        double t = net.github.claraworlddom.serilis.common.world.HeatField.of(level).temperatureAt(feederPos);
        if (!Double.isNaN(t)) net.github.claraworlddom.serilis.common.world.HeatField.of(level).pendingTemperature(pos, t);
        return result.setValue(HEAT, feeder.getValue(HEAT)).setValue(COMPOSITION, feeder.getValue(COMPOSITION));
    }

    /** Cooler, stiffer melt advances more slowly. */
    @Override
    protected int getSpreadDelay(Level level, BlockPos pos, FluidState oldState, FluidState newState) {
        FluidState state = isSame(newState.getType()) ? newState : oldState;
        if (!isSame(state.getType())) return getTickDelay(level);
        MagmaComposition c = composition(state);
        return (int) Math.round(c.tickDelay * c.coolingSlowdown(state.getValue(HEAT)));
    }

    /** Nothing displaces melt from above; water meeting it freezes it instead (see {@link MoltenRockBlock}). */
    @Override
    protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, Fluid fluid, Direction direction) {
        return false;
    }

    @Override
    protected boolean isRandomlyTicking() {
        return true;
    }

    /**
     * Melt the heat field doesn't know yet (placed before it existed, or met again after a reload) joins it, starting
     * from its heat step's temperature.
     */
    @Override
    protected void randomTick(ServerLevel level, BlockPos pos, FluidState state, RandomSource random) {
        net.github.claraworlddom.serilis.common.world.HeatField.of(level).meet(pos);
        net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects.heatTick(level, pos, random,
                composition(state).temperature(state.getValue(HEAT))); // heats and boils water, dries mud
    }

    @Override
    public void animateTick(Level level, BlockPos pos, FluidState state, RandomSource random) {
        // against water: hiss, bubbles, steam, spatter (HotWaterFx)
        net.github.claraworlddom.serilis.common.world.HotWaterFx.animate(level, pos, random, composition(state).temperature(state.getValue(HEAT)), true);
        BlockPos above = pos.above();
        if (!level.getBlockState(above).isAir()) return;
        int heat = state.getValue(HEAT);
        if (random.nextInt(140 - 25 * heat) == 0) {
            double x = pos.getX() + random.nextDouble(), z = pos.getZ() + random.nextDouble();
            level.addParticle(ParticleTypes.LAVA, x, pos.getY() + 1.0, z, 0, 0, 0);
            level.playLocalSound(x, pos.getY() + 1.0, z, SoundEvents.LAVA_POP, SoundSource.AMBIENT, 0.15F + random.nextFloat() * 0.2F,
                    0.8F + random.nextFloat() * 0.15F, false);
        }
        if (random.nextInt(260) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.LAVA_AMBIENT, SoundSource.AMBIENT,
                    0.15F + random.nextFloat() * 0.15F, 0.7F + random.nextFloat() * 0.2F, false);
        }
    }

    /** Sets entities alight and burns them, harder the hotter the melt. */
    @Override
    protected void entityInside(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects) {
        FluidState state = level.getFluidState(pos);
        int heat = isSame(state.getType()) ? state.getValue(HEAT) : 0;
        effects.apply(InsideBlockEffectType.CLEAR_FREEZE);
        effects.apply(InsideBlockEffectType.LAVA_IGNITE);
        effects.runAfter(InsideBlockEffectType.LAVA_IGNITE, e -> {
            if (!e.fireImmune() && e.level() instanceof ServerLevel server) e.hurtServer(server, server.damageSources().lava(), 2.0F + heat);
        });
    }

    @Override
    protected BlockState createLegacyBlock(FluidState state) {
        return super.createLegacyBlock(state).setValue(MoltenRockBlock.COMPOSITION, state.getValue(COMPOSITION))
                .setValue(MoltenRockBlock.HEAT, state.getValue(HEAT));
    }

    public static class Source extends MoltenRockFluid {
        public Source(Properties properties) {
            super(properties);
            registerDefaultState(getStateDefinition().any().setValue(COMPOSITION, MoltenComposition.DEFAULT)
                    .setValue(HEAT, MagmaComposition.HEAT_STEPS - 1));
        }

        @Override
        public int getAmount(FluidState state) {
            return 8;
        }

        @Override
        public boolean isSource(FluidState state) {
            return true;
        }
    }

    public static class Flowing extends MoltenRockFluid {
        public Flowing(Properties properties) {
            super(properties);
            registerDefaultState(getStateDefinition().any().setValue(LEVEL, 7).setValue(COMPOSITION, MoltenComposition.DEFAULT)
                    .setValue(HEAT, MagmaComposition.HEAT_STEPS - 1));
        }

        @Override
        protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
            super.createFluidStateDefinition(builder);
            builder.add(LEVEL);
        }

        @Override
        public int getAmount(FluidState state) {
            return state.getValue(LEVEL);
        }

        @Override
        public boolean isSource(FluidState state) {
            return false;
        }
    }
}
