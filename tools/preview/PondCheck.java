import net.github.claraworlddom.serilis.common.world.tectonic.*;
public class PondCheck {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(777, 63, shape, 4.0, 1);
        double cx = -6174, cz = -481;
        // pond near pixel (135, 10) at 2 bpp -> block offset ((135-250)*2, (10-250)*2)
        int x = (int) (cx + (135 - 250) * 2), z = (int) (cz + (10 - 250) * 2);
        int[] c = t.columnAt(x, z);
        System.out.println("pond column " + x + "," + z + " height " + c[0] + " water " + c[1] + " base " + (int) t.baseHeight(x, z));
        for (int dx = -40; dx <= 40; dx += 8) { int[] k = t.columnAt(x + dx, z); System.out.print(k[0] + (k[1] > k[0] ? "~" + k[1] : "") + " "); }
        System.out.println();
    }
}
