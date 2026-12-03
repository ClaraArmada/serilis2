package net.github.claraworlddom.serilis.client.preview;

import com.mojang.blaze3d.platform.NativeImage;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.MaterialColours;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.common.world.preview.PreviewSampler;
import net.github.claraworlddom.serilis.common.world.preview.ProgressivePreview;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicIntegerArray;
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
    private double[] heights = new double[0];
    private int[] waterLevels = new int[0];
    private int[] surfaces = new int[0];
    // climate per pixel, computed with the heights so switching views only recolours
    private float[] temperature = new float[0], humidity = new float[0], windX = new float[0], windZ = new float[0];
    private boolean arrowsDrawn;
    private AtomicIntegerArray rowDone = new AtomicIntegerArray(0);
    private int nextRowToColour;
    private @Nullable ProgressivePreview preview;
    private final java.util.Map<Integer, ProgressivePreview.Row> pendingRows = new java.util.HashMap<>();
    private int paintStep, paintZ;
    private int[] displayedSteps = new int[0];
    private int recolourRow = -1;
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

        if (preview == null && generator != null) {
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
        PreviewSampler sampler = new PreviewSampler(terrain, climate, width, height, blocksPerPixel);
        heights = sampler.heights;
        waterLevels = sampler.waterLevels;
        surfaces = sampler.surfaces;
        temperature = sampler.temperature;
        humidity = sampler.humidity;
        windX = sampler.windX;
        windZ = sampler.windZ;
        rowDone = new AtomicIntegerArray(height);
        nextRowToColour = 0;
        arrowsDrawn = false;
        commonSurfaces = List.of();
        pendingRows.clear();
        paintStep = SerilisClientConfig.previewProgressive() ? 8 : 1;
        paintZ = 0;
        displayedSteps = new int[height];
        recolourRow = -1;

        // Workers share rows; the sampler's arrays belong only to this revision.
        preview = new ProgressivePreview(width, height, SerilisClientConfig.previewThreads(), PREVIEW_WORKERS,
                () -> renderGeneration != generation, sampler);
        preview.start(SerilisClientConfig.previewProgressive());
    }

    /** The terrain for the current seed and settings, from the last few previews if it was shown recently. */
    private TerrainSections previewTerrain() {
        int cells = SerilisClientConfig.previewClimateCache() ? SerilisClientConfig.previewClimateCells() : 0;
        int caves = SerilisClientConfig.previewCaveRegions();
        String key = seed + "|" + generator.getSeaLevel() + "|" + generator.shape() + "|" + generator.verticalScale() + "|"
                + generator.erosionStrength() + "|" + generator.generationRevision() + "|" + generator.period() + "|" + cells + "|" + caves;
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
        if (texture == null) return;
        NativeImage pixels = texture.getPixels();
        // Paint each pass in row order: its north-west shade sample must already be published.
        long deadline = System.nanoTime() + SerilisClientConfig.previewPaintMillis() * 1_000_000L;
        while (recolourRow >= 0 && recolourRow < texHeight) {
            int z = recolourRow++, step = displayedSteps[z];
            if (step > 0) for (int x = 0; x < texWidth; x += step)
                pixels.fillRect(x, z, Math.min(step, texWidth - x), 1, colour(x, z - z % step, step));
            textureDirty = true;
            if (System.nanoTime() >= deadline) break;
        }
        if (recolourRow == texHeight) recolourRow = -1;
        ProgressivePreview.Row ready;
        while (preview != null && (ready = preview.poll()) != null)
            pendingRows.put(rowKey(ready.z(), ready.step()), ready);
        while (paintStep > 0 && pendingRows.remove(rowKey(paintZ, paintStep)) != null) {
            int z = paintZ;
            for (int x = 0; x < texWidth; x += paintStep) {
                pixels.fillRect(x, z, Math.min(paintStep, texWidth - x), Math.min(paintStep, texHeight - z), colour(x, z, paintStep));
            }
            java.util.Arrays.fill(displayedSteps, z, Math.min(z + paintStep, texHeight), paintStep);
            if (paintStep == 1) { rowDone.set(z, 1); nextRowToColour = z + 1; }
            paintZ += paintStep;
            if (paintZ >= texHeight) { paintZ = 0; paintStep = paintStep == 1 ? 0 : 1; }
            textureDirty = true;
            if (paintStep == 0) countSurfaces();
            if (System.nanoTime() >= deadline) break;
        }
        if (preview != null && preview.failure() != null) {
            Serilis.LOGGER.error("World preview failed", preview.failure());
            preview = null;
        }
        if (mode == Mode.WIND && !arrowsDrawn && nextRowToColour == texHeight && recolourRow < 0) {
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
        for (int i = 0; i < surfaces.length; i++) {
            if (!generator.shape().contains((int) Math.floor(blockX(i % texWidth)), (int) Math.floor(blockZ(i / texWidth)))) continue;
            if (!generator.blockFor(surfaces[i]).getFluidState().isEmpty()) continue;
            counts.merge(surfaces[i], 1, Integer::sum);
        }
        List<int[]> list = new ArrayList<>();
        counts.forEach((m, n) -> list.add(new int[]{m, n}));
        list.sort((a, b) -> Integer.compare(b[1], a[1]));
        commonSurfaces = list.subList(0, Math.min(LEGEND_ROWS, list.size()));
    }

    private static int rowKey(int z, int step) { return (Integer.numberOfTrailingZeros(step) << 16) | z; }

    private int colour(int x, int z, int step) {
        WorldShape shape = generator.shape();
        if (!shape.contains((int) Math.floor(blockX(x)), (int) Math.floor(blockZ(z)))) return 0; // off the map
        int terrainColour = terrainColour(x, z, step);
        int i = z * texWidth + x;
        boolean water = heights[i] < generator.getSeaLevel() - 1 || waterLevels[i] > heights[i];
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
                if (!generator.shape().contains((int) Math.floor(blockX(cx)), (int) Math.floor(blockZ(cz)))) continue;
                int i = cz * texWidth + cx;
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

    private int terrainColour(int x, int z, int step) {
        double h = heights[z * texWidth + x];
        int seaLevel = generator.getSeaLevel();
        int material = surfaces[z * texWidth + x];
        BlockState surface = generator.blockFor(material);
        int base = materialColour(material);

        float brightness;
        if (surface.getFluidState().isEmpty()) {
            // hillshade, light from the north-west, plus a little lift with elevation
            double northWest = heights[Math.max(z - step, 0) * texWidth + Math.max(x - step, 0)];
            double slope = (h - northWest) / (blocksPerPixel * step) / Math.sqrt(terrain.terrain().verticalScale());
            double elevation = Math.clamp((h - seaLevel) / (160 * terrain.terrain().verticalScale()), 0, 1);
            brightness = (float) (Math.clamp(1 + slope * 0.8, 0.6, 1.25) * (0.85 + 0.3 * elevation));
        } else {
            // deeper water is darker, as on in-game maps
            brightness = (float) (1.05 - 0.5 * Math.clamp((seaLevel - 1 - h) / (80 * terrain.terrain().verticalScale()), 0, 1));
        }
        return ARGB.scaleRGB(base, Math.clamp(brightness, 0.3F, 1.4F));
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
        if (nextRowToColour < texHeight) {
            // progress bar along the bottom edge of the map
            int done = mapW * nextRowToColour / texHeight;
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
            } else if (pz >= rowDone.length() || rowDone.get(pz) != 1) {
                lines.add(Component.translatable("serilis.preview.rendering").getString());
            } else {
                int i = pz * texWidth + px;
                lines.add(generator.blockFor(surfaces[i]).getBlock().getName().getString());
                lines.add(String.format(Locale.ROOT, "ground y %d", (int) Math.floor(heights[i])));
                if (waterLevels[i] > heights[i] || heights[i] < generator.getSeaLevel() - 1) {
                    int surface = waterLevels[i] > heights[i] ? waterLevels[i] : generator.getSeaLevel() - 1;
                    lines.add(String.format(Locale.ROOT, "water %d deep", surface - (int) Math.floor(heights[i])));
                }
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
        renderGeneration++; // stop any background rows still queued
        preview = null;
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
