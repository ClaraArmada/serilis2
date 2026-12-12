package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.client.map.MapTileRenderer;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntUnaryOperator;

/**
 * The world creation preview's picture, drawn with the debug map's tile renderer ({@link MapTileRenderer#renderArea})
 * so it costs what the map costs at the same size (4 December 2026; before, it sampled the full surface rules and
 * the climate at every pixel, several times slower). The image is cut into {@link #TILE}-pixel tiles; worker threads
 * take a quick draft of every tile, nearest the centre first, then the full tiles, and publish each finished tile
 * ({@link #poll}) for the screen to copy into its texture. Alongside the terrain colours it keeps, per pixel, the
 * ground and water heights, the surface material (the renderer's sparse lattice, nearest point) and the climate
 * (the temperature at every pixel, as it follows the ground; humidity and wind from a lattice every
 * {@link #CLIMATE_STRIDE} pixels blended between, as they are smooth at preview scales), for the climate views and the readout under the cursor. No client classes: tests and
 * benchmarks run it headless.
 */
public final class PreviewTiles {
    public static final int TILE = MapTileRenderer.TILE;
    /** Pixels between humidity and wind samples on a full tile (a draft samples its corners and middle only). */
    static final int CLIMATE_STRIDE = 8, DRAFT_CLIMATE_STRIDE = 32;

    /** A finished tile: its tile coordinates and whether it is the full render (else the draft). */
    public record Piece(int tx, int tz, boolean full) {
    }

    private record Job(int tx, int tz, boolean full) {
    }

    public final int width, height, tilesX, tilesZ;
    public final double blocksPerPixel;
    /** Hillshaded terrain colours (ARGB; 0 off the map). */
    public final int[] argb;
    /** Ground height ({@link Integer#MIN_VALUE} off the map) and water level ({@link Integer#MIN_VALUE}: dry). */
    public final int[] heights, water;
    /** Surface material per pixel (-1 off the map or not rendered yet). */
    public final int[] surfaces;
    public final float[] temperature, humidity, windX, windZ;
    private final TerrainSections sections;
    private final ClimateModel climate;
    private final IntUnaryOperator materialColour;
    private final List<Job> jobs = new ArrayList<>();
    private final AtomicInteger next = new AtomicInteger(), fullDone = new AtomicInteger(), coveredCount = new AtomicInteger();
    private final java.util.Set<Long> covered = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final ConcurrentLinkedQueue<Piece> finished = new ConcurrentLinkedQueue<>();
    private volatile @Nullable Throwable failure;

    public PreviewTiles(TerrainSections sections, ClimateModel climate, int width, int height, double blocksPerPixel, IntUnaryOperator materialColour) {
        this(sections, climate, width, height, blocksPerPixel, materialColour, true);
    }

    /** @param drafts whether a quick draft of every tile comes before the full tiles */
    public PreviewTiles(TerrainSections sections, ClimateModel climate, int width, int height, double blocksPerPixel, IntUnaryOperator materialColour,
                        boolean drafts) {
        if (width < 1 || height < 1) throw new IllegalArgumentException("empty preview");
        this.sections = sections;
        this.climate = climate;
        this.materialColour = materialColour;
        this.width = width;
        this.height = height;
        this.blocksPerPixel = blocksPerPixel;
        tilesX = (width + TILE - 1) / TILE;
        tilesZ = (height + TILE - 1) / TILE;
        int n = width * height;
        argb = new int[n];
        heights = new int[n];
        water = new int[n];
        surfaces = new int[n];
        java.util.Arrays.fill(heights, Integer.MIN_VALUE);
        java.util.Arrays.fill(water, Integer.MIN_VALUE);
        java.util.Arrays.fill(surfaces, -1);
        temperature = new float[n];
        humidity = new float[n];
        windX = new float[n];
        windZ = new float[n];
        for (boolean full : drafts ? new boolean[]{false, true} : new boolean[]{true}) for (int[] t : centreFirst(tilesX, tilesZ)) jobs.add(new Job(t[0], t[1], full));
    }

    /** The key a finished preview is kept under: its terrain's key, its size in pixels and the tile renderer's version. */
    public static String key(String terrainKey, int width, int height) {
        return terrainKey + "|" + width + "x" + height + "|" + MapTileRenderer.VERSION;
    }

    /** Tile coordinates nearest the middle first (the eye goes there first). */
    static List<int[]> centreFirst(int tilesX, int tilesZ) {
        List<int[]> order = new ArrayList<>(tilesX * tilesZ);
        for (int tz = 0; tz < tilesZ; tz++) for (int tx = 0; tx < tilesX; tx++) order.add(new int[]{tx, tz});
        double cx = (tilesX - 1) / 2.0, cz = (tilesZ - 1) / 2.0;
        order.sort((a, b) -> Double.compare((a[0] - cx) * (a[0] - cx) + (a[1] - cz) * (a[1] - cz), (b[0] - cx) * (b[0] - cx) + (b[1] - cz) * (b[1] - cz)));
        return order;
    }

    /** Block x at the middle of a pixel column (the map is centred on 0, 0). */
    public double blockX(double pixelX) {
        return (pixelX + 0.5 - width / 2.0) * blocksPerPixel;
    }

    public double blockZ(double pixelZ) {
        return (pixelZ + 0.5 - height / 2.0) * blocksPerPixel;
    }

    /** Starts {@code workers} jobs on the executor; they stop early once {@code cancelled} turns true. */
    public void start(Executor executor, int workers, BooleanSupplier cancelled) {
        for (int w = 0; w < Math.max(1, workers); w++) executor.execute(() -> work(cancelled));
    }

