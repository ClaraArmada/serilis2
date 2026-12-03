package net.github.claraworlddom.serilis.mixin.sky;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.github.claraworlddom.serilis.client.sky.CelestialRenderer;
import net.github.claraworlddom.serilis.client.sky.ClientSky;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.MoonPhase;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The real sky in vanilla's sky pass: the sky worked out as the render state is gathered, its buffers uploaded before
 * the pass, vanilla's sun, moon and stars replaced by it, and the sunrise and sunset glow turned towards the real sun.
 */
@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void serilis$extract(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state, CallbackInfo ci) {
        ClientSky.update(level, partialTicks, camera);
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void serilis$prepare(GpuBufferSlice skyFog, SkyRenderState state, CallbackInfo ci) {
        if (ClientSky.active()) CelestialRenderer.prepare();
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"), cancellable = true)
    private void serilis$bodies(RenderPass renderPass, PoseStack poseStack, float sunAngle, float moonAngle, float starAngle, MoonPhase moonPhase,
                                float rainBrightness, float starBrightness, CallbackInfo ci) {
        if (!ClientSky.active()) return;
        CelestialRenderer.render(renderPass, starBrightness, rainBrightness);
        ci.cancel();
    }

    @Inject(method = "renderSunriseAndSunset", at = @At("HEAD"))
    private void serilis$glow(RenderPass renderPass, PoseStack poseStack, float sunAngle, Vector4fc colour, CallbackInfo ci) {
        if (ClientSky.active()) poseStack.rotate(Axis.YP, ClientSky.glowYaw());
    }
}
