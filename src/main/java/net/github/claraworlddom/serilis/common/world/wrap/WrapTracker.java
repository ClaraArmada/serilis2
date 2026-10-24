package net.github.claraworlddom.serilis.common.world.wrap;

/**
 * Added to chunk ticket trackers by a mixin: when set, the ticket distance field is periodic east-west, so tickets
 * near the seam reach the chunks across it and never the (non-existent) chunks past it.
 */
public interface WrapTracker {
    void serilis$setWrapWidth(int width);
}
