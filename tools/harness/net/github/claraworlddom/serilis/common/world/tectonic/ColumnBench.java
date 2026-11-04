package net.github.claraworlddom.serilis.common.world.tectonic;

/** Times Geology.column over a 1024x1024 area around contacts. */
public class ColumnBench {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain terrain = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        Geology geo = new Geology(terrain, 63);
        int x0 = 10000, z0 = -5800;
        int[] heights = new int[1024 * 1024];
        for (int i = 0; i < 1024; i++) for (int j = 0; j < 1024; j++) heights[i * 1024 + j] = terrain.heightAt(x0 + i, z0 + j);
        for (int rep = 0; rep < 3; rep++) {
            Geology fresh = new Geology(terrain, 63);
            long t = System.nanoTime(), layers = 0;
            for (int i = 0; i < 1024; i++) for (int j = 0; j < 1024; j++) layers += fresh.column(x0 + i, z0 + j, heights[i * 1024 + j]).layers();
            System.out.printf("%.2f us/column (layers %d)%n", (System.nanoTime() - t) / 1e3 / (1024 * 1024), layers);
        }
    }
}
