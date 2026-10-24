package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * On a wrapping server level (see {@link WorldWrap}) distances between entities, and the push between two touching
 * ones, are measured to the nearest copy, across the seam where that is shorter: mobs see, follow and push past it.
 */
@Mixin(Entity.class)
public abstract class EntityDistanceWrapMixin {
    @Unique
    private int serilis$width() {
        return WorldWrap.width(((Entity) (Object) this).level());
    }

    @Unique
    private double serilis$near(double x) {
        int width = serilis$width();
        return width == 0 ? x : WorldWrap.nearest(x, ((Entity) (Object) this).getX(), width);
    }

    @ModifyVariable(method = "distanceToSqr(DDD)D", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double serilis$distanceAcrossSeam(double x) {
        return serilis$near(x);
    }

    @ModifyVariable(method = "distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D", at = @At("HEAD"), argsOnly = true)
    private Vec3 serilis$distanceToPosAcrossSeam(Vec3 pos) {
        double x = serilis$near(pos.x);
        return x == pos.x ? pos : new Vec3(x, pos.y, pos.z);
    }

    @Redirect(method = "distanceTo(Lnet/minecraft/world/entity/Entity;)F", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getX()D"))
    private double serilis$distanceToEntityAcrossSeam(Entity entity) {
        return entity == (Object) this ? entity.getX() : serilis$near(entity.getX());
    }

    // the push direction: the other entity's offset, the short way round
    @ModifyVariable(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("STORE"), ordinal = 0)
    private double serilis$pushAcrossSeam(double xa) {
        int width = serilis$width();
        return width == 0 ? xa : WorldWrap.delta(0, xa, width);
    }
}
