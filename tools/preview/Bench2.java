import net.github.claraworlddom.serilis.common.world.tectonic.*;
public class Bench2 {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(777, 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        long s0 = System.nanoTime(); t.hydrology(); System.out.printf("hydrology build: %.0f ms%n", (System.nanoTime() - s0) / 1e6);
        for (int round = 0; round < 3; round++) {
            long start = System.nanoTime(); int n = 0;
            for (int cx = 0; cx < 40; cx++) for (int cz = 0; cz < 40; cz++) { ts.footprint(cx + round * 100, cz + 100); n++; }
            System.out.printf("round %d: %.2f ms per chunk (terrain + hydrology + climate + features)%n", round, (System.nanoTime() - start) / 1e6 / n);
        }
    }
}
