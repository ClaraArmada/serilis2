package net.github.claraworlddom.serilis.common;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.items.SerilisItems;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SandType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class SerilisCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Serilis.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> EARTH = register("earth", () -> new ItemStack(SerilisItems.LOAM.get()), SerilisCreativeTabs::fillEarthTab);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> STONE = register("stone", () -> new ItemStack(SerilisItems.LIMESTONE.get()), SerilisCreativeTabs::fillStoneTab);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> WOOD = register("wood", () -> new ItemStack(SerilisItems.TWIG.get()), SerilisCreativeTabs::fillWoodTab);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> FLORA = register("flora", () -> new ItemStack(SerilisItems.SWITCHGRASS.get()), SerilisCreativeTabs::fillFloraTab);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MISC = register("misc", () -> new ItemStack(SerilisItems.SHARP_BONE.get()), SerilisCreativeTabs::fillMiscTab);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> DEBUG = register("debug", () -> new ItemStack(SerilisItems.GEOLOGY_PROBE.get()), SerilisCreativeTabs::fillDebugTab);

    private static void fillEarthTab(CreativeModeTab.ItemDisplayParameters params, CreativeModeTab.Output out) {
        out.accept(SerilisItems.CLAY);
        out.accept(SerilisItems.RED_CLAY);
        out.accept(SerilisItems.SANDY_CLAY);
        out.accept(SerilisItems.SANDY_CLAY_LOAM);
        out.accept(SerilisItems.SANDY_LOAM);
        out.accept(SerilisItems.LOAMY_SAND);
        out.accept(SerilisItems.LOAM);
        for (SandType sand : SandType.values()) out.accept(SerilisItems.SANDS.get(sand));
        out.accept(SerilisItems.SILT);
        out.accept(SerilisItems.SILTY_CLAY);
        out.accept(SerilisItems.SILTY_CLAY_LOAM);
        out.accept(SerilisItems.SILTY_LOAM);
        out.accept(SerilisItems.CLAY_LOAM);
        out.accept(SerilisItems.PERMAFROST);
        out.accept(SerilisItems.CHALKY_SOIL);
        out.accept(SerilisItems.PEAT);
        out.accept(SerilisItems.VOLCANIC_SOIL);
        out.accept(SerilisItems.FIRN);
    }
    private static void fillStoneTab(CreativeModeTab.ItemDisplayParameters params, CreativeModeTab.Output out) {
        for (RockType rock : RockType.values()) {
            SerilisItems.ROCKS.get(rock).forEach(out::accept);
            if (rock == RockType.LIMESTONE) out.accept(SerilisItems.LIMESTONE_FLINT_ROCK);
        }
        SerilisItems.VOLCANIC.forEach(out::accept);
        SerilisItems.LIFE.forEach(out::accept);
        out.accept(SerilisItems.DETRITUS);
        // mouldy detritus: starts mould (simple fungi) on a pile
        net.minecraft.world.item.ItemStack mouldy = new net.minecraft.world.item.ItemStack(SerilisItems.DETRITUS.get());
        mouldy.set(net.minecraft.core.component.DataComponents.BLOCK_STATE,
                net.minecraft.world.item.component.BlockItemStateProperties.EMPTY.with(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.MOULDY, true));
        mouldy.set(net.minecraft.core.component.DataComponents.ITEM_NAME, net.minecraft.network.chat.Component.translatable("block.serilis.life.detritus_mouldy"));
        out.accept(mouldy);
        // one bucket per composition, at full heat
        for (var c : net.github.claraworlddom.serilis.common.fluids.MoltenComposition.values()) {
            out.accept(net.github.claraworlddom.serilis.common.fluids.MoltenRockBucketItem.of(SerilisItems.MOLTEN_ROCK_BUCKET.get(),
                    new net.github.claraworlddom.serilis.common.fluids.MoltenContents(c, net.github.claraworlddom.serilis.common.world.geology.MagmaComposition.HEAT_STEPS - 1)));
        }
    }
    private static void fillWoodTab(CreativeModeTab.ItemDisplayParameters params, CreativeModeTab.Output out) {
        out.accept(SerilisItems.TWIG);
        out.accept(SerilisItems.DRIFTWOOD);
        out.accept(SerilisItems.OAK_BOARD);
        out.accept(SerilisItems.SPRUCE_BOARD);
        out.accept(SerilisItems.BIRCH_BOARD);
        out.accept(SerilisItems.JUNGLE_BOARD);
        out.accept(SerilisItems.ACACIA_BOARD);
        out.accept(SerilisItems.DARK_OAK_BOARD);
        out.accept(SerilisItems.MANGROVE_BOARD);
        out.accept(SerilisItems.CRIMSON_BOARD);
        out.accept(SerilisItems.WARPED_BOARD);
        out.accept(SerilisItems.CHERRY_BOARD);
    }
    private static void fillFloraTab(CreativeModeTab.ItemDisplayParameters params, CreativeModeTab.Output out) {
        out.accept(SerilisItems.SWITCHGRASS);
        out.accept(SerilisItems.BLUESTEM);
        out.accept(SerilisItems.GRAMA);
        out.accept(SerilisItems.FESCUE);
        out.accept(SerilisItems.PRAIRIE_GRASS);
    }
    private static void fillMiscTab(CreativeModeTab.ItemDisplayParameters params, CreativeModeTab.Output out) {
        out.accept(SerilisItems.SHARP_BONE);
    }
    private static void fillDebugTab(CreativeModeTab.ItemDisplayParameters params, CreativeModeTab.Output out) {
        out.accept(SerilisItems.GEOLOGY_PROBE);
        out.accept(SerilisItems.HEAT_PROBE);
        SerilisItems.DEBUG_BLOCKS.forEach(out::accept);
    }

    private static DeferredHolder<CreativeModeTab, CreativeModeTab> register(String name, Supplier<ItemStack> icon, CreativeModeTab.DisplayItemsGenerator displayItems) {
        return CREATIVE_TABS.register(name, () -> CreativeModeTab.builder()
                .icon(icon)
                .title(Component.translatable(Serilis.MODID + ".creative_tab." + name))
                .displayItems(displayItems)
                .build());
    }
}
