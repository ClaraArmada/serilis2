import net.github.claraworlddom.serilis.common.world.tectonic.*;
public class SpawnCheck {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        ClimateModel c = new ClimateModel(t, 63);
        TerrainSections ts = new TerrainSections(t, c, 63);
        int x = -256, z = 256;
        ColumnProfile p = ts.column(x, z);
        System.out.printf("spawn column: height %d, water %s, surface %s, %.1f C%n  %s%n", p.height(),
                p.hasWater() ? p.waterLevel() : "none", p.surfaceMaterial(), c.temperature(x, z, p.topNonAirY()), t.describe(x, z));
        System.out.println("  map centre for comparison: " + t.describe(0, 0) + ", surface " + ts.column(0, 0).surfaceMaterial());
    }
}
