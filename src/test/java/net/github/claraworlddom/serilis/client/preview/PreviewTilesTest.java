package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.client.map.MapTileRenderer;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreviewTilesTest {
    @Test
    void keysTellPreviewsApart() {
        String a = PreviewTiles.key("1|63|planet", 256, 128);
        assertEquals(a, PreviewTiles.key("1|63|planet", 256, 128));
        assertNotEquals(a, PreviewTiles.key("2|63|planet", 256, 128));
        assertNotEquals(a, PreviewTiles.key("1|63|planet", 512, 256));
        assertTrue(a.endsWith("|" + MapTileRenderer.VERSION));
    }

    @Test
    void tilesComeCentreFirstAndCoverTheImage() {
        List<int[]> order = PreviewTiles.centreFirst(5, 3);
        assertEquals(15, order.size());
        assertEquals(2, order.getFirst()[0]);
        assertEquals(1, order.getFirst()[1]);
        Set<Long> seen = new HashSet<>();
        for (int[] t : order) seen.add((long) t[0] << 32 | t[1]);
        assertEquals(15, seen.size());
        int[] last = order.getLast();
        assertTrue((last[0] == 0 || last[0] == 4) && (last[1] == 0 || last[1] == 2));
    }

    @Test
    void bilinearBlendsTheClimateLattice() {
        float[] v = {0, 10, 20, 30}; // 2 x 2
        assertEquals(0, PreviewTiles.bilinear(v, 0, 2, 0, 0), 1e-6);
        assertEquals(5, PreviewTiles.bilinear(v, 0, 2, 0.5f, 0), 1e-6);
        assertEquals(15, PreviewTiles.bilinear(v, 0, 2, 0.5f, 0.5f), 1e-6);
    }

    /** A small planet drawn whole: every pixel gets drafted then fully rendered, with heights, a surface and a climate. */
    @Test
    void rendersASmallPlanetDraftsThenFull() {
        assertTimeoutPreemptively(Duration.ofSeconds(120), () -> {
            TectonicTerrain terrain = new TectonicTerrain(42, 63, WorldShape.planet(4128), 4, 0, 0);
            ClimateModel climate = new ClimateModel(terrain, 63);
            TerrainSections sections = new TerrainSections(terrain, climate, 63);
            int w = 96, h = 48; // two tiles across (the second partial), one down
            PreviewTiles tiles = new PreviewTiles(sections, climate, w, h, 4128.0 / w, m -> 0xFF000000 | m);
            assertEquals(2, tiles.tilesX);
            assertEquals(1, tiles.tilesZ);
            try (var pool = Executors.newFixedThreadPool(2)) {
                tiles.start(pool, 2, () -> false);
                int drafts = 0, fulls = 0;
                long deadline = System.nanoTime() + 110_000_000_000L;
                while (!tiles.complete() && tiles.failure() == null && System.nanoTime() < deadline) {
                    PreviewTiles.Piece p = tiles.poll();
                    if (p == null) {
                        Thread.sleep(2);
                        continue;
                    }
                    if (p.full()) fulls++;
                    else drafts++;
                }
                PreviewTiles.Piece p;
                while ((p = tiles.poll()) != null) if (p.full()) fulls++;
                assertTrue(drafts <= 2);
                assertNull(tiles.failure());
                assertTrue(tiles.complete());
                assertTrue(tiles.drafted());
                assertEquals(2, fulls);
            }
            int inside = 0;
            for (int i = 0; i < w * h; i++) {
                if (tiles.heights[i] == Integer.MIN_VALUE) continue;
                inside++;
                assertTrue(tiles.surfaces[i] >= 0, "a surface at every pixel on the map");
                assertNotEquals(0, tiles.argb[i] >>> 24, "an opaque colour at every pixel on the map");
                assertTrue(tiles.temperature[i] > -80 && tiles.temperature[i] < 60, "a climate at every pixel");
            }
            assertTrue(inside > w * h * 0.9, "the planet fills the map: " + inside);
        });
    }

    @Test
    void cancellingStopsTheWorkers() {
        assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
            TectonicTerrain terrain = new TectonicTerrain(42, 63, WorldShape.planet(4128), 4, 0, 0);
            ClimateModel climate = new ClimateModel(terrain, 63);
            TerrainSections sections = new TerrainSections(terrain, climate, 63);
            PreviewTiles tiles = new PreviewTiles(sections, climate, 1024, 512, 4128.0 / 1024, m -> m);
            AtomicBoolean cancel = new AtomicBoolean(true);
            var pool = Executors.newFixedThreadPool(2);
            tiles.start(pool, 2, cancel::get);
            pool.shutdown();
            assertTrue(pool.awaitTermination(30, java.util.concurrent.TimeUnit.SECONDS));
            assertFalse(tiles.complete());
            assertNull(tiles.poll());
        });
    }
}
