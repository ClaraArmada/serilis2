package net.github.claraworlddom.serilis.common.world.tectonic;

/** Times the batched per-section footprint path, and sampleParts-style height lookups. */
public class FootprintBench {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain terrain = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, 63), 63);
        sections.column(0, 0);
        for (int rep = 0; rep < 3; rep++) {
            long t = System.nanoTime();
            int n = 0;
            for (int i = 0; i < 12; i++) for (int j = 0; j < 12; j++) {
                sections.footprint(200 + rep * 40 + i, -60 + j);
                n += 256;
            }
            System.out.printf("footprint: %.2f us/column%n", (System.nanoTime() - t) / 1e3 / n);
            t = System.nanoTime();
            long sum = 0;
            for (int i = 0; i < 200; i++) for (int j = 0; j < 200; j++) sum += terrain.heightAt(5000 + rep * 4000 + i * 3, j * 3);
            System.out.printf("heightAt: %.2f us/column (%d)%n", (System.nanoTime() - t) / 1e3 / 40000, sum & 1);
        }
    }
}
