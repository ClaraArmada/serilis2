package net.github.claraworlddom.serilis.assetgen;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SandType;
import net.github.claraworlddom.serilis.common.world.geology.SoilType;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

/**
 * Build-time generator for every rock, gravel, loose rock, soil and sand asset: textures (see {@link TextureGen}),
 * blockstates, block and item models, item definitions, loot tables, translations and mining tags; also the wood
 * family (boards, their recipes, flat log items, leaves dropping twigs), debug blocks and placeholder grasses.
 * <p>
 * Hand-made files always win: anything that already exists under {@code src/main/resources} is left alone (so a
 * hand-drawn texture or a hand-written blockstate replaces the generated one). Translations and mining tags can't be
 * split across two files, so those are merged: the hand-written file plus the generated entries, written as one.
 * <p>
 * Usage: {@code AssetGen <output dir> <src/main/resources>}
 */
public final class AssetGen {
    private static final String MOD = "serilis";
    /** Loose-rock models drawn for limestone, reused for every rock with the texture swapped. */
    private static final String[] LOOSE_ROCK_MODELS = {"large_rock", "rock", "small_rock", "small_rock_3", "rock_pile"};
    /** Boulder models drawn for limestone, likewise reused. */
    private static final String[] BOULDER_MODELS = {"boulder1", "boulder2", "boulder3"};

    private final Path out;
    private final Path existing;
    private final Map<String, String> lang = new LinkedHashMap<>();
    private final Set<String> pickaxe = new TreeSet<>(), shovel = new TreeSet<>();
    // vanilla block tags: motion-blocking (heightmaps, rain, spawning only count tagged blocks), stone, dirt, sand
    private final Set<String> motion = new TreeSet<>(), baseStone = new TreeSet<>(), dirt = new TreeSet<>(), sandTag = new TreeSet<>();
    // item tags: any rock's cobblestone makes stone tools, furnaces and the like
    private final Set<String> stoneToolMaterials = new TreeSet<>(), stoneCraftingMaterials = new TreeSet<>();
    /** Cobblestones drawn as vanilla's cobblestone tinted with the rock's colour: block id -> RGB. */
    private final Map<String, Integer> cobbleTints = new TreeMap<>();
    /**
     * Vanilla cobblestone averages neutral grey at this level; a tint can only darken it, so rocks lighter than this
     * (by more than a little) get their own cobblestone texture instead.
     */
    private static final double VANILLA_COBBLE_GREY = 128, TINT_HEADROOM = 1.08;
    /** Soils and sands drawn with a vanilla texture instead of a generated one: block -> texture. */
    private static final Map<String, String> VANILLA_TEXTURED = Map.of(
            "soil/clay", "minecraft:block/clay",
            "soil/sand", "minecraft:block/sand");
    /** Hand-made solid blocks that belong in the motion-blocking tag too. */
    private static final String[] HAND_MADE_SOLID = {"firn"};
    private int written, skipped;

    private AssetGen(Path out, Path existing) {
        this.out = out;
        this.existing = existing;
    }

    public static void main(String[] args) throws IOException {
        AssetGen gen = new AssetGen(Path.of(args[0]), Path.of(args[1]));
        gen.run();
    }

