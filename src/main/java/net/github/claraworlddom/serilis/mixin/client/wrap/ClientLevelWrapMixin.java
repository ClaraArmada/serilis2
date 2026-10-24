package net.github.claraworlddom.serilis.mixin.client.wrap;

import net.github.claraworlddom.serilis.client.wrap.ClientWrap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Block changes from the server (single and per-section) land on the copy nearest the player (see {@link ClientWrap}). */
@Mixin(ClientLevel.class)
public abstract class ClientLevelWrapMixin {
    @ModifyVariable(method = "setServerVerifiedBlockState", at = @At("HEAD"), argsOnly = true)
    private BlockPos serilis$nearestCopy(BlockPos pos) {
        return ClientWrap.pos(pos);
    }
}
