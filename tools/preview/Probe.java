import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.geology.RockType;

/** Prints the surface material and rock layers along a line: Probe seed x0 z0 x1 z1 steps */
public class Probe {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[0]), 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        double x0 = Double.parseDouble(a[1]), z0 = Double.parseDouble(a[2]), x1 = Double.parseDouble(a[3]), z1 = Double.parseDouble(a[4]);
        int steps = Integer.parseInt(a[5]);
        for (int s = 0; s <= steps; s++) {
            double x = x0 + (x1 - x0) * s / steps, z = z0 + (z1 - z0) * s / steps;
            int[] c = t.sampleColumn(x, z);
            ColumnProfile p = ts.profile(x, z, c[0], c[1]);
            int m = p.surfaceMaterial();
            System.out.printf("%8.0f %8.0f h=%d t=%.2f hum=%.3f %s/%d rock=%s  %s%n", x, z, c[0], ts.climate().temperature(x, z, c[0]), ts.climate().humidity(x, z), TerrainSections.Material.kind(m), m >> 4,
                    RockType.byIndex(p.rockAt(c[0])), t.describe((int) x, (int) z));
        }
    }
}
