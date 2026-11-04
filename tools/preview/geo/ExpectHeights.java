import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.io.*; import java.util.*;
public class ExpectHeights { public static void main(String[] a) throws Exception {
  WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
  TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[0]), 63, shape, 4.0, 1);
  TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
  PrintWriter w = new PrintWriter(a[1]); Random r = new Random(9);
  int x0 = Integer.parseInt(a[2]), z0 = Integer.parseInt(a[3]), n = Integer.parseInt(a[4]);
  for (int k = 0; k < n; k++) { int x = x0 + r.nextInt(500), z = z0 + r.nextInt(500);
    ColumnProfile c = ts.footprint(Math.floorDiv(x, 16), Math.floorDiv(z, 16)).column(Math.floorMod(x, 16), Math.floorMod(z, 16));
    int motion = Math.max(c.topSolidY(), c.hasWater() ? c.waterLevel() : Integer.MIN_VALUE);
    w.println(x + " " + z + " " + (c.topNonAirY() + 1) + " " + (c.topSolidY() + 1) + " " + (motion + 1)); }
  w.close(); } }
