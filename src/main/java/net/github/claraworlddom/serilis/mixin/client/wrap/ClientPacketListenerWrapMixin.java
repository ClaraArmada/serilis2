package net.github.claraworlddom.serilis.mixin.client.wrap;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.github.claraworlddom.serilis.client.wrap.ClientWrap;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.PositionStep;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * On a wrapping level the server sends canonical positions; each is placed at the copy nearest to the player (see
 * {@link ClientWrap}): chunks and their light, block changes and block events, particles, sounds, explosions,
 * entity positions. The player's own position comes in its own frame already. Block updates are mapped where the
 * level applies them ({@code ClientLevelWrapMixin}), new entities where they read their spawn packet
 * ({@code EntityWrapMixin}).
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerWrapMixin {
    // ---------------------------------------------------------------- chunks

    @ModifyExpressionValue(method = "handleLevelChunkWithLight", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;x()I"))
    private int serilis$chunkX(int x) {
        return ClientWrap.chunkX(x);
    }

    @ModifyExpressionValue(method = "handleLightUpdatePacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;x()I"))
    private int serilis$lightX(int x) {
        return ClientWrap.chunkX(x);
    }

    @ModifyExpressionValue(method = "handleChunksBiomes", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundChunksBiomesPacket$ChunkBiomeData;pos()Lnet/minecraft/world/level/ChunkPos;"))
    private ChunkPos serilis$biomesPos(ChunkPos pos) {
        return ClientWrap.chunk(pos);
    }

    @ModifyExpressionValue(method = {"handleForgetLevelChunk", "queueLightRemoval"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundForgetLevelChunkPacket;pos()Lnet/minecraft/world/level/ChunkPos;"))
    private ChunkPos serilis$forgetPos(ChunkPos pos) {
        return ClientWrap.chunk(pos);
    }

    @ModifyExpressionValue(method = "handleSetChunkCacheCenter", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundSetChunkCacheCenterPacket;getX()I"))
    private int serilis$centreX(int x) {
        return ClientWrap.chunkX(x);
    }

    // ---------------------------------------------------------------- blocks

    @ModifyExpressionValue(method = "handleAddTransientBlockPacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundAddTransientBlockPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos serilis$transientBlockPos(BlockPos pos) {
        return ClientWrap.pos(pos);
    }

    @ModifyExpressionValue(method = "handleOpenSignEditor", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundOpenSignEditorPacket;pos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos serilis$signPos(BlockPos pos) {
        return ClientWrap.pos(pos);
    }

    @ModifyExpressionValue(method = "handleBlockEntityData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundBlockEntityDataPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos serilis$blockEntityPos(BlockPos pos) {
        return ClientWrap.pos(pos);
    }

    @ModifyExpressionValue(method = "handleBlockEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundBlockEventPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos serilis$blockEventPos(BlockPos pos) {
        return ClientWrap.pos(pos);
    }

    @ModifyExpressionValue(method = "handleBlockDestruction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundBlockDestructionPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos serilis$destructionPos(BlockPos pos) {
        return ClientWrap.pos(pos);
    }

    @ModifyExpressionValue(method = "handleLevelEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelEventPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos serilis$levelEventPos(BlockPos pos) {
        return ClientWrap.pos(pos);
    }

    // ---------------------------------------------------------------- effects

    @ModifyExpressionValue(method = "handleExplosion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;center()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 serilis$explosionCentre(Vec3 centre) {
        return ClientWrap.vec(centre);
    }

    @ModifyExpressionValue(method = "handleParticleEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelParticlesPacket;x()D"))
    private double serilis$particleX(double x) {
        return ClientWrap.x(x);
    }

    @ModifyExpressionValue(method = "handleSoundEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundSoundPacket;getX()D"))
    private double serilis$soundX(double x) {
        return ClientWrap.x(x);
    }

    @ModifyExpressionValue(method = "handleLookAt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundPlayerLookAtPacket;getPosition(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 serilis$lookAt(Vec3 target) {
        return ClientWrap.vec(target);
    }

    // ---------------------------------------------------------------- entities

    @ModifyExpressionValue(method = "handleEntityPositionSync", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundEntityPositionSyncPacket;position()Lnet/minecraft/world/entity/PositionPath;"))
    private PositionPath serilis$syncPath(PositionPath path) {
        double shift = ClientWrap.shift(path.endPosition().x);
        if (shift == 0) return path;
        if (path instanceof PositionPath.Stepped stepped) {
            List<PositionStep> steps = stepped.steps().stream()
                    .map(step -> new PositionStep(step.position().add(shift, 0, 0), step.tickOffset())).toList();
            return PositionPath.stepped(steps);
        }
        return PositionPath.of(path.endPosition().add(shift, 0, 0));
    }

    @ModifyExpressionValue(method = "handleTeleportEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundTeleportEntityPacket;change()Lnet/minecraft/world/entity/PositionMoveRotation;"))
    private PositionMoveRotation serilis$teleportChange(PositionMoveRotation change, @Local(argsOnly = true) ClientboundTeleportEntityPacket packet) {
        if (packet.relatives().contains(Relative.X)) return change;
        Vec3 position = ClientWrap.vec(change.position());
        return position == change.position() ? change : new PositionMoveRotation(position, change.deltaMovement(), change.yRot(), change.xRot());
    }

    @ModifyExpressionValue(method = "handleMinecartAlongTrack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundMoveMinecartPacket;lerpSteps()Ljava/util/List;"))
    private List<NewMinecartBehavior.MinecartStep> serilis$minecartSteps(List<NewMinecartBehavior.MinecartStep> steps) {
        if (steps.isEmpty()) return steps;
        double shift = ClientWrap.shift(steps.getLast().position().x);
        if (shift == 0) return steps;
        return steps.stream().map(step -> new NewMinecartBehavior.MinecartStep(step.position().add(shift, 0, 0), step.movement(),
                step.yRot(), step.xRot(), step.weight())).toList();
    }

    @ModifyExpressionValue(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/PositionAndRotation;position()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 serilis$vehiclePosition(Vec3 position) {
        return ClientWrap.vec(position);
    }
}
