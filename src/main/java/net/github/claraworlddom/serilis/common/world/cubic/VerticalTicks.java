package net.github.claraworlddom.serilis.common.world.cubic;

import net.minecraft.core.BlockPos;
import java.util.function.Predicate;
import java.util.function.LongSupplier;

/** Installs cube activity on a block/fluid scheduler while preserving the original scheduled-tick metadata. */
public interface VerticalTicks {
    void serilis$setActivity(Predicate<BlockPos> active, LongSupplier clock);
}
