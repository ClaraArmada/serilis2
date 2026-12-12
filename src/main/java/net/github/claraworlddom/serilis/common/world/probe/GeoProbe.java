package net.github.claraworlddom.serilis.common.world.probe;

import net.github.claraworlddom.serilis.common.blocks.LooseBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.network.GeoProbePayload;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.ColumnProfile;
import net.github.claraworlddom.serilis.common.world.tectonic.Formation;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The geology probe's readings, all from the world generator (so they show the world as generated, also where
 * nothing is loaded): a vertical cross-section ahead of the player, maps of the rock, the ground and the plates
 * around them, and a report on the block they look at. Images are worked out off the server thread and sent to the
 * player's client ({@link GeoProbePayload}).
 */
public final class GeoProbe {
    public enum Mode {
        CROSS_SECTION("Cross-section"), ROCK_MAP("Rock map"), SOIL_MAP("Ground map"), PLATE_MAP("Plate map"), BLOCK_INFO("Block info"),
        FORMATION_SECTION("Formation section");

        public final String label;

        Mode(String label) {
            this.label = label;
        }

        public Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** Cross-section: blocks ahead of the player, and rows. */
    static final int SECTION_LENGTH = 128, SECTION_HEIGHT = 160;
    /** Rock and ground maps: pixels across, blocks per pixel. */
    static final int MAP_SIZE = 128, MAP_SCALE = 2;
    /** Plate map: pixels across, blocks per pixel. */
    static final int PLATE_MAP_SIZE = 128, PLATE_SCALE = 48;
    /** How far the block report reaches. */
    static final double INFO_REACH = 96;

    /** Players with an image being worked out (one at a time each). */
    private static final Set<UUID> BUSY = ConcurrentHashMap.newKeySet();

    private GeoProbe() {
    }

    private static TerrainSections terrain(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator
                ? generator.terrainSections(level.getChunkSource().randomState()) : null;
    }

