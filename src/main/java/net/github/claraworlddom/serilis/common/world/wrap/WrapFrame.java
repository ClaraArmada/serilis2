package net.github.claraworlddom.serilis.common.world.wrap;

/**
 * Added to server players by a mixin: the player's client frame (see {@link WorldWrap}), in widths. The client sees
 * canonical x as {@code x + frame * width}.
 */
public interface WrapFrame {
    int serilis$frame();

    void serilis$setFrame(int frame);
}
