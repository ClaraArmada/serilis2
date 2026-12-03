package net.github.claraworlddom.serilis.mixin.client.weather;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.github.claraworlddom.serilis.client.weather.ClientWeather;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.oit.OitRenderPassProvider;
import net.minecraft.client.renderer.oit.OitStage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No vanilla cloud layer where the planetary weather draws its own clouds (whatever the dimension's cloud colour says). */
@Mixin(CloudRenderer.class)
public abstract class CloudRendererMixin {
    @Inject(method = "render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V", at = @At("HEAD"), cancellable = true)
    private void serilis$noVanillaClouds(CloudStatus status, RenderPass pass, CallbackInfo ci) {
        if (ClientWeather.active()) ci.cancel();
    }

    @Inject(method = "renderOit", at = @At("HEAD"), cancellable = true)
    private void serilis$noVanillaCloudsOit(CloudStatus status, OitStage stage, GpuTextureView depth, OitRenderPassProvider.Parameters params, CallbackInfo ci) {
        if (ClientWeather.active()) ci.cancel();
    }
}
