package net.github.claraworlddom.serilis.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * With a vertical section window, a section queued for rebuilding can leave the window before it is compiled (e.g.
 * after a teleport); skip it instead of dereferencing a missing section.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @WrapOperation(method = "compileSections", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;compileAsync(Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;Ljava/util/List;)V"))
    private void serilis$compileAsyncIfPresent(SectionRenderDispatcher.RenderSection section, RenderSectionRegion region, List<?> extra, Operation<Void> original) {
        if (section != null) original.call(section, region, extra);
    }

    @WrapOperation(method = "compileSections", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;compileSync(Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;Ljava/util/List;)V"))
    private void serilis$compileSyncIfPresent(SectionRenderDispatcher.RenderSection section, RenderSectionRegion region, List<?> extra, Operation<Void> original) {
        if (section != null) original.call(section, region, extra);
    }
}
