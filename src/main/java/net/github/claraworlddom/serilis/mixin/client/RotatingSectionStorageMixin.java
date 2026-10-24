package net.github.claraworlddom.serilis.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.minecraft.client.RotatingSectionStorage;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes the client's section storage a vertical ring buffer, like it already is horizontally: only the layers within
 * the vertical view distance of the camera exist. Vanilla allocates the whole world height and walks every section
 * each time the camera enters a new section; in a 191-section-tall world at render distance 32 that is ~800,000
 * sections per storage, and fast travel resets them all (the stalls). The visibility search never looks beyond the
 * window anyway ({@link SectionOcclusionGraphMixin}).
 * <p>
 * {@link #minY()} and {@link #maxY()} keep returning the world bounds, which vanilla uses to tell whether the camera is
 * above or below the world.
 */
@Mixin(RotatingSectionStorage.class)
public abstract class RotatingSectionStorageMixin<T extends RotatingSectionStorage.Value> {
    @Unique
    private static final ThreadLocal<int[]> serilis$worldBounds = new ThreadLocal<>();

    @Shadow
    @Final
    private int radius;
    @Shadow
    @Final
    private int sectionGridSizeY;
    @Shadow
    @Final
    private int sectionGridSizeXZ;
    @Shadow
    private SectionPos centerSectionPos;

    @Unique
    private int serilis$worldMinY, serilis$worldMaxY;
    /** Lowest section y currently held. */
    @Unique
    private int serilis$windowMinY;

    @Shadow
    public abstract void forEach(java.util.function.Consumer<? super T> action);

    /** Allocates only the vertical window: the constructor is handed a smaller top. */
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private static int serilis$windowTop(int maxY, @Local(argsOnly = true, ordinal = 0) int radius, @Local(argsOnly = true, ordinal = 1) int minY) {
        serilis$worldBounds.set(new int[]{minY, maxY});
        int window = 2 * SerilisClientConfig.verticalViewDistance(radius) + 3;
        return window < maxY - minY + 1 ? minY + window - 1 : maxY;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void serilis$rememberWorld(CallbackInfo ci) {
        int[] bounds = serilis$worldBounds.get();
        serilis$worldBounds.remove();
        serilis$worldMinY = bounds[0];
        serilis$worldMaxY = bounds[1];
        serilis$windowMinY = bounds[0];
    }

    @Inject(method = "minY", at = @At("HEAD"), cancellable = true)
    private void serilis$worldMinY(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(serilis$worldMinY);
    }

    @Inject(method = "maxY", at = @At("HEAD"), cancellable = true)
    private void serilis$worldMaxY(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(serilis$worldMaxY);
    }

    /** Re-maps sections around the new centre, rotating vertically as well as horizontally. */
    @Inject(method = "repositionCenter", at = @At("HEAD"), cancellable = true)
    private void serilis$repositionCenter(SectionPos newCenter, CallbackInfoReturnable<Boolean> cir) {
        if (newCenter.equals(centerSectionPos)) {
            cir.setReturnValue(false);
            return;
        }
        int height = sectionGridSizeY, size = sectionGridSizeXZ;
        int lowestX = newCenter.x() - radius, lowestZ = newCenter.z() - radius;
        // the window follows the camera, kept inside the world
        int half = (height - 1) / 2;
        int lowestY = Math.clamp(newCenter.y() - half, serilis$worldMinY, Math.max(serilis$worldMinY, serilis$worldMaxY - height + 1));
        serilis$windowMinY = lowestY;
        int[] index = {0};
        forEach(value -> {
            // storage index = (z * height + y) * size + x, visited in order
            int i = index[0]++;
            int gridX = i % size, gridY = (i / size) % height, gridZ = i / (size * height);
            int sectionX = lowestX + Math.floorMod(gridX - lowestX, size);
            int sectionZ = lowestZ + Math.floorMod(gridZ - lowestZ, size);
            int sectionY = lowestY + Math.floorMod(gridY - lowestY, height);
            long node = SectionPos.asLong(sectionX, sectionY, sectionZ);
            if (value.getSectionNode() != node) value.setSectionNode(node);
        });
        centerSectionPos = newCenter;
        cir.setReturnValue(true);
    }

    @Inject(method = "containsSection", at = @At("HEAD"), cancellable = true)
    private void serilis$containsSection(int sectionX, int sectionY, int sectionZ, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(sectionY >= serilis$windowMinY && sectionY < serilis$windowMinY + sectionGridSizeY
                && Math.abs(sectionX - centerSectionPos.x()) <= radius && Math.abs(sectionZ - centerSectionPos.z()) <= radius);
    }

    /** getValue computes the layer as {@code sectionY - minY}; make that the ring position instead. */
    @ModifyExpressionValue(method = "getValue(III)Lnet/minecraft/client/RotatingSectionStorage$Value;",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/RotatingSectionStorage;minY:I"))
    private int serilis$ringLayer(int minY, @Local(argsOnly = true, ordinal = 1) int sectionY) {
        return sectionY - Math.floorMod(sectionY, sectionGridSizeY);
    }
}
