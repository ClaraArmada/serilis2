package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Reach checks against entities across the seam of a wrapping level use the nearest copy (see {@link WorldWrap}). */
@Mixin(Player.class)
public abstract class PlayerWrapMixin {
    @Unique
    private AABB serilis$nearest(AABB box) {
        Player self = (Player) (Object) this;
        int width = WorldWrap.width(self.level());
        if (width == 0) return box;
        double centre = (box.minX + box.maxX) / 2;
        double shift = WorldWrap.nearest(centre, self.getX(), width) - centre;
        return shift == 0 ? box : box.move(shift, 0, 0);
    }

    @ModifyVariable(method = "isWithinEntityInteractionRange(Lnet/minecraft/world/phys/AABB;D)Z", at = @At("HEAD"), argsOnly = true)
    private AABB serilis$interactionAcrossSeam(AABB box) {
        return serilis$nearest(box);
    }

    @ModifyVariable(method = "isWithinAttackRange", at = @At("HEAD"), argsOnly = true)
    private AABB serilis$attackAcrossSeam(AABB box) {
        return serilis$nearest(box);
    }
}
