import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
public class HydroView {
    public static void main(String[] a) throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[1]), 63, shape, 4.0, 1);
        long start = System.nanoTime();
        Hydrology h = t.hydrology();
        int[] ls = h.lakeStats();
        System.out.printf("hydrology %.0f ms: %d river cells, %d lake cells (%d above sea level, %d below), %d dry basin cells below sea level, %d paleo-lake cells%n",
                (System.nanoTime() - start) / 1e6, h.riverCells(), h.lakeCells(), ls[0], ls[1], ls[2], h.paleoCells());
        int w = Integer.parseInt(a[2]), hh = w / 2; double bpp = 32768.0 / w;
        double cx = a.length > 3 ? Double.parseDouble(a[3]) : 0, cz = a.length > 4 ? Double.parseDouble(a[4]) : 0;
        if (a.length > 5) bpp = Double.parseDouble(a[5]);
        BufferedImage img = new BufferedImage(w, hh, BufferedImage.TYPE_INT_RGB);
        int[] rgb = new int[w * hh];
        final double fb = bpp;
        IntStream.range(0, hh).parallel().forEach(pz -> {
            for (int px = 0; px < w; px++) {
                double x = cx + (px + 0.5 - w / 2.0) * fb, z = cz + (pz + 0.5 - hh / 2.0) * fb;
                int[] c = t.sampleColumn(x, z);
                int col;
                if (c[1] > c[0]) col = c[1] > 62 ? 0x3A9AD9 : (c[0] < 63 - 60 ? 0x1E3C6E : 0x2C5C9A); // lakes/rivers above sea: light blue
                else if (c[0] < 62) col = 0xB08850; // dry land below sea level
                else col = c[0] < 63 + 200 ? 0x5A8C46 : c[0] < 63 + 600 ? 0x8C7850 : 0xD8D8D8;
                rgb[pz * w + px] = col;
            }
        });
        img.setRGB(0, 0, w, hh, rgb, 0, w);
        ImageIO.write(img, "png", new File(a[0]));
    }
}