    private void run() throws IOException {
        if (Files.exists(out)) {
            try (var paths = Files.walk(out)) {
                paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
        for (RockType rock : RockType.values()) rock(rock);
        for (SoilType soil : SoilType.values()) {
            granular("soil/" + soil.id(), TextureGen.soilSet(soil), title(soil.id()));
            dirt.add(MOD + ":soil/" + soil.id());
        }
        for (SandType sand : SandType.values()) {
            granular("soil/" + sand.id(), TextureGen.sandSet(sand), title(sand.id()));
            sandTag.add(MOD + ":soil/" + sand.id());
        }
        debugAssets();
        testStructure();
        grasses();
        for (Wood wood : WOODS) wood(wood);
        writeLang();
        writePreviewColours();
        writeTag("data/minecraft/tags/block/mineable/pickaxe.json", pickaxe);
        writeTag("data/minecraft/tags/block/mineable/shovel.json", shovel);
        for (String block : HAND_MADE_SOLID) motion.add(MOD + ":" + block);
        writeTag("data/minecraft/tags/block/blocks_motion_no_leaves.json", motion);
        writeTag("data/minecraft/tags/block/base_stone_overworld.json", baseStone);
        writeTag("data/minecraft/tags/block/dirt.json", dirt);
        writeTag("data/minecraft/tags/block/sand.json", sandTag);
        writeTag("data/minecraft/tags/item/stone_tool_materials.json", stoneToolMaterials);
        writeTag("data/minecraft/tags/item/stone_crafting_materials.json", stoneCraftingMaterials);
        writeCobbleTints();
        System.out.println("assetgen: wrote " + written + " files, kept " + skipped + " hand-made");
    }

    /** Game-test scenes place 9x9 floors: declaring a 1x1 template lets parallel scenes overwrite one another. */
    private void testStructure() throws IOException {
        String path = "data/" + MOD + "/structure/test_empty.nbt";
        if (handMade(path)) return;
        Path file = out.resolve(path);
        Files.createDirectories(file.getParent());
        try (DataOutputStream nbt = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
            nbt.writeByte(10); nbt.writeUTF(""); // root compound
            nbt.writeByte(9); nbt.writeUTF("size"); nbt.writeByte(3); nbt.writeInt(3);
            nbt.writeInt(10); nbt.writeInt(10); nbt.writeInt(10);
            nbt.writeByte(9); nbt.writeUTF("entities"); nbt.writeByte(10); nbt.writeInt(0);
            nbt.writeByte(9); nbt.writeUTF("blocks"); nbt.writeByte(10); nbt.writeInt(0);
            nbt.writeByte(9); nbt.writeUTF("palette"); nbt.writeByte(10); nbt.writeInt(1);
            nbt.writeByte(8); nbt.writeUTF("id"); nbt.writeUTF("minecraft:air"); nbt.writeByte(0);
            nbt.writeByte(3); nbt.writeUTF("DataVersion"); nbt.writeInt(5023); // Minecraft 26.3
            nbt.writeByte(0);
        }
        written++;
    }

    // ---------------------------------------------------------------- rocks

    private void rock(RockType rock) throws IOException {
        String id = rock.id(), dir = id + "/";
        String stone = dir + id, gravel = dir + id + "_gravel", loose = dir + id + "_rock";

        // stone: variants (cube_all, plus mirrored copies) or, for layered rocks, cube_column with a top
        if (!handMade(blockstate(stone))) {
            int[][] sides = TextureGen.rockSides(rock);
            int[][] tops = rock.layered() ? TextureGen.rockTops(rock) : null;
            List<String> models = new ArrayList<>();
            for (int v = 0; v < sides.length; v++) {
                String tex = stone + suffix(v);
                texture("block/" + tex, sides[v]);
                if (tops != null) {
                    String top = stone + "_top" + suffix(v);
                    texture("block/" + top, tops[v]);
                    model("block/" + tex, "{\"parent\":\"minecraft:block/cube_column\",\"textures\":{\"side\":\"" + ref("block/" + tex)
                            + "\",\"end\":\"" + ref("block/" + top) + "\"}}");
                    models.add(tex);
                } else {
                    model("block/" + tex, cubeAll(tex));
                    model("block/" + tex + "_mirrored", "{\"parent\":\"minecraft:block/cube_mirrored_all\",\"textures\":{\"all\":\"" + ref("block/" + tex) + "\"}}");
                    models.add(tex);
                    models.add(tex + "_mirrored");
                }
            }
            write(blockstate(stone), randomVariants(models));
        }
        blockItem(stone);
        // stone breaks into its cobblestone, unless mined with silk touch
        String cobble = dir + id + "_cobblestone";
        String miningDrop = rock.miningProduct() != null ? rock.miningProduct() : MOD + ":" + cobble;
        write("data/" + MOD + "/loot_table/blocks/" + stone + ".json",
                "{\"type\":\"minecraft:block\",\"pools\":[{\"entries\":[{\"type\":\"minecraft:alternatives\",\"children\":["
                        + "{\"type\":\"minecraft:item\",\"condition\":\"minecraft:tool/can_silk_touch\",\"name\":\"" + MOD + ":" + stone + "\"},"
                        + "{\"type\":\"minecraft:item\",\"condition\":{\"type\":\"minecraft:survives_explosion\"},\"name\":\"" + miningDrop + "\"}]}],"
                        + "\"rolls\":1}],\"random_sequence\":\"" + MOD + ":blocks/" + stone + "\"}");
        cobblestone(rock, cobble, stone);
        lang.put("block." + MOD + "." + stone.replace('/', '.'), title(id));
        pickaxe.add(MOD + ":" + stone);
        motion.add(MOD + ":" + stone);
        baseStone.add(MOD + ":" + stone);

        // gravel
        if (!handMade(blockstate(gravel))) {
            int[][] set = TextureGen.gravelSet(rock);
            List<String> models = new ArrayList<>();
            for (int v = 0; v < set.length; v++) {
                String tex = gravel + suffix(v);
                texture("block/" + tex, set[v]);
                model("block/" + tex, cubeAll(tex));
                models.add(tex);
            }
            write(blockstate(gravel), randomVariants(models));
        }
        blockItem(gravel);
        selfDrop(gravel);
        lang.put("block." + MOD + "." + gravel.replace('/', '.'), title(id) + " Gravel");
        shovel.add(MOD + ":" + gravel);
        motion.add(MOD + ":" + gravel);

        // loose rock: limestone's hand-drawn models and blockstate with this rock's texture, and a recoloured sprite
        String textureRef = rock == RockType.LIMESTONE ? ref("block/limestone") : ref("block/" + stone);
        for (String model : LOOSE_ROCK_MODELS) {
            String source = read("assets/" + MOD + "/models/block/limestone/limestone_" + model + ".json");
            model("block/" + dir + id + "_" + model, source.replace("\"" + MOD + ":block/limestone\"", "\"" + textureRef + "\""));
        }
        write(blockstate(loose), read("assets/" + MOD + "/blockstates/limestone/limestone_rock.json")
                .replace(MOD + ":block/limestone/limestone_", MOD + ":block/" + dir + id + "_"));
        String sprite = "item/rock/" + dir + id + "_rock";
        if (!handMade(texturePath(sprite))) {
            BufferedImage template = ImageIO.read(existing.resolve("assets/" + MOD + "/textures/item/rock/limestone/limestone_rock.png").toFile());
            writeImage(texturePath(sprite), TextureGen.rockItem(template, TextureGen.rockSides(rock)[0]));
        }
        model("item/" + loose, "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"" + ref(sprite) + "\"}}");
        write("assets/" + MOD + "/items/" + loose + ".json", itemDefinition("item/" + loose));
        selfDrop(loose);
        lang.put("block." + MOD + "." + loose.replace('/', '.'), title(id) + " Rock");
        motion.add(MOD + ":" + loose);

        // boulder: likewise from limestone's; breaks into loose rocks unless mined with silk touch
        String boulder = dir + id + "_boulder";
        for (String model : BOULDER_MODELS) {
            String source = read("assets/" + MOD + "/models/block/limestone/limestone_" + model + ".json");
            model("block/" + dir + id + "_" + model, source.replace("\"" + MOD + ":block/limestone\"", "\"" + textureRef + "\""));
        }
        write(blockstate(boulder), read("assets/" + MOD + "/blockstates/limestone/limestone_boulder.json")
                .replace(MOD + ":block/limestone/limestone_", MOD + ":block/" + dir + id + "_"));
        String boulderSprite = "item/rock/" + dir + id + "_boulder";
        if (!handMade(texturePath(boulderSprite))) {
            BufferedImage template = ImageIO.read(existing.resolve("assets/" + MOD + "/textures/item/rock/limestone/limestone_boulder.png").toFile());
            writeImage(texturePath(boulderSprite), TextureGen.rockItem(template, TextureGen.rockSides(rock)[0]));
        }
        model("item/" + boulder, "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"" + ref(boulderSprite) + "\"}}");
        write("assets/" + MOD + "/items/" + boulder + ".json", itemDefinition("item/" + boulder));
        write("data/" + MOD + "/loot_table/blocks/" + boulder + ".json",
                "{\"type\":\"minecraft:block\",\"pools\":[{\"entries\":[{\"type\":\"minecraft:alternatives\",\"children\":["
                        + "{\"type\":\"minecraft:item\",\"condition\":\"minecraft:tool/can_silk_touch\",\"name\":\"" + MOD + ":" + boulder + "\"},"
                        + "{\"type\":\"minecraft:item\",\"condition\":{\"type\":\"minecraft:survives_explosion\"},\"name\":\"" + MOD + ":" + loose + "\","
                        + "\"modifier\":[{\"type\":\"minecraft:set_count\",\"count\":{\"type\":\"minecraft:uniform\",\"min\":2,\"max\":4}}]}]}],"
                        + "\"rolls\":1}],\"random_sequence\":\"" + MOD + ":blocks/" + boulder + "\"}");
        lang.put("block." + MOD + "." + boulder.replace('/', '.'), title(id) + " Boulder");
        pickaxe.add(MOD + ":" + boulder);
        motion.add(MOD + ":" + boulder);
    }

    /**
     * A rock's cobblestone. Rocks no lighter than vanilla's cobblestone use it, tinted with the rock's average colour
     * (block tint from {@code cobble_tints.json}, a constant tint on the item); lighter rocks, which a tint can't
     * brighten to, get their own texture of broken stones.
     */
    private void cobblestone(RockType rock, String cobble, String stone) throws IOException {
        int[] sides = TextureGen.rockSides(rock)[0];
        double r = 0, g = 0, b = 0;
        for (int p : sides) {
            r += (p >> 16) & 255;
            g += (p >> 8) & 255;
            b += p & 255;
        }
        r /= sides.length;
        g /= sides.length;
        b /= sides.length;
        double brightest = Math.max(r, Math.max(g, b));
        if (!handMade(blockstate(cobble))) {
            if (brightest <= VANILLA_COBBLE_GREY * TINT_HEADROOM) {
                int tint = channel(r) << 16 | channel(g) << 8 | channel(b);
                cobbleTints.put(MOD + ":" + cobble, tint);
                model("block/" + cobble, "{\"parent\":\"" + MOD + ":block/tinted_cube_all\",\"textures\":{\"all\":\"minecraft:block/cobblestone\"}}");
                write(blockstate(cobble), "{\"variants\":{\"\":{\"model\":\"" + ref("block/" + cobble) + "\"}}}");
                write("assets/" + MOD + "/items/" + cobble + ".json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\""
                        + ref("block/" + cobble) + "\",\"tints\":[{\"type\":\"minecraft:constant\",\"value\":" + tint + "}]}}");
            } else {
                int[][] set = TextureGen.cobbleSet(rock);
                List<String> models = new ArrayList<>();
                for (int v = 0; v < set.length; v++) {
                    String tex = cobble + suffix(v);
                    texture("block/" + tex, set[v]);
                    model("block/" + tex, cubeAll(tex));
                    models.add(tex);
                }
                write(blockstate(cobble), randomVariants(models));
                blockItem(cobble);
            }
        }
        selfDrop(cobble);
        // and back into stone in a furnace
        write("data/" + MOD + "/recipe/" + rock.id() + "_from_cobblestone.json",
                "{\"type\":\"minecraft:smelting\",\"category\":\"blocks\",\"cookingtime\":200,\"experience\":0.1,"
                        + "\"ingredient\":\"" + MOD + ":" + cobble + "\",\"result\":{\"id\":\"" + MOD + ":" + stone + "\"}}");
        lang.put("block." + MOD + "." + cobble.replace('/', '.'), title(rock.id()) + " Cobblestone");
        pickaxe.add(MOD + ":" + cobble);
        motion.add(MOD + ":" + cobble);
        stoneToolMaterials.add(MOD + ":" + cobble);
        stoneCraftingMaterials.add(MOD + ":" + cobble);
    }

    /** A tint channel: the rock's average over vanilla cobblestone's grey, at most 1. */
    private static int channel(double average) {
        return (int) Math.round(255 * Math.min(1, average / VANILLA_COBBLE_GREY));
    }

    private void writeCobbleTints() throws IOException {
        write("assets/" + MOD + "/models/block/tinted_cube_all.json", TINTED_CUBE_ALL);
        StringBuilder sb = new StringBuilder("{\n");
        Iterator<Map.Entry<String, Integer>> it = cobbleTints.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Integer> e = it.next();
            sb.append(String.format(Locale.ROOT, "  \"%s\": \"#%06X\"", e.getKey(), e.getValue())).append(it.hasNext() ? ",\n" : "\n");
        }
        write("assets/" + MOD + "/cobble_tints.json", sb.append("}\n").toString());
    }

    private static String face(String side) {
        return "\"" + side + "\":{\"texture\":\"#all\",\"cullface\":\"" + side + "\",\"tintindex\":0}";
    }

    /** cube_all with every face tinted (tint index 0), for recoloured vanilla textures. */
    private static final String TINTED_CUBE_ALL = "{\"parent\":\"minecraft:block/block\",\"textures\":{\"particle\":\"#all\"},\"elements\":[{"
            + "\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{"
            + face("down") + "," + face("up") + "," + face("north") + "," + face("south") + "," + face("west") + "," + face("east") + "}}]}";

    // ---------------------------------------------------------------- debug blocks and tools

    /** Debug blocks: a framed panel with a letter; the geology probe's item sprite. */
    private void debugAssets() throws IOException {
        String[][] blocks = {
                {"atmosphere_probe", "Atmosphere Probe", "A", "4C8FD0"},
                {"temperature_debug", "Temperature Probe", "T", "D0603C"},
                {"wind_debug", "Wind Probe", "W", "7CC4D8"},
                {"gravity_debug", "Gravity Debug Block", "G", "8C6CC8"},
                {"chemical_debug", "Chemical Debug Block", "C", "6CC060"},
        };
        for (String[] b : blocks) {
            String block = b[0];
            if (!handMade(blockstate(block))) {
                writeImage(texturePath("block/debug/" + block), DebugArt.panel(b[2].charAt(0), Integer.parseInt(b[3], 16)));
                model("block/" + block, "{\"parent\":\"minecraft:block/cube_all\",\"textures\":{\"all\":\"" + ref("block/debug/" + block) + "\"}}");
                write(blockstate(block), "{\"variants\":{\"\":{\"model\":\"" + ref("block/" + block) + "\"}}}");
            }
            blockItem(block);
            selfDrop(block);
            lang.putIfAbsent("block." + MOD + "." + block, b[1]);
            pickaxe.add(MOD + ":" + block);
            motion.add(MOD + ":" + block);
        }
        String probe = "geology_probe";
        if (!handMade(texturePath("item/" + probe))) writeImage(texturePath("item/" + probe), DebugArt.geologyProbe());
        model("item/" + probe, "{\"parent\":\"minecraft:item/handheld\",\"textures\":{\"layer0\":\"" + ref("item/" + probe) + "\"}}");
        write("assets/" + MOD + "/items/" + probe + ".json", itemDefinition("item/" + probe));
    }

    // ---------------------------------------------------------------- plants

    /**
     * The prairie grasses other than switchgrass (which is hand-made): placeholder sprites ({@link GrassArt}) and the
     * same blockstate, models, item and loot as switchgrass. Any hand-made file replaces its generated one.
     */
    private void grasses() throws IOException {
        String blockstateTemplate = read(blockstate("switchgrass"));
        String itemTemplate = read("assets/" + MOD + "/items/switchgrass.json");
        String lootTemplate = read("data/" + MOD + "/loot_table/blocks/switchgrass.json");
        for (GrassArt.Species species : GrassArt.Species.values()) {
            String name = species.name().toLowerCase(Locale.ROOT);
            BufferedImage[] art = GrassArt.draw(species);
            if (!handMade(texturePath("block/" + name + "_bottom"))) writeImage(texturePath("block/" + name + "_bottom"), art[0]);
            if (!handMade(texturePath("block/" + name + "_top"))) writeImage(texturePath("block/" + name + "_top"), art[1]);
            for (String half : new String[]{"bottom", "top"}) {
                model("block/" + name + "_" + half, "{\"parent\":\"minecraft:block/tinted_cross\",\"render_type\":\"cutout\","
                        + "\"textures\":{\"cross\":\"" + ref("block/" + name + "_" + half) + "\"}}");
            }
            write(blockstate(name), blockstateTemplate.replace("switchgrass", name));
            model("item/" + name, "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"" + ref("block/" + name + "_bottom") + "\"}}");
            write("assets/" + MOD + "/items/" + name + ".json", itemTemplate.replace("switchgrass", name));
            write("data/" + MOD + "/loot_table/blocks/" + name + ".json", lootTemplate.replace("switchgrass", name));
            lang.putIfAbsent("block." + MOD + "." + name, title(name));
        }
    }

    // ---------------------------------------------------------------- wood

    /**
     * A vanilla wood: its board item ({@code serilis:boards/<name>}, registered in {@code SerilisItems}), and the
     * leaves' sapling chances by fortune level (null for leaves that drop no sapling).
     */
    private record Wood(String name, boolean stem, boolean leaves, float[] saplingChances) {
        String log() {
            return name + (stem ? "_stem" : "_log");
        }
    }

    private static final float[] SAPLING = {0.05f, 0.0625f, 0.083333336f, 0.1f};
    private static final float[] JUNGLE_SAPLING = {0.025f, 0.027777778f, 0.03125f, 0.041666668f, 0.1f};
    private static final Wood[] WOODS = {
            new Wood("oak", false, true, SAPLING),
            new Wood("spruce", false, true, SAPLING),
            new Wood("birch", false, true, SAPLING),
            new Wood("jungle", false, true, JUNGLE_SAPLING),
            new Wood("acacia", false, true, SAPLING),
            new Wood("dark_oak", false, true, SAPLING),
            new Wood("mangrove", false, true, null),
            new Wood("cherry", false, true, SAPLING),
            new Wood("crimson", true, false, null),
            new Wood("warped", true, false, null),
    };

    private void wood(Wood wood) throws IOException {
        String name = wood.name(), board = "boards/" + name, planks = "minecraft:" + name + "_planks";
        model("item/" + board, "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"" + ref("item/" + name + "_board") + "\"}}");
        write("assets/" + MOD + "/items/" + board + ".json", itemDefinition("item/" + board));
        lang.putIfAbsent("item." + MOD + "." + board.replace('/', '.'), title(name) + " Board");
        // four boards make a plank (and nine, shapeless, from the recipe book)
        write("data/minecraft/recipe/" + name + "_planks.json", "{\"type\":\"minecraft:crafting_shaped\",\"pattern\":[\"##\",\"##\"],"
                + "\"key\":{\"#\":\"" + ref(board) + "\"},\"result\":{\"id\":\"" + planks + "\",\"count\":1}}");
        write("data/" + MOD + "/recipe/" + name + "_boards.json", "{\"type\":\"minecraft:crafting_shapeless\",\"group\":\"plank\",\"ingredients\":["
                + String.join(",", Collections.nCopies(9, "\"" + ref(board) + "\"")) + "],\"result\":{\"count\":1,\"id\":\"" + planks + "\"}}");
        // logs are carried as a flat item sprite rather than a block
        String log = wood.log();
        write("assets/minecraft/models/item/" + log + ".json", "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"minecraft:item/" + log + "\"}}");
        write("assets/minecraft/items/" + log + ".json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"minecraft:item/" + log + "\"}}");
        if (wood.leaves()) leaves(wood);
    }

    /** Leaves drop themselves to shears or silk touch, else a sapling (if any) and sometimes twigs instead of sticks. */
    private void leaves(Wood wood) throws IOException {
        String leaves = "minecraft:" + wood.name() + "_leaves";
        String keep = "{\"type\":\"minecraft:any_of\",\"terms\":[\"minecraft:tool/can_shear\",\"minecraft:tool/can_silk_touch\"]}";
        String twig = "{\"type\":\"minecraft:item\",\"condition\":{\"type\":\"minecraft:table_bonus\",\"chances\":[0.02,0.022222223,0.025,0.033333335,0.1],"
                + "\"enchantment\":\"minecraft:fortune\"},\"modifier\":[{\"type\":\"minecraft:set_count\",\"count\":{\"type\":\"minecraft:uniform\",\"max\":2.0,\"min\":1.0}},"
                + "{\"type\":\"minecraft:explosion_decay\"}],\"name\":\"" + ref("twig") + "\"}";
        String self = "{\"type\":\"minecraft:item\",\"condition\":" + keep + ",\"name\":\"" + leaves + "\"}";
        String pools;
        if (wood.saplingChances() == null) {
            pools = "{\"entries\":[{\"type\":\"minecraft:alternatives\",\"children\":[" + self + "," + twig + "]}],\"rolls\":1}";
        } else {
            StringBuilder chances = new StringBuilder();
            for (float c : wood.saplingChances()) chances.append(chances.isEmpty() ? "" : ",").append(c);
            String sapling = "{\"type\":\"minecraft:item\",\"condition\":{\"type\":\"minecraft:all_of\",\"terms\":[{\"type\":\"minecraft:survives_explosion\"},"
                    + "{\"type\":\"minecraft:table_bonus\",\"chances\":[" + chances + "],\"enchantment\":\"minecraft:fortune\"}]},"
                    + "\"name\":\"minecraft:" + wood.name() + "_sapling\"}";
            pools = "{\"entries\":[{\"type\":\"minecraft:alternatives\",\"children\":[" + self + "," + sapling + "]}],\"rolls\":1},"
                    + "{\"condition\":{\"type\":\"minecraft:inverted\",\"term\":" + keep + "},\"entries\":[" + twig + "],\"rolls\":1}";
        }
        write("data/minecraft/loot_table/blocks/" + wood.name() + "_leaves.json",
                "{\"type\":\"minecraft:block\",\"pools\":[" + pools + "],\"random_sequence\":\"minecraft:blocks/" + wood.name() + "_leaves\"}");
    }

    // ---------------------------------------------------------------- soils and sands

    /** A soil or sand block: generated only if it has no hand-made blockstate (hand-made textures are still used). */
    private void granular(String block, int[][] set, String name) throws IOException {
        lang.put("block." + MOD + "." + block.replace('/', '.'), name);
        shovel.add(MOD + ":" + block);
        motion.add(MOD + ":" + block);
        blockItem(block);
        selfDrop(block);
        if (handMade(blockstate(block))) return;
        List<String> models = new ArrayList<>();
        String vanilla = VANILLA_TEXTURED.get(block);
        if (vanilla != null) {
            model("block/" + block, "{\"parent\":\"minecraft:block/cube_all\",\"textures\":{\"all\":\"" + vanilla + "\"}}");
            models.add(block);
        } else if (handMade(texturePath("block/" + block))) {
            model("block/" + block, cubeAll(block));
            models.add(block);
        } else {
            for (int v = 0; v < set.length; v++) {
                String tex = block + suffix(v);
                texture("block/" + tex, set[v]);
                model("block/" + tex, cubeAll(tex));
                models.add(tex);
            }
        }
        write(blockstate(block), randomVariants(models));
    }

    // ---------------------------------------------------------------- preview colours

    /**
     * The average colour of each ground block as seen from above (its top texture if it has one), for the world
     * preview map: map colours are too coarse (most rocks and soils share a handful).
     */
    private void writePreviewColours() throws IOException {
        List<String> blocks = new ArrayList<>();
        for (RockType rock : RockType.values()) {
            blocks.add(rock.id() + "/" + rock.id());
            blocks.add(rock.id() + "/" + rock.id() + "_gravel");
        }
        for (SoilType soil : SoilType.values()) blocks.add("soil/" + soil.id());
        for (SandType sand : SandType.values()) blocks.add("soil/" + sand.id());
        StringBuilder sb = new StringBuilder("{\n");
        boolean first = true;
        for (String block : blocks) {
            BufferedImage image = topTexture(block);
            if (image == null) continue;
            long r = 0, g = 0, b = 0;
            int n = image.getWidth() * image.getHeight();
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int p = image.getRGB(x, y);
                r += (p >> 16) & 255;
                g += (p >> 8) & 255;
                b += p & 255;
            }
            if (!first) sb.append(",\n");
            first = false;
            sb.append(String.format(Locale.ROOT, "  \"%s:%s\": \"#%02X%02X%02X\"", MOD, block, r / n, g / n, b / n));
        }
        write("assets/" + MOD + "/preview_colours.json", sb.append("\n}\n").toString());
    }

