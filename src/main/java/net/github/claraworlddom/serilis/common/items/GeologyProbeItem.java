package net.github.claraworlddom.serilis.common.items;

import net.github.claraworlddom.serilis.common.world.probe.GeoProbe;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Handheld geology probe (debug tool). Use it to take a reading in the current mode; sneak and use it to switch modes:
 * cross-section ahead, rock map, ground map, plate map, block info (see {@link GeoProbe}).
 */
public class GeologyProbeItem extends Item {
    private static final String MODE = "probe_mode";

    public GeologyProbeItem(Properties properties) {
        super(properties);
    }

    public static GeoProbe.Mode mode(ItemStack stack) {
        int index = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr(MODE, 0);
        GeoProbe.Mode[] modes = GeoProbe.Mode.values();
        return modes[Math.floorMod(index, modes.length)];
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            GeoProbe.Mode mode = mode(stack);
            if (player.isShiftKeyDown()) {
                GeoProbe.Mode next = mode.next();
                CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(MODE, next.ordinal()));
                serverPlayer.sendOverlayMessage(Component.literal("Geology probe: " + next.label));
            } else {
                GeoProbe.use(serverPlayer, mode);
            }
        }
        return InteractionResult.SUCCESS;
    }

    // used on a block, it reads just the same (rather than doing anything to the block)
    @Override
    public InteractionResult useOn(UseOnContext context) {
        return context.getPlayer() != null ? use(context.getLevel(), context.getPlayer(), context.getHand()) : InteractionResult.PASS;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(getDescriptionId()).append(" (" + mode(stack).label + ")");
    }
}
