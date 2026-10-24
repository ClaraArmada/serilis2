package net.github.claraworlddom.serilis.common.world;

/**
 * Added to proto chunks by a mixin: marks a chunk whose final heightmaps were filled exactly by
 * {@link SLChunkGenerator} straight from its column profiles. Vanilla then skips re-deriving them by scanning every
 * column block by block (through hundreds of blocks of ocean in a tall world), which was the largest single cost of
 * generating a chunk.
 */
public interface TerrainHeightmaps {
    boolean serilis$heightmapsFinal();

    void serilis$markHeightmapsFinal();
}
