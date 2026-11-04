import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.util.*;
public class Continuity {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        for (double erosion : new double[]{0, 1}) {
            TectonicTerrain t = new TectonicTerrain(777, 63, shape, 4.0, erosion);
            Random r = new Random(9);
            double[] steps = new double[20000];
            String worst = "";
            double max = 0;
            for (int i = 0; i < steps.length; i++) {
                double x = r.nextInt(32000) - 16000, z = r.nextInt(16000) - 8000;
                double h = t.sampleHeight(x, z);
                double s = Math.max(Math.abs(t.sampleHeight(x + 1, z) - h), Math.abs(t.sampleHeight(x, z + 1) - h));
                steps[i] = s;
                if (s > max) { max = s; worst = String.format("(%.0f, %.0f) %s", x, z, t.describe((int) x, (int) z)); }
            }
            Arrays.sort(steps);
            System.out.printf("erosion %.0f: median %.2f, 99%% %.2f, 99.9%% %.2f, max %.1f blocks per block at %s%n",
                    erosion, steps[10000], steps[19800], steps[19980], max, worst);
        }
    }
}
