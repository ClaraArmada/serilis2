import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.util.*;
public class Steps {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(777, 63, shape, 4.0, 1);
        Random r = new Random(9);
        double[] steps = new double[20000]; double max = 0; String worst = "";
        for (int i = 0; i < steps.length; i++) {
            int x = r.nextInt(32000) - 16000, z = r.nextInt(16000) - 8000;
            int h = t.columnAt(x, z)[0];
            double s = Math.max(Math.abs(t.columnAt(x + 1, z)[0] - h), Math.abs(t.columnAt(x, z + 1)[0] - h));
            steps[i] = s;
            if (s > max) { max = s; worst = x + "," + z + " " + t.describe(x, z); }
        }
        Arrays.sort(steps);
        System.out.printf("final columns: median %.0f, 99%% %.0f, 99.9%% %.0f, max %.0f blocks between neighbours (%s)%n", steps[10000], steps[19800], steps[19980], max, worst);
    }
}
