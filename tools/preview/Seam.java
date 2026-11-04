import net.github.claraworlddom.serilis.common.world.tectonic.*;
public class Seam {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain on = new TectonicTerrain(777, 63, shape, 4.0, 1), off = new TectonicTerrain(777, 63, shape, 4.0, 0);
        double x = -2150;
        double prevOn = Double.NaN, prevOff = Double.NaN;
        for (double z = 4800; z < 5100; z += 0.5) {
            double hOn = on.sampleHeight(x, z), hOff = off.sampleHeight(x, z);
            if (!Double.isNaN(prevOn) && (Math.abs(hOn - prevOn) > 4 || Math.abs(hOff - prevOff) > 4))
                System.out.printf("z=%.1f  eroded %.1f -> %.1f   base %.1f -> %.1f   %s%n", z, prevOn, hOn, prevOff, hOff, on.describe((int) x, (int) z));
            prevOn = hOn; prevOff = hOff;
        }
    }
}
