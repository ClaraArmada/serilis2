package net.github.claraworlddom.serilis.common.world.wrap;

/** Added to levels by a mixin: the east-west wrap period (see {@link WorldWrap}), 0 for levels that don't wrap. */
public interface WrappingLevel {
    int serilis$wrapWidth();

    void serilis$setWrapWidth(int width);
}
