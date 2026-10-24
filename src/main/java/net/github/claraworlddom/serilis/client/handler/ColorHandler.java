package net.github.claraworlddom.serilis.client.handler;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.client.MaterialColours;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.world.level.block.Block;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

import java.util.List;

// Item tints are defined in the item model definitions (assets/serilis/items/*.json)
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public class ColorHandler {
    @SubscribeEvent
    public static void registerBlockColors(RegisterColorHandlersEvent.BlockTintSources event) {
        // biome grass color, sampled at the lower half for both halves (same as vanilla tall grass)
        event.register(List.of(BlockTintSources.doubleTallGrass()),
                SerilisBlocks.SWITCHGRASS.get(), SerilisBlocks.BLUESTEM.get(), SerilisBlocks.GRAMA.get(),
                SerilisBlocks.FESCUE.get(), SerilisBlocks.PRAIRIE_GRASS.get());
        // cobblestones drawn as vanilla cobblestone take their rock's colour (the others have no tinted faces)
        BlockTintSource cobbleTint = MaterialColours::cobbleTint;
        event.register(List.of(cobbleTint), SerilisBlocks.ROCKS.values().stream().map(blocks -> blocks.cobblestone().get()).toArray(Block[]::new));
    }
}
