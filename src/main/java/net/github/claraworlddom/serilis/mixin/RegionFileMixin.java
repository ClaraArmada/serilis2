package net.github.claraworlddom.serilis.mixin;

import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.minecraft.world.level.chunk.storage.RegionFile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/**
 * With "sync chunk writes" on, region files are opened with {@code DSYNC}, so every chunk write (and the 8 KB header
 * after it) waits for the disk: ~20 ms a chunk on Windows. Unless disabled in the config, open them without it; the
 * file is still forced to disk on flush and close (see {@link SerilisConfig#BATCHED_CHUNK_SYNC}).
 */
@Mixin(RegionFile.class)
public abstract class RegionFileMixin {
    @Redirect(method = "<init>(Lnet/minecraft/world/level/chunk/storage/RegionStorageInfo;Ljava/nio/file/Path;Ljava/nio/file/Path;Lnet/minecraft/world/level/chunk/storage/RegionFileVersion;Z)V",
            at = @At(value = "INVOKE", target = "Ljava/nio/channels/FileChannel;open(Ljava/nio/file/Path;[Ljava/nio/file/OpenOption;)Ljava/nio/channels/FileChannel;"))
    private FileChannel serilis$openWithoutDsync(Path path, OpenOption[] options) throws IOException {
        if (SerilisConfig.batchedChunkSync()) {
            options = Arrays.stream(options).filter(o -> o != StandardOpenOption.DSYNC).toArray(OpenOption[]::new);
        }
        return FileChannel.open(path, options);
    }
}
