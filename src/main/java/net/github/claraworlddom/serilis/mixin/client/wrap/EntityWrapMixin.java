package net.github.claraworlddom.serilis.mixin.client.wrap;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.github.claraworlddom.serilis.client.wrap.ClientWrap;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Entities spawned by the server appear at the copy of their position nearest the player (see {@link ClientWrap}). */
@Mixin(Entity.class)
public abstract class EntityWrapMixin {
    @ModifyExpressionValue(method = "recreateFromPacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundAddEntityPacket;getX()D"))
    private double serilis$spawnX(double x) {
        return ClientWrap.x(x);
    }
}
