package net.github.claraworlddom.serilis.common.items;

import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;

public final class ItemTiers {
    // items that can repair bone tools, see data/serilis/tags/item/bone_tool_materials.json
    public static final TagKey<Item> BONE_TOOL_MATERIALS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Serilis.MODID, "bone_tool_materials"));

    // enchantment value must be positive; bone tools strip the enchantable component again to stay unenchantable
    public static final ToolMaterial BONE = new ToolMaterial(BlockTags.INCORRECT_FOR_WOODEN_TOOL, 12, 3.5F, 0.0F, 1, BONE_TOOL_MATERIALS);

    private ItemTiers() {
    }
}