    private BufferedImage topTexture(String block) throws IOException {
        // a hand-made texture wins over a generated one, as in the game
        for (String texture : new String[]{block + "_top", block, block.replace("limestone/limestone", "limestone")}) {
            for (Path root : new Path[]{existing, out}) {
                Path file = root.resolve(texturePath("block/" + texture));
                if (Files.exists(file)) return ImageIO.read(file.toFile());
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- json pieces

    /** Every model at every quarter turn about y, equally likely. */
    private static String randomVariants(List<String> models) {
        StringBuilder sb = new StringBuilder("{\"variants\":{\"\":[");
        boolean first = true;
        for (String m : models) {
            for (int y = 0; y < 360; y += 90) {
                if (!first) sb.append(',');
                first = false;
                sb.append("{\"model\":\"").append(ref("block/" + m)).append('"');
                if (y != 0) sb.append(",\"y\":").append(y);
                sb.append('}');
            }
        }
        return sb.append("]}}").toString();
    }

    private static String cubeAll(String texture) {
        return "{\"parent\":\"minecraft:block/cube_all\",\"textures\":{\"all\":\"" + ref("block/" + texture) + "\"}}";
    }

    private static String itemDefinition(String model) {
        return "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"" + ref(model) + "\"}}";
    }

    private void blockItem(String block) throws IOException {
        // a block's item shows its first model (variant names: block, block_2...; layered rocks use the same name)
        write("assets/" + MOD + "/items/" + block + ".json", itemDefinition("block/" + block));
    }

    private void selfDrop(String block) throws IOException {
        write("data/" + MOD + "/loot_table/blocks/" + block + ".json",
                "{\"type\":\"minecraft:block\",\"pools\":[{\"condition\":{\"type\":\"minecraft:survives_explosion\"},"
                        + "\"entries\":[{\"type\":\"minecraft:item\",\"name\":\"" + MOD + ":" + block + "\"}],\"rolls\":1}],"
                        + "\"random_sequence\":\"" + MOD + ":blocks/" + block + "\"}");
    }

    private static String suffix(int variant) {
        return variant == 0 ? "" : "_" + (variant + 1);
    }

    private static String ref(String path) {
        return MOD + ":" + path;
    }

    private static String blockstate(String block) {
        return "assets/" + MOD + "/blockstates/" + block + ".json";
    }

    private static String texturePath(String texture) {
        return "assets/" + MOD + "/textures/" + texture + ".png";
    }

    /** "rock_salt" -> "Rock Salt" */
    private static String title(String id) {
        StringBuilder sb = new StringBuilder();
        for (String word : id.split("_")) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- files

    private boolean handMade(String path) {
        return Files.exists(existing.resolve(path));
    }

    private String read(String path) throws IOException {
        return Files.readString(existing.resolve(path), StandardCharsets.UTF_8);
    }

    private void texture(String texture, int[] pixels) throws IOException {
        if (handMade(texturePath(texture))) {
            skipped++;
            return;
        }
        writeImage(texturePath(texture), TextureGen.image(pixels));
    }

    private void writeImage(String path, BufferedImage image) throws IOException {
        Path target = out.resolve(path);
        Files.createDirectories(target.getParent());
        ImageIO.write(image, "png", target.toFile());
        written++;
    }

    private void model(String model, String json) throws IOException {
        write("assets/" + MOD + "/models/" + model + ".json", json);
    }

    private void write(String path, String content) throws IOException {
        if (handMade(path)) {
            skipped++;
            return;
        }
        Path target = out.resolve(path);
        Files.createDirectories(target.getParent());
        Files.writeString(target, content, StandardCharsets.UTF_8);
        written++;
    }

    private static final Pattern STRING_PAIR = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern STRING = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

    /** The hand-written translations, plus generated ones for keys they don't have. */
    private void writeLang() throws IOException {
        String path = "assets/" + MOD + "/lang/en_us.json";
        Map<String, String> merged = new LinkedHashMap<>();
        if (handMade(path)) {
            Matcher m = STRING_PAIR.matcher(read(path));
            while (m.find()) merged.put(m.group(1), m.group(2));
        }
        lang.forEach(merged::putIfAbsent);
        StringBuilder sb = new StringBuilder("{\n");
        Iterator<Map.Entry<String, String>> it = merged.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, String> e = it.next();
            sb.append("  \"").append(e.getKey()).append("\": \"").append(e.getValue()).append('"').append(it.hasNext() ? ",\n" : "\n");
        }
        writeMerged(path, sb.append("}\n").toString());
    }

    /** The hand-written tag's values plus the generated ones. */
    private void writeTag(String path, Set<String> values) throws IOException {
        Set<String> merged = new LinkedHashSet<>();
        if (handMade(path)) {
            String text = read(path);
            int start = text.indexOf("\"values\"");
            Matcher m = STRING.matcher(text.substring(text.indexOf('[', start), text.indexOf(']', start)));
            while (m.find()) merged.add(m.group(1));
        }
        merged.addAll(values);
        StringBuilder sb = new StringBuilder("{\n  \"replace\": false,\n  \"values\": [\n");
        Iterator<String> it = merged.iterator();
        while (it.hasNext()) sb.append("    \"").append(it.next()).append('"').append(it.hasNext() ? ",\n" : "\n");
        writeMerged(path, sb.append("  ]\n}\n").toString());
    }

    /** Merged files replace the hand-written copy in the built resources (the build excludes the original). */
    private void writeMerged(String path, String content) throws IOException {
        Path target = out.resolve(path);
        Files.createDirectories(target.getParent());
        Files.writeString(target, content, StandardCharsets.UTF_8);
        written++;
    }
}
