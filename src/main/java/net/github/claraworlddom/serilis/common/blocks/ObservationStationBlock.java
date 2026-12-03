package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld;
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

/**
 * An observation station: keeps the detailed simulation (organisms, plants, detritus, currents) running within its
 * radius with no player near (see {@code ObservationStations}). Using it cycles the radius and reports what it
 * watches and what it costs.
 */
public class ObservationStationBlock extends Block {
    public ObservationStationBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) OrganismWorld.of(server).stations().add(server, pos);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        OrganismWorld.of(level).stations().remove(level, pos);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (level instanceof ServerLevel server) {
            var stations = OrganismWorld.of(server).stations();
            if (!stations.all().containsKey(pos)) stations.add(server, pos);
            int radius = player.isShiftKeyDown() ? stations.all().get(pos) : stations.cycle(server, pos);
            boolean active = stations.active(pos);
            double[] load = stations.load(pos);
            player.sendSystemMessage(Component.literal(String.format(java.util.Locale.ROOT, "Observation station at %d, %d, %d: radius %d, %s",
                    pos.getX(), pos.getY(), pos.getZ(), radius, active ? "active" : "idle (too many stations: see organismMaxStations)"))
                    .withStyle(active ? ChatFormatting.AQUA : ChatFormatting.GRAY));
            if (active) {
                player.sendSystemMessage(Component.literal(String.format(java.util.Locale.ROOT, "%d organisms inside, %.3f ms per tick (its share of the organism simulation)",
                        (int) load[0], load[1] / 1e6)).withStyle(ChatFormatting.GRAY));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
