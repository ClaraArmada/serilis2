package net.github.claraworlddom.serilis.mixin.weather;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Vanilla's choice of where lightning strikes near a position (lightning rods, then living things in the open, then the ground). */
@Mixin(ServerLevel.class)
public interface ServerLevelWeatherInvoker {
    @Invoker("findLightningTargetAround")
    BlockPos serilis$findLightningTargetAround(BlockPos pos);
}
