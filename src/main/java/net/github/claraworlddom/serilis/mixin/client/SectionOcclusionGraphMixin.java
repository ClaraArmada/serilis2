package net.github.claraworlddom.serilis.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla already stops the section visibility search more than "render distance" sections above or below the camera,
 * so the view volume is a cube. This only changes how far that vertical limit reaches: lower to save work, or higher
 * than the horizontal distance to see deep valleys and tall ranges in tall worlds. Only the traversal is affected;
 * every other section lookup behaves exactly as in vanilla.
 */
@Mixin(SectionOcclusionGraph.class)
public abstract class SectionOcclusionGraphMixin {
    @ModifyExpressionValue(method = "getRelativeFrom",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ViewArea;getViewDistance()I"))
    private int serilis$verticalViewDistance(int renderDistance) {
        return SerilisClientConfig.verticalViewDistance(renderDistance);
    }
}
