package net.github.claraworlddom.serilis.mixin.temperature;

import net.github.claraworlddom.serilis.common.world.HotWaterFx;
import net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Magma blocks are hot (900 °C, as the heat field has them): they random-tick, heating and boiling the water beside
 * and over them ({@link TemperatureEffects#heatTick}), and bubble and steam under and over water ({@link HotWaterFx}).
 * Their vanilla bubble columns stay.
 */
@Mixin(MagmaBlock.class)
public abstract class MagmaBlockMixin extends Block {
    private MagmaBlockMixin(Properties properties) {
        super(properties);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        TemperatureEffects.heatTick(level, pos, random, TemperatureEffects.MAGMA_BLOCK_C);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        super.animateTick(state, level, pos, random);
        HotWaterFx.animate(level, pos, random, TemperatureEffects.MAGMA_BLOCK_C, false);
    }
}
