package net.github.claraworlddom.serilis.mixin;

import net.github.claraworlddom.serilis.common.world.TerrainHeightmaps;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Lets {@link net.github.claraworlddom.serilis.common.world.SLChunkGenerator} mark a chunk's heightmaps as final. */
@Mixin(ProtoChunk.class)
public abstract class ProtoChunkMixin implements TerrainHeightmaps {
    @Unique
    private volatile boolean serilis$heightmapsFinal;

    @Override
    public boolean serilis$heightmapsFinal() {
        return serilis$heightmapsFinal;
    }

    @Override
    public void serilis$markHeightmapsFinal() {
        serilis$heightmapsFinal = true;
    }
}
