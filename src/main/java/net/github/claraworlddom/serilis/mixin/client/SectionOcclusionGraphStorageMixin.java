package net.github.claraworlddom.serilis.mixin.client;

import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The octree's cube must enclose the configured vertical view as well as the horizontal view. */
@Mixin(targets="net.minecraft.client.renderer.SectionOcclusionGraph$GraphStorage")
public abstract class SectionOcclusionGraphStorageMixin {
    @ModifyArg(method="<init>",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/renderer/Octree;<init>(Lnet/minecraft/core/SectionPos;III)V"),index=1)
    private int serilis$encloseVerticalView(int renderDistance) {
        return Math.max(renderDistance,SerilisClientConfig.verticalViewDistance(renderDistance));
    }
}
