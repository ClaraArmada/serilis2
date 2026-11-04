import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.*;
public class Layers { public static void main(String[] a) {
  WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
  TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[0]), 63, shape, 4.0, 1);
  TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
  for (int k = 1; k < a.length; k++) { String[] v = a[k].split(","); int x = Integer.parseInt(v[0]), z = Integer.parseInt(v[1]);
    ColumnProfile c = ts.column(x, z); StringBuilder sb = new StringBuilder(x + "," + z + " h=" + c.height() + " " + t.geoSetting(x, z) + "\n   ");
    int prev = -1, start = 0;
    for (int y = c.height(); y >= -300; y--) { int r = c.rockAt(y); if (r != prev) { if (prev >= 0) sb.append(RockType.byIndex(prev).id()).append(" ").append(start).append("..").append(y + 1).append(" | "); prev = r; start = y; } }
    sb.append(RockType.byIndex(prev).id()).append(" ").append(start).append("..");
    System.out.println(sb); } } }
