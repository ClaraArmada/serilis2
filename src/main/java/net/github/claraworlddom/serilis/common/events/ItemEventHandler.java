package net.github.claraworlddom.serilis.common.events;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.ModSounds;
import net.github.claraworlddom.serilis.common.items.SerilisItems;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

@EventBusSubscriber(modid = Serilis.MODID)
public final class ItemEventHandler {

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack itemstack = event.getItemStack();
        Item item = itemstack.getItem();

        if (item == Items.RAW_COPPER || item == Items.RAW_COPPER_BLOCK || item == Items.COPPER_BLOCK.weathering().unaffected()) {
            event.getToolTip().add(Component.translatable("item.serilis.atomicsymbol.copper"));
        } else if (item == Items.RAW_IRON || item == Items.RAW_IRON_BLOCK || item == Items.IRON_BLOCK) {
            event.getToolTip().add(Component.translatable("item.serilis.atomicsymbol.iron"));
        } else if (item == Items.RAW_GOLD || item == Items.RAW_GOLD_BLOCK || item == Items.GOLD_BLOCK) {
            event.getToolTip().add(Component.translatable("item.serilis.atomicsymbol.gold"));
        }

    }

    //////////////////////////////////////

    @SubscribeEvent
    public static void onBlockClicked(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()) return;

        // WATTLE AND DAUB
        /*
        if (blockState.getBlock() == SerilisItems.WATTLE.get()) {
            Item heldItem = event.getItemStack().getItem();
            Level world = event.getLevel();

            if (heldItem == ItemInit.DAUB.get()) {
                BlockState newBlockState = BlockInit.WATTLE_AND_DAUB.get().defaultBlockState();
                world.setBlockAndUpdate(event.getPos(), newBlockState);
                ItemStack stack = event.getItemStack();
                stack.shrink(1);

                world.playSound(null, blockPos, SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 1.0f, 1.0f);
            }
        }

        */
    }

    //////////////////////////////////////

    // KNAPPING: right click while holding `consumed` in one hand and `tool` in the other
    private record KnappingRecipe(Supplier<? extends Item> consumed, Supplier<? extends Item> tool, List<Supplier<ItemStack>> results) {
        @Nullable InteractionHand consumedHand(Player player) {
            if (player.getMainHandItem().is(consumed.get()) && player.getOffhandItem().is(tool.get())) return InteractionHand.MAIN_HAND;
            if (player.getOffhandItem().is(consumed.get()) && player.getMainHandItem().is(tool.get())) return InteractionHand.OFF_HAND;
            return null;
        }
    }

    private static final List<KnappingRecipe> KNAPPING = List.of(
            // sharpen bone
            new KnappingRecipe(() -> Items.BONE, SerilisItems.LIMESTONE_ROCK,
                    List.of(() -> new ItemStack(SerilisItems.SHARP_BONE.get()))),
            // flint knapping
            new KnappingRecipe(SerilisItems.LIMESTONE_FLINT_ROCK, SerilisItems.LIMESTONE_ROCK,
                    List.of(() -> new ItemStack(SerilisItems.FLINT_FLAKE.get()), () -> new ItemStack(Items.FLINT))),
            new KnappingRecipe(() -> Items.FLINT, SerilisItems.LIMESTONE_ROCK,
                    List.of(() -> new ItemStack(SerilisItems.FLINT_FLAKE.get(), 2), () -> new ItemStack(SerilisItems.FLINT_CORE.get())))
    );

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickItem event) {
        // fired once per hand; recipes check both hands themselves, so only react once per click
        if (event.getHand() != InteractionHand.MAIN_HAND) return;

        Player player = event.getEntity();
        for (KnappingRecipe recipe : KNAPPING) {
            InteractionHand hand = recipe.consumedHand(player);
            if (hand == null) continue;

            if (!event.getLevel().isClientSide()) {
                player.getItemInHand(hand).shrink(1);
                // drops the result at the player's feet when the inventory is full
                recipe.results().forEach(result -> player.getInventory().placeItemBackInInventory(result.get(), Prediction.SERVER_ONLY));
                event.getLevel().playSound(null, player.blockPosition(), ModSounds.ROCKS_HITTING.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
            }
            // stop the held item's own use action (e.g. throwing) and swing the arm
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
    }
}
