package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Entity tracking range across the seam of a wrapping level: the distance to the nearest copy (see {@link WorldWrap}). */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityWrapMixin {
    @Shadow
    @Final
    private Entity entity;

    @Redirect(method = "updatePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 serilis$wrappedDelta(Vec3 playerPos, Vec3 entityPos) {
        int width = WorldWrap.width(entity.level());
        if (width == 0) return playerPos.subtract(entityPos);
        return new Vec3(WorldWrap.delta(entityPos.x, playerPos.x, width), playerPos.y - entityPos.y, playerPos.z - entityPos.z);
    }
}
