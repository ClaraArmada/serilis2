package net.github.claraworlddom.serilis.common.world.wrap;

/**
 * Added to the server's per-player game packet listener by a mixin: moves the positions it validates movement against,
 * when the player is moved across the seam (see {@link WorldWrap}).
 */
public interface WrapConnection {
    void serilis$shiftX(double dx);
}
