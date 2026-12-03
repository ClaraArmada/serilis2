package net.github.claraworlddom.serilis.client.map;

import net.github.claraworlddom.serilis.common.world.tectonic.Period;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The debug map's disk cache: tiles round-trip, keys change with every terrain setting, the size stays bounded. */
class MapTileCacheTest {
    static MapTileRenderer.Tile tile(int seed) {
        int n = MapTileRenderer.TILE * MapTileRenderer.TILE;
        int[] argb = new int[n], heights = new int[n], water = new int[n];
        java.util.Random random = new java.util.Random(seed);
        for (int i = 0; i < n; i++) {
            argb[i] = random.nextInt();
            heights[i] = i == 7 ? Integer.MIN_VALUE : 60 + random.nextInt(40);
            water[i] = i % 3 == 0 ? Integer.MIN_VALUE : 62;
        }
        return new MapTileRenderer.Tile(argb, heights, water);
    }

    @Test
    void tilesRoundTrip(@TempDir Path root) {
        MapTileCache cache = new MapTileCache(root, "world", 1 << 30);
        assertNull(cache.read(3, -12, 790));
        MapTileRenderer.Tile t = tile(1);
        cache.write(3, -12, 790, t);
        MapTileRenderer.Tile back = cache.read(3, -12, 790);
        assertNotNull(back);
        assertArrayEquals(t.argb(), back.argb());
        assertArrayEquals(t.heights(), back.heights());
        assertArrayEquals(t.water(), back.water());
        assertNull(cache.read(4, -12, 790));
    }

    @Test
    void damagedFilesAreMisses(@TempDir Path root) throws Exception {
        MapTileCache cache = new MapTileCache(root, "world", 1 << 30);
        cache.write(0, 1, 2, tile(2));
        Files.write(cache.file(0, 1, 2), new byte[]{1, 2, 3});
        assertNull(cache.read(0, 1, 2));
    }

    @Test
    void everyTerrainSettingChangesTheKey() {
        WorldShape planet = WorldShape.planet(32768);
        Set<String> keys = new HashSet<>();
        keys.add(MapTileCache.worldKey(new TectonicTerrain(1, 63, planet, 4, 1, 1, 9, Period.CENOZOIC)));
        keys.add(MapTileCache.worldKey(new TectonicTerrain(2, 63, planet, 4, 1, 1, 9, Period.CENOZOIC)));
        keys.add(MapTileCache.worldKey(new TectonicTerrain(1, 64, planet, 4, 1, 1, 9, Period.CENOZOIC)));
        keys.add(MapTileCache.worldKey(new TectonicTerrain(1, 63, WorldShape.planet(65536), 4, 1, 1, 9, Period.CENOZOIC)));
        keys.add(MapTileCache.worldKey(new TectonicTerrain(1, 63, planet, 3, 1, 1, 9, Period.CENOZOIC)));
        keys.add(MapTileCache.worldKey(new TectonicTerrain(1, 63, planet, 4, 0.5, 1, 9, Period.CENOZOIC)));
        keys.add(MapTileCache.worldKey(new TectonicTerrain(1, 63, planet, 4, 1, 1, 7, Period.CENOZOIC)));
        keys.add(MapTileCache.worldKey(new TectonicTerrain(1, 63, planet, 4, 1, 1, 9, Period.TONIAN)));
        keys.add(MapTileCache.worldKey(new TectonicTerrain(1, 63, planet, 4, 1, 1, 9, Period.EARLY_EDIACARAN)));
        assertEquals(9, keys.size());
        assertEquals(MapTileCache.worldKey(new TectonicTerrain(1, 63, planet, 4, 1, 1, 9, Period.CENOZOIC)),
                MapTileCache.worldKey(new TectonicTerrain(1, 63, planet, 4, 1, 1, 9, Period.CENOZOIC)));
    }

    @Test
    void theLeastRecentlyUsedTilesGoFirst(@TempDir Path root) throws Exception {
        MapTileCache a = new MapTileCache(root, "a", Long.MAX_VALUE);
        for (int i = 0; i < 10; i++) a.write(0, i, 0, tile(i));
        long each = Files.size(a.file(0, 0, 0));
        // ages: tile i last used i minutes ago... except tile 9, read just now
        long now = System.currentTimeMillis();
        for (int i = 0; i < 10; i++) Files.setLastModifiedTime(a.file(0, i, 0), FileTime.fromMillis(now - 60_000L * (10 - i)));
        assertNotNull(a.read(0, 0, 0)); // the oldest, used again
        MapTileCache b = new MapTileCache(root, "b", each * 6); // another world, same root and a smaller limit
        b.trim();
        assertTrue(b.size() <= each * 6, "trimmed to the limit: " + b.size());
        assertNotNull(a.read(0, 0, 0), "recently read: kept");
        assertNotNull(a.read(0, 9, 0), "newest: kept");
        assertNull(a.read(0, 1, 0), "oldest unused: deleted");
    }
}
