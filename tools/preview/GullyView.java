import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
public class GullyView {
    public static void main(String[] a) throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain on = new TectonicTerrain(777, 63, shape, 4.0, 1), off = new TectonicTerrain(777, 63, shape, 4.0, 0);
        int n = 600; double bpp = Double.parseDouble(a[1]); double cx = Double.parseDouble(a[2]), cz = Double.parseDouble(a[3]);
        BufferedImage img = new BufferedImage(n, n, 1);
        for (int px = 0; px < n; px++) for (int pz = 0; pz < n; pz++) {
            double x = cx + (px - n / 2) * bpp, z = cz + (pz - n / 2) * bpp;
            double d = on.sampleHeight(x, z) - off.sampleHeight(x, z);
            int g = (int) Math.clamp(128 + d * 2, 0, 255);
            img.setRGB(px, pz, (g << 16) | (g << 8) | g);
        }
        ImageIO.write(img, "png", new File(a[0]));
    }
}
