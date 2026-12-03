package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Checksums of alive and barren worlds (heights, water, block materials near the surface, temperatures), using only
 * the long-standing constructor, so the same file runs against an older checkout: identical output shows that a
 * change (the periods) left existing worlds untouched. {@code ./gradlew perfTest --tests *PeriodChecksumProbe*}.
 */
@Tag("perf")
class PeriodChecksumProbe {
    @Test
    void checksums() {
        for (int revision : new int[]{9, 10}) for (boolean barren : new boolean[]{false, true}) {
            TectonicTerrain t = new TectonicTerrain(42, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2), 4, 1, 1, revision, barren);
            ClimateModel climate = new ClimateModel(t, 63);
            TerrainSections s = new TerrainSections(t, climate, 63);
            long heights = 17, materials = 31, temps = 7;
            for (int i = 0; i < 600; i++) {
                int x = (int) (i * 7919L % 32768) - 16384, z = (int) (i * 104729L % 16000) - 8000;
                int[] c = t.columnAt(x, z);
                heights = heights * 1_000_003L + c[0] * 65_537L + c[1];
                temps = temps * 1_000_003L + Double.doubleToLongBits(climate.temperature(x, z, c[0]));
                if (i % 6 == 0) {
                    ColumnProfile p = s.column(x, z);
                    for (int y = p.height() - 60; y <= p.height() + 12; y++) materials = materials * 1_000_003L + p.material(y);
                }
            }
            System.out.printf(Locale.ROOT, "CHECKSUM revision %d barren %b heights %016x materials %016x temperatures %016x%n",
                    revision, barren, heights, materials, temps);
        }
    }
}
