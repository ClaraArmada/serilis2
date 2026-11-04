package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.ServerWrap;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wrapping levels (see {@link WorldWrap}): set up on construction; entities that tick their way over the seam are moved
 * to the other side (players move when their movement arrives), and new entities placed past it start canonical.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelWrapMixin {
    /** Login waits for entities in a square around spawn; its seam-side keys must match canonical entity storage. */
    @ModifyVariable(method = "areEntitiesLoaded", at = @At("HEAD"), argsOnly = true)
    private long serilis$canonicalEntityLoad(long key) {
        int width = WorldWrap.width((ServerLevel) (Object) this);
        return width == 0 ? key : ChunkPos.pack(WorldWrap.wrapChunk(ChunkPos.getX(key), width), ChunkPos.getZ(key));
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void serilis$initWrap(CallbackInfo ci) {
        ServerWrap.init((ServerLevel) (Object) this);
    }

    @Inject(method = "tickNonPassenger", at = @At("TAIL"))
    private void serilis$wrapTickedEntity(Entity entity, CallbackInfo ci) {
        if (!(entity instanceof ServerPlayer) && !entity.isRemoved()) ServerWrap.wrapIfOutside(entity);
    }

    @Inject(method = "addFreshEntity", at = @At("HEAD"))
    private void serilis$wrapNewEntity(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!(entity instanceof ServerPlayer)) ServerWrap.wrapIfOutside(entity);
    }
}
