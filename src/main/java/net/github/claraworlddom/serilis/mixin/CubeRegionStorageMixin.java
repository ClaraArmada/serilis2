package net.github.claraworlddom.serilis.mixin;

import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.cubic.CubicStorageAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Existing vanilla columns remain readable; cubic references are resolved before Minecraft's data fixer runs. */
@Mixin(SimpleRegionStorage.class)
public abstract class CubeRegionStorageMixin {
    @Inject(method = "read", at = @At("RETURN"), cancellable = true)
    private void serilis$readCubes(ChunkPos pos, CallbackInfoReturnable<CompletableFuture<Optional<CompoundTag>>> cir) {
        if ((Object) this instanceof CubicStorageAccess access && access.serilis$cubeStorage() != null)
            cir.setReturnValue(cir.getReturnValue().thenApply(tag -> tag.map(access.serilis$cubeStorage()::decodeForRuntime)));
    }

    @ModifyVariable(method = "write(Lnet/minecraft/world/level/ChunkPos;Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"), argsOnly = true)
    private Supplier<CompoundTag> serilis$writeCubes(Supplier<CompoundTag> original) {
        if (SerilisConfig.cubicDiskStorage() && (Object) this instanceof CubicStorageAccess access && access.serilis$cubeStorage() != null)
            return () -> { CompoundTag tag = original.get(); return tag == null ? null : access.serilis$cubeStorage().encode(tag); };
        return original;
    }

    @Inject(method = "close", at = @At("TAIL"))
    private void serilis$closeCubes(CallbackInfo ci) throws IOException {
        if ((Object) this instanceof CubicStorageAccess access && access.serilis$cubeStorage() != null) access.serilis$cubeStorage().close();
    }
}
