import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Locale;
import java.util.stream.IntStream;

/**
 * Earth-sized (or any width) checks with the world's period: the Scenes tool assumes the reference 32768 planet.
 * <pre>
 * explain seed revision period width x z
 * relief  seed revision period width x z bpp size out.png      distant-terrain heights, neutral hillshade, sea blue
 * exact   seed revision period width x z bpp size out.png      the same from exact columns (block-scale detail, dunes)
 * surface seed revision period width x z bpp size out.png      exact top material per sampled column (map colours)
 * line    seed revision period width x z dx dz steps          stage values along a line
 * stage   seed revision period width x z bpp size stage range out.png   one explain stage as grey
 * perf    seed revA period width x z revB                     TerrainPerformanceTest's measures, two revisions
 * style   seed revision period width x z bpp size out.png      revision 13+ land styles: coast style colours (strand
 *         yellow, archipelago cyan, cliffed red, barrier orange, deltaic green) over neutral relief; land tinted
 *         blue-grey where smooth, brown where rough; rock forms white; wind activity as stipple
 * </pre>
 * period: cenozoic, early_ediacaran or tonian (the "barren" setting).
 */
public class EarthGeo {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[1]);
        int revision = Integer.parseInt(a[2]);
        Period period = Period.byName(a[3]);
        int width = Integer.parseInt(a[4]);
        TectonicTerrain t = new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, width, 2), 4, 1, 1, revision, period);
        int x = Integer.parseInt(a[5]), z = Integer.parseInt(a[6]);
        switch (a[0]) {
            case "explain" -> {
                for (TectonicTerrain.Stage st : t.explain(x, z))
                    System.out.printf(Locale.ROOT, "%-22s %s%9.2f  %s%n", st.name(), st.absolute() ? "y " : "Δ ", st.value(), st.note());
            }
            case "line" -> {
                // stage values along a line: ... x z dx dz steps
                int dx = Integer.parseInt(a[7]), dz = Integer.parseInt(a[8]);
                for (int k = 0; k < Integer.parseInt(a[9]); k++) {
                    int px = x + k * dx, pz = z + k * dz;
                    StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "%8d %8d", px, pz));
                    for (TectonicTerrain.Stage st : t.explain(px, pz))
                        if (!st.name().startsWith("volcanic") && !st.name().startsWith("glaciation") && !st.name().startsWith("plate"))
                            line.append(String.format(Locale.ROOT, " %s %.2f", st.name().split(" ")[0], st.value()));
                    System.out.println(line);
                }
            }
            case "stage" -> {
                // one explain stage as grey (mid grey 0, +-range blocks to white/black): ... x z bpp size stageName range out.png
                int bpp = Integer.parseInt(a[7]), n = Integer.parseInt(a[8]);
                String name = a[9];
                double range = Double.parseDouble(a[10]);
                BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
                IntStream.range(0, n).parallel().forEach(r -> {
                    for (int c = 0; c < n; c++) {
                        double v = 0;
                        for (TectonicTerrain.Stage st : t.explain(t.shape().canonicalX(x + (c - n / 2) * bpp), z + (r - n / 2) * bpp))
                            if (st.name().startsWith(name)) v = st.value();
                        int g = (int) Math.clamp(128 + 127 * v / range, 0, 255);
                        img.setRGB(c, r, g * 0x10101);
                    }
                });
                ImageIO.write(img, "png", new File(a[11]));
            }
            case "relief", "exact" -> {
                boolean exact = a[0].equals("exact");
                int bpp = Integer.parseInt(a[7]), n = Integer.parseInt(a[8]);
                int[] h = new int[n * n], w = new int[n * n];
                long start = System.nanoTime();
                IntStream.range(0, n).parallel().forEach(row -> {
                    for (int col = 0; col < n; col++) {
                        int[] c = exact ? t.columnAt(t.shape().canonicalX(x + (col - n / 2) * bpp), z + (row - n / 2) * bpp)
                                : t.lodColumnAt(t.shape().canonicalX(x + (col - n / 2) * bpp), z + (row - n / 2) * bpp);
                        h[row * n + col] = c[0];
                        w[row * n + col] = c[1];
                    }
                });
                BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
                int land = 0, dryBelow = 0, min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
                for (int i = 0; i < n * n; i++) {
                    int c = i % n, r = i / n;
                    min = Math.min(min, h[i]);
                    max = Math.max(max, h[i]);
                    int hw = c > 0 ? h[i - 1] : h[i], hn = r > 0 ? h[i - n] : h[i];
                    double shade = Math.clamp(0.85 + 1.6 * ((h[i] - hw) + (h[i] - hn)) / (double) bpp, 0.2, 1.6);
                    boolean wet = w[i] != TectonicTerrain.NO_WATER && w[i] > h[i];
                    if (wet) {
                        double d = Math.clamp((62 - h[i]) / 60.0, 0, 1);
                        img.setRGB(c, r, rgb((70 - 40 * d) * shade, (120 - 50 * d) * shade, (190 - 60 * d) * shade));
                        continue;
                    }
                    land++;
                    if (h[i] < 62) dryBelow++;
                    double e = Math.clamp((h[i] - 63) / 300.0, 0, 1);
                    boolean contour = Math.floorDiv(h[i], 10) != Math.floorDiv(hw, 10) || Math.floorDiv(h[i], 10) != Math.floorDiv(hn, 10);
                    double tone = (contour ? 0.85 : 1) * shade;
                    img.setRGB(c, r, rgb((150 + 60 * e) * tone, (150 + 40 * e) * tone, (120 + 50 * e) * tone));
                }
                ImageIO.write(img, "png", new File(a[9]));
                System.out.printf(Locale.ROOT, "%.1f us/column, height %d..%d, land %.0f%%, dry below sea level %.1f%% of land%n",
                        (System.nanoTime() - start) / 1000.0 / n / n, min, max, 100.0 * land / n / n, land == 0 ? 0 : 100.0 * dryBelow / land);
            }
            case "surface" -> {
                int bpp = Integer.parseInt(a[7]), n = Integer.parseInt(a[8]);
                TerrainSections sections = new TerrainSections(t, new ClimateModel(t, 63), 63);
                int[] tops = new int[n * n], mats = new int[n * n];
                long start = System.nanoTime();
                IntStream.range(0, n).parallel().forEach(r -> {
                    for (int c = 0; c < n; c++) {
                        ColumnProfile p = sections.column(t.shape().canonicalX(x + (c - n / 2) * bpp), z + (r - n / 2) * bpp);
                        int top = p.topNonAirY();
                        tops[r * n + c] = top;
                        int floor = top;
                        while (floor > top - 80 && Material.kind(p.material(floor)) == Material.WATER) floor--;
                        mats[r * n + c] = floor < top ? p.material(floor) | 1 << 30 : p.material(top);
                    }
                });
                BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
                int rock = 0, dry = 0;
                for (int i = 0; i < n * n; i++) {
                    int c = i % n, r = i / n, m = mats[i] & ~(1 << 30);
                    boolean submerged = (mats[i] & 1 << 30) != 0;
                    int hw = c > 0 ? tops[i - 1] : tops[i], hn = r > 0 ? tops[i - n] : tops[i];
                    double shade = Math.clamp(0.9 + 0.5 * ((tops[i] - hw) + (tops[i] - hn)) / (double) bpp, 0.55, 1.3);
                    int base = switch (Material.kind(m)) {
                        case WATER -> 0x3a78c0;
                        case SNOW, FIRN, ICE, PACKED_ICE -> 0xe8eef2;
                        case SOIL -> 0x7c8a5c;
                        case SAND -> 0xb8693a;
                        case GRAVEL, LOOSE_ROCK, BOULDER -> 0x9a8f86;
                        default -> 0x6f6d6a;
                    };
                    if (!submerged) {
                        dry++;
                        if (Material.kind(m) == Material.ROCK) rock++;
                    }
                    int colour = rgb((base >> 16 & 255) * shade, (base >> 8 & 255) * shade, (base & 255) * shade);
                    if (submerged) colour = rgb((colour >> 16 & 255) * 0.35 + 0x20, (colour >> 8 & 255) * 0.4 + 0x30, (colour & 255) * 0.4 + 0x90);
                    img.setRGB(c, r, colour);
                }
                ImageIO.write(img, "png", new File(a[9]));
                System.out.printf(Locale.ROOT, "%.1f us/column, dry %.0f%%, bare rock %.0f%% of dry%n",
                        (System.nanoTime() - start) / 1000.0 / n / n, 100.0 * dry / n / n, dry == 0 ? 0 : 100.0 * rock / dry);
            }
            case "style" -> {
                int bpp = Integer.parseInt(a[7]), n = Integer.parseInt(a[8]);
                int[] h = new int[n * n], w = new int[n * n], colour = new int[n * n];
                int[][] palette = {{235, 205, 80}, {60, 205, 225}, {215, 55, 45}, {245, 135, 35}, {95, 170, 60}};
                long[] dominant = new long[5];
                IntStream.range(0, n).parallel().forEach(row -> {
                    for (int col = 0; col < n; col++) {
                        double px = t.shape().canonicalX(x + (col - n / 2) * bpp), pz = z + (row - n / 2) * bpp;
                        int[] c = t.lodColumnAt(px, pz);
                        h[row * n + col] = c[0];
                        w[row * n + col] = c[1];
                        double[] s = t.landStyleProbe(px, pz);
                        double r = 0, g = 0, b = 0;
                        int best = 0;
                        for (int k = 0; k < 5; k++) {
                            r += s[k] * palette[k][0];
                            g += s[k] * palette[k][1];
                            b += s[k] * palette[k][2];
                            if (s[k] > s[best]) best = k;
                        }
                        boolean wet = c[1] != TectonicTerrain.NO_WATER && c[1] > c[0];
                        if (Math.abs(c[0] - 63) < 40) synchronized (dominant) { dominant[best]++; }
                        if (!wet) {
                            // land: texture tint, rock forms white, coast colour fading inland
                            double coast = Math.clamp(1 - (c[0] - 63) / 30.0, 0, 1);
                            double smooth = s[5], rough = s[6];
                            double lr = 150 - 30 * smooth + 40 * rough, lg = 150 - 5 * smooth + 5 * rough, lb = 130 + 40 * smooth - 40 * rough;
                            r = coast * r + (1 - coast) * lr;
                            g = coast * g + (1 - coast) * lg;
                            b = coast * b + (1 - coast) * lb;
                            if (s[7] > 3) { r = 250; g = 250; b = 250; }
                            if (s[8] > 0.3 && ((row + col) & 3) == 0) { r *= 0.6; g *= 0.55; b *= 0.4; }
                        } else {
                            r = 0.45 * r + 20; g = 0.45 * g + 40; b = 0.45 * b + 90;
                        }
                        colour[row * n + col] = rgb(r, g, b);
                    }
                });
                BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
                for (int i = 0; i < n * n; i++) {
                    int c = i % n, r = i / n;
                    int hw = c > 0 ? h[i - 1] : h[i], hn = r > 0 ? h[i - n] : h[i];
                    double shade = Math.clamp(0.85 + 1.6 * ((h[i] - hw) + (h[i] - hn)) / (double) bpp, 0.3, 1.5);
                    int v = colour[i];
                    img.setRGB(c, r, rgb((v >> 16 & 255) * shade, (v >> 8 & 255) * shade, (v & 255) * shade));
                }
                ImageIO.write(img, "png", new File(a[9]));
                long total = java.util.Arrays.stream(dominant).sum();
                System.out.printf(Locale.ROOT, "dominant coast style within 40 blocks of sea level: strand %.0f%%, archipelago %.0f%%, cliffed %.0f%%, barrier %.0f%%, deltaic %.0f%%%n",
                        100.0 * dominant[0] / Math.max(1, total), 100.0 * dominant[1] / Math.max(1, total), 100.0 * dominant[2] / Math.max(1, total),
                        100.0 * dominant[3] / Math.max(1, total), 100.0 * dominant[4] / Math.max(1, total));
            }
            case "perf" -> {
                // as TerrainPerformanceTest, for two revisions in one process (A B A B, second passes kept):
                // perf seed revA period width x z revB   (x z: one footprint patch; the other is 3000 blocks east)
                int revB = Integer.parseInt(a[7]);
                for (int pass = 0; pass < 2; pass++)
                    for (int rev : new int[]{revision, revB}) perf(seed, rev, period, width, x, z, pass);
            }
            default -> throw new IllegalArgumentException("mode: explain, line, stage, relief, surface, style, perf");
        }
    }

    static void perf(long seed, int revision, Period period, int width, int x, int z, int pass) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, width, 2);
        TectonicTerrain terrain = new TectonicTerrain(seed, 63, shape, 4, 1, 1, revision, period);
        long start = System.nanoTime();
        terrain.hydrology();
        double startup = (System.nanoTime() - start) / 1e9;
        TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, 63), 63);
        int[][] patches = {{x, z}, {x + 3000, z}};
        double[] footprints = new double[32];
        int k = 0, checksum = 0;
        for (int[] patch : patches)
            for (int i = 0; i < 16; i++) {
                long t0 = System.nanoTime();
                var footprint = sections.footprint(Math.floorDiv(patch[0], 16) + i % 4, Math.floorDiv(patch[1], 16) + i / 4);
                footprints[k++] = (System.nanoTime() - t0) / 1e6;
                checksum += footprint.column(i, 15 - i).height();
            }
        java.util.Arrays.sort(footprints);
        int half = width / 2, quarter = width / 4, n = 1500;
        start = System.nanoTime();
        for (int i = 0; i < n; i++) checksum += terrain.lodColumnAt(-half + (i * 7919L % width), -quarter + (i * 104729L % half))[0];
        double lod = (System.nanoTime() - start) / 1e3 / n;
        n = 400;
        start = System.nanoTime();
        for (int i = 0; i < n; i++) {
            double px = -half + (i * 6151L % width), pz = -quarter + (i * 3571L % half);
            int[] c = terrain.lodColumnAt(px, pz);
            checksum += sections.profile(px, pz, c[0], c[1], 64).surfaceMaterial();
        }
        double sparse = (System.nanoTime() - start) / 1e3 / n;
        n = 300;
        start = System.nanoTime();
        for (int i = 0; i < n; i++) checksum += terrain.columnAt(-half + (int) (i * 104723L % width), -quarter + (int) (i * 7907L % half))[0];
        double isolated = (System.nanoTime() - start) / 1e3 / n;
        System.out.printf(Locale.ROOT, "pass %d rev %d: startup %.2f s, footprint median %.2f ms max %.2f ms, lodColumn %.1f us, sparseProfile %.1f us, isolated columnAt %.1f us (%d)%n",
                pass, revision, startup, footprints[16], footprints[31], lod, sparse, isolated, checksum & 1);
    }

    static int rgb(double r, double g, double b) {
        return (int) Math.clamp(r, 0, 255) << 16 | (int) Math.clamp(g, 0, 255) << 8 | (int) Math.clamp(b, 0, 255);
    }
}
