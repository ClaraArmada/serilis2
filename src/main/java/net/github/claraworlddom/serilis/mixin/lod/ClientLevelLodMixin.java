package net.github.claraworlddom.serilis.mixin.lod;

import net.github.claraworlddom.serilis.client.lod.LodManager;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Blocks changing in a chunk mean distant terrain should look at that chunk again (after things settle). */
@Mixin(ClientLevel.class)
public abstract class ClientLevelLodMixin {
    @Inject(method = "setSectionDirtyWithNeighbors", at = @At("HEAD"))
    private void serilis$rescanForDistantTerrain(int chunkX, int chunkY, int chunkZ, CallbackInfo ci) {
        LodManager.onChunk(chunkX, chunkZ, true);
    }
}
