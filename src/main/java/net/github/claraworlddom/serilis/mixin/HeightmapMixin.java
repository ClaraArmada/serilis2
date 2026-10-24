package net.github.claraworlddom.serilis.mixin;

import net.github.claraworlddom.serilis.common.world.TerrainHeightmaps;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/**
 * Skips re-deriving heightmaps that the terrain generator already filled exactly (see {@link TerrainHeightmaps}).
 * Only for chunks it marked, and only when every requested heightmap is present; anything else is primed as usual.
 */
@Mixin(Heightmap.class)
public abstract class HeightmapMixin {
    @Inject(method = "primeHeightmaps", at = @At("HEAD"), cancellable = true)
    private static void serilis$skipFinalHeightmaps(ChunkAccess chunk, Set<Heightmap.Types> types, CallbackInfo ci) {
        if (!(chunk instanceof TerrainHeightmaps marked) || !marked.serilis$heightmapsFinal()) return;
        for (Heightmap.Types type : types) {
            if (!chunk.hasPrimedHeightmap(type)) return;
        }
        ci.cancel();
    }
}
