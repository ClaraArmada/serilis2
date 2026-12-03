package net.github.claraworlddom.serilis.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Colours for terrain materials in maps and probes: the average colour of the block's texture
 * ({@code preview_colours.json}, written by the asset generator), else its map colour. Also the cobblestone tints
 * ({@code cobble_tints.json}).
 */
public final class MaterialColours {
    private static final Identifier PREVIEW_COLOURS = Identifier.fromNamespaceAndPath(Serilis.MODID, "preview_colours.json");
    private static final Identifier COBBLE_TINTS = Identifier.fromNamespaceAndPath(Serilis.MODID, "cobble_tints.json");

    private static volatile Map<Identifier, Integer> blockColours, cobbleTints;
    private static final Map<Integer, Integer> MATERIAL_COLOURS = new ConcurrentHashMap<>();

    private MaterialColours() {
    }

    /** Opaque ARGB colour of a packed terrain material. */
    public static int material(int material) {
        return MATERIAL_COLOURS.computeIfAbsent(material, m -> {
            // molten rock glows the colour of its heat (its texture is grey, tinted in the world)
            if (TerrainSections.Material.kind(m) == TerrainSections.Material.MOLTEN) {
                int variant = TerrainSections.Material.variant(m);
                return ARGB.opaque(MagmaComposition.ofVariant(variant).colour(MagmaComposition.heatOfVariant(variant)));
            }
            return block(SLChunkGenerator.materialBlock(m));
        });
    }

    /** Opaque ARGB colour of a block as seen on a map. */
    public static int block(BlockState state) {
        Integer textured = blockColours().get(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        return textured != null ? ARGB.opaque(textured) : ARGB.opaque(state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col);
    }

    /** The tint of a cobblestone drawn as tinted vanilla cobblestone (white for the others, which have no tinted faces). */
    public static int cobbleTint(BlockState state) {
        Integer tint = cobbleTints().get(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        return tint != null ? ARGB.opaque(tint) : 0xFFFFFFFF;
    }

    private static Map<Identifier, Integer> blockColours() {
        Map<Identifier, Integer> colours = blockColours;
        if (colours == null) blockColours = colours = load(PREVIEW_COLOURS);
        return colours;
    }

    private static Map<Identifier, Integer> cobbleTints() {
        Map<Identifier, Integer> tints = cobbleTints;
        if (tints == null) cobbleTints = tints = load(COBBLE_TINTS);
        return tints;
    }

    /** A json object of block id -> "#RRGGBB". */
    private static Map<Identifier, Integer> load(Identifier file) {
        Map<Identifier, Integer> colours = new HashMap<>();
        var resource = Minecraft.getInstance().getResourceManager().getResource(file);
        if (resource.isPresent()) {
            try (Reader reader = resource.get().openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                for (var entry : json.entrySet()) {
                    colours.put(Identifier.parse(entry.getKey()), Integer.parseInt(entry.getValue().getAsString().substring(1), 16));
                }
            } catch (Exception e) {
                Serilis.LOGGER.warn("Couldn't read {}", file, e);
            }
        }
        return colours;
    }
}
