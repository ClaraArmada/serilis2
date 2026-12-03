package net.github.claraworlddom.serilis.client.map;

import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Debug map tile throughput: {@code ./gradlew perfTest --tests *MapTileBenchmark*}. Renders tiles at several zooms on
 * the default planet and an Earth-sized one with the same function and the same sections (a map-sized climate cache)
 * the map screen uses: drafts and full tiles on one thread, full tiles on four threads over a 4x3 block of the screen,
 * and reading them back from the disk cache.
 */
@Tag("perf")
class MapTileBenchmark {
    static final long SEED = 6349830439679693665L;

    @Test
    void tilesPerSecond() throws Exception {
        Path dir = Files.createTempDirectory("mapcache");
        for (int width : new int[]{32768, 40_000_000}) {
            long t0 = System.nanoTime();
            TectonicTerrain terrain = new TectonicTerrain(SEED, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, width, 2.0), 4, 1, 1, TectonicTerrain.LATEST_REVISION - 1);
            terrain.hydrology();
            TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, 63, 1 << 16), 63);
            System.out.printf(Locale.ROOT, "MAP width %d: terrain + routing %.2f s%n", width, (System.nanoTime() - t0) / 1e9);
            for (int i = 0; i < 3; i++) MapTileRenderer.render(sections, 4, i, 0, m -> 0xFF808080); // warm-up
            MapTileCache cache = new MapTileCache(dir, MapTileCache.worldKey(terrain), 1L << 30);
            for (int level : new int[]{0, 2, 4, 6, 8, 10, 13}) {
                double span = MapTileRenderer.TILE * (double) (1L << level);
                int tx0 = (int) Math.floor(width / 3.0 / span), tz0 = (int) Math.floor(-width / 40.0 / span);
                // single thread: a row of drafts, then another row in full (east along the same row of tiles as before)
                int row = 4;
                long a = System.nanoTime();
                for (int i = 0; i < row; i++) MapTileRenderer.render(sections, level, tx0 + 4 + i, tz0, m -> m, MapTileRenderer.Quality.DRAFT, () -> false);
                long b = System.nanoTime();
                for (int i = 0; i < row; i++) MapTileRenderer.render(sections, level, tx0 + 8 + i, tz0, m -> m, MapTileRenderer.Quality.FULL, () -> false);
                long c = System.nanoTime();
                // four workers over a 4x3 block of neighbouring tiles (as on screen), written to the disk cache
                ExecutorService pool = Executors.newFixedThreadPool(4);
                java.util.List<Future<?>> jobs = new java.util.ArrayList<>();
                for (int j = 0; j < 3; j++) for (int i = 0; i < 4; i++) {
                    int tx = tx0 + i, tz = tz0 + j;
                    jobs.add(pool.submit(() -> cache.write(level, tx, tz, MapTileRenderer.render(sections, level, tx, tz, m -> m))));
                }
                for (Future<?> f : jobs) f.get();
                pool.shutdown();
                long d = System.nanoTime();
                for (int j = 0; j < 3; j++) for (int i = 0; i < 4; i++) if (cache.read(level, tx0 + i, tz0 + j) == null) throw new AssertionError("cache miss");
                long e = System.nanoTime();
                System.out.printf(Locale.ROOT, "MAP width %d level %2d (%5d blocks/pixel): draft %7.1f ms, full %7.1f ms/tile (1 thread); "
                                + "%6.2f full tiles/s on 4 threads; disk cache read %.2f ms/tile%n",
                        width, level, 1L << level, (b - a) / 1e6 / row, (c - b) / 1e6 / row, 12 / ((d - c) / 1e9), (e - d) / 1e6 / 12);
            }
            System.out.printf(Locale.ROOT, "MAP disk cache size %.1f KiB a tile%n", cache.size() / 1024.0 / (7 * 12 * (width == 32768 ? 1 : 2)));
        }
    }
}
