import net.github.claraworlddom.serilis.common.world.tectonic.*;

/** Percentage of differing blocks between columns x-1 and x, for the seam and for ordinary lines: SeamCheck3 seed */
public class SeamCheck3 {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[0]), 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        int[][] pairs = {{16383, -16384}, {16381, 16382}, {16382, 16383}, {-16384, -16383}, {-16383, -16382}, {-16382, -16381}};
        for (int[] p : pairs) {
            long diff = 0, cells = 0, heightSteps = 0;
            for (int z = -7000; z <= 7000; z += 23) {
                ColumnProfile e = SeamCheck2.profile(t, ts, p[0], z), w = SeamCheck2.profile(t, ts, p[1], z);
                int top = Math.max(e.height(), w.height()) + 2;
                for (int y = top - 60; y <= top; y++) if (e.material(y) != w.material(y)) diff++;
                cells += 61;
                heightSteps += Math.abs(e.height() - w.height());
            }
            System.out.printf("%6d|%6d: %.2f%% blocks differ, mean height step %.2f%n", p[0], p[1], 100.0 * diff / cells, heightSteps / 609.0);
        }
    }
}
