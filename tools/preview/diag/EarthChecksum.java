import net.github.claraworlddom.serilis.common.world.tectonic.*;

import java.util.Locale;

/**
 * {@link RevisionChecksum} for any planet width and period (Earth-sized worlds, barren worlds): heights and water at
 * fixed columns spread over the whole map, materials at every tenth. Compile against an older checkout too: identical
 * output shows a change left that revision untouched. Args: seed revision period width [columns].
 */
public class EarthChecksum {
    public static void main(String[] a) {
        long seed = Long.parseLong(a[0]);
        int revision = Integer.parseInt(a[1]), width = Integer.parseInt(a[3]), n = a.length > 4 ? Integer.parseInt(a[4]) : 2000;
        TectonicTerrain t = new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, width, 2), 4, 1, 1,
                revision, Period.byName(a[2]));
        TerrainSections s = new TerrainSections(t, new ClimateModel(t, 63), 63);
        long heights = 17, materials = 31;
        int half = width / 2, quarter = width / 4;
        for (int i = 0; i < n; i++) {
            int x = (int) (i * 7919L % width) - half, z = (int) (i * 104729L % (half - 2000)) - quarter + 1000;
            int[] c = t.columnAt(x, z);
            heights = heights * 1_000_003L + c[0] * 65_537L + c[1];
            if (i % 10 == 0) {
                ColumnProfile p = s.column(x, z);
                for (int y = p.height() - 300; y <= p.height() + 4; y += 3) materials = materials * 1_000_003L + p.material(y);
            }
        }
        System.out.printf(Locale.ROOT, "seed %d revision %d %s width %d columns %d heights %016x materials %016x%n", seed, revision, a[2], width, n, heights, materials);
    }
}
