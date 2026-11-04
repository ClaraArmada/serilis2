import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.Random;
import javax.imageio.ImageIO;

/** Same seed/settings, glaciation 0 versus 1. Bounded scouting, relief maps and final routed cross-section. */
public class GlacierStudy {
    public static void main(String[] args) throws Exception {
        long seed = Long.parseLong(args[0]); Path out = Path.of(args[1]); Files.createDirectories(out);
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2);
        TectonicTerrain before = new TectonicTerrain(seed, 63, shape, 4, 1, 0), after = new TectonicTerrain(seed, 63, shape, 4, 1, 1);
        Random random = new Random(20261025); double cx = 0, cz = 0, deepest = 0;
        for (int i = 0; i < 4096; i++) {
            double x = random.nextInt(32000) - 16000, z = random.nextInt(14000) - 7000;
            double old = before.baseHeight(x, z); if (old < 180) continue;
            double cut = old - after.baseHeight(x, z);
            if (cut > deepest) { deepest = cut; cx = x; cz = z; }
        }
        double anchorX = cx, anchorZ = cz;
        if (deepest > 0) for (int dz = -192; dz <= 192; dz += 16) for (int dx = -192; dx <= 192; dx += 16) {
            double x = anchorX + dx, z = anchorZ + dz;
            double cut = before.baseHeight(x, z) - after.baseHeight(x, z);
            if (cut > deepest) { deepest = cut; cx = x; cz = z; }
        }
        if (deepest < 8) {
            String result = "{\"seed\":\"" + seed + "\",\"found\":false,\"scoutBudget\":4096,\"maxCut\":" + deepest + "}";
            Files.writeString(out.resolve("metrics.json"), result); System.out.println(result); return;
        }
        double[][] original = null; double maxMoraine = 0;
        for (int state = 0; state < 2; state++) {
            TectonicTerrain t = state == 0 ? before : after;
            int n = 192; double[][] y = new double[n][n];
            for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) y[x][z] = t.baseHeight(cx + (x - n / 2) * 4, cz + (z - n / 2) * 4);
            if (state == 0) original = y;
            else for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) maxMoraine = Math.max(maxMoraine, y[x][z] - original[x][z]);
            BufferedImage image = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
            for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
                double shade = x > 0 && z > 0 ? Math.clamp(0.8 + (y[x][z] - y[x - 1][z - 1]) * 0.035, 0.2, 1) : 0.8;
                int c = (int) (shade * 210); image.setRGB(x, z, c << 16 | (c + 12) << 8 | (c + 18));
            }
            ImageIO.write(image, "png", out.resolve(state == 0 ? "before.png" : "after.png").toFile());
        }
        double gx = before.baseHeight(cx + 16, cz) - before.baseHeight(cx - 16, cz);
        double gz = before.baseHeight(cx, cz + 16) - before.baseHeight(cx, cz - 16), norm = Math.hypot(gx, gz);
        double nx = norm > 0 ? -gz / norm : 1, nz = norm > 0 ? gx / norm : 0;
        int count = 385; int[] old = new int[count], now = new int[count], water = new int[count];
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, newDeepWater = 0, waterSteps = 0;
        for (int i = 0; i < count; i++) {
            int x = (int) Math.round(cx + (i - count / 2) * 2 * nx), z = (int) Math.round(cz + (i - count / 2) * 2 * nz);
            int[] a = before.columnAt(x, z), b = after.columnAt(x, z);
            old[i] = a[0]; now[i] = b[0]; water[i] = b[1];
            if (a[1] == TectonicTerrain.NO_WATER && b[1] > b[0] + 6) newDeepWater++;
            if (i > 0 && water[i] != TectonicTerrain.NO_WATER && water[i - 1] != TectonicTerrain.NO_WATER
                    && Math.abs((long) water[i] - water[i - 1]) > 4) waterSteps++;
            lo = Math.min(lo, Math.min(old[i], now[i])); hi = Math.max(hi, Math.max(old[i], now[i]));
        }
        BufferedImage plot = new BufferedImage(900, 420, BufferedImage.TYPE_INT_RGB); Graphics2D g = plot.createGraphics();
        g.setColor(new Color(243, 246, 249)); g.fillRect(0, 0, 900, 420);
        int min = lo - 20, max = hi + 20;
        g.setColor(Color.DARK_GRAY); g.drawString("Final terrain across the valley: grey = glaciation off, green = on, blue = water", 30, 24);
        for (int tick = 0; tick <= 4; tick++) { int y = 60 + tick * 75; g.drawString(Integer.toString(max - (max - min) * tick / 4), 12, y); g.setColor(Color.LIGHT_GRAY); g.drawLine(55, y, 870, y); g.setColor(Color.DARK_GRAY); }
        for (int state = 0; state < 2; state++) {
            g.setColor(state == 0 ? Color.GRAY : new Color(35, 118, 79)); g.setStroke(new BasicStroke(2));
            int[] series = state == 0 ? old : now;
            for (int i = 1; i < count; i++) g.drawLine(55 + (i - 1) * 815 / (count - 1), 360 - (series[i - 1] - min) * 300 / (max - min),
                    55 + i * 815 / (count - 1), 360 - (series[i] - min) * 300 / (max - min));
        }
        g.setColor(new Color(40, 110, 200));
        for (int i = 0; i < count; i++) if (water[i] != TectonicTerrain.NO_WATER) g.fillRect(55 + i * 815 / (count - 1), 360 - (water[i] - min) * 300 / (max - min), 3, 3);
        g.setColor(Color.DARK_GRAY); g.drawString("Cross-section length 768 blocks; vertical scale is fitted independently.", 55, 395); g.dispose();
        ImageIO.write(plot, "png", out.resolve("profile.png").toFile());
        String report = String.format(java.util.Locale.ROOT,
                "{\"seed\":\"%d\",\"found\":true,\"x\":%.1f,\"z\":%.1f,\"rawGlacialCut\":%.3f,\"normalX\":%.5f,\"normalZ\":%.5f,\"newDeepWaterSamples\":%d,\"adjacentWaterStepsOver4\":%d,\"scoutBudget\":4096,\"refinementBudget\":625,\"maxMoraineRise\":%.3f,\"reliefBpp\":4,\"sectionBpp\":2}",
                seed, cx, cz, deepest, nx, nz, newDeepWater, waterSteps, maxMoraine);
        Files.writeString(out.resolve("metrics.json"), report); System.out.println(report);
    }
}
