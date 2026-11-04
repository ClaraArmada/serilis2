package net.github.claraworlddom.serilis.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.github.claraworlddom.serilis.common.world.cubic.CubeStreams;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientboundLevelChunkPacketData.class)
public abstract class CubePacketMixin {
    @WrapOperation(method="<init>(Lnet/minecraft/world/level/chunk/LevelChunk;)V",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/chunk/LevelChunk;getBlockEntities()Ljava/util/Map;"))
    private java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> serilis$deferBlockEntities(LevelChunk chunk,
            Operation<java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity>> original) {
        return CubeStreams.sendingHeader(chunk)?java.util.Map.of():original.call(chunk);
    }
    @WrapOperation(method={"calculateChunkSize","extractChunkData"},at=@At(value="INVOKE",target="Lnet/minecraft/world/level/chunk/LevelChunk;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    private static LevelChunkSection[] serilis$header(LevelChunk chunk, Operation<LevelChunkSection[]> original) {
        return CubeStreams.packetSections(chunk);
    }
}
