package net.github.claraworlddom.serilis.mixin.lod;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.github.claraworlddom.serilis.client.lod.LodManager;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Splits the main pass after solid terrain/features, before either classic or improved transparency. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererLodPassMixin {
    @Shadow @Final private LevelRenderState levelRenderState;

    // In 26.3 this local is also the try-with-resources cleanup target. Replace it with a resumed native pass,
    // so every pass is closed exactly once and depth copies never sample an active attachment.
    @ModifyVariable(method="lambda$addMainPass$0",ordinal=0,
            at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/LevelRenderer;executeSolid(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;Lcom/mojang/renderpearl/api/commands/RenderPass;)V",shift=At.Shift.AFTER))
    private RenderPass serilis$insertDistantTerrain(RenderPass pass, @Local RenderTarget target) {
        // distant terrain, then organisms (each closes the pass it is given and hands back a resumed one)
        RenderPass afterTerrain = LodManager.afterOpaque(pass,target,levelRenderState.cameraRenderState);
        RenderPass afterOrganisms = net.github.claraworlddom.serilis.client.organisms.OrganismRenderer.afterOpaque(afterTerrain,target,levelRenderState.cameraRenderState);
        // then the planetary weather's clouds, over the opaque world and distant terrain, under water and other translucent things
        return net.github.claraworlddom.serilis.client.weather.SerilisClouds.afterOpaque(afterOrganisms,target,levelRenderState.cameraRenderState);
    }
}
