import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.lang.reflect.*;
public class FinDissect {
    public static void main(String[] a) throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        TectonicTerrain t0 = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 0);
        Method eroded = TectonicTerrain.class.getDeclaredMethod("erodedSample", double.class, double.class); eroded.setAccessible(true);
        int z = 568;
        System.out.println("grid x : base  eroded(e=0)  eroded(e=1)  offset");
        for (int x = 6920; x <= 6960; x += 4) {
            double b = t.baseHeight(x, z), e0 = (double) eroded.invoke(t0, (double) x, (double) z), e1 = (double) eroded.invoke(t, (double) x, (double) z);
            System.out.printf("%d : %6.1f %8.1f %8.1f %8.1f%n", x, b, e0, e1, e1 - e0);
        }
        System.out.print("columns x=6934..6946: ");
        for (int x = 6934; x <= 6946; x++) System.out.print(t.columnAt(x, z)[0] + " ");
        System.out.println();
    }
}
