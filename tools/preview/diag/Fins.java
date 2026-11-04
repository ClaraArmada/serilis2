import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.util.*;
public class Fins {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        for (double erosion : new double[]{1}) {
            TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, erosion);
            Random r = new Random(8);
            int tested = 0, fins = 0; Map<String, Integer> where = new TreeMap<>(); String example = "";
            while (tested < 600) {
                int x = r.nextInt(30000) - 15000, z = r.nextInt(14000) - 7000;
                if (t.baseHeight(x, z) < 180) continue; // high ground
                tested++;
                // scan a 24x24 patch for fins: a column well above the ground 3 blocks away on both sides
                int[][] h = new int[24][24];
                for (int i = 0; i < 24; i++) for (int j = 0; j < 24; j++) h[i][j] = t.columnAt(x + i, z + j)[0];
                for (int i = 3; i < 21; i++) for (int j = 3; j < 21; j++) {
                    int c = h[i][j];
                    boolean finX = c - Math.max(h[i - 3][j], h[i + 3][j]) > 8, finZ = c - Math.max(h[i][j - 3], h[i][j + 3]) > 8;
                    if (finX || finZ) {
                        fins++;
                        String kind = t.describe(x + i, z + j).replaceAll("[0-9]+ blocks away", "").replaceAll(", region [a-z_]+", "");
                        where.merge(kind, 1, Integer::sum);
                        if (example.isEmpty()) example = (x + i) + "," + (z + j) + " h=" + c + " neighbours " + h[i - 3][j] + "/" + h[i + 3][j] + " " + h[i][j - 3] + "/" + h[i][j + 3];
                    }
                }
            }
            System.out.printf("erosion %.0f: %d fin columns in %d high-ground patches (%d columns); example %s%n  by setting: %s%n", erosion, fins, tested, tested * 324, example, where);
        }
    }
}
