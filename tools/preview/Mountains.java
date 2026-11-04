import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
public class Mountains {
    public static void main(String[] a) throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(777, 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        int w = 700, h = 450; double bpp = Double.parseDouble(a[3]), cx = Double.parseDouble(a[1]), cz = Double.parseDouble(a[2]);
        double[] hs = new double[w * h]; int[] m = new int[w * h]; int[] water = new int[w * h];
        IntStream.range(0, h).parallel().forEach(pz -> {
            for (int px = 0; px < w; px++) {
                double x = cx + (px - w / 2.0) * bpp, z = cz + (pz - h / 2.0) * bpp;
                int[] c = t.sampleColumn(x, z);
                hs[pz * w + px] = c[0]; water[pz * w + px] = c[1];
                m[pz * w + px] = ts.profile(x, z, c[0], c[1]).surfaceMaterial();
            }
        });
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int pz = 0; pz < h; pz++) for (int px = 0; px < w; px++) {
            int i = pz * w + px;
            double nw = px > 0 && pz > 0 ? hs[i - w - 1] : hs[i];
            double shade = Math.clamp(1 + (hs[i] - nw) / bpp * 0.25, 0.45, 1.45);
            int base = switch (m[i]) {
                case WATER -> water[i] > 62 ? 0x3A9AD9 : 0x24508C;
                case SNOW -> 0xF0F4F8; case FIRN -> 0xDDE8F0; case ICE -> 0x9CC0F0; case PACKED_ICE -> 0x7EA6DE; case GRAVEL -> 0x8A8682;
                default -> hs[i] < 63 + 250 ? 0x6E9650 : hs[i] < 63 + 550 ? 0x8C7A5A : 0x7A7470;
            };
            boolean flat = TerrainSections.Material.kind(m[i]) == TerrainSections.Material.WATER;
            int r = (int) Math.min(255, ((base >> 16) & 255) * (flat ? 1 : shade)), g = (int) Math.min(255, ((base >> 8) & 255) * (flat ? 1 : shade)), b = (int) Math.min(255, (base & 255) * (flat ? 1 : shade));
            img.setRGB(px, pz, (r << 16) | (g << 8) | b);
        }
        ImageIO.write(img, "png", new File(a[0]));
    }
}
