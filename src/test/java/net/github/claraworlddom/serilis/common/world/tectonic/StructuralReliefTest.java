package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Revision 3 (structural mountain belts and local headwater streams): the new terrain must stay continuous and
 * consistent across every generation path, its diagnostics must add up, and earlier revisions must not see any of it.
 */
class StructuralReliefTest {
    /** A continental rift flank with fault blocks on the test planet (found with {@code Scenes scout}). */
    static final int FAULT_X = 7168, FAULT_Z = -1024;

    private static TerrainSections revision3;

    static synchronized TerrainSections revision3() {
        if (revision3 == null) {
            TectonicTerrain terrain = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, 3);
            revision3 = new TerrainSections(terrain, new ClimateModel(terrain, TestWorlds.SEA_LEVEL), TestWorlds.SEA_LEVEL);
        }
        return revision3;
    }

    @Test
    void earlierRevisionsHaveNoStructureOrLocalStreams() {
        TectonicTerrain old = TestWorlds.planet().terrain();
        assertFalse(old.structuralRelief());
        assertEquals(0, old.structuralHeight(FAULT_X, FAULT_Z));
        Hydrology water = old.hydrology();
        assertNotNull(water);
        for (int k = 0; k < 40; k++) assertEquals(0, water.localStreamBranches(-12000 + k * 600, -3000 + k * 150));
    }

    @Test
    void structuralBeltsExistAndAreContinuous() {
        TectonicTerrain terrain = revision3().terrain();
        assertTrue(terrain.structuralRelief());
        // belts somewhere on the planet
        int strong = 0;
        for (int z = -7000; z <= 7000; z += 500) {
            for (int x = -16000; x < 16384; x += 500) {
                if (Math.abs(terrain.structuralHeight(x, z)) > 10) strong++;
            }
        }
        assertTrue(strong >= 8, "only " + strong + " strongly structured samples");
        // no steps: neighbouring columns differ by a little, also across the 8-block lattice and plate edges
        for (int line = 0; line < 4; line++) {
            for (int k = -600; k < 600; k++) {
                int x = FAULT_X + (line % 2 == 0 ? k : 0), z = FAULT_Z + (line % 2 == 0 ? 0 : k) + line * 37;
                double a = terrain.structuralHeight(x, z), b = terrain.structuralHeight(x + 1, z + 1);
                assertTrue(Math.abs(a - b) < 10, "structural step " + a + " -> " + b + " at " + x + ", " + z);
            }
        }
    }

    @Test
    void explanationAddsUpToTheColumn() {
        TectonicTerrain terrain = revision3().terrain();
        Random random = new Random(3);
        for (int n = 0; n < 12; n++) {
            int x = n < 3 ? FAULT_X + n * 70 : random.nextInt(32768) - 16384, z = n < 3 ? FAULT_Z : random.nextInt(14000) - 7000;
            List<TectonicTerrain.Stage> stages = terrain.explain(x, z);
            double sum = 0, relief = Double.NaN;
            for (TectonicTerrain.Stage stage : stages) {
                if (stage.name().equals("relief")) {
                    relief = stage.value();
                    break;
                }
                sum += stage.value();
            }
            assertEquals(relief, sum, 1e-6, "stages before relief at " + x + ", " + z);
            TectonicTerrain.Stage last = stages.getLast();
            assertEquals("final column", last.name());
            assertEquals(terrain.columnAt(x, z)[0], last.value(), 0, "final column at " + x + ", " + z);
        }
    }

    @Test
    void localStreamsExistAndChunksMatchColumns() {
        TectonicTerrain terrain = revision3().terrain();
        Hydrology water = terrain.hydrology();
        assertNotNull(water);
        int withStreams = 0, sx = 0, sz = 0;
        for (int z = -6000; z <= 6000 && withStreams < 40; z += 128) {
            for (int x = -16000; x < 16000; x += 640) {
                if (water.localStreamBranches(x, z) > 0) {
                    if (withStreams++ == 0) {
                        sx = x;
                        sz = z;
                    }
                }
            }
        }
        assertTrue(withStreams >= 10, "only " + withStreams + " cells with local streams");
        // whole chunks and single columns agree where local streams are carved
        int minX = Math.floorDiv(sx, 16) * 16, minZ = Math.floorDiv(sz, 16) * 16;
        for (int cx = 0; cx < 8; cx++) {
            for (int cz = 0; cz < 8; cz++) {
                TectonicTerrain.ChunkColumns columns = terrain.chunkColumns(minX + cx * 16, minZ + cz * 16);
                for (int i = 0; i < 256; i += 37) {
                    int[] single = terrain.columnAt(minX + cx * 16 + i / 16, minZ + cz * 16 + i % 16);
                    assertEquals(single[0], columns.heights()[i], "height");
                    assertEquals(single[1], columns.waterLevels()[i], "water");
                }
            }
        }
    }

    @Test
    void streamWaterIsNeverAnIsolatedPuddle() {
        TectonicTerrain terrain = revision3().terrain();
        TectonicTerrain old = TestWorlds.planet().terrain();
        Hydrology water = terrain.hydrology();
        assertNotNull(water);
        int checked = 0;
        for (int z = -6000; z <= 6000 && checked < 6; z += 256) {
            for (int x = -16000; x < 16000 && checked < 6; x += 1280) {
                if (water.localStreamBranches(x, z) < 4) continue;
                checked++;
                double cell = water.routingCellSize();
                int x0 = (int) (Math.floor((x + 16384) / cell) * cell) - 16384, z0 = (int) (Math.floor((z + 8192) / cell) * cell) - 8192;
                int span = (int) cell, wetNew = 0, isolated = 0;
                for (int k = 0; k < span * span; k += 1) {
                    int px = x0 + k % span, pz = z0 + k / span;
                    int[] now = terrain.columnAt(px, pz);
                    if (now[1] == TectonicTerrain.NO_WATER || old.columnAt(px, pz)[1] != TectonicTerrain.NO_WATER) continue;
                    wetNew++;
                    // wet only because of a local stream: some neighbour within two blocks must be wet too
                    boolean connected = false;
                    for (int dz = -2; dz <= 2 && !connected; dz++) {
                        for (int dx = -2; dx <= 2 && !connected; dx++) {
                            if ((dx != 0 || dz != 0) && terrain.columnAt(px + dx, pz + dz)[1] != TectonicTerrain.NO_WATER) connected = true;
                        }
                    }
                    if (!connected) isolated++;
                    if (k > 4000) break;
                }
                assertTrue(isolated <= Math.max(1, wetNew / 50), isolated + " isolated stream columns of " + wetNew + " near " + x + ", " + z);
            }
        }
        assertTrue(checked > 0, "no cell with several stream branches found");
    }
}
