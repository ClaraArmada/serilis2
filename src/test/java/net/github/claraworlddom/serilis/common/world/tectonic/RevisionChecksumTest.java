package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Existing worlds must generate exactly as before when the terrain changes: every change is a new generator revision.
 * These checksums of heights, water and materials at fixed columns (the same as {@code tools/preview/diag/RevisionChecksum}
 * and {@code EarthChecksum} with 300 columns, seed 42) were taken from the code before revisions 13 and 14 were added
 * (4 December 2026). A failure means a change leaked into an older revision.
 */
class RevisionChecksumTest {
    static final WorldShape PLANET = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2);

    @Test
    void olderRevisionsAreUnchanged() {
        assertEquals("e22685470fa5dfc5 8473ec8cb8d34101", checksum(1));
        assertEquals("2aef3ef821118014 7cd7384fcd86e081", checksum(3));
        assertEquals("312237590ad9f36a 7cd7384fcd86e081", checksum(9));
        assertEquals("312237590ad9f36a c368ef06d67cb7d5", checksum(10));
        assertEquals("8e502ff8a5b97a04 f6cd23a2453c1cbc", checksum(11));
        assertEquals("8e502ff8a5b97a04 a71c19e3a4f486fe", checksum(12));
    }

    @Test
    void olderBarrenRevisionsAreUnchanged() {
        assertEquals("c366cc598fb0dac3 0accc43e2b347f10", periodChecksum(11, Period.EARLY_EDIACARAN));
        assertEquals("c366cc598fb0dac3 ee5268ddd73a072c", periodChecksum(12, Period.EARLY_EDIACARAN));
    }

    /** As RevisionChecksum: 300 columns over the map, materials (and the deep basement) at every tenth/fiftieth. */
    static String checksum(int revision) {
        TectonicTerrain t = new TectonicTerrain(42, 63, PLANET, 4, 1, 1, revision);
        TerrainSections s = new TerrainSections(t, new ClimateModel(t, 63), 63);
        long heights = 17, materials = 31;
        for (int i = 0; i < 300; i++) {
            int x = (int) (i * 7919L % 32768) - 16384, z = (int) (i * 104729L % 16000) - 8000;
            int[] c = t.columnAt(x, z);
            heights = heights * 1_000_003L + c[0] * 65_537L + c[1];
            if (i % 10 == 0) {
                ColumnProfile p = s.column(x, z);
                for (int y = p.height() - 300; y <= p.height() + 4; y += 3) materials = materials * 1_000_003L + p.material(y);
                if (i % 50 == 0) for (int y = -2032; y < p.height() - 300; y += 7) materials = materials * 1_000_003L + p.rockAt(y);
            }
        }
        return String.format(Locale.ROOT, "%016x %016x", heights, materials);
    }

    /** As EarthChecksum at the reference width. */
    static String periodChecksum(int revision, Period period) {
        int width = 32768, half = width / 2, quarter = width / 4;
        TectonicTerrain t = new TectonicTerrain(42, 63, PLANET, 4, 1, 1, revision, period);
        TerrainSections s = new TerrainSections(t, new ClimateModel(t, 63), 63);
        long heights = 17, materials = 31;
        for (int i = 0; i < 300; i++) {
            int x = (int) (i * 7919L % width) - half, z = (int) (i * 104729L % (half - 2000)) - quarter + 1000;
            int[] c = t.columnAt(x, z);
            heights = heights * 1_000_003L + c[0] * 65_537L + c[1];
            if (i % 10 == 0) {
                ColumnProfile p = s.column(x, z);
                for (int y = p.height() - 300; y <= p.height() + 4; y += 3) materials = materials * 1_000_003L + p.material(y);
            }
        }
        return String.format(Locale.ROOT, "%016x %016x", heights, materials);
    }
}
