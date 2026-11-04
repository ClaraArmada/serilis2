import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.util.*;
public class Verify { public static void main(String[] a) {
  WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
  long seed = Long.parseLong(a[0]);
  TectonicTerrain t = new TectonicTerrain(seed, 63, shape, 4.0, 1);
  TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
  t.hydrology();
  Random r = new Random(11); int uniform = 0, mixed = 0, bad = 0;
  for (int c = 0; c < 200; c++) {
    int cx = r.nextInt(1600) - 800, cz = r.nextInt(800) - 400;
    TerrainSections.Footprint f = ts.footprint(cx, cz);
    for (int sy = -64; sy < 127; sy++) { int u = ts.uniformMaterial(f, sy); if (u == TerrainSections.MIXED) { mixed++; continue; } uniform++;
      for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < 16; y++) if (ts.materialAt(f, x, sy * 16 + y, z) != u) bad++; }
    // column() (single-column path) must agree with the footprint
    for (int k = 0; k < 4; k++) { int x = r.nextInt(16), z = r.nextInt(16); ColumnProfile one = ts.column(cx * 16 + x, cz * 16 + z), fc = f.column(x, z);
      for (int y = fc.height() - 40; y <= fc.topNonAirY() + 2; y++) if (one.material(y) != fc.material(y)) { bad++; break; } }
  }
  System.out.printf("%d uniform sections exhaustively checked, %d mixed, %d mismatches (incl. column vs footprint)%n", uniform, mixed, bad);
  // timing on fresh areas, single thread
  for (int round = 0; round < 3; round++) {
    TerrainSections fresh = new TerrainSections(t, ts.climate(), 63);
    long s0 = System.nanoTime(); int n = 0;
    for (int c = 0; c < 300; c++) { fresh.footprint(round * 40 + c % 15 - 300, c / 15 + 60 + round * 30); n++; }
    long s1 = System.nanoTime();
    for (int c = 0; c < 300; c++) t.chunkColumns((round * 40 + c % 15 - 300) * 16, (c / 15 + 60 + round * 30) * 16);
    long s2 = System.nanoTime();
    System.out.printf("round %d: footprint %.2f ms/chunk (terrain alone %.2f ms)%n", round, (s1 - s0) / 1e6 / n, (s2 - s1) / 1e6 / n);
  } } }
