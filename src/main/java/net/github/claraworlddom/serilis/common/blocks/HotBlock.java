package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.common.world.HotWaterFx;
import net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A hot solid: crystal mush (mostly crystallised magma with melt between the crystals). Standing on it burns (like
 * magma blocks) unless sneaking. Hydrothermal steam is not a block: it comes from where a vent is (see
 * {@code HydrothermalActivity}). Where it is bared to water, it heats and boils it like other hot blocks
 * ({@link TemperatureEffects#heatTick}) and bubbles and steams ({@link HotWaterFx}); sealed in rock (nearly all of it),
 * its random tick costs one look at a neighbour.
 */
public class HotBlock extends Block {
    private final float floorDamage;
    /** Its temperature (°C): crystal mush is at its composition's solidus. */
    private final double temperature;

    public HotBlock(float floorDamage, Properties properties) {
        this(floorDamage, 900, properties);
    }

    public HotBlock(float floorDamage, double temperature, Properties properties) {
        super(properties);
        this.floorDamage = floorDamage;
        this.temperature = temperature;
    }

    public double temperature() {
        return temperature;
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (floorDamage > 0 && !entity.isSteppingCarefully() && entity instanceof LivingEntity && level instanceof ServerLevel server) {
            entity.hurtServer(server, server.damageSources().hotFloor(), floorDamage);
        }
        super.stepOn(level, pos, state, entity);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // sealed in rock: nothing to heat (one look, at the random neighbour its heat would reach)
        if (level.getBlockState(pos.relative(Direction.getRandom(random))).isSolidRender()) return;
        TemperatureEffects.heatTick(level, pos, random, temperature);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        HotWaterFx.animate(level, pos, random, temperature, false);
    }
}
