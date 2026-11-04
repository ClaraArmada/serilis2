import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/** Surface materials (each packed id its own colour, hillshaded): SoilMap out seed cx cz bpp [w h] */
public class SoilMap {
    public static void main(String[] a) throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[1]), 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        double cx = Double.parseDouble(a[2]), cz = Double.parseDouble(a[3]), bpp = Double.parseDouble(a[4]);
        int w = a.length > 5 ? Integer.parseInt(a[5]) : 600, h = a.length > 6 ? Integer.parseInt(a[6]) : 400;
        double[] hs = new double[w * h];
        int[] m = new int[w * h];
        IntStream.range(0, h).parallel().forEach(pz -> {
            for (int px = 0; px < w; px++) {
                double x = cx + (px - w / 2.0) * bpp, z = cz + (pz - h / 2.0) * bpp;
                int[] c = t.sampleColumn(x, z);
                hs[pz * w + px] = c[0];
                m[pz * w + px] = ts.profile(x, z, c[0], c[1]).surfaceMaterial();
            }
        });
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int pz = 0; pz < h; pz++) for (int px = 0; px < w; px++) {
            int i = pz * w + px;
            double nw = px > 0 && pz > 0 ? hs[i - w - 1] : hs[i];
            double shade = Math.clamp(1 + (hs[i] - nw) / bpp * 0.15, 0.6, 1.3);
            long hash = (m[i] + 7) * 0x9E3779B97F4A7C15L;
            hash ^= hash >>> 29;
            int base = TerrainSections.Material.kind(m[i]) == TerrainSections.Material.WATER ? 0x2050A0 : (int) (hash & 0xFFFFFF) | 0x404040;
            int r = (int) Math.min(255, ((base >> 16) & 255) * shade), g = (int) Math.min(255, ((base >> 8) & 255) * shade), b = (int) Math.min(255, (base & 255) * shade);
            img.setRGB(px, pz, (r << 16) | (g << 8) | b);
        }
        ImageIO.write(img, "png", new File(a[0]));
    }
}
