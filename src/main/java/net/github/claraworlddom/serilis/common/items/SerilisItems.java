package net.github.claraworlddom.serilis.common.items;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.fluids.MoltenRockBucketItem;
import net.github.claraworlddom.serilis.common.fluids.SerilisFluids;
import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SandType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class SerilisItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Serilis.MODID);

    public static final DeferredItem<Item> SHARP_BONE = ITEMS.registerItem("sharp_bone", Item::new, p ->
            p.sword(ItemTiers.BONE, 3.0F, -2.4F).component(DataComponents.ENCHANTABLE, null).stacksTo(1));
    public static final DeferredItem<Item> FLINT_FLAKE = ITEMS.registerItem("flint_flake", Item::new, p ->
            p.sword(ToolMaterial.STONE, 3.0F, -2.4F).stacksTo(1));
    public static final DeferredItem<Item> FLINT_CORE = ITEMS.registerItem("flint_core", Item::new, p ->
            p.sword(ToolMaterial.STONE, 3.0F, -2.4F).stacksTo(1));

    public static final DeferredItem<Item> OAK_BOARD = ITEMS.registerSimpleItem("boards/oak");
    public static final DeferredItem<Item> SPRUCE_BOARD = ITEMS.registerSimpleItem("boards/spruce");
    public static final DeferredItem<Item> BIRCH_BOARD = ITEMS.registerSimpleItem("boards/birch");
    public static final DeferredItem<Item> JUNGLE_BOARD = ITEMS.registerSimpleItem("boards/jungle");
    public static final DeferredItem<Item> ACACIA_BOARD = ITEMS.registerSimpleItem("boards/acacia");
    public static final DeferredItem<Item> DARK_OAK_BOARD = ITEMS.registerSimpleItem("boards/dark_oak");
    public static final DeferredItem<Item> MANGROVE_BOARD = ITEMS.registerSimpleItem("boards/mangrove");
    public static final DeferredItem<Item> CRIMSON_BOARD = ITEMS.registerSimpleItem("boards/crimson");
    public static final DeferredItem<Item> WARPED_BOARD = ITEMS.registerSimpleItem("boards/warped");
    public static final DeferredItem<Item> CHERRY_BOARD = ITEMS.registerSimpleItem("boards/cherry");

    public static final DeferredItem<BlockItem> CLAY = ITEMS.registerSimpleBlockItem("soil/clay", SerilisBlocks.CLAY);
    public static final DeferredItem<BlockItem> RED_CLAY = ITEMS.registerSimpleBlockItem("soil/red_clay", SerilisBlocks.RED_CLAY);
    public static final DeferredItem<BlockItem> SANDY_CLAY = ITEMS.registerSimpleBlockItem("soil/sandy_clay", SerilisBlocks.SANDY_CLAY);
    public static final DeferredItem<BlockItem> SANDY_CLAY_LOAM = ITEMS.registerSimpleBlockItem("soil/sandy_clay_loam", SerilisBlocks.SANDY_CLAY_LOAM);
    public static final DeferredItem<BlockItem> SANDY_LOAM = ITEMS.registerSimpleBlockItem("soil/sandy_loam", SerilisBlocks.SANDY_LOAM);
    public static final DeferredItem<BlockItem> LOAMY_SAND = ITEMS.registerSimpleBlockItem("soil/loamy_sand", SerilisBlocks.LOAMY_SAND);
    public static final DeferredItem<BlockItem> SAND = ITEMS.registerSimpleBlockItem("soil/sand", SerilisBlocks.SAND);
    public static final DeferredItem<BlockItem> RED_SAND = ITEMS.registerSimpleBlockItem("soil/red_sand", SerilisBlocks.RED_SAND);
    public static final DeferredItem<BlockItem> SILT = ITEMS.registerSimpleBlockItem("soil/silt", SerilisBlocks.SILT);
    public static final DeferredItem<BlockItem> SILTY_CLAY = ITEMS.registerSimpleBlockItem("soil/silty_clay", SerilisBlocks.SILTY_CLAY);
    public static final DeferredItem<BlockItem> SILTY_CLAY_LOAM = ITEMS.registerSimpleBlockItem("soil/silty_clay_loam", SerilisBlocks.SILTY_CLAY_LOAM);
    public static final DeferredItem<BlockItem> SILTY_LOAM = ITEMS.registerSimpleBlockItem("soil/silty_loam", SerilisBlocks.SILTY_LOAM);
    public static final DeferredItem<BlockItem> CLAY_LOAM = ITEMS.registerSimpleBlockItem("soil/clay_loam", SerilisBlocks.CLAY_LOAM);
    public static final DeferredItem<BlockItem> LOAM = ITEMS.registerSimpleBlockItem("soil/loam", SerilisBlocks.LOAM);
    public static final DeferredItem<BlockItem> PERMAFROST = ITEMS.registerSimpleBlockItem("soil/permafrost", SerilisBlocks.PERMAFROST);
    public static final DeferredItem<BlockItem> CHALKY_SOIL = ITEMS.registerSimpleBlockItem("soil/chalky_soil", SerilisBlocks.CHALKY_SOIL);
    public static final DeferredItem<BlockItem> PEAT = ITEMS.registerSimpleBlockItem("soil/peat", SerilisBlocks.PEAT);
    public static final DeferredItem<BlockItem> VOLCANIC_SOIL = ITEMS.registerSimpleBlockItem("soil/volcanic_soil", SerilisBlocks.VOLCANIC_SOIL);

    public static final DeferredItem<BlockItem> LIMESTONE = ITEMS.registerSimpleBlockItem("limestone/limestone", SerilisBlocks.LIMESTONE);
    public static final DeferredItem<BlockItem> LIMESTONE_ROCK = ITEMS.registerSimpleBlockItem("limestone/limestone_rock", SerilisBlocks.LIMESTONE_ROCK);
    public static final DeferredItem<BlockItem> LIMESTONE_BOULDER = ITEMS.registerSimpleBlockItem("limestone/limestone_boulder", SerilisBlocks.LIMESTONE_BOULDER);
    public static final DeferredItem<BlockItem> LIMESTONE_FLINT_ROCK = ITEMS.registerSimpleBlockItem("limestone/limestone_flint_rock", SerilisBlocks.LIMESTONE_FLINT_ROCK);

    /** Items for every sand colour (yellow and red are SAND and RED_SAND). */
    public static final Map<SandType, DeferredItem<BlockItem>> SANDS;
    /** Items for every rock's blocks, in creative-tab order: stone, gravel, loose rock per rock. */
    public static final Map<RockType, List<DeferredItem<BlockItem>>> ROCKS;

    static {
        Map<SandType, DeferredItem<BlockItem>> sands = new EnumMap<>(SandType.class);
        for (SandType sand : SandType.values()) {
            sands.put(sand, switch (sand) {
                case YELLOW -> SAND;
                case RED -> RED_SAND;
                default -> ITEMS.registerSimpleBlockItem("soil/" + sand.id(), SerilisBlocks.SANDS.get(sand));
            });
        }
        SANDS = Collections.unmodifiableMap(sands);

        Map<RockType, List<DeferredItem<BlockItem>>> rocks = new EnumMap<>(RockType.class);
        for (RockType rock : RockType.values()) {
            SerilisBlocks.RockBlocks blocks = SerilisBlocks.ROCKS.get(rock);
            String dir = rock.id() + "/" + rock.id();
            boolean limestone = rock == RockType.LIMESTONE;
            List<DeferredItem<BlockItem>> items = new ArrayList<>();
            items.add(limestone ? LIMESTONE : ITEMS.registerSimpleBlockItem(dir, blocks.stone()));
            items.add(ITEMS.registerSimpleBlockItem(dir + "_gravel", blocks.gravel()));
            items.add(limestone ? LIMESTONE_ROCK : ITEMS.registerSimpleBlockItem(dir + "_rock", blocks.loose()));
            items.add(limestone ? LIMESTONE_BOULDER : ITEMS.registerSimpleBlockItem(dir + "_boulder", blocks.boulder()));
            items.add(ITEMS.registerSimpleBlockItem(dir + "_cobblestone", blocks.cobblestone()));
            rocks.put(rock, List.copyOf(items));
        }
        ROCKS = Collections.unmodifiableMap(rocks);
    }

    public static final DeferredItem<BlockItem> FIRN = ITEMS.registerSimpleBlockItem("firn", SerilisBlocks.FIRN);

    /** Bucket of molten rock ({@code molten_rock_bucket}): it carries the composition and heat it holds. */
    public static final DeferredItem<MoltenRockBucketItem> MOLTEN_ROCK_BUCKET = ITEMS.registerItem("molten_rock_bucket",
            p -> new MoltenRockBucketItem(SerilisFluids.MOLTEN_ROCK.get(), p), p -> p.craftRemainder(Items.BUCKET).stacksTo(1));
    /** Crystal mush and hydrothermal deposit block items, in creative-tab order. */
    public static final List<DeferredItem<BlockItem>> VOLCANIC;

    static {
        List<DeferredItem<BlockItem>> volcanic = new ArrayList<>();
        for (MagmaComposition c : MagmaComposition.values()) {
            volcanic.add(ITEMS.registerSimpleBlockItem("crystal_mush/" + c.id(), SerilisBlocks.CRYSTAL_MUSH.get(c)));
        }
        volcanic.add(ITEMS.registerSimpleBlockItem("volcanic/glassy_basalt", SerilisBlocks.GLASSY_BASALT));
        volcanic.add(ITEMS.registerSimpleBlockItem("volcanic/pillow_basalt", SerilisBlocks.PILLOW_BASALT));
        volcanic.add(ITEMS.registerSimpleBlockItem("volcanic/hyaloclastite", SerilisBlocks.HYALOCLASTITE));
        for (Deposit d : Deposit.values()) volcanic.add(ITEMS.registerSimpleBlockItem(d.path(), SerilisBlocks.DEPOSITS.get(d)));
        volcanic.add(ITEMS.registerSimpleBlockItem("biogenic/fossil_stromatolite_head", SerilisBlocks.FOSSIL_STROMATOLITE_HEAD));
        VOLCANIC = List.copyOf(volcanic);
    }

    /** Organism items, in creative-tab order (floating mats are placed on water, like lily pads). */
    public static final List<DeferredItem<? extends Item>> LIFE = java.util.Arrays.stream(
            net.github.claraworlddom.serilis.common.world.geology.Organism.values()).<DeferredItem<? extends Item>>map(o -> o.form
                    == net.github.claraworlddom.serilis.common.world.geology.Organism.Form.FLOATING
            ? ITEMS.registerItem("life/" + o.id(), p -> new PlaceOnWaterBlockItem(SerilisBlocks.ORGANISMS.get(o).get(), p), p -> p.useBlockDescriptionPrefix())
            : ITEMS.registerSimpleBlockItem("life/" + o.id(), SerilisBlocks.ORGANISMS.get(o))).toList();

    public static final DeferredItem<BlockItem> DETRITUS = ITEMS.registerSimpleBlockItem("life/detritus", SerilisBlocks.DETRITUS);

    // debug tools //

    /** Handheld geology probe: cross-sections, rock/soil/plate maps and block information (see {@link GeologyProbeItem}). */
    public static final DeferredItem<Item> GEOLOGY_PROBE = ITEMS.registerItem("geology_probe", GeologyProbeItem::new, p -> p.stacksTo(1));
    /** Heat probe: a block's exact temperature and net heat flow (see {@link HeatProbeItem}). */
    public static final DeferredItem<Item> HEAT_PROBE = ITEMS.registerItem("heat_probe", HeatProbeItem::new, p -> p.stacksTo(1));

    public static final List<DeferredItem<BlockItem>> DEBUG_BLOCKS = SerilisBlocks.DEBUG_BLOCKS.stream()
            .map(block -> ITEMS.registerSimpleBlockItem(block)).toList();

    public static final DeferredItem<BlockItem> PEBBLE = ITEMS.registerSimpleBlockItem("pebble", SerilisBlocks.PEBBLE);
    public static final DeferredItem<BlockItem> TWIG = ITEMS.registerSimpleBlockItem("twig", SerilisBlocks.TWIG);
    public static final DeferredItem<BlockItem> DRIFTWOOD = ITEMS.registerSimpleBlockItem("driftwood", SerilisBlocks.DRIFTWOOD);
    public static final DeferredItem<BlockItem> SWITCHGRASS = ITEMS.registerSimpleBlockItem("switchgrass", SerilisBlocks.SWITCHGRASS);
    public static final DeferredItem<BlockItem> BLUESTEM = ITEMS.registerSimpleBlockItem("bluestem", SerilisBlocks.BLUESTEM);
    public static final DeferredItem<BlockItem> GRAMA = ITEMS.registerSimpleBlockItem("grama", SerilisBlocks.GRAMA);
    public static final DeferredItem<BlockItem> FESCUE = ITEMS.registerSimpleBlockItem("fescue", SerilisBlocks.FESCUE);
    public static final DeferredItem<BlockItem> PRAIRIE_GRASS = ITEMS.registerSimpleBlockItem("prairie_grass", SerilisBlocks.PRAIRIE_GRASS);

}
