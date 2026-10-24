package net.github.claraworlddom.serilis.mixin.lod;

import net.github.claraworlddom.serilis.client.lod.LodManager;
import net.minecraft.client.Camera;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The far clipping plane reaches past distant terrain (depth is reversed float, so precision holds up). */
@Mixin(Camera.class)
public abstract class CameraLodMixin {
    @Shadow
    private float depthFar;

    @Inject(method = "update", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Camera;depthFar:F", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER))
    private void serilis$farPlaneForDistantTerrain(CallbackInfo ci) {
        depthFar = Math.max(depthFar, (float) (LodManager.farPlane()));
    }
}
