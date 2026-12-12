import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import java.util.Locale;

/** Living head columns whose four neighbours are dry: prints heights, water and tops. StromPits seed rev period width x z size [max] */
public class StromPits {
    public static void main(String[] a) {
        long seed = Long.parseLong(a[0]);
        TectonicTerrain t = new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, Integer.parseInt(a[3]), 2), 4, 1, 1, Integer.parseInt(a[1]), Period.byName(a[2]));
        TerrainSections s = new TerrainSections(t, new ClimateModel(t, 63), 63);
        int x0 = Integer.parseInt(a[4]), z0 = Integer.parseInt(a[5]), n = Integer.parseInt(a[6]), max = a.length > 7 ? Integer.parseInt(a[7]) : 15;
        int living = Material.DEPOSIT.with(Deposit.STROMATOLITE.ordinal());
        int shown = 0, pits = 0, heads = 0;
        java.util.Map<String, Integer> hist = new java.util.TreeMap<>();
        for (int dz = 0; dz < n; dz++) for (int dx = 0; dx < n; dx++) {
            int x = x0 - n / 2 + dx, z = z0 - n / 2 + dz;
            ColumnProfile p = s.column(x, z);
            if (p.material(p.height() + 1) != living) continue;
            heads++;
            int top = p.height() + 1;
            while (p.material(top + 1) == living) top++;
            int dryN = 0, maxN = Integer.MIN_VALUE;
            StringBuilder nb = new StringBuilder();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                ColumnProfile q = s.column(x + d[0], z + d[1]);
                if (!q.hasWater()) dryN++;
                maxN = Math.max(maxN, q.topSolidY());
                nb.append(String.format(Locale.ROOT, " [h%d w%d top%d %s]", q.height(), q.waterLevel(), q.topSolidY(), Material.kind(q.material(q.topSolidY()))));
            }
            hist.merge("water-top " + (p.waterLevel() - top) + " / top-maxNeighbourSolid " + (top - maxN), 1, Integer::sum);
            if (dryN >= 3) {
                pits++;
                if (shown++ < max) System.out.printf(Locale.ROOT, "%d %d: h%d w%d top%d dryNeighbours %d%s%n", x, z, p.height(), p.waterLevel(), top, dryN, nb);
            }
        }
        System.out.println("heads " + heads + ", in pits (>=3 dry neighbours) " + pits);
        hist.forEach((k, v) -> System.out.println("  " + k + ": " + v));
    }
}
