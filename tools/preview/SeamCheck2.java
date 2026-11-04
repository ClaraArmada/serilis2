import net.github.claraworlddom.serilis.common.world.tectonic.*;

/** Whole-column material agreement across the seam vs between ordinary neighbours: SeamCheck2 seed */
public class SeamCheck2 {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[0]), 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        int half = 16384;
        long seamDiff = 0, normalDiff = 0, cells = 0;
        int shown = 0;
        for (int z = -7000; z <= 7000; z += 23) {
            ColumnProfile e = profile(t, ts, half - 1, z), w = profile(t, ts, -half, z), i = profile(t, ts, half - 2, z);
            int top = Math.max(e.height(), w.height()) + 2;
            int sd = 0, nd = 0;
            for (int y = top - 60; y <= top; y++) {
                if (e.material(y) != w.material(y)) sd++;
                if (e.material(y) != i.material(y)) nd++;
            }
            seamDiff += sd; normalDiff += nd; cells += 61;
            if (sd > nd + 10 && shown++ < 6) {
                System.out.printf("z=%d seam %d vs ordinary %d differing blocks; surfaces %d/%d/%d%n", z, sd, nd,
                        e.surfaceMaterial(), w.surfaceMaterial(), i.surfaceMaterial());
            }
        }
        System.out.printf("blocks differing across seam %.2f%%, between ordinary neighbours %.2f%%%n",
                100.0 * seamDiff / cells, 100.0 * normalDiff / cells);
    }

    static ColumnProfile profile(TectonicTerrain t, TerrainSections ts, int x, int z) {
        int[] c = t.sampleColumn(x, z);
        return ts.profile(x, z, c[0], c[1]);
    }
}
