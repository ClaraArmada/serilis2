import net.github.claraworlddom.serilis.common.world.tectonic.*;

import java.util.Locale;

/**
 * Checksum of a generator revision's output (heights, water and block materials) at fixed sample columns, using only
 * long-standing API, so the same tool can be compiled against an older checkout: identical checksums show a change
 * left that revision's worlds untouched. Args: seed revision [columns].
 */
public class RevisionChecksum {
    public static void main(String[] a) {
        long seed = Long.parseLong(a[0]);
        int revision = Integer.parseInt(a[1]), n = a.length > 2 ? Integer.parseInt(a[2]) : 3000;
        TectonicTerrain t = new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2), 4, 1, 1, revision);
        TerrainSections s = new TerrainSections(t, new ClimateModel(t, 63), 63);
        long heights = 17, materials = 31;
        for (int i = 0; i < n; i++) {
            int x = (int) (i * 7919L % 32768) - 16384, z = (int) (i * 104729L % 16000) - 8000;
            int[] c = t.columnAt(x, z);
            heights = heights * 1_000_003L + c[0] * 65_537L + c[1];
            if (i % 10 == 0) {
                ColumnProfile p = s.column(x, z);
                for (int y = p.height() - 300; y <= p.height() + 4; y += 3) materials = materials * 1_000_003L + p.material(y);
                // the deep preset's lower basement
                if (i % 50 == 0) for (int y = -2032; y < p.height() - 300; y += 7) materials = materials * 1_000_003L + p.rockAt(y);
            }
        }
        System.out.printf(Locale.ROOT, "seed %d revision %d columns %d heights %016x materials %016x%n", seed, revision, n, heights, materials);
    }
}
