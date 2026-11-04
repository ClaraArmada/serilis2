package net.github.claraworlddom.serilis.mixin;

import net.github.claraworlddom.serilis.common.world.RandomTickSections;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.cubic.CubeSection;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Caches whether a chunk has anything to random-tick (see {@link RandomTickSections}). */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin implements RandomTickSections {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void serilis$restoreCubeResidency(CallbackInfo ci) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (!SerilisConfig.cubeLoading() || !(chunk.getLevel() instanceof ServerLevel level)
                || !(level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return;
        var sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            var section = sections[i];
            if (!(section instanceof CubeSection) && !section.hasOnlyAir() && section.getSerializedSize() > 128)
                sections[i] = CubeSection.loaded(generator.cubeResidency(), section);
        }
    }

    @Unique
    private long serilis$randomTickCheckedAt = Long.MIN_VALUE;
    @Unique
    private boolean serilis$anyRandomTicking = true;

    @Override
    public boolean serilis$anyRandomTicking(long gameTime) {
        if (serilis$randomTickCheckedAt == Long.MIN_VALUE || gameTime - serilis$randomTickCheckedAt >= REFRESH_TICKS
                || gameTime < serilis$randomTickCheckedAt) {
            serilis$anyRandomTicking = RandomTickSections.scan((LevelChunk) (Object) this);
            serilis$randomTickCheckedAt = gameTime;
        }
        return serilis$anyRandomTicking;
    }
}
