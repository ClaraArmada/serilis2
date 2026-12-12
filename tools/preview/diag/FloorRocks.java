import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.util.*;
/** Floor rock of shallow (1-5 deep) sea columns sampled on a grid: FloorRocks seed rev period width x z size step */
public class FloorRocks {
    public static void main(String[] a) {
        TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[0]), 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, Integer.parseInt(a[3]), 2), 4, 1, 1, Integer.parseInt(a[1]), Period.byName(a[2]));
        TerrainSections s = new TerrainSections(t, new ClimateModel(t, 63), 63);
        int x0 = Integer.parseInt(a[4]), z0 = Integer.parseInt(a[5]), n = Integer.parseInt(a[6]), step = Integer.parseInt(a[7]);
        Map<String, Integer> h = new TreeMap<>();
        int total = 0;
        for (int z = z0 - n / 2; z < z0 + n / 2; z += step) for (int x = x0 - n / 2; x < x0 + n / 2; x += step) {
            int[] c = t.lodColumnAt(t.shape().canonicalX(x), z);
            if (c[1] <= c[0] || c[1] - c[0] > 5) continue;
            ColumnProfile p = s.column(t.shape().canonicalX(x), z);
            if (!p.onMap() || !p.hasWater() || p.waterLevel() - p.height() > 5) continue;
            total++;
            h.merge(RockType.byIndex(p.strata().rockAt(p.height())).id() + " / " + RockType.byIndex(p.strata().rockAt(p.height() - 4)).id(), 1, Integer::sum);
        }
        System.out.println("shallow columns " + total);
        h.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(15).forEach(e -> System.out.println("  " + e.getKey() + ": " + e.getValue()));
    }
}
