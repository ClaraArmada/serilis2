import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Locale;
import java.util.stream.IntStream;

/**
 * Stromatolites around a place, exact columns at one block per pixel:
 * <pre>StromStudy seed revision period width x z size out.png [seaLevel]</pre>
 * Prints the share of wet shallow (1-5 deep) columns holding a living head, living head columns whose top stands
 * above the column's own water or above dry ground (no water at all), and fossil head columns; draws the top
 * materials (living heads green, fossil heads pale, dry land sand-coloured, water blue).
 */
public class StromStudy {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        int revision = Integer.parseInt(a[1]);
        Period period = Period.byName(a[2]);
        int width = Integer.parseInt(a[3]);
        int x0 = Integer.parseInt(a[4]), z0 = Integer.parseInt(a[5]), n = Integer.parseInt(a[6]);
        int sea = a.length > 8 ? Integer.parseInt(a[8]) : 63;
        TectonicTerrain t = new TectonicTerrain(seed, sea, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, width, 2), 4, 1, 1, revision, period);
        TerrainSections sections = new TerrainSections(t, new ClimateModel(t, sea), sea);
        int living = Material.DEPOSIT.with(Deposit.STROMATOLITE.ordinal()), fossil = Material.DEPOSIT.with(Deposit.FOSSIL_STROMATOLITE.ordinal());
        int[] kind = new int[n * n];
        long[] counts = new long[8];
        long start = System.nanoTime();
        IntStream.range(0, n).parallel().forEach(r -> {
            long[] c = new long[8];
            for (int col = 0; col < n; col++) {
                int x = t.shape().canonicalX(x0 - n / 2 + col), z = z0 - n / 2 + r;
                ColumnProfile p = sections.column(x, z);
                int h = p.height(), w = p.waterLevel();
                boolean wet = p.hasWater();
                int top = h;
                boolean live = false, foss = false;
                for (int y = h + 1; y <= h + 8; y++) {
                    int m = p.material(y);
                    if (m == living) { live = true; top = y; }
                    if (m == fossil) { foss = true; top = y; }
                }
                if (p.material(h) == living) live = true;
                int k;
                if (live) {
                    c[1]++;
                    if (!wet) { c[2]++; k = 3; }
                    else if (top > w) { c[3]++; k = 2; } else k = 2;
                    if (wet && top > w + 1) c[6]++;
                } else if (foss) { c[4]++; k = 4; }
                else k = wet ? 1 : 0;
                if (wet && w - h >= 1 && w - h <= 5) c[0]++;
                if (wet) c[5]++;
                kind[r * n + col] = k;
            }
            synchronized (counts) { for (int i = 0; i < 8; i++) counts[i] += c[i]; }
        });
        int[] colours = {0xd8cfb0, 0x3a78c0, 0x2f6b2a, 0xff2020, 0xe0e0e0};
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < n * n; i++) img.setRGB(i % n, i / n, colours[kind[i]]);
        ImageIO.write(img, "png", new File(a[7]));
        System.out.printf(Locale.ROOT, "%s rev %d: %.0f us/col; wet %d, shallow(1-5) %d, living head cols %d (%.1f%% of shallow), on dry ground %d, top above own water %d (>1 above %d), fossil head cols %d%n",
                period.serializedName(), revision, (System.nanoTime() - start) / 1e3 / n / n, counts[5], counts[0], counts[1],
                counts[0] == 0 ? 0 : 100.0 * counts[1] / counts[0], counts[2], counts[3], counts[6], counts[4]);
    }
}
