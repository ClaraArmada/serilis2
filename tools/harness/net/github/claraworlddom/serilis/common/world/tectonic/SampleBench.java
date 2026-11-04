package net.github.claraworlddom.serilis.common.world.tectonic;

/** Times analytic column sampling at LoD-like spacings (cold caches, spread out). */
public class SampleBench {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        long t0 = System.nanoTime();
        TectonicTerrain terrain = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, 63), 63);
        sections.column(0, 0);
        System.out.printf("setup %.1f s%n", (System.nanoTime() - t0) / 1e9);
        for (int w = 0; w < 20000; w++) sections.column(w * 37 % 9000, w * 53 % 7000);
        System.out.printf("warm %.1f s%n", (System.nanoTime() - t0) / 1e9);
        for (int spacing : new int[]{1, 4, 16, 64, 1, 4, 16, 64}) {
            long t = System.nanoTime();
            int n = 0;
            long sum = 0;
            for (int i = 0; i < 128; i++) for (int j = 0; j < 128; j++) {
                int x = 2000 + i * spacing, z = -1000 + j * spacing;
                int[] c = terrain.columnAt(x, z);
                sum += c[0];
                n++;
            }
            double colOnly = (System.nanoTime() - t) / 1e3 / n;
            t = System.nanoTime();
            for (int i = 0; i < 128; i++) for (int j = 0; j < 128; j++) {
                int x = 3000 + i * spacing, z = 1000 + j * spacing;
                sum += sections.column(x, z).surfaceMaterial();
            }
            double full = (System.nanoTime() - t) / 1e3 / n;
            System.out.printf("spacing %d: columnAt %.2f us, full profile %.2f us (%d)%n", spacing, colOnly, full, sum & 1);
        }
    }
}
