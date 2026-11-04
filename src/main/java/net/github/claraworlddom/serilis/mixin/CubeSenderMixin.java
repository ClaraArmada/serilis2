package net.github.claraworlddom.serilis.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.github.claraworlddom.serilis.common.world.cubic.CubeStreams;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.BitSet;

@Mixin(PlayerChunkSender.class)
public abstract class CubeSenderMixin {
    @WrapOperation(method="sendChunk",at=@At(value="NEW",target="(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/lighting/LevelLightEngine;Ljava/util/BitSet;Ljava/util/BitSet;)Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;"))
    private static ClientboundLevelChunkWithLightPacket serilis$stream(LevelChunk chunk, LevelLightEngine light, BitSet sky, BitSet block,
            Operation<ClientboundLevelChunkWithLightPacket> original, @Local(argsOnly=true) ServerGamePacketListenerImpl connection,
            @Local(argsOnly=true) ServerLevel level) {
        return CubeStreams.enabled(connection.player,level) ? CubeStreams.header(connection.player,level,chunk) : original.call(chunk,light,sky,block);
    }
    @Inject(method="dropChunk",at=@At("HEAD"))
    private void serilis$drop(ServerPlayer player, ChunkPos pos, CallbackInfo ci) { CubeStreams.drop(player,pos); }
}
