package net.github.claraworlddom.serilis.common.world.cubic;

import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.github.claraworlddom.serilis.mixin.ServerChunkCacheAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;

/** Vertical simulation filtering inside vanilla's horizontal ticket range; never loads cubes to answer a query. */
public final class SectionSimulation {
    private SectionSimulation() {}

    public static boolean active(ServerLevel level, BlockPos pos) {
        return active(level, pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
    }

    public static boolean active(ServerLevel level, int sx, int sy, int sz) {
        int vertical = SerilisConfig.verticalSimulationDistance();
        if (vertical == 0 || !(level.getChunkSource().getGenerator() instanceof SLChunkGenerator) || level.players().isEmpty()) return true;
        if (((ServerChunkCacheAccessor) level.getChunkSource()).serilis$tickets().getForceLoadedChunks().contains(ChunkPos.pack(sx, sz))
                || ForcedChunkManager.hasForcedChunks(level)) return true;
        int horizontal = level.getServer().getPlayerList().getSimulationDistance() + 1;
        int period = WorldWrap.width(level);
        for (var player : level.players()) {
            if (player.isSpectator()) continue;
            int px = player.blockPosition().getX() >> 4, py = player.blockPosition().getY() >> 4, pz = player.blockPosition().getZ() >> 4;
            int nearX = WorldWrap.nearestChunk(sx, px, period);
            if (Math.abs(nearX - px) <= horizontal && Math.abs(sz - pz) <= horizontal && Math.abs(sy - py) <= vertical) return true;
        }
        return false;
    }
}
