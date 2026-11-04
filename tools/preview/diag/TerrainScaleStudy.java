import net.github.claraworlddom.serilis.common.world.tectonic.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;

/** Fixed-budget scale check. Args: seed width aspect outDir [imageWidth]. Height-only overview, not exact blocks. */
public class TerrainScaleStudy {
    public static void main(String[] args) throws Exception {
        long seed = Long.parseLong(args[0]); int width = Integer.parseInt(args[1]);
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, width, Double.parseDouble(args[2]));
        Path out = Path.of(args[3]); Files.createDirectories(out);
        int n = args.length > 4 ? Integer.parseInt(args[4]) : 96, nz = (int) Math.round(n / shape.aspectRatio());
        TectonicTerrain t = new TectonicTerrain(seed, 63, shape, 4);
        long start = System.nanoTime(); Hydrology h = t.hydrology();
        double startup = (System.nanoTime() - start) / 1e9;
        if (h.routingCells() > (1 << 19)) throw new AssertionError("unbounded routing allocation");
        BufferedImage image = new BufferedImage(n, nz, BufferedImage.TYPE_INT_RGB);
        int[] mapHeight = new int[n * nz], mapWater = new int[n * nz];
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, land = 0;
        double highX = 0, highZ = 0, shoreX = 0, shoreZ = 0, shoreError = Double.POSITIVE_INFINITY;
        for (int z = 0; z < nz; z++) for (int x = 0; x < n; x++) {
            double px = ((x + 0.5) / n - 0.5) * width, pz = ((z + 0.5) / nz - 0.5) * shape.height();
            int[] column = t.sampleColumn(px, pz); int y = column[0];
            mapHeight[z * n + x] = y; mapWater[z * n + x] = column[1];
            lo = Math.min(lo, y);
            if (y > hi) { hi = y; highX = px; highZ = pz; }
            if (y >= 63) {
                land++;
                double error = y - 63;
                if (error < shoreError) { shoreError = error; shoreX = px; shoreZ = pz; }
            }
            double e = Math.clamp((y - 63) / 900.0, 0, 1);
            int colour = y < 63 ? rgb(28, 78, 130 + Math.clamp(y + 450, 0, 450) / 6)
                    : rgb(86 + 150 * e, 132 + 100 * e, 64 + 170 * e);
            image.setRGB(x, z, colour);
        }
        ImageIO.write(image, "png", out.resolve("map.png").toFile());
        boolean shoreFound = false;
        search: for (int z = 0; z < nz; z++) for (int x = 0; x < n - 1; x++) {
            int a = z * n + x, b = a + 1;
            boolean wetA = mapWater[a] == 62 && mapHeight[a] < 62, wetB = mapWater[b] == 62 && mapHeight[b] < 62;
            if (wetA == wetB || (!wetA && mapHeight[a] < 63) || (!wetB && mapHeight[b] < 63)) continue;
            double ax = ((x + 0.5) / n - 0.5) * width, bx = ((x + 1.5) / n - 0.5) * width;
            double pz = ((z + 0.5) / nz - 0.5) * shape.height();
            double wetX = wetA ? ax : bx, dryX = wetA ? bx : ax;
            if (h.oceanWeight(wetX, pz) < 0.5) continue;
            for (int k = 0; k < 32 && Math.abs(wetX - dryX) > 2; k++) {
                double mid = (wetX + dryX) / 2; int[] p = t.sampleColumn(mid, pz);
                if (p[1] == 62 && p[0] < 62 && h.oceanWeight(mid, pz) >= 0.5) wetX = mid; else dryX = mid;
            }
            shoreX = (wetX + dryX) / 2; shoreZ = pz; shoreFound = true; break search;
        }
        double localSlope = crop(t, highX, highZ, out.resolve("highland.png"));
        crop(t, shoreX, shoreZ, out.resolve("shoreline.png"));
        long maxSeamHeight = 0; int seamWaterDifferences = 0;
        for (double f : new double[]{-0.35, -0.1, 0, 0.2, 0.35}) {
            int[] a = t.sampleColumn(-width / 2.0, shape.height() * f), b = t.sampleColumn(width / 2.0, shape.height() * f);
            maxSeamHeight = Math.max(maxSeamHeight, Math.abs((long) a[0] - b[0]));
            if (a[1] != b[1]) seamWaterDifferences++;
        }
        if (maxSeamHeight > 1 || seamWaterDifferences != 0) throw new AssertionError("world seam mismatch");
        String report = String.format(java.util.Locale.ROOT,
                "{\"seed\":\"%d\",\"width\":%d,\"aspect\":%.3f,\"samples\":%d,\"heightMin\":%d,\"heightMax\":%d,\"landFraction\":%.5f,\"routingCells\":%d,\"routingCellBlocks\":%.3f,\"startupSeconds\":%.3f,\"seconds\":%.3f,\"maxSeamHeightDifference\":%d,\"seamWaterDifferences\":%d,\"plateSpacing\":%.3f,\"provinceSpacing\":%.3f,\"localBpp\":4,\"localWidth\":96,\"highlandX\":%.2f,\"highlandZ\":%.2f,\"shoreX\":%.2f,\"shoreZ\":%.2f,\"shoreFound\":%s,\"highlandMeanLocalSlope\":%.6f}",
                seed, width, shape.aspectRatio(), n * nz, lo, hi, land / (double) (n * nz), h.routingCells(),
                h.routingCellSize(), startup, (System.nanoTime() - start) / 1e9, maxSeamHeight, seamWaterDifferences,
                t.scales().planet(6000), t.scales().province(448), highX, highZ, shoreX, shoreZ, shoreFound, localSlope);
        Files.writeString(out.resolve("metrics.json"), report); System.out.println(report);
    }
    static int rgb(double r, double g, double b) { return (int) r << 16 | (int) g << 8 | (int) b; }

    static double crop(TectonicTerrain t, double cx, double cz, Path out) throws Exception {
        int n = 96; int[] height = new int[n * n], water = new int[n * n];
        for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
            int[] p = t.sampleColumn(cx + (x - n / 2) * 4, cz + (z - n / 2) * 4);
            height[z * n + x] = p[0]; water[z * n + x] = p[1];
        }
        BufferedImage image = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB); double slope = 0;
        for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
            int i = z * n + x;
            double diff = x > 0 && z > 0 ? (height[i] - height[i - n - 1]) / 4.0 : 0;
            slope += Math.abs(diff);
            double shade = Math.clamp(0.8 + diff * 0.12, 0.25, 1);
            int c = (int) (shade * 220);
            image.setRGB(x, z, water[i] > height[i] ? rgb(35, 95, 160) : rgb(c, c + 8, c));
        }
        ImageIO.write(image, "png", out.toFile()); return slope / (n * n);
    }
}
