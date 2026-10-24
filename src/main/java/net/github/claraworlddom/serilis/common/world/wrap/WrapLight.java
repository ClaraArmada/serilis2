package net.github.claraworlddom.serilis.common.world.wrap;

/** Added to light engines by a mixin: maps a block node past the seam of a wrapping level to its canonical copy. */
public interface WrapLight {
    long serilis$canonicalNode(long node);
}
