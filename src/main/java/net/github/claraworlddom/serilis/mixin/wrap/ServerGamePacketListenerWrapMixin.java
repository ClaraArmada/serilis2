package net.github.claraworlddom.serilis.mixin.wrap;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.github.claraworlddom.serilis.common.world.wrap.ServerWrap;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.github.claraworlddom.serilis.common.world.wrap.WrapConnection;
import net.github.claraworlddom.serilis.common.world.wrap.WrapFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.EnumSet;
import java.util.Set;

/**
 * The player's side of east-west wrapping (see {@link WorldWrap}). The client works in its own continuous frame, a
 * whole number of widths away from the canonical world: positions it sends (movement, blocks it acts on) are brought
 * back by that offset (they may then lie just past the seam, which block access and chunk lookups resolve), and the
 * server's teleports are sent in the client's frame, at the copy of the destination nearest to the player. A player
 * whose movement takes them over the seam is moved to the other side afterwards, which changes the frame instead of
 * the client's position.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerWrapMixin implements WrapConnection {
    @Shadow
    public ServerPlayer player;
    @Shadow
    private double firstGoodX;
    @Shadow
    private double lastGoodX;
    @Shadow
    private double vehicleFirstGoodX;
    @Shadow
    private double vehicleLastGoodX;
    @Shadow
    private @Nullable Vec3 awaitingPositionFromClient;

    @Shadow
    public abstract void teleport(PositionMoveRotation destination, Set<Relative> relatives);

    @Unique
    private boolean serilis$teleporting;

    @Override
    public void serilis$shiftX(double dx) {
        firstGoodX += dx;
        lastGoodX += dx;
        vehicleFirstGoodX += dx;
        vehicleLastGoodX += dx;
        if (awaitingPositionFromClient != null) awaitingPositionFromClient = awaitingPositionFromClient.add(dx, 0, 0);
    }

    @Unique
    private double serilis$offset() {
        return ServerWrap.frameOffset(player);
    }

    @Unique
    private BlockPos serilis$fromClient(BlockPos pos) {
        double offset = serilis$offset();
        return offset == 0 ? pos : pos.offset((int) -offset, 0, 0);
    }

    // ---------------------------------------------------------------- movement

    @Redirect(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getX(D)D"))
    private double serilis$moveFromClient(ServerboundMovePlayerPacket packet, double fallback) {
        // the fallback (no position in the packet) is the server's own position
        return packet.hasPosition() ? packet.getX(fallback) - serilis$offset() : fallback;
    }

    @ModifyVariable(method = "handleMoveVehicle", at = @At("STORE"), ordinal = 0)
    private Vec3 serilis$vehicleFromClient(Vec3 target) {
        double offset = serilis$offset();
        return offset == 0 ? target : target.subtract(offset, 0, 0);
    }

    @ModifyExpressionValue(method = "handleAcceptTeleportPacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundAcceptTeleportationPacket;x()D"))
    private double serilis$acceptedFromClient(double x) {
        return x - serilis$offset();
    }

    @Inject(method = "handlePlayerPositionChange", at = @At("TAIL"))
    private void serilis$wrapMovedPlayer(CallbackInfo ci) {
        ServerWrap.wrapIfOutside(player);
    }

    @Inject(method = "handleMoveVehicle", at = @At("TAIL"))
    private void serilis$wrapMovedVehicle(CallbackInfo ci) {
        ServerWrap.wrapIfOutside(player);
    }

    // ---------------------------------------------------------------- blocks the player acts on

    @ModifyExpressionValue(method = "handlePlayerAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos serilis$actionFromClient(BlockPos pos) {
        return serilis$fromClient(pos);
    }

    @ModifyExpressionValue(method = "handleUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundUseItemOnPacket;hitResult()Lnet/minecraft/world/phys/BlockHitResult;"))
    private BlockHitResult serilis$useOnFromClient(BlockHitResult hit) {
        double offset = serilis$offset();
        if (offset == 0) return hit;
        return new BlockHitResult(hit.getLocation().subtract(offset, 0, 0), hit.getDirection(), hit.getBlockPos().offset((int) -offset, 0, 0),
                hit.isInside(), hit.isWorldBorderHit());
    }

    @ModifyExpressionValue(method = "updateSignText", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundSignUpdatePacket;pos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos serilis$signFromClient(BlockPos pos) {
        return serilis$fromClient(pos);
    }

    @ModifyExpressionValue(method = "handlePickItemFromBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundPickItemFromBlockPacket;pos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos serilis$pickFromClient(BlockPos pos) {
        return serilis$fromClient(pos);
    }

    // ---------------------------------------------------------------- teleports

    /**
     * A teleport goes to the canonical destination on the server, and to the copy of it nearest the player's current
     * client position on the client (a short hop across the seam stays short); the frame follows.
     */
    @Inject(method = "teleport(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V", at = @At("HEAD"), cancellable = true)
    private void serilis$teleportInFrame(PositionMoveRotation destination, Set<Relative> relatives, CallbackInfo ci) {
        if (serilis$teleporting) return;
        WrapFrame frame = (WrapFrame) player;
        int width = WorldWrap.width(player.level());
        if (width == 0) {
            frame.serilis$setFrame(0);
            return;
        }
        double clientX = player.getX() + (double) frame.serilis$frame() * width;
        double targetX = relatives.contains(Relative.X) ? player.getX() + destination.position().x : destination.position().x;
        double canonical = WorldWrap.wrap(targetX, width);
        frame.serilis$setFrame((int) Math.round((clientX - canonical) / width));
        // the x becomes absolute, so it can be given in the client's frame
        Set<Relative> absoluteX = EnumSet.noneOf(Relative.class);
        absoluteX.addAll(relatives);
        absoluteX.remove(Relative.X);
        Vec3 position = destination.position();
        serilis$teleporting = true;
        try {
            teleport(new PositionMoveRotation(new Vec3(canonical, position.y, position.z), destination.deltaMovement(),
                    destination.yRot(), destination.xRot()), absoluteX);
        } finally {
            serilis$teleporting = false;
        }
        ci.cancel();
    }

    @ModifyArg(method = "teleport(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;of(ILnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;"),
            index = 1)
    private PositionMoveRotation serilis$destinationInClientFrame(PositionMoveRotation destination) {
        double offset = serilis$offset();
        if (offset == 0) return destination;
        return new PositionMoveRotation(destination.position().add(offset, 0, 0), destination.deltaMovement(), destination.yRot(), destination.xRot());
    }
}
