import net.github.claraworlddom.serilis.common.world.geology.*;
import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import java.io.*; import java.util.*;
public class Expect {
  static String id(int m) { int v = Material.variant(m); return switch (Material.kind(m)) {
    case AIR -> "minecraft:air"; case WATER -> "minecraft:water"; case SNOW -> "minecraft:snow_block"; case ICE -> "minecraft:ice"; case PACKED_ICE -> "minecraft:packed_ice"; case FIRN -> "serilis:firn";
    case ROCK -> "serilis:" + RockType.byIndex(v).id() + "/" + RockType.byIndex(v).id();
    case GRAVEL -> "serilis:" + RockType.byIndex(v).id() + "/" + RockType.byIndex(v).id() + "_gravel";
    case LOOSE_ROCK -> "serilis:" + RockType.byIndex(v & 31).id() + "/" + RockType.byIndex(v & 31).id() + "_rock";
    case SOIL -> "serilis:soil/" + SoilType.byIndex(v).id(); case SAND -> "serilis:soil/" + SandType.byIndex(v).id(); default -> "?"; }; }
  public static void main(String[] a) throws Exception {
    WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
    TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[0]), 63, shape, 4.0, 1);
    TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
    PrintWriter w = new PrintWriter(a[1]); Random r = new Random(4);
    for (int k = 2; k < a.length; k++) { String[] v = a[k].split(","); int cx = Integer.parseInt(v[0]), cz = Integer.parseInt(v[1]);
      w.println("area " + (cx - 16) + " " + (cz - 16) + " " + (cx + 16) + " " + (cz + 16));
      for (int n = 0; n < 12; n++) { int x = cx - 12 + r.nextInt(24), z = cz - 12 + r.nextInt(24);
        TerrainSections.Footprint f = ts.footprint(Math.floorDiv(x, 16), Math.floorDiv(z, 16)); ColumnProfile c = f.column(Math.floorMod(x, 16), Math.floorMod(z, 16));
        for (int y = c.height() - 12; y <= c.topNonAirY() + 1; y++) w.println(x + " " + y + " " + z + " " + id(c.material(y))); } }
    w.close(); } }
