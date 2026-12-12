package net.github.claraworlddom.serilis.client.preview;

import com.mojang.blaze3d.platform.NativeImage;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.MaterialColours;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.Period;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Map preview of a Serilis terran world, opened from the world creation screen's "Customize" button: the map on the
 * left, and a side panel with the views, a legend and what lies under the cursor; the seed can be typed in or rolled.
 * Terrain colours are the average colours of the blocks the generator will place (see {@code preview_colours.json},
 * written by the asset generator), shaded by slope on land and by depth under water.
 */
public class TerrainPreviewScreen extends Screen {
    private static final Identifier TEXTURE_ID = Identifier.fromNamespaceAndPath(Serilis.MODID, "dynamic/terrain_preview");
    private static final ThreadPoolExecutor PREVIEW_WORKERS = (ThreadPoolExecutor) Executors.newFixedThreadPool(SerilisClientConfig.previewThreads() + 1,
            Thread.ofPlatform().daemon().name("serilis-preview-", 0).factory());
    /**
     * Terrains of the last few previews (seed and generator settings), so going back to one (cancelling the size
     * screen, cycling the period round, retyping a seed) doesn't route its rivers again (seconds of work).
     */
    private static final Map<String, TerrainSections> TERRAINS = new java.util.LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, TerrainSections> eldest) {
            return size() > 3;
        }
    };
    /** Area shown for unbounded flat worlds, in blocks. */
    private static final int UNBOUNDED_SPAN = 16384;
    // layout, in GUI pixels
    private static final int MARGIN = 8, SIDEBAR = 132, HEADER = 30, FOOTER = 30, LEGEND_ROWS = 6;
    /** Milliseconds after the last keystroke in the seed box before the map is re-rendered. */
    private static final long SEED_DEBOUNCE = 700;
    private static final int TEXT = 0xFFFFFFFF, DIM = 0xFFA0A0A0, PANEL = 0xA0000000;

    private final CreateWorldScreen parent;
    private final WorldCreationContext context;
    private final @Nullable SLChunkGenerator generator;

    private enum Mode {
        TERRAIN, TEMPERATURE, HUMIDITY, WIND;

        Component label() {
            return Component.translatable("serilis.preview.mode." + name().toLowerCase(Locale.ROOT));
        }
    }

    private Mode mode = Mode.TERRAIN;
    private final List<Button> modeButtons = new ArrayList<>();
    private @Nullable EditBox seedBox;
    private long seedEditedAt = -1;
    private long seed;
    private @Nullable TerrainSections terrain;
    private @Nullable ClimateModel climate;
    private int texWidth, texHeight;
    private double blocksPerPixel;
    /**
     * The picture being drawn: the debug map's tiles at the preview's scale, with heights, surfaces and the climate
     * per pixel (so switching views only recolours).
     */
    private @Nullable PreviewTiles tiles;
    private boolean arrowsDrawn, surfacesCounted;
    private int recolourRow = -1;
    /** Finished previews (seed, settings and size), so going back to one shows it at once. */
    private static final Map<String, PreviewTiles> FINISHED = new java.util.LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, PreviewTiles> eldest) {
            return size() > 3;
        }
    };
    private String tilesKey = "";
    /** The most common ground surfaces of the finished map, for the terrain legend: {material, count}. */
    private List<int[]> commonSurfaces = List.of();
    /** Bumped whenever a render starts or the screen closes, so stale background work stops. */
    private volatile int renderGeneration;

    private @Nullable DynamicTexture texture;
    private boolean textureDirty;
    // where the map is drawn this frame, in GUI pixels
    private int mapX, mapY, mapW, mapH;


    public TerrainPreviewScreen(CreateWorldScreen parent, WorldCreationContext context) {
        super(Component.translatable("serilis.preview.title"));
        this.parent = parent;
        this.context = context;
        this.generator = context.selectedDimensions().overworld() instanceof SLChunkGenerator sl ? sl : null;
    }

    @Override
    protected void init() {
        int sideX = this.width - MARGIN - SIDEBAR;
        modeButtons.clear();
        int y = HEADER + 12;
        for (Mode m : Mode.values()) {
            Button button = Button.builder(m.label(), b -> setMode(m)).bounds(sideX, y, SIDEBAR, 18).build();
            button.active = m != mode;
            modeButtons.add(addRenderableWidget(button));
            y += 20;
        }
        if (generator != null) addRenderableWidget(Button.builder(Component.translatable("serilis.world_size.title"),
                b -> minecraft.gui.setScreen(new WorldSizeScreen(parent, generator))).bounds(sideX, y + 4, SIDEBAR, 18).build());
        if (generator != null) {
            // the geological period: Cenozoic (modern), Early Ediacaran (mats, first multicellular life), Tonian (microbes)
            SLChunkGenerator current = generator;
            Period period = current.period();
            addRenderableWidget(Button.builder(Component.translatable("serilis.period.button", Component.translatable(period.translationKey())), b -> {
                SLChunkGenerator changed = current.withPeriod(period.next());
                parent.getUiState().updateDimensions((registries, dimensions) -> dimensions.replaceOverworldGenerator(registries, changed));
                minecraft.gui.setScreen(new TerrainPreviewScreen(parent, parent.getUiState().getSettings()));
            }).bounds(sideX, y + 26, SIDEBAR, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable(period.translationKey() + ".tooltip"))).build());
        }

        int footerY = this.height - FOOTER + 5;
        int seedWidth = Math.min(180, Math.max(90, this.width - 2 * MARGIN - 2 * 100 - 16));
        String typed = seedBox != null ? seedBox.getValue() : Long.toString(seed);
        seedBox = new EditBox(this.font, MARGIN, footerY, seedWidth, 20, Component.translatable("serilis.preview.seed"));
        seedBox.setMaxLength(64);
        seedBox.setHint(Component.translatable("serilis.preview.seed_hint"));
        seedBox.setValue(typed);
        seedBox.setResponder(text -> seedEditedAt = Util.getMillis());
        addRenderableWidget(seedBox);
        addRenderableWidget(Button.builder(Component.translatable("serilis.preview.new_seed"), b -> {
            setSeed(WorldOptions.randomSeed());
            startRender();
        }).bounds(MARGIN + seedWidth + 6, footerY, 96, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose())
                .bounds(this.width - MARGIN - 96, footerY, 96, 20).build());

        if (tiles == null && generator != null) {
            // the preview has to show the world that will actually be created, so an empty seed gets filled in now
            OptionalLong parsed = WorldOptions.parseSeed(parent.getUiState().getSeed());
            setSeed(parsed.isPresent() ? parsed.getAsLong() : WorldOptions.randomSeed());
            startRender();
        }
    }

    private void setMode(Mode mode) {
        this.mode = mode;
        for (int i = 0; i < modeButtons.size(); i++) modeButtons.get(i).active = Mode.values()[i] != mode;
        recolourRow = 0; // reuse samples, including the current coarse pass
        arrowsDrawn = false;
    }

    private void setSeed(long seed) {
        this.seed = seed;
        parent.getUiState().setSeed(Long.toString(seed));
        if (seedBox != null) {
            seedBox.setValue(Long.toString(seed));
            seedEditedAt = -1;
        }
    }

    // ---------------------------------------------------------------- rendering the map

    private void startRender() {
        if (generator == null) return;
        int generation = ++renderGeneration;
        PREVIEW_WORKERS.getQueue().clear(); // coalesce revisions; cancelled renders must not retain an unbounded queue
        WorldShape shape = generator.shape();
        terrain = previewTerrain();
        climate = generator.climateFor(terrain);
        // route the rivers right away on a worker (samples wait for it anyway); the legend says so meanwhile
        TectonicTerrainHolder.prepare(terrain, PREVIEW_WORKERS);

        double spanX = shape.bounded() ? shape.width() : UNBOUNDED_SPAN;
        double spanZ = shape.bounded() ? shape.height() : UNBOUNDED_SPAN;
        double scale = SerilisClientConfig.previewResolution() / Math.max(spanX, spanZ);
        int width = Math.max(1, (int) Math.round(spanX * scale)), height = Math.max(1, (int) Math.round(spanZ * scale));
        blocksPerPixel = spanX / width;

        if (texture == null || width != texWidth || height != texHeight) {
            closeTexture();
            texWidth = width;
            texHeight = height;
            texture = new DynamicTexture(() -> "Serilis terrain preview", width, height, true);
            minecraft.getTextureManager().register(TEXTURE_ID, texture);
        }
        texture.getPixels().fillRect(0, 0, width, height, 0);
        textureDirty = true;
        arrowsDrawn = false;
        surfacesCounted = false;
        commonSurfaces = List.of();
        tilesKey = PreviewTiles.key(terrainKey(), width, height);
        PreviewTiles known;
        synchronized (FINISHED) {
            known = FINISHED.get(tilesKey);
        }
        if (known != null) {
            tiles = known;
            recolourRow = 0; // all of it, from the finished samples
            return;
        }
        recolourRow = -1;
        // Workers take drafts of every tile, centre first, then the full tiles; the arrays belong to this revision only.
        tiles = new PreviewTiles(terrain, climate, width, height, blocksPerPixel, MaterialColours::material, SerilisClientConfig.previewProgressive());
        tiles.start(PREVIEW_WORKERS, SerilisClientConfig.previewThreads(), () -> renderGeneration != generation);
    }

    /** Everything that changes the terrain: the seed and the generator's settings (and the preview's caches). */
    private String terrainKey() {
        int cells = SerilisClientConfig.previewClimateCache() ? SerilisClientConfig.previewClimateCells() : 0;
        int caves = SerilisClientConfig.previewCaveRegions();
        return seed + "|" + generator.getSeaLevel() + "|" + generator.shape() + "|" + generator.verticalScale() + "|"
                + generator.erosionStrength() + "|" + generator.generationRevision() + "|" + generator.period() + "|" + cells + "|" + caves;
    }

    /** The terrain for the current seed and settings, from the last few previews if it was shown recently. */
    private TerrainSections previewTerrain() {
        int cells = SerilisClientConfig.previewClimateCache() ? SerilisClientConfig.previewClimateCells() : 0;
        int caves = SerilisClientConfig.previewCaveRegions();
        String key = terrainKey();
        synchronized (TERRAINS) {
            TerrainSections known = TERRAINS.get(key);
            if (known != null) return known;
        }
        var noises = context.worldgenLoadContext().lookupOrThrow(Registries.NOISE);
        TerrainSections made = generator.terrainForSeed(noises, seed, cells, caves);
        synchronized (TERRAINS) {
            TERRAINS.put(key, made);
        }
        return made;
    }

    /** Starts routing a terrain's rivers in the background, once. */
    private static final class TectonicTerrainHolder {
        private static final java.util.Set<TerrainSections> STARTED = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

        static void prepare(TerrainSections terrain, java.util.concurrent.Executor executor) {
            if (terrain.terrain().hydrologyReady()) return;
            synchronized (STARTED) {
                if (!STARTED.add(terrain)) return;
            }
            executor.execute(() -> terrain.terrain().hydrology());
        }
    }

    private double blockX(double pixelX) {
        return (pixelX + 0.5 - texWidth / 2.0) * blocksPerPixel;
    }

    private double blockZ(double pixelZ) {
        return (pixelZ + 0.5 - texHeight / 2.0) * blocksPerPixel;
    }

    /** Whether the map has a pixel's samples yet (a draft's or the full tile's; false off the map). */
    private boolean sampled(int i) {
        return tiles != null && i < tiles.heights.length && tiles.heights[i] != Integer.MIN_VALUE;
    }

    @Override
    public void tick() {
        // a typed seed is applied once typing pauses (text seeds are hashed the way world creation does)
        if (seedEditedAt >= 0 && Util.getMillis() - seedEditedAt > SEED_DEBOUNCE && seedBox != null) {
            seedEditedAt = -1;
            OptionalLong parsed = WorldOptions.parseSeed(seedBox.getValue());
            if (parsed.isPresent() && parsed.getAsLong() != seed) {
                seed = parsed.getAsLong();
                parent.getUiState().setSeed(seedBox.getValue());
                startRender();
            }
        }
        if (texture == null || tiles == null) return;
        PreviewTiles t = tiles;
        NativeImage pixels = texture.getPixels();
        long deadline = System.nanoTime() + SerilisClientConfig.previewPaintMillis() * 1_000_000L;
        // a view change (or a finished preview shown again) recolours every pixel from its samples, a budget a tick
        while (recolourRow >= 0 && recolourRow < texHeight) {
            int z = recolourRow++;
            for (int x = 0; x < texWidth; x++) pixels.setPixel(x, z, colour(x, z));
            textureDirty = true;
            if (System.nanoTime() >= deadline) break;
        }
        if (recolourRow == texHeight) recolourRow = -1;
        // finished tiles (drafts first, then full ones) are copied in as they come; a tile is 64 x 64 pixels
        PreviewTiles.Piece piece;
        while ((piece = t.poll()) != null) {
            int x0 = piece.tx() * PreviewTiles.TILE, z0 = piece.tz() * PreviewTiles.TILE;
            for (int z = z0; z < Math.min(texHeight, z0 + PreviewTiles.TILE); z++)
                for (int x = x0; x < Math.min(texWidth, x0 + PreviewTiles.TILE); x++) pixels.setPixel(x, z, colour(x, z));
            textureDirty = true;
            if (System.nanoTime() >= deadline) break;
        }
        if (t.failure() != null) {
            Serilis.LOGGER.error("World preview failed", t.failure());
            tiles = null;
            return;
        }
        if (t.complete() && !surfacesCounted) {
            surfacesCounted = true;
            countSurfaces();
            synchronized (FINISHED) {
                FINISHED.put(tilesKey, t);
            }
        }
        if (mode == Mode.WIND && !arrowsDrawn && t.complete() && recolourRow < 0) {
            drawWindArrows(pixels);
            arrowsDrawn = true;
            textureDirty = true;
        }
        if (textureDirty) {
            texture.upload();
            textureDirty = false;
        }
    }

    private void countSurfaces() {
        Map<Integer, Integer> counts = new HashMap<>();
        int[] surfaces = tiles.surfaces;
        for (int i = 0; i < surfaces.length; i++) {
            if (surfaces[i] < 0 || tiles.water[i] != Integer.MIN_VALUE) continue;
            if (!generator.blockFor(surfaces[i]).getFluidState().isEmpty()) continue;
            counts.merge(surfaces[i], 1, Integer::sum);
        }
        List<int[]> list = new ArrayList<>();
        counts.forEach((m, n) -> list.add(new int[]{m, n}));
        list.sort((a, b) -> Integer.compare(b[1], a[1]));
        commonSurfaces = list.subList(0, Math.min(LEGEND_ROWS, list.size()));
    }

    private int colour(int x, int z) {
        int i = z * texWidth + x;
        if (!sampled(i)) return 0; // off the map, or not drawn yet
        PreviewTiles t = tiles;
        int terrainColour = t.argb[i];
        boolean water = t.water[i] != Integer.MIN_VALUE;
        float[] temperature = t.temperature, humidity = t.humidity, windX = t.windX, windZ = t.windZ;
        return switch (mode) {
            case TERRAIN -> terrainColour;
            // climate views keep the terrain's relief visible underneath
            case TEMPERATURE -> blend(ramp((temperature[i] + 25) / 60, TEMPERATURE_RAMP), terrainColour, water ? 0.55 : 0.3);
            // a strong ramp (the relief still shows through) over neutral water, so wet land doesn't read as sea
            case HUMIDITY -> water ? blend(0xFF46505A, terrainColour, 0.6) : blend(ramp(humidity[i], HUMIDITY_RAMP), terrainColour, 0.7);
            case WIND -> blend(ramp(Math.sqrt(windX[i] * windX[i] + windZ[i] * windZ[i]) / 20, WIND_RAMP), terrainColour, 0.45);
        };
    }

    private static final int[] TEMPERATURE_RAMP = {0xFF2B3BD6, 0xFF4FA8F0, 0xFFE8F4F0, 0xFFF2D04A, 0xFFE8701E, 0xFFB01818};
    private static final int[] HUMIDITY_RAMP = {0xFF8C4A1E, 0xFFE0B050, 0xFFF0E8A0, 0xFF78C850, 0xFF1E9C64, 0xFF1478B4, 0xFF283CA0};
    private static final int[] WIND_RAMP = {0xFF404858, 0xFF4C78A0, 0xFF78B4C8, 0xFFE0E8E0, 0xFFF0B060};

    /** Colour along evenly spaced stops, t in 0..1. */
    private static int ramp(double t, int[] stops) {
        double scaled = Math.clamp(t, 0, 1) * (stops.length - 1);
        int i = Math.min((int) scaled, stops.length - 2);
        return blend(stops[i + 1], stops[i], scaled - i);
    }

    /** {@code a} weighted by {@code t}, {@code b} by 1 - t. */
    private static int blend(int a, int b, double t) {
        return ARGB.srgbLerp((float) Math.clamp(t, 0, 1), b, a);
    }

    private void drawWindArrows(NativeImage pixels) {
        int spacing = 16;
        for (int cz = spacing / 2; cz < texHeight; cz += spacing) {
            for (int cx = spacing / 2; cx < texWidth; cx += spacing) {
                int i = cz * texWidth + cx;
                if (!sampled(i)) continue;
                float[] windX = tiles.windX, windZ = tiles.windZ;
                double speed = Math.sqrt(windX[i] * windX[i] + windZ[i] * windZ[i]);
                if (speed < 0.5) continue;
                double dx = windX[i] / speed, dz = windZ[i] / speed, length = Math.min(7, 2 + speed / 3);
                // shaft, then two barbs at the head
                drawLine(pixels, cx - dx * length, cz - dz * length, cx + dx * length, cz + dz * length);
                double hx = cx + dx * length, hz = cz + dz * length;
                drawLine(pixels, hx, hz, hx - (dx + dz) * 2.5, hz - (dz - dx) * 2.5);
                drawLine(pixels, hx, hz, hx - (dx - dz) * 2.5, hz - (dz + dx) * 2.5);
            }
        }
    }

    private void drawLine(NativeImage pixels, double x0, double z0, double x1, double z1) {
        int steps = (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0)) * 2) + 1;
        for (int s = 0; s <= steps; s++) {
            int x = (int) Math.round(x0 + (x1 - x0) * s / steps), z = (int) Math.round(z0 + (z1 - z0) * s / steps);
            if (x >= 0 && z >= 0 && x < texWidth && z < texHeight) pixels.setPixel(x, z, 0xFFFFFFFF);
        }
    }

    /** The colour a surface material shows on the map: its texture's average colour, else its map colour. */
    private static int materialColour(int material) {
        return MaterialColours.material(material);
    }

    // ---------------------------------------------------------------- drawing the screen

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        graphics.centeredText(this.font, this.title, this.width / 2, 8, TEXT);
        if (generator == null) {
            graphics.centeredText(this.font, Component.translatable("serilis.preview.unsupported"), this.width / 2, this.height / 2, TEXT);
            return;
        }
        WorldShape shape = generator.shape();
        String info = shape.bounded()
                ? String.format(Locale.ROOT, "%s · %d × %d blocks", projectionName(shape), shape.width(), shape.height())
                : projectionName(shape) + " · unbounded";
        graphics.centeredText(this.font, info, this.width / 2, 19, DIM);
        if (texture == null) return;

        // fit the map into the area left of the side panel, keeping its aspect ratio
        int areaX = MARGIN, areaW = this.width - 3 * MARGIN - SIDEBAR;
        int areaY = HEADER + 4, areaH = this.height - HEADER - FOOTER - 8;
        double fit = Math.min(areaW / (double) texWidth, areaH / (double) texHeight);
        mapW = Math.max(1, (int) (texWidth * fit));
        mapH = Math.max(1, (int) (texHeight * fit));
        mapX = areaX + (areaW - mapW) / 2;
        mapY = areaY + (areaH - mapH) / 2;
        graphics.fill(mapX - 1, mapY - 1, mapX + mapW + 1, mapY + mapH + 1, 0xFF000000);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE_ID, mapX, mapY, 0, 0, mapW, mapH, texWidth, texHeight, texWidth, texHeight);
        if (tiles != null && !tiles.complete()) {
            // progress bar along the bottom edge of the map (full tiles; drafts show first)
            int done = (int) (mapW * tiles.progress());
            graphics.fill(mapX, mapY + mapH - 3, mapX + mapW, mapY + mapH, 0x80000000);
            graphics.fill(mapX, mapY + mapH - 3, mapX + done, mapY + mapH, 0xFF7FD06A);
        }

        int sideX = this.width - MARGIN - SIDEBAR;
        graphics.text(this.font, Component.translatable("serilis.preview.view"), sideX, HEADER + 2, DIM);
        int y = HEADER + 12 + Mode.values().length * 20 + 30;
        y = drawLegend(graphics, sideX, y) + 6;
        drawHover(graphics, mouseX, mouseY, sideX, y, this.height - FOOTER - 4);
    }

    private static String projectionName(WorldShape shape) {
        String name = shape.projection().name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** The legend for the current view, from {@code y}; returns the y below it. */
    private int drawLegend(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.text(this.font, Component.translatable("serilis.preview.legend"), x, y, DIM);
        y += 11;
        switch (mode) {
            case TERRAIN -> {
                if (commonSurfaces.isEmpty()) {
                    graphics.text(this.font, Component.translatable(terrain != null && !terrain.terrain().hydrologyReady()
                            ? "serilis.preview.routing" : "serilis.preview.rendering"), x, y, TEXT);
                    return y + 10;
                }
                for (int[] entry : commonSurfaces) {
                    graphics.fill(x, y, x + 8, y + 8, materialColour(entry[0]));
                    graphics.outline(x, y, 8, 8, 0xFF000000);
                    String name = this.font.plainSubstrByWidth(generator.blockFor(entry[0]).getBlock().getName().getString(), SIDEBAR - 12);
                    graphics.text(this.font, name, x + 12, y, TEXT);
                    y += 10;
                }
                return y;
            }
            case TEMPERATURE -> {
                return gradient(graphics, x, y, TEMPERATURE_RAMP, "-25°C", "5", "35°C");
            }
            case HUMIDITY -> {
                return gradient(graphics, x, y, HUMIDITY_RAMP, "dry", "50%", "wet");
            }
            case WIND -> {
                return gradient(graphics, x, y, WIND_RAMP, "calm", "10", "20 m/s");
            }
        }
        return y;
    }

    private int gradient(GuiGraphicsExtractor graphics, int x, int y, int[] ramp, String low, String mid, String high) {
        for (int i = 0; i < SIDEBAR; i++) graphics.fill(x + i, y, x + i + 1, y + 8, ramp(i / (double) (SIDEBAR - 1), ramp));
        graphics.outline(x, y, SIDEBAR, 8, 0xFF000000);
        y += 10;
        graphics.text(this.font, low, x, y, DIM);
        graphics.centeredText(this.font, mid, x + SIDEBAR / 2, y, DIM);
        graphics.text(this.font, high, x + SIDEBAR - this.font.width(high), y, DIM);
        return y + 10;
    }

    /** What is under the cursor, in a panel from {@code top} to {@code bottom}. */
    private void drawHover(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int x, int top, int bottom) {
        if (bottom - top < 24) return;
        graphics.fill(x - 3, top - 3, x + SIDEBAR + 3, bottom, PANEL);
        List<String> lines = new ArrayList<>();
        if (mouseX >= mapX && mouseX < mapX + mapW && mouseY >= mapY && mouseY < mapY + mapH && terrain != null) {
            int px = Math.min(texWidth - 1, (int) ((mouseX - mapX) / (double) mapW * texWidth));
            int pz = Math.min(texHeight - 1, (int) ((mouseY - mapY) / (double) mapH * texHeight));
            int bx = (int) Math.floor(blockX(px)), bz = (int) Math.floor(blockZ(pz));
            lines.add(String.format(Locale.ROOT, "x %d, z %d", bx, bz));
            if (!generator.shape().contains(bx, bz)) {
                lines.add(Component.translatable("serilis.preview.outside").getString());
            } else if (!sampled(pz * texWidth + px) || tiles.surfaces[pz * texWidth + px] < 0) {
                lines.add(Component.translatable("serilis.preview.rendering").getString());
            } else {
                int i = pz * texWidth + px;
                PreviewTiles t = tiles;
                float[] temperature = t.temperature, humidity = t.humidity, windX = t.windX, windZ = t.windZ;
                lines.add(generator.blockFor(t.surfaces[i]).getBlock().getName().getString());
                lines.add(String.format(Locale.ROOT, "ground y %d", t.heights[i]));
                if (t.water[i] != Integer.MIN_VALUE) lines.add(String.format(Locale.ROOT, "water %d deep", t.water[i] - t.heights[i]));
                double speed = Math.sqrt(windX[i] * windX[i] + windZ[i] * windZ[i]);
                double bearing = (Math.toDegrees(Math.atan2(windX[i], -windZ[i])) + 360) % 360;
                lines.add(String.format(Locale.ROOT, "%.1f°C, humidity %.0f%%", temperature[i], humidity[i] * 100));
                lines.add(String.format(Locale.ROOT, "wind %.1f m/s to %s", speed, compass(bearing)));
                lines.add(terrain.terrain().describe(bx, bz));
            }
        } else {
            lines.add(Component.translatable("serilis.preview.hint").getString());
        }
        int y = top;
        for (String line : lines) {
            for (FormattedCharSequence part : this.font.split(Component.literal(line), SIDEBAR)) {
                if (y + 9 > bottom) return;
                graphics.text(this.font, part, x, y, y == top ? TEXT : 0xFFD0D0D0);
                y += 10;
            }
        }
    }

    private static String compass(double bearing) {
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return names[(int) Math.round(bearing / 45) % 8];
    }

    // ---------------------------------------------------------------- lifecycle

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        renderGeneration++; // stop any background tiles still queued
        tiles = null;
        closeTexture();
        super.removed();
    }

    private void closeTexture() {
        if (texture != null) {
            minecraft.getTextureManager().release(TEXTURE_ID);
            texture = null;
        }
    }
}
