package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.common.world.probe.Atmosphere;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** A debug block: using it reports what it measures, for the air just above it. */
public class DebugBlock extends Block {
    public enum Reading {
        /** everything about the air */
        ATMOSPHERE,
        TEMPERATURE,
        WIND,
        /** placeholders for systems that don't exist yet */
        GRAVITY,
        CHEMICAL
    }

    private final Reading reading;

    public DebugBlock(Reading reading, Properties properties) {
        super(properties);
        this.reading = reading;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (level instanceof ServerLevel server) {
            player.sendSystemMessage(Component.literal(getName().getString() + " at " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ())
                    .withStyle(ChatFormatting.AQUA));
            if (reading == Reading.GRAVITY || reading == Reading.CHEMICAL) {
                player.sendSystemMessage(Component.literal("Nothing to measure yet: this system isn't simulated").withStyle(ChatFormatting.GRAY));
            } else {
                Atmosphere.Reading air = Atmosphere.read(server, pos.above());
                for (Component line : Atmosphere.report(air, reading == Reading.TEMPERATURE, reading == Reading.WIND, reading == Reading.ATMOSPHERE)) {
                    player.sendSystemMessage(line);
                }
            }
        }
        return InteractionResult.SUCCESS;
    }
}
