import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.lang.reflect.*;
import java.util.*;
public class Thin {
    public static void main(String[] a) throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain on = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        TectonicTerrain off = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 0);
        Method eroded = TectonicTerrain.class.getDeclaredMethod("erodedSample", double.class, double.class); eroded.setAccessible(true);
        Random r = new Random(4);
        int[] counts = new int[4]; String[] names = {"base (no erosion, no water)", "eroded (no water)", "final (eroded + hydrology)", "final, erosion off"};
        String example = "";
        int tested = 0;
        while (tested < 4000) {
            int x = r.nextInt(16000) - 8000, z = r.nextInt(12000) - 6000;
            if (on.baseHeight(x, z) < 70) continue;
            tested++;
            double[][] rows = new double[4][7];
            for (int i = 0; i < 7; i++) {
                int xx = x + i - 3;
                rows[0][i] = Math.floor(on.baseHeight(xx, z));
                rows[1][i] = Math.floor((double) eroded.invoke(on, (double) xx, (double) z));
                rows[2][i] = on.columnAt(xx, z)[0];
                rows[3][i] = off.columnAt(xx, z)[0];
            }
            for (int k = 0; k < 4; k++) {
                double c = rows[k][3];
                // a wall/blade: much higher than the ground two blocks away on both sides
                if (c - Math.max(rows[k][1], rows[k][5]) > 10) {
                    counts[k]++;
                    if (k == 2 && example.isEmpty()) example = x + "," + z + " " + Arrays.toString(rows[2]) + " " + on.describe(x, z);
                }
            }
        }
        for (int k = 0; k < 4; k++) System.out.printf("%-30s %d thin walls in %d land samples%n", names[k], counts[k], tested);
        System.out.println("example: " + example);
    }
}
