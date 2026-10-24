package net.github.claraworlddom.serilis.mixin.wrap;

import net.github.claraworlddom.serilis.common.world.wrap.ServerWrap;
import net.minecraft.util.StaticCache2D;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Chunk generation's neighbourhood cache: an x outside it is taken as its copy one wrap period away when that lies
 * inside (see {@link ServerWrap#chunkPeriods()}). Requests inside the cache, and all requests on levels that don't
 * wrap, are unchanged.
 */
@Mixin(StaticCache2D.class)
public abstract class StaticCache2DWrapMixin {
    @Shadow
    @Final
    private int minX;
    @Shadow
    @Final
    private int sizeX;

    @Unique
    private int serilis$inside(int x) {
        if (x >= minX && x < minX + sizeX) return x;
        for (int period : ServerWrap.chunkPeriods()) {
            int copy = x + period * Math.round((minX + sizeX / 2f - x) / period);
            if (copy >= minX && copy < minX + sizeX) return copy;
        }
        return x;
    }

    @ModifyVariable(method = "get", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int serilis$getAcrossSeam(int x) {
        return serilis$inside(x);
    }

    @ModifyVariable(method = "contains", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int serilis$containsAcrossSeam(int x) {
        return serilis$inside(x);
    }
}
