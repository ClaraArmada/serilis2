package net.github.claraworlddom.serilis.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.github.claraworlddom.serilis.client.water.WaterSurfaceFx;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Procedural water ({@link WaterSurfaceFx}): water's faces take their UVs on our sprites instead of vanilla's
 * water_still / water_flow, still water by world position across a 4×4-block tile.
 */
@Mixin(FluidRenderer.class)
public abstract class FluidRendererWaterMixin {
    @WrapOperation(method = "tesselate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/block/FluidRenderer;addFace(Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFFFFFFFFFFFFFFFFIIZ)V"))
    private void serilis$waterFxUv(FluidRenderer self, VertexConsumer builder,
                                   float x0, float y0, float z0, float u0, float v0,
                                   float x1, float y1, float z1, float u1, float v1,
                                   float x2, float y2, float z2, float u2, float v2,
                                   float x3, float y3, float z3, float u3, float v3,
                                   int color, int lightCoords, boolean addBackFace, Operation<Void> original,
                                   @Local(argsOnly = true) BlockAndTintGetter level, @Local(argsOnly = true) BlockPos pos,
                                   @Local(argsOnly = true) FluidState fluidState) {
        if (WaterSurfaceFx.active() && fluidState.getType().isSame(Fluids.WATER)) {
            float[] uv = {u0, v0, u1, v1, u2, v2, u3, v3};
            WaterSurfaceFx.remapUv(level, pos, uv);
            u0 = uv[0];
            v0 = uv[1];
            u1 = uv[2];
            v1 = uv[3];
            u2 = uv[4];
            v2 = uv[5];
            u3 = uv[6];
            v3 = uv[7];
        }
        original.call(self, builder, x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2, x3, y3, z3, u3, v3,
                color, lightCoords, addBackFace);
    }
}
