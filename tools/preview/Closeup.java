import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
public class Closeup {
    public static void main(String[] a) throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(a.length > 3 ? Long.parseLong(a[3]) : 777, 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        int n = 400; int cx = Integer.parseInt(a[1]), cz = Integer.parseInt(a[2]);
        int[] h = new int[n * n]; int[] m = new int[n * n]; int[] w = new int[n * n];
        IntStream.range(0, n / 16).parallel().forEach(fz -> {
            for (int fx = 0; fx < n / 16; fx++) {
                TerrainSections.Footprint f = ts.footprint(Math.floorDiv(cx - n / 2, 16) + fx, Math.floorDiv(cz - n / 2, 16) + fz);
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    ColumnProfile c = f.column(x, z); int i = (fz * 16 + z) * n + fx * 16 + x;
                    h[i] = c.topSolidY(); w[i] = c.hasWater() ? c.waterLevel() : Integer.MIN_VALUE; m[i] = c.surfaceMaterial();
                }
            }
        });
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
            int i = z * n + x;
            double nw = x > 0 && z > 0 ? h[i - n - 1] : h[i];
            double shade = Math.clamp(1 + (h[i] - nw) * 0.12, 0.45, 1.5);
            int base = switch (TerrainSections.Material.kind(m[i])) { case WATER -> w[i] > 62 ? 0x3A9AD9 : 0x24508C; case SNOW -> 0xF0F4F8; case FIRN -> 0xDDE8F0; case ICE -> 0x9CC0F0; case GRAVEL -> 0x8A8682; default -> 0x8C8C8C; };
            boolean flat = TerrainSections.Material.kind(m[i]) == TerrainSections.Material.WATER;
            int r = (int) Math.min(255, ((base >> 16) & 255) * (flat ? 1 : shade)), g = (int) Math.min(255, ((base >> 8) & 255) * (flat ? 1 : shade)), b = (int) Math.min(255, (base & 255) * (flat ? 1 : shade));
            img.setRGB(x, z, (r << 16) | (g << 8) | b);
        }
        ImageIO.write(img, "png", new File(a[0]));
    }
}
