package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.WrapFrame;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Stores the player's client frame (see {@link net.github.claraworlddom.serilis.common.world.wrap.WorldWrap}). */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerWrapMixin implements WrapFrame {
    @Unique
    private int serilis$frame;

    @Override
    public int serilis$frame() {
        return serilis$frame;
    }

    @Override
    public void serilis$setFrame(int frame) {
        serilis$frame = frame;
    }
}
