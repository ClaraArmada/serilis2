package net.github.claraworlddom.serilis.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.cubic.CubicStorageAccess;
import net.github.claraworlddom.serilis.common.world.cubic.CubeChunkStorage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelStorageSource;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounds the chunk saves in flight. Each save copies the chunk on the main thread and encodes and writes it in the
 * background; a full save (quitting, {@code save-all flush}) starts every loaded chunk's save at once, so thousands
 * of tall-world copies (~190 sections each) piled up faster than they were written and ran the server out of memory.
 * Past {@link #MAX_ACTIVE_WRITES} the next save waits, running main-thread tasks meanwhile, until writes drain.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin implements CubicStorageAccess {
    @Unique private CubeChunkStorage serilis$cubes;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void serilis$initCubes(CallbackInfo ci, @Local(argsOnly = true) ServerLevel level,
            @Local(argsOnly = true) LevelStorageSource.LevelStorageAccess storage,
            @Local(argsOnly = true) net.minecraft.world.level.chunk.ChunkGenerator generator) {
        if (generator instanceof SLChunkGenerator terran)
            serilis$cubes = new CubeChunkStorage(storage.getDimensionPath(level.dimension()).resolve("cubes"), terran.cubeResidency(),new CubeChunkStorage.ProceduralSource() {
                public String fingerprint(){return terran.cubeFingerprint(level.getChunkSource().randomState());}
                public net.minecraft.world.level.chunk.PalettedContainerFactory factory(){return level.palettedContainerFactory();}
                public java.util.Set<net.minecraft.world.level.block.state.BlockState> palette(net.github.claraworlddom.serilis.common.world.cubic.CubeRegionStore.Position pos) {
                    return terran.cubePalette(level.getChunkSource().randomState(),pos);
                }
                public net.minecraft.world.level.chunk.LevelChunkSection generate(net.github.claraworlddom.serilis.common.world.cubic.CubeRegionStore.Position pos,
                        net.minecraft.world.level.chunk.PalettedContainerRO<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> biomes) {
                    return terran.generateCube(level.getChunkSource().randomState(),pos,biomes);
                }
            });
    }

    @Override public CubeChunkStorage serilis$cubeStorage() { return serilis$cubes; }
    private static final int MAX_ACTIVE_WRITES = 384;

    @Shadow
    @Final
    private AtomicInteger activeChunkWrites;

    @Shadow
    @Final
    private BlockableEventLoop<Runnable> mainThreadExecutor;

    @Inject(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At("HEAD"))
    private void serilis$boundActiveWrites(ChunkAccess chunk, CallbackInfoReturnable<Boolean> cir) {
        if (activeChunkWrites.get() >= MAX_ACTIVE_WRITES && mainThreadExecutor.isSameThread()) {
            mainThreadExecutor.managedBlock(() -> activeChunkWrites.get() < MAX_ACTIVE_WRITES / 2);
        }
    }
}
