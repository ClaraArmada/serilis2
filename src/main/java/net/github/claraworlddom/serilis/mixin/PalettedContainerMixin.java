package net.github.claraworlddom.serilis.mixin;

import net.minecraft.util.BitStorage;
import net.minecraft.util.ThreadingDetector;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PaletteResize;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Memory and garbage of the ~190 sections a chunk has in tall worlds.
 * <p>
 * Every container (two per section: blocks and biomes) carries its own {@code ThreadingDetector}, a semaphore and a
 * lock that only exist to crash with a report when two threads touch the container at once; with ~6 million
 * containers loaded that was ~1 GB of a 3 GB heap. As in Lithium's {@code chunk.no_locking}, the detector is shared and
 * never used: {@code acquire} and {@code release} do nothing.
 * <p>
 * Saving a chunk packs every section by unpacking it into a fresh {@code int[4096]} and re-encoding it, even a section
 * that holds a single block. Tall worlds are ~190 sections a chunk, nearly all single-valued, so each chunk save threw
 * away ~3 MB; at shutdown, with every chunk saved at once on the IO pool, that ran servers out of memory. A
 * single-valued section needs no re-encoding: its one value is id 0 of the new palette, and with one palette entry
 * nothing is stored on disk, so the contents array is never read beyond its zeros.
 */
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerMixin {
    private static final ThreadingDetector SERILIS$SHARED_DETECTOR = new ThreadingDetector("PalettedContainer");

    @Redirect(method = "<init>*", at = @At(value = "NEW", target = "(Ljava/lang/String;)Lnet/minecraft/util/ThreadingDetector;"))
    private ThreadingDetector serilis$sharedDetector(String name) {
        return SERILIS$SHARED_DETECTOR;
    }

    @Inject(method = "acquire", at = @At("HEAD"), cancellable = true)
    private void serilis$noAcquire(CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "release", at = @At("HEAD"), cancellable = true)
    private void serilis$noRelease(CallbackInfo ci) {
        ci.cancel();
    }

    /** Shared all-zero contents by size (only read). */
    private static final ConcurrentHashMap<Integer, int[]> SERILIS$ZEROS = new ConcurrentHashMap<>();

    @Shadow
    private static <T> int[] reencodeContents(BitStorage storage, Palette<T> oldPalette, Palette<T> newPalette) {
        throw new AssertionError();
    }

    @Redirect(method = "pack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/PalettedContainer;reencodeContents(Lnet/minecraft/util/BitStorage;Lnet/minecraft/world/level/chunk/Palette;Lnet/minecraft/world/level/chunk/Palette;)[I"))
    private <T> int[] serilis$reencodeSingleValue(BitStorage storage, Palette<T> oldPalette, Palette<T> newPalette, Strategy<T> strategy) {
        if (oldPalette.getSize() != 1) return reencodeContents(storage, oldPalette, newPalette);
        newPalette.idFor(oldPalette.valueFor(0), PaletteResize.noResizeExpected());
        return SERILIS$ZEROS.computeIfAbsent(storage.getSize(), int[]::new);
    }
}
