package net.github.claraworlddom.serilis.mixin;

import net.github.claraworlddom.serilis.common.world.RandomTickSections;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Caches whether a chunk has anything to random-tick (see {@link RandomTickSections}). */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin implements RandomTickSections {
    @Unique
    private long serilis$randomTickCheckedAt = Long.MIN_VALUE;
    @Unique
    private boolean serilis$anyRandomTicking = true;

    @Override
    public boolean serilis$anyRandomTicking(long gameTime) {
        if (gameTime - serilis$randomTickCheckedAt >= REFRESH_TICKS || gameTime < serilis$randomTickCheckedAt) {
            serilis$anyRandomTicking = RandomTickSections.scan((LevelChunk) (Object) this);
            serilis$randomTickCheckedAt = gameTime;
        }
        return serilis$anyRandomTicking;
    }
}
