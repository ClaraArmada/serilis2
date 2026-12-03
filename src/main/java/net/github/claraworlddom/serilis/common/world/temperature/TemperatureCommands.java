package net.github.claraworlddom.serilis.common.world.temperature;

import com.mojang.brigadier.context.CommandContext;
import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** {@code /serilis temperature [pos]}: the air and water temperature at a block (default: where the caller stands), with their parts. */
@EventBusSubscriber(modid = Serilis.MODID)
public final class TemperatureCommands {
    private TemperatureCommands() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        // (the same permission as SerilisCommands' root, which this merges into)
        event.getDispatcher().register(Commands.literal("serilis")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("temperature")
                        .executes(c -> report(c, BlockPos.containing(c.getSource().getPosition())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> report(c, BlockPosArgument.getLoadedBlockPos(c, "pos"))))));
    }

    private static int report(CommandContext<CommandSourceStack> c, BlockPos pos) {
        ServerLevel level = c.getSource().getLevel();
        c.getSource().sendSuccess(() -> Component.literal("Temperature at " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + ":").withStyle(ChatFormatting.GOLD), false);
        for (String line : WorldTemperature.of(level).describe(pos)) c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }
}
