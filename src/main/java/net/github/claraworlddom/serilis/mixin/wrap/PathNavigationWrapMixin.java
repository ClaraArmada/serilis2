package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.HashSet;
import java.util.Set;

/**
 * Paths on a wrapping server level lead to the nearest copy of their target, across the seam where that is shorter
 * (the blocks past the seam are read from the other side). A mob moved across the seam drops its path and plans again.
 */
@Mixin(PathNavigation.class)
public abstract class PathNavigationWrapMixin {
    @Shadow
    @Final
    protected Mob mob;

    @ModifyVariable(method = "createPath(Ljava/util/Set;IZIF)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"), argsOnly = true)
    private Set<BlockPos> serilis$targetsAcrossSeam(Set<BlockPos> targets) {
        int width = WorldWrap.width(mob.level());
        if (width == 0) return targets;
        Set<BlockPos> near = null;
        for (BlockPos target : targets) {
            int x = WorldWrap.nearest(target.getX(), mob.getX(), width);
            if (x == target.getX() && near == null) continue;
            if (near == null) {
                near = new HashSet<>();
                for (BlockPos before : targets) {
                    if (before == target) break;
                    near.add(before);
                }
            }
            near.add(new BlockPos(x, target.getY(), target.getZ()));
        }
        return near == null ? targets : near;
    }
}
