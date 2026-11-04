import net.github.claraworlddom.serilis.common.world.tectonic.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.*;

/** Actual surface-rule comparison at 8/16/32-block derivative spacing, using identical exact column heights. */
public class SnowStudy {
    public static void main(String[] args) throws Exception {
        long seed = Long.parseLong(args[0]); Path out = Path.of(args[1]); Files.createDirectories(out);
        TectonicTerrain t = new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2), 4);
        ClimateModel climate = new ClimateModel(t, 63); TerrainSections s = new TerrainSections(t, climate, 63);
        int cx = args.length > 3 ? Integer.parseInt(args[2]) : -15118;
        int cz = args.length > 3 ? Integer.parseInt(args[3]) : 5681; double best = -1;
        if (args.length <= 3) for (int z = 5681 - 384; z <= 5681 + 384; z += 64) for (int x = -15118 - 384; x <= -15118 + 384; x += 64) {
            int h = t.heightAt(x, z); if (climate.temperature(x, z, h) >= -1) continue;
            double slope = s.landform(x, z, false).slope();
            if (slope > best) { best = slope; cx = x; cz = z; }
        }
        int n = 128, count = n * n, changed = 0, concave = 0, convex = 0, concaveSnow = 0, convexSnow = 0;
        int[][] materials = new int[3][count]; int[] heights = new int[count]; long start = System.nanoTime();
        double error = 0;
        for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
            int px = cx + (x - n / 2) * 2, pz = cz + (z - n / 2) * 2, i = z * n + x;
            int[] column = t.columnAt(px, pz); heights[i] = column[0];
            for (int level = 0; level < 3; level++) materials[level][i] = s.profile(px, pz, column[0], column[1], 8 << level).surfaceMaterial();
            if (materials[0][i] != materials[2][i]) changed++;
            LandformContext fine = s.landform(px, pz, false), coarse = s.landform(px, pz, true);
            error += Math.abs(fine.valleyPosition(4) - coarse.valleyPosition(4));
            if (fine.slope() > 1.0) {
                double shelter = fine.valleyPosition(4); boolean snow = snow(materials[0][i]);
                if (shelter > 0.15) { concave++; if (snow) concaveSnow++; }
                if (shelter < -0.15) { convex++; if (snow) convexSnow++; }
            }
        }
        for (int level = 0; level < 3; level++) {
            BufferedImage image = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
            for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
                int i = z * n + x;
                double shade = x > 0 && z > 0 ? Math.clamp(0.9 + (heights[i] - heights[i - n - 1]) * 0.07, 0.45, 1) : 0.9;
                int c = (int) ((snow(materials[level][i]) ? 250 : 95) * shade);
                image.setRGB(x, z, c << 16 | c << 8 | c);
            }
            ImageIO.write(image, "png", out.resolve("snow-" + (8 << level) + ".png").toFile());
        }
        String report = String.format(java.util.Locale.ROOT,
                "{\"seed\":\"%d\",\"x\":%d,\"z\":%d,\"bpp\":2,\"samples\":%d,\"fineCoarseMaterialDifferenceFraction\":%.6f,\"meanShelterError\":%.6f,\"steepConcaveSamples\":%d,\"steepConcaveSnow\":%d,\"steepConvexSamples\":%d,\"steepConvexSnow\":%d,\"seconds\":%.3f}",
                seed, cx, cz, count, changed / (double) count, error / count, concave, concaveSnow, convex, convexSnow, (System.nanoTime() - start) / 1e9);
        Files.writeString(out.resolve("metrics.json"), report); System.out.println(report);
    }
    static boolean snow(int material) {
        return switch (TerrainSections.Material.kind(material)) { case SNOW, FIRN, PACKED_ICE -> true; default -> false; };
    }
}
