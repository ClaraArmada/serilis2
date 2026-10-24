package net.github.claraworlddom.serilis.common.world;

import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Added to level chunks by a mixin: whether any section of the chunk has randomly ticking blocks or fluids, refreshed
 * at most once per {@link #REFRESH_TICKS}. Random ticking walks every section of every loaded chunk every tick; in a
 * world ~190 sections tall where almost nothing random-ticks, that walk was a large share of the server tick.
 */
public interface RandomTickSections {
    /** How often the answer is refreshed, in game ticks (a new random-ticking block waits at most this long). */
    int REFRESH_TICKS = 20;

    boolean serilis$anyRandomTicking(long gameTime);

    /** Walks the sections (what vanilla does every tick). */
    static boolean scan(LevelChunk chunk) {
        for (LevelChunkSection section : chunk.getSections()) {
            if (section.isRandomlyTicking()) return true;
        }
        return false;
    }
}