    public static void use(ServerPlayer player, Mode mode) {
        ServerLevel level = player.level();
        TerrainSections terrain = terrain(level);
        if (terrain == null) {
            player.sendSystemMessage(Component.literal("The geology probe only reads Serilis worlds").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (mode == Mode.BLOCK_INFO) {
            blockInfo(player, level, terrain);
            return;
        }
        if (!BUSY.add(player.getUUID())) {
            player.sendOverlayMessage(Component.literal("Still working on the last reading..."));
            return;
        }
        double x = player.getX(), z = player.getZ(), eyeY = player.getEyeY();
        float yaw = player.getYRot();
        player.sendOverlayMessage(Component.literal(mode.label + ": reading..."));
        Util.backgroundExecutor().execute(() -> {
            try {
                GeoProbePayload image = switch (mode) {
                    case CROSS_SECTION, FORMATION_SECTION -> crossSection(terrain, x, z, eyeY, yaw, mode == Mode.FORMATION_SECTION);
                    case ROCK_MAP, SOIL_MAP -> groundMap(terrain, x, z, mode == Mode.ROCK_MAP);
                    case PLATE_MAP -> plateMap(terrain, x, z);
                    case BLOCK_INFO -> throw new AssertionError();
                };
                level.getServer().execute(() -> PacketDistributor.sendToPlayer(player, image));
            } finally {
                BUSY.remove(player.getUUID());
            }
        });
    }

    // ---------------------------------------------------------------- images

    /** A vertical slice along the player's facing, from their feet to {@link #SECTION_LENGTH} blocks ahead. */
    private static GeoProbePayload crossSection(TerrainSections terrain, double x0, double z0, double eyeY, float yaw, boolean formations) {
        double dx = -Math.sin(Math.toRadians(yaw)), dz = Math.cos(Math.toRadians(yaw));
        ColumnProfile[] columns = new ColumnProfile[SECTION_LENGTH];
        int highest = (int) eyeY;
        for (int i = 0; i < SECTION_LENGTH; i++) {
            columns[i] = terrain.column(terrain.terrain().shape().canonicalX((int) Math.floor(x0 + dx * i)), (int) Math.floor(z0 + dz * i));
            highest = Math.max(highest, columns[i].topNonAirY());
        }
        int top = highest + 10;
        int[] pixels = new int[SECTION_LENGTH * SECTION_HEIGHT];
        for (int row = 0; row < SECTION_HEIGHT; row++) {
            int y = top - row;
            for (int i = 0; i < SECTION_LENGTH; i++) {
                int material = columns[i].material(y);
                if (formations) {
                    int colour = switch (Material.kind(material)) {
                        case AIR -> 0xD2E6F1;
                        case WATER -> 0x226A9B;
                        case ROCK -> plateColour(columns[i].strata().formationAt(y));
                        default -> 0x80795C;
                    };
                    pixels[row * SECTION_LENGTH + i] = 0xFF000000 | colour;
                } else pixels[row * SECTION_LENGTH + i] = Material.kind(material) == Material.AIR ? -1 : material;
            }
        }
        double bearing = (yaw + 180 + 360) % 360;
        List<String> notes = new ArrayList<>();
        notes.add(String.format(Locale.ROOT, "Facing %s (%.0f°), %d blocks", compass(bearing), bearing, SECTION_LENGTH));
        notes.add(String.format(Locale.ROOT, "y %d at the top, %d at the bottom", top, top - SECTION_HEIGHT + 1));
        notes.add("1 pixel = 1 block, no vertical exaggeration");
        if (formations) notes.add("Colours trace formations through rock changes; event order is relative, not a date");
        return new GeoProbePayload(formations ? "Formation section" : "Cross-section", String.format(Locale.ROOT, "from %d, %d", (int) x0, (int) z0),
                SECTION_LENGTH, SECTION_HEIGHT, !formations, pixels, 0, (int) (top - eyeY), notes);
    }

    /** The rock at the top of the ground (under any soil), or the ground's surface, around the player; north up. */
    private static GeoProbePayload groundMap(TerrainSections terrain, double x0, double z0, boolean rock) {
        TectonicTerrain tectonic = terrain.terrain();
        int[] pixels = new int[MAP_SIZE * MAP_SIZE];
        for (int pz = 0; pz < MAP_SIZE; pz++) {
            for (int px = 0; px < MAP_SIZE; px++) {
                double x = tectonic.shape().canonicalX((int) Math.floor(x0 + (px - MAP_SIZE / 2) * MAP_SCALE)), z = z0 + (pz - MAP_SIZE / 2) * MAP_SCALE;
                int[] column = tectonic.sampleColumn(x, z);
                ColumnProfile profile = terrain.profile(x, z, column[0], column[1]);
                pixels[pz * MAP_SIZE + px] = rock ? Material.ROCK.with(profile.rockAt(profile.height())) : profile.surfaceMaterial();
            }
        }
        List<String> notes = new ArrayList<>();
        notes.add(String.format(Locale.ROOT, "%d blocks across, north up", MAP_SIZE * MAP_SCALE));
        notes.add(rock ? "The rock under the soil" : "The ground's surface");
        return new GeoProbePayload(rock ? "Rock map" : "Ground map", String.format(Locale.ROOT, "around %d, %d", (int) x0, (int) z0),
                MAP_SIZE, MAP_SIZE, true, pixels, MAP_SIZE / 2, MAP_SIZE / 2, notes);
    }

    /**
     * Plates around the player, each its own colour, bright where its crust is continental and dark over ocean floor,
     * with the plate edges drawn in black; the notes describe the ground under the player.
     */
    private static GeoProbePayload plateMap(TerrainSections terrain, double x0, double z0) {
        TectonicTerrain tectonic = terrain.terrain();
        int[] pixels = new int[PLATE_MAP_SIZE * PLATE_MAP_SIZE];
        Map<Long, Integer> plates = new HashMap<>();
        for (int pz = 0; pz < PLATE_MAP_SIZE; pz++) {
            for (int px = 0; px < PLATE_MAP_SIZE; px++) {
                double x = tectonic.shape().canonicalX((int) Math.floor(x0 + (px - PLATE_MAP_SIZE / 2) * PLATE_SCALE)), z = z0 + (pz - PLATE_MAP_SIZE / 2) * PLATE_SCALE;
                TectonicTerrain.PlateHit hit = tectonic.plateAt(x, z);
                long id = hit.nearest().id();
                plates.merge(id, 1, Integer::sum);
                int colour = plateColour(id);
                double crust = tectonic.crustAt(x, z);
                double shade = crust > 0 ? 1.0 : 0.45;
                int rgb = scale(colour, shade);
                if (hit.edgeDistance() < PLATE_SCALE * 0.75) rgb = 0x101010;
                if (!tectonic.shape().contains((int) Math.floor(x), (int) Math.floor(z))) rgb = 0x000000;
                pixels[pz * PLATE_MAP_SIZE + px] = 0xFF000000 | rgb;
            }
        }
        List<String> notes = new ArrayList<>();
        notes.add(String.format(Locale.ROOT, "%d blocks across, north up", PLATE_MAP_SIZE * PLATE_SCALE));
        notes.add("Bright: continental crust; dark: ocean floor");
        notes.add(plates.size() + " plates in view");
        notes.add("Here: " + tectonic.describe((int) x0, (int) z0));
        return new GeoProbePayload("Plate map", String.format(Locale.ROOT, "around %d, %d", (int) x0, (int) z0),
                PLATE_MAP_SIZE, PLATE_MAP_SIZE, false, pixels, PLATE_MAP_SIZE / 2, PLATE_MAP_SIZE / 2, notes);
    }

    private static int plateColour(long id) {
        long h = id * 0x9E3779B97F4A7C15L;
        h ^= h >>> 31;
        float hue = (h & 0xFFFF) / 65536f;
        return java.awt.Color.HSBtoRGB(hue, 0.45f, 0.95f) & 0xFFFFFF;
    }

    private static int scale(int rgb, double f) {
        int r = (int) (((rgb >> 16) & 255) * f), g = (int) (((rgb >> 8) & 255) * f), b = (int) ((rgb & 255) * f);
        return r << 16 | g << 8 | b;
    }

    // ---------------------------------------------------------------- block report

    private static volatile Map<Block, RockType> rockBlocks;

    /** The rock a block is made of, if it is one of the rock blocks. */
    public static RockType rockOf(Block block) {
        Map<Block, RockType> map = rockBlocks;
        if (map == null) {
            map = new IdentityHashMap<>();
            for (RockType rock : RockType.values()) {
                SerilisBlocks.RockBlocks blocks = SerilisBlocks.ROCKS.get(rock);
                for (var b : List.of(blocks.stone(), blocks.gravel(), blocks.loose(), blocks.boulder(), blocks.cobblestone())) map.put(b.get(), rock);
            }
            rockBlocks = map;
        }
        return map.get(block);
    }

    private static void blockInfo(ServerPlayer player, ServerLevel level, TerrainSections terrain) {
        if (!(player.pick(INFO_REACH, 1, false) instanceof net.minecraft.world.phys.BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
            player.sendOverlayMessage(Component.literal("Block info: look at a block (up to " + (int) INFO_REACH + " blocks)"));
            return;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(state.getBlock().getName().getString() + "  ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ()).withStyle(ChatFormatting.GRAY)));
        lines.add(Atmosphere.line("Hardness", String.format(Locale.ROOT, "%.2f", state.getDestroySpeed(level, pos))));
        RockType rock = rockOf(state.getBlock());
        if (rock != null) {
            lines.add(Atmosphere.line("Rock", String.format(Locale.ROOT, "%s, %s%s; weathers to %s soil and %s sand", name(rock.id()),
                    rock.category().name().toLowerCase(Locale.ROOT), rock.layered() ? ", layered" : "",
                    rock.soil().name().toLowerCase(Locale.ROOT), rock.sand().colour())));
        }
        if (state.getBlock() instanceof LooseBlock loose) {
            lines.add(Atmosphere.line("Cohesion", String.format(Locale.ROOT, "%.2f (holds a two-block drop through %.0f%% of disturbances)",
                    loose.cohesion(), loose.cohesion() * 100)));
        }
        // the column as generated: layers down from the ground, and where it sits
        int width = WorldWrap.width(level);
        int x = width == 0 ? pos.getX() : WorldWrap.wrap(pos.getX(), width), z = pos.getZ();
        ColumnProfile column = terrain.column(x, z);
        long formation = column.strata().formationAt(pos.getY());
        lines.add(Atmosphere.line("Generated formation", String.format(Locale.ROOT, "%016x, %s, relative event %d",
                formation, Formation.origin(formation).name().toLowerCase(Locale.ROOT), Formation.order(formation))));
        lines.add(Atmosphere.line("Ground", "y " + column.height() + (column.hasWater() ? ", water to y " + column.waterLevel() : "")
                + ", surface " + materialName(column.surfaceMaterial())));
        lines.add(Atmosphere.line("Layers", strata(column, 96)));
        lines.add(Atmosphere.line("Setting", terrain.terrain().describe(x, z)));
        lines.add(Atmosphere.line("Built by", stages(terrain.terrain().explain(x, z))));
        Atmosphere.Reading air = Atmosphere.read(level, pos.above());
        if (air != null) {
            lines.add(Atmosphere.line("Climate", String.format(Locale.ROOT, "%.1f °C, humidity %.0f%%", air.temperature(), air.humidity() * 100)));
        }
        lines.forEach(player::sendSystemMessage);
    }

    /**
     * The generation stages of a column, compactly: absolute heights as "y", changes signed, stages that changed
     * less than half a block left out, e.g. "regions y 140, plate boundaries +62, erosion -9, final column y 301".
     */
    static String stages(List<TectonicTerrain.Stage> stages) {
        StringBuilder sb = new StringBuilder();
        for (TectonicTerrain.Stage stage : stages) {
            if (!stage.absolute() && Math.abs(stage.value()) < 0.5) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(stage.name()).append(stage.absolute()
                    ? String.format(Locale.ROOT, " y %.0f", stage.value()) : String.format(Locale.ROOT, " %+.0f", stage.value()));
            if (stage.name().equals("hydrology") || stage.name().equals("final column")) {
                if (!stage.note().isEmpty() && !stage.note().equals("dry")) sb.append(" (").append(stage.note()).append(')');
            }
        }
        return sb.toString();
    }

    /** The rock layers from the top of the ground down {@code depth} blocks, as "name (thickness)" runs. */
    static String strata(ColumnProfile column, int depth) {
        StringBuilder sb = new StringBuilder();
        int top = column.height(), runStart = top, rock = column.rockAt(top), runs = 0;
        for (int y = top - 1; y >= top - depth && runs < 7; y--) {
            int here = column.rockAt(y);
            if (here != rock || y == top - depth) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(name(RockType.byIndex(rock).id())).append(" (").append(runStart - y).append(')');
                rock = here;
                runStart = y;
                runs++;
            }
        }
        return sb.toString();
    }

    private static String materialName(int material) {
        return SLChunkGenerator.materialBlock(material).getBlock().getName().getString();
    }

    private static String name(String id) {
        return id.replace('_', ' ');
    }

    private static String compass(double bearing) {
        return Atmosphere.compass(bearing);
    }
}
