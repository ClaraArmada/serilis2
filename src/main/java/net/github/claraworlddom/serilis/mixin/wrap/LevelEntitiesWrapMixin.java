package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.util.Continuation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Predicate;

/**
 * Entity area queries on a wrapping server level (see {@link WorldWrap}) look across the seam: a box reaching past one
 * edge also searches its copy at the other edge. Picking up items, pushing, targeting and the like then find entities
 * on the other side (distances to them are measured across the seam by {@code EntityDistanceWrapMixin}).
 */
@Mixin(Level.class)
public abstract class LevelEntitiesWrapMixin {
    @Shadow
    protected abstract LevelEntityGetter<Entity> getEntities();

    /** How far to move a box to reach its copy across the seam, or 0 if it doesn't reach past an edge. */
    @Unique
    private double serilis$seamShift(AABB box) {
        int width = WorldWrap.width((Level) (Object) this);
        if (width == 0) return 0;
        if (box.maxX >= width - (width >> 1)) return -width;
        if (box.minX < -(width >> 1)) return width;
        return 0;
    }

    @Inject(method = "getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",
            at = @At("RETURN"))
    private void serilis$entitiesAcrossSeam(Entity except, AABB box, Predicate<? super Entity> selector, CallbackInfoReturnable<List<Entity>> cir) {
        double shift = serilis$seamShift(box);
        if (shift == 0) return;
        List<Entity> output = cir.getReturnValue();
        getEntities().get(box.move(shift, 0, 0), entity -> {
            if (entity != except && selector.test(entity) && !output.contains(entity)) output.add(entity);
        });
    }

    @Inject(method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V",
            at = @At("RETURN"))
    private <T extends Entity> void serilis$typedEntitiesAcrossSeam(EntityTypeTest<Entity, T> type, AABB box, Predicate<? super T> selector,
                                                                   List<? super T> output, int maxResults, CallbackInfo ci) {
        double shift = serilis$seamShift(box);
        if (shift == 0 || output.size() >= maxResults) return;
        getEntities().get(type, box.move(shift, 0, 0), entity -> {
            if (selector.test(entity) && !output.contains(entity)) {
                output.add(entity);
                if (output.size() >= maxResults) return Continuation.ABORT;
            }
            return Continuation.CONTINUE;
        });
    }
}
