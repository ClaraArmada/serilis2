package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The different paths to the same terrain must agree exactly: whole chunks vs single columns, section footprints vs
 * column profiles, uniform-section shortcuts vs block-by-block materials, and two instances built from one seed.
 */
class TerrainConsistencyTest {
    // a spread of chunks: spawn area, mid-continent, coast, deep ocean, near the poles, right at the seam
    private static final int[][] CHUNKS = {{0, 0}, {37, -12}, {-410, 160}, {700, -300}, {-200, -480}, {1023, 5}, {-1024, -7}};

    @Test
    void sameSeedSameTerrain() {
        TectonicTerrain a = TestWorlds.planet().terrain();
        TectonicTerrain b = TestWorlds.create(TestWorlds.SEED).terrain();
        Random random = new Random(1);
        for (int i = 0; i < 40; i++) {
            int x = random.nextInt(32768) - 16384, z = random.nextInt(16384) - 8192;
            assertArrayEquals(a.columnAt(x, z), b.columnAt(x, z), "column " + x + ", " + z);
        }
    }

    @Test
    void chunkColumnsMatchSingleColumns() {
        TectonicTerrain terrain = TestWorlds.planet().terrain();
        for (int[] chunk : CHUNKS) {
            int minX = chunk[0] * 16, minZ = chunk[1] * 16;
            TectonicTerrain.ChunkColumns columns = terrain.chunkColumns(minX, minZ);
            for (int x = 0; x < 16; x += 3) {
                for (int z = 0; z < 16; z += 3) {
                    int[] single = terrain.columnAt(minX + x, minZ + z);
                    assertEquals(single[0], columns.heights()[x * 16 + z], "height at " + (minX + x) + ", " + (minZ + z));
                    assertEquals(single[1], columns.waterLevels()[x * 16 + z], "water at " + (minX + x) + ", " + (minZ + z));
                }
            }
        }
    }

    @Test
    void footprintsMatchColumnProfiles() {
        TerrainSections sections = TestWorlds.planet();
        for (int[] chunk : CHUNKS) {
            TerrainSections.Footprint footprint = sections.footprint(chunk[0], chunk[1]);
            for (int x = 0; x < 16; x += 5) {
                for (int z = 0; z < 16; z += 5) {
                    ColumnProfile fromFootprint = footprint.column(x, z);
                    ColumnProfile alone = sections.column(chunk[0] * 16 + x, chunk[1] * 16 + z);
                    int top = Math.max(fromFootprint.topNonAirY(), alone.topNonAirY()) + 2;
                    for (int y = top - 200; y <= top; y++) {
                        assertEquals(alone.material(y), fromFootprint.material(y), "material at " + (chunk[0] * 16 + x) + ", " + y + ", " + (chunk[1] * 16 + z));
                    }
                }
            }
        }
    }

    @Test
    void uniformSectionsReallyAreUniform() {
        TerrainSections sections = TestWorlds.planet();
        int checked = 0;
        for (int[] chunk : CHUNKS) {
            TerrainSections.Footprint footprint = sections.footprint(chunk[0], chunk[1]);
            int top = footprint.highestTop() >> 4;
            for (int sectionY = top - 20; sectionY <= top + 2; sectionY++) {
                int uniform = sections.uniformMaterial(footprint, sectionY);
                if (uniform == TerrainSections.MIXED) continue;
                checked++;
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        for (int y = sectionY * 16; y < sectionY * 16 + 16; y++) {
                            assertEquals(uniform, sections.materialAt(footprint, x, y, z), "section " + sectionY + " block " + x + ", " + y + ", " + z);
                        }
                    }
                }
            }
        }
        assertTrue(checked > 20, "too few uniform sections to mean anything: " + checked);
    }

    @Test
    void surfaceIsSealedAndCavesStayInSolubleRock() {
        TerrainSections sections = TestWorlds.planet();
        Random random = new Random(2);
        for (int i = 0; i < 60; i++) {
            int x = random.nextInt(32768) - 16384, z = random.nextInt(16000) - 8000;
            ColumnProfile column = sections.column(x, z);
            int h = column.height();
            for (int y = h - 40; y < h - 6; y++) {
                if (!TerrainSections.Material.kind(column.material(y)).solid()) {
                    assertTrue(net.github.claraworlddom.serilis.common.world.geology.RockType.byIndex(column.rockAt(y)).soluble());
                    assertTrue(y <= h - SolubleCaves.ROOF, "cave broke through the surface at " + x + ", " + y + ", " + z);
                }
            }
            if (column.hasWater()) {
                // above the ground (and its bed layers) up to the surface: water, or ice formed on it
                for (int y = h + 1; y <= column.waterLevel(); y++) {
                    TerrainSections.Material kind = TerrainSections.Material.kind(column.material(y));
                    assertTrue(kind == TerrainSections.Material.WATER || kind == TerrainSections.Material.ICE
                                    || kind == TerrainSections.Material.PACKED_ICE || kind == TerrainSections.Material.FIRN
                                    || kind == TerrainSections.Material.LOOSE_ROCK || kind == TerrainSections.Material.BOULDER,
                            "not water under the water surface at " + x + ", " + y + ", " + z + ": " + kind);
                }
            }
        }
    }
}
