package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.client.map.MapTileRenderer;
import net.github.claraworlddom.serilis.common.world.preview.PreviewSampler;
import net.github.claraworlddom.serilis.common.world.preview.ProgressivePreview;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The world creation preview against the debug map at the same size, headless:
 * {@code ./gradlew perfTest --tests *PreviewPipelineBenchmark*}. For the default planet and Earth's, a 256 x 128 map
 * of the whole planet (the preview's default resolution) on four threads, timing the first whole picture and the
 * finished one:
 * <ul>
 *     <li>the old preview (per-pixel samples of the full surface rules and climate, a coarse pass every 8th pixel then
 *     the rest; given up after {@link #OLD_LIMIT_S} s);</li>
 *     <li>the new preview ({@link PreviewTiles}: the map's tile renderer at the preview's scale, drafts then full
 *     tiles, with the climate on a lattice);</li>
 *     <li>the debug map's own tiles at the nearest power-of-two zoom covering the same planet (drafts then full).</li>
 * </ul>
 * The rivers are routed first (shared by all three; timed on its own).
 */
@Tag("perf")
class PreviewPipelineBenchmark {
    static final long SEED = 6349830439679693665L;
    static final int THREADS = 4, OLD_LIMIT_S = 120;

    @Test
    void previewAgainstMap() throws Exception {
        for (int width : new int[]{32768, 40_000_000}) {
            WorldShape shape = WorldShape.planet(width);
            long t0 = System.nanoTime();
            TectonicTerrain terrain = new TectonicTerrain(SEED, 63, shape, 4, 1, 1, TectonicTerrain.LATEST_REVISION - 1);
            terrain.hydrology();
            System.out.printf(Locale.ROOT, "PIPELINE width %d: terrain + routing %.2f s%n", width, (System.nanoTime() - t0) / 1e9);
            int w = 256, h = Math.max(1, (int) Math.round(256.0 * shape.height() / shape.width()));
            double bpp = shape.width() / (double) w;
            ExecutorService pool = Executors.newFixedThreadPool(THREADS);
            try {
                // the old preview, fresh sections and climate cache (as a new preview gets)
                {
                    ClimateModel climate = new ClimateModel(terrain, 63, 65536);
                    TerrainSections sections = new TerrainSections(terrain, climate, 63, 4096);
                    PreviewSampler sampler = new PreviewSampler(sections, climate, w, h, bpp);
                    AtomicBoolean cancel = new AtomicBoolean();
                    ProgressivePreview job = new ProgressivePreview(w, h, THREADS, pool, cancel::get, sampler);
                    long a = System.nanoTime(), first = -1;
                    job.start(true);
                    int coarseRows = (h + 7) / 8, coarse = 0, fine = 0;
                    while (!job.complete() && job.failure() == null) {
                        ProgressivePreview.Row row = job.poll();
                        if (row == null) {
                            if (System.nanoTime() - a > OLD_LIMIT_S * 1e9) break;
                            Thread.sleep(2);
                            continue;
                        }
                        if (row.step() == 8 && ++coarse == coarseRows) first = System.nanoTime();
                        if (row.step() == 1) fine++;
                    }
                    long b = System.nanoTime();
                    cancel.set(true);
                    if (job.complete()) System.out.printf(Locale.ROOT, "PIPELINE width %d old preview %dx%d: first picture %.2f s, finished %.2f s%n",
                            width, w, h, (first - a) / 1e9, (b - a) / 1e9);
                    else System.out.printf(Locale.ROOT, "PIPELINE width %d old preview %dx%d: first picture %s, gave up after %d s with %d of %d rows (~%.0f s to finish)%n",
                            width, w, h, first < 0 ? "not reached" : String.format(Locale.ROOT, "%.2f s", (first - a) / 1e9), OLD_LIMIT_S, fine, h,
                            fine == 0 ? Double.NaN : (b - a) / 1e9 * h / fine);
                    drain(pool);
                }
                // the new preview
                {
                    ClimateModel climate = new ClimateModel(terrain, 63, 65536);
                    TerrainSections sections = new TerrainSections(terrain, climate, 63, 4096);
                    PreviewTiles tiles = new PreviewTiles(sections, climate, w, h, bpp, m -> m);
                    long a = System.nanoTime(), first = -1;
                    tiles.start(pool, THREADS, () -> false);
                    while (!tiles.complete() && tiles.failure() == null) {
                        if (first < 0 && tiles.drafted()) first = System.nanoTime();
                        Thread.sleep(1);
                    }
                    if (first < 0) first = System.nanoTime();
                    long b = System.nanoTime();
                    if (tiles.failure() != null) throw new AssertionError(tiles.failure());
                    System.out.printf(Locale.ROOT, "PIPELINE width %d new preview %dx%d (%d tiles): first picture %.2f s, finished %.2f s%n",
                            width, w, h, tiles.tilesX * tiles.tilesZ, (first - a) / 1e9, (b - a) / 1e9);
                    drain(pool);
                }
                // the debug map at the nearest zoom covering the same planet (fresh map sections, as the map screen makes)
                {
                    TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, 63, 1 << 16), 63);
                    int level = (int) Math.round(Math.log(bpp) / Math.log(2));
                    double span = MapTileRenderer.TILE * Math.pow(2, level);
                    int x0 = (int) Math.floor(-shape.width() / 2.0 / span), x1 = (int) Math.floor((shape.width() / 2.0 - 1) / span);
                    int z0 = (int) Math.floor(-shape.height() / 2.0 / span), z1 = (int) Math.floor((shape.height() / 2.0 - 1) / span);
                    long a = System.nanoTime();
                    for (MapTileRenderer.Quality q : MapTileRenderer.Quality.values()) {
                        java.util.List<Future<?>> jobs = new java.util.ArrayList<>();
                        for (int tz = z0; tz <= z1; tz++) for (int tx = x0; tx <= x1; tx++) {
                            int x = tx, z = tz;
                            jobs.add(pool.submit(() -> MapTileRenderer.render(sections, level, x, z, m -> m, q, () -> false)));
                        }
                        for (Future<?> f : jobs) f.get();
                        System.out.printf(Locale.ROOT, "PIPELINE width %d debug map level %d (%d x %d px, %d tiles): %s done at %.2f s%n", width, level,
                                (x1 - x0 + 1) * MapTileRenderer.TILE, (z1 - z0 + 1) * MapTileRenderer.TILE, jobs.size(),
                                q == MapTileRenderer.Quality.DRAFT ? "first picture (drafts)" : "finished (full tiles)", (System.nanoTime() - a) / 1e9);
                    }
                }
            } finally {
                pool.shutdownNow();
            }
            System.out.flush();
        }
    }

    /** Waits until the pool's earlier work (a cancelled run's workers) has stopped. */
    private static void drain(ExecutorService pool) throws Exception {
        java.util.List<Future<?>> marks = new java.util.ArrayList<>();
        for (int i = 0; i < THREADS; i++) marks.add(pool.submit(() -> {
        }));
        for (Future<?> f : marks) f.get();
    }
}
