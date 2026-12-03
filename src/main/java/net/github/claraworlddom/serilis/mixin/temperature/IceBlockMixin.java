package net.github.claraworlddom.serilis.mixin.temperature;

import net.github.claraworlddom.serilis.common.world.temperature.TemperatureEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ice melts and thickens by the temperature model (vanilla's melting by block light stays). */
@Mixin(IceBlock.class)
public abstract class IceBlockMixin {
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void serilis$temperature(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        TemperatureEffects.iceTick(state, level, pos, random);
        if (!level.getBlockState(pos).is(state.getBlock())) ci.cancel(); // melted
    }
}