    private void work(BooleanSupplier cancelled) {
        try {
            for (int j; (j = next.getAndIncrement()) < jobs.size(); ) {
                if (cancelled.getAsBoolean() || failure != null) return;
                Job job = jobs.get(j);
                // a full tile can overtake its own draft on another worker: the draft is then dropped
                if (!job.full && fullDone(job)) continue;
                if (!render(job, cancelled)) return;
            }
        } catch (Throwable t) {
            failure = t;
        }
    }

    private final java.util.Set<Long> fullTiles = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private boolean fullDone(Job job) {
        return fullTiles.contains((long) job.tx << 32 | job.tz & 0xFFFFFFFFL);
    }

    /** Renders one tile into the arrays and publishes it; false if cancelled. */
    private boolean render(Job job, BooleanSupplier cancelled) {
        double bpp = blocksPerPixel;
        double x0 = (job.tx * TILE - width / 2.0) * bpp, z0 = (job.tz * TILE - height / 2.0) * bpp;
        MapTileRenderer.Area area = MapTileRenderer.renderArea(sections, bpp, x0, z0, materialColour,
                job.full ? MapTileRenderer.Quality.FULL : MapTileRenderer.Quality.DRAFT, cancelled);
        if (area == null) return false;
        int stride = job.full ? CLIMATE_STRIDE : DRAFT_CLIMATE_STRIDE;
        // the climate on a lattice over the tile (lattice point (i, j) at pixel (i * stride, j * stride)), blended between
        int side = TILE / stride + 1;
        float[] h = new float[side * side], wx = new float[side * side], wz = new float[side * side];
        for (int j = 0; j < side; j++) {
            if (cancelled.getAsBoolean()) return false;
            for (int i = 0; i < side; i++) {
                double bx = x0 + (i * stride + 0.5) * bpp, bz = z0 + (j * stride + 0.5) * bpp;
                int k = j * side + i;
                h[k] = (float) climate.humidity(bx, bz);
                ClimateModel.Wind wind = climate.wind(bx, bz);
                wx[k] = (float) wind.x();
                wz[k] = (float) wind.z();
            }
        }
        // the temperature is cheap (latitude, height, a little noise) and follows the ground: every pixel
        MapTileRenderer.Tile tile = area.tile();
        float[] t = new float[TILE * TILE];
        for (int pz = 0; pz < TILE; pz++) {
            if (cancelled.getAsBoolean()) return false;
            for (int px = 0; px < TILE; px++) {
                int ground = tile.heights()[pz * TILE + px], level = tile.water()[pz * TILE + px];
                if (ground == Integer.MIN_VALUE) continue;
                t[pz * TILE + px] = (float) climate.temperature(x0 + (px + 0.5) * bpp, z0 + (pz + 0.5) * bpp, Math.max(ground, level));
            }
        }
        synchronized (this) {
            if (!job.full && fullDone(job)) return true; // the full tile overtook this draft
            copy(job, area, side, stride, t, h, wx, wz);
            long key = (long) job.tx << 32 | job.tz & 0xFFFFFFFFL;
            if (covered.add(key)) coveredCount.incrementAndGet();
            if (job.full) {
                fullTiles.add(key);
                fullDone.incrementAndGet();
            }
        }
        finished.add(new Piece(job.tx, job.tz, job.full));
        return true;
    }

    private void copy(Job job, MapTileRenderer.Area area, int side, int stride, float[] t, float[] h, float[] wx, float[] wz) {
        MapTileRenderer.Tile tile = area.tile();
        int xs = Math.min(TILE, width - job.tx * TILE), zs = Math.min(TILE, height - job.tz * TILE);
        for (int pz = 0; pz < zs; pz++) {
            int j = Math.min(side - 2, pz / stride);
            float fz = (pz - j * stride) / (float) stride;
            for (int px = 0; px < xs; px++) {
                int i = Math.min(side - 2, px / stride);
                float fx = (px - i * stride) / (float) stride;
                int src = pz * TILE + px, dst = (job.tz * TILE + pz) * width + job.tx * TILE + px;
                argb[dst] = tile.argb()[src];
                heights[dst] = tile.heights()[src];
                water[dst] = tile.water()[src];
                surfaces[dst] = tile.heights()[src] == Integer.MIN_VALUE ? -1 : area.material(px, pz);
                int k = j * side + i;
                temperature[dst] = t[src];
                humidity[dst] = bilinear(h, k, side, fx, fz);
                windX[dst] = bilinear(wx, k, side, fx, fz);
                windZ[dst] = bilinear(wz, k, side, fx, fz);
            }
        }
    }

    static float bilinear(float[] v, int k, int side, float fx, float fz) {
        float top = v[k] + (v[k + 1] - v[k]) * fx, bottom = v[k + side] + (v[k + side + 1] - v[k + side]) * fx;
        return top + (bottom - top) * fz;
    }

    /** The next finished tile, or null. */
    public @Nullable Piece poll() {
        return finished.poll();
    }

    /** Whether every tile has a draft or better (a whole first picture). */
    public boolean drafted() {
        return coveredCount.get() >= tilesX * tilesZ;
    }

    /** Whether every tile is fully rendered. */
    public boolean complete() {
        return fullDone.get() >= tilesX * tilesZ;
    }

    /** Share of the full tiles done, 0..1. */
    public double progress() {
        return fullDone.get() / (double) (tilesX * tilesZ);
    }

    public @Nullable Throwable failure() {
        return failure;
    }
}
