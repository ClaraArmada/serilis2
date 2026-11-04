package net.github.claraworlddom.serilis.mixin;

import net.github.claraworlddom.serilis.common.world.cubic.VerticalTicks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.LongSupplier;

@Mixin(LevelTicks.class)
public abstract class VerticalLevelTicksMixin<T> implements VerticalTicks {
    @Unique private Predicate<BlockPos> serilis$active;
    @Unique private LongSupplier serilis$clock;
    @Shadow public abstract void schedule(ScheduledTick<T> tick);

    @Override public void serilis$setActivity(Predicate<BlockPos> active, LongSupplier clock) {
        serilis$active=active; serilis$clock=clock;
    }

    @WrapOperation(method="runCollectedTicks",at=@At(value="INVOKE",target="Ljava/util/function/BiConsumer;accept(Ljava/lang/Object;Ljava/lang/Object;)V"))
    private void serilis$deferInactive(BiConsumer<BlockPos,T> output,Object pos,Object type,Operation<Void> original,
            @Local ScheduledTick<T> entry) {
        if(serilis$active==null || serilis$active.test(entry.pos())) original.call(output,pos,type);
        else schedule(new ScheduledTick<>(entry.type(),entry.pos(),serilis$clock.getAsLong()+20,entry.priority(),entry.subTickOrder()));
    }
}
