import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.lang.reflect.*;
public class Cliff {
    public static void main(String[] a) throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        Method eroded = TectonicTerrain.class.getDeclaredMethod("erodedSample", double.class, double.class); eroded.setAccessible(true);
        int x = Integer.parseInt(a[0]);
        for (int z = Integer.parseInt(a[1]); z <= Integer.parseInt(a[2]); z += 2) {
            double e = (double) eroded.invoke(t, (double) x, (double) z);
            Hydrology.Column c = t.hydrology().column(x, z, e);
            int[] col = t.columnAt(x, z);
            System.out.printf("z=%d eroded %.1f  hydro %.1f water %.1f  final %d/%s%n", z, e, c.height(), c.waterLevel(), col[0], col[1] == Integer.MIN_VALUE ? "-" : col[1]);
        }
    }
}
