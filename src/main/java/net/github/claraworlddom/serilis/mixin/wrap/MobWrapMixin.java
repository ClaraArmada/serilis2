package net.github.claraworlddom.serilis.mixin.wrap;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Melee reach on a wrapping server level is checked against the nearest copy of the target (see {@link WorldWrap}). */
@Mixin(Mob.class)
public abstract class MobWrapMixin {
    @ModifyExpressionValue(method = "isWithinMeleeAttackRange", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getHitbox()Lnet/minecraft/world/phys/AABB;"))
    private AABB serilis$hitboxAcrossSeam(AABB hitbox) {
        Mob self = (Mob) (Object) this;
        int width = WorldWrap.width(self.level());
        if (width == 0) return hitbox;
        double centre = (hitbox.minX + hitbox.maxX) / 2, shift = WorldWrap.nearest(centre, self.getX(), width) - centre;
        return shift == 0 ? hitbox : hitbox.move(shift, 0, 0);
    }
}
