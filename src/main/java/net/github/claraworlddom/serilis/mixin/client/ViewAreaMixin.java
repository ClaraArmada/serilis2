package net.github.claraworlddom.serilis.mixin.client;

import net.minecraft.client.renderer.ViewArea;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The octree needs world height, while the section-to-node map uses the resident storage's size(). */
@Mixin(ViewArea.class)
public abstract class ViewAreaMixin {
    @Shadow public abstract int minSectionY();
    @Shadow public abstract int maxSectionY();

    @Inject(method="sectionCount",at=@At("HEAD"),cancellable=true)
    private void serilis$worldSectionCount(CallbackInfoReturnable<Integer> cir) {
        // A short resident ring is not a short world. Treating it as one anchors Octree at the world's floor;
        // sections outside its bounds then alias its leaf slots and vanish during frustum culling.
        cir.setReturnValue(maxSectionY()-minSectionY()+1);
    }
}
