import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.util.*;
public class FindSettings { public static void main(String[] a) {
  WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
  TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[0]), 63, shape, 4.0, 1);
  Random r = new Random(3); Map<String, String> found = new TreeMap<>();
  for (int i = 0; i < 6000 && found.size() < 8; i++) {
    int x = r.nextInt(28000) - 14000, z = r.nextInt(10000) - 5000;
    TectonicTerrain.GeoSetting g = t.geoSetting(x, z);
    String k = g.collision() > 0.8 ? "collision" : g.arc() > 0.7 && !g.oceanicPlate() ? "continental arc" : g.arc() > 0.6 ? "island arc" : g.rift() > 0.6 ? "rift" : g.ridge() > 0.7 ? "ridge" : g.wedge() > 0.7 ? "wedge" : g.hotspot() > 0.5 ? "hotspot" : null;
    if (k != null && !found.containsKey(k)) found.put(k, x + "," + z + " h=" + t.heightAt(x, z) + " " + g);
  }
  found.forEach((k, v) -> System.out.println(k + ": " + v)); } }
