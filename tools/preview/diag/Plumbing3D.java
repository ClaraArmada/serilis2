import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * A 3D block diagram of what lies under a volcano, in the manner of the published Yellowstone and Hawaii figures: only
 * the bodies (melt, crystal mush, aquifer water) drawn solid, inside the outline of the block of ground, with the
 * terrain surface laid over them as a translucent, hillshaded skin for scale.
 * <pre>
 * Plumbing3D seed revision x z size out.png [yaw pitch [yBottom yTop [exaggeration]]]
 * </pre>
 * {@code size} is the block's width in blocks (centred on x z), yaw and pitch in degrees (default 35, 24), the depth
 * range defaults to the world floor up to 450, vertical exaggeration to 2 (as in published block diagrams). Voxels are size/200 blocks across and 6 blocks tall.
 */
public class Plumbing3D {
    static final int W = 1800, H = 1250;
    static final int EMPTY = 0, MUSH = 1, MELT = 2, WATER = 3;
    static final int[] COLOURS = {0, 0xb0602a, 0xffa22c, 0x3f86d8};

    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        int revision = Integer.parseInt(a[1]), cx = Integer.parseInt(a[2]), cz = Integer.parseInt(a[3]), size = Integer.parseInt(a[4]);
        String out = a[5];
        double yaw = Math.toRadians(a.length > 6 ? Double.parseDouble(a[6]) : 35), pitch = Math.toRadians(a.length > 7 ? Double.parseDouble(a[7]) : 24);
        TectonicTerrain t = new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2), 4, 1, 1, revision);
        int bottom = a.length > 8 ? Integer.parseInt(a[8]) : (t.deepBasement() ? -2032 : -1024);
        int top = a.length > 9 ? Integer.parseInt(a[9]) : 450;
        double exaggeration = a.length > 10 ? Double.parseDouble(a[10]) : 2;
        TerrainSections sections = new TerrainSections(t, new ClimateModel(t, 63), 63);

        int n = 200, step = Math.max(1, size / n), vs = 6, layers = (top - bottom) / vs;
        byte[][][] grid = new byte[n][n][layers];
        int[][] surface = new int[n][n], water = new int[n][n];
        long start = System.nanoTime();
        IntStream.range(0, n * n).parallel().forEach(c -> {
            int i = c % n, k = c / n;
            int x = cx - size / 2 + i * step, z = cz - size / 2 + k * step;
            ColumnProfile p = sections.column(t.shape().canonicalX(x), z);
            surface[i][k] = p.height();
            water[i][k] = p.hasWater() ? p.waterLevel() : Integer.MIN_VALUE;
            for (int j = 0; j < layers; j++) {
                int y = bottom + j * vs + vs / 2, m = p.material(y);
                grid[i][k][j] = (byte) switch (Material.kind(m)) {
                    case MOLTEN -> MELT;
                    case MUSH -> MUSH;
                    case WATER -> y < p.height() - 1 ? WATER : EMPTY;
                    default -> EMPTY;
                };
            }
        });
        System.out.printf("sampled %d columns in %.1f s%n", n * n, (System.nanoTime() - start) / 1e9);

        // view: orthographic, yaw about the vertical, then pitched to look down
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double half = size / 2.0, midY = (bottom + top) / 2.0 * exaggeration;
        // fit the block's eight corners into the image
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (double X : new double[]{-half, half}) for (double Y : new double[]{bottom, top}) for (double Z : new double[]{-half, half}) {
            double x1 = X * cy - Z * sy, z1 = X * sy + Z * cy, y1 = Y * exaggeration - midY, sx = x1, syy = -(y1 * cp + z1 * sp);
            minX = Math.min(minX, sx); maxX = Math.max(maxX, sx); minY = Math.min(minY, syy); maxY = Math.max(maxY, syy);
        }
        double scale = Math.min((W - 160) / (maxX - minX), (H - 150) / (maxY - minY));
        double offX = 80 - minX * scale + ((W - 160) - (maxX - minX) * scale) / 2, offY = 110 - minY * scale;
        Projector proj = (X, Y, Z) -> {
            double x1 = X * cy - Z * sy, z1 = X * sy + Z * cy, y1 = Y * exaggeration - midY;
            return new double[]{offX + x1 * scale, offY - (y1 * cp + z1 * sp) * scale, z1 * cp - y1 * sp};
        };
        double[] view = {sy * cp, -sp, cy * cp}; // direction the camera looks, in (X, Y, Z)
        double[] light = norm(new double[]{-0.4, 0.8, -0.45});

        float[] depth = new float[W * H];
        Arrays.fill(depth, Float.POSITIVE_INFINITY);
        int[] colour = new int[W * H];
        Arrays.fill(colour, 0xf4f2ee);
        int faces = 0;
        // depth cues: the far walls and floor with a 200-block grid, and each body's footprint on the floor
        for (int y = (int) Math.ceil(bottom / 200.0) * 200; y <= top; y += 200) {
            for (double[][] edge : new double[][][]{{{-half, half}, {half, half}}, {{half, -half}, {half, half}}}) {
                double[] e0 = edge[0], e1 = edge[1];
                drawLine(proj.at(e0[0], y, e0[1]), proj.at(e1[0], y, e1[1]), 0xd6d2ca, depth, colour);
            }
        }
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) {
            boolean any = false;
            for (int j = 0; j < layers && !any; j++) any = grid[i][k][j] == MUSH || grid[i][k][j] == MELT;
            if (!any) continue;
            double x0 = -half + i * step, z0 = -half + k * step;
            double[] p0 = proj.at(x0, bottom, z0), p1 = proj.at(x0 + step, bottom, z0), p2 = proj.at(x0 + step, bottom, z0 + step), p3 = proj.at(x0, bottom, z0 + step);
            fill(p0, p1, p2, 0xdcd4c8, depth, colour, 1, null);
            fill(p0, p2, p3, 0xdcd4c8, depth, colour, 1, null);
        }
        // the floor and walls must not hide bodies: they are only a backdrop
        for (int i = 0; i < depth.length; i++) depth[i] = Float.POSITIVE_INFINITY;
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) for (int j = 0; j < layers; j++) {
            int m = grid[i][k][j];
            if (m == EMPTY) continue;
            for (int[] d : dirs) {
                int ni = i + d[0], nj = j + d[1], nk = k + d[2];
                if (ni >= 0 && ni < n && nk >= 0 && nk < n && nj >= 0 && nj < layers && grid[ni][nk][nj] != EMPTY) continue;
                double dot = d[0] * view[0] + d[1] * view[1] + d[2] * view[2];
                if (dot >= 0) continue; // facing away
                double shade = 0.45 + 0.55 * Math.max(0, d[0] * light[0] + d[1] * light[1] + d[2] * light[2]);
                int c = shadeColour(COLOURS[m], shade);
                double x0 = -half + i * step, y0 = bottom + j * vs, z0 = -half + k * step;
                double[][] q = face(d, x0, y0, z0, step, vs);
                double[][] p = new double[4][];
                for (int v = 0; v < 4; v++) p[v] = proj.at(q[v][0], q[v][1], q[v][2]);
                fill(p[0], p[1], p[2], c, depth, colour, 1, null);
                fill(p[0], p[2], p[3], c, depth, colour, 1, null);
                faces++;
            }
        }
        // the terrain: a translucent, hillshaded skin over the bodies (sea drawn as water)
        float[] skinDepth = new float[W * H];
        Arrays.fill(skinDepth, Float.POSITIVE_INFINITY);
        int[] skin = new int[W * H];
        for (int i = 0; i + 1 < n; i++) for (int k = 0; k + 1 < n; k++) {
            double[][] p = new double[4][];
            int[][] corners = {{i, k}, {i + 1, k}, {i + 1, k + 1}, {i, k + 1}};
            double hMax = Integer.MIN_VALUE;
            boolean sea = true;
            for (int v = 0; v < 4; v++) {
                int ci = corners[v][0], ck = corners[v][1];
                double h = Math.max(surface[ci][ck], water[ci][ck]);
                sea &= water[ci][ck] > surface[ci][ck];
                hMax = Math.max(hMax, h);
                p[v] = proj.at(-half + ci * step, h, -half + ck * step);
            }
            double gx = (surface[i + 1][k] - surface[i][k]) / (double) step, gz = (surface[i][k + 1] - surface[i][k]) / (double) step;
            double[] normal = norm(new double[]{-gx * exaggeration, 1, -gz * exaggeration});
            double shade = 0.55 + 0.45 * Math.max(0, normal[0] * light[0] + normal[1] * light[1] + normal[2] * light[2]);
            int base = sea ? 0x3a78c0 : hMax > 600 ? 0xd8d4cc : hMax > 250 ? 0x9a8a6a : 0x7c9a5a;
            int c = shadeColour(base, sea ? 1 : shade);
            fill(p[0], p[1], p[2], c, skinDepth, skin, 1, null);
            fill(p[0], p[2], p[3], c, skinDepth, skin, 1, null);
        }
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int px = 0; px < W * H; px++) {
            int c = colour[px];
            if (skinDepth[px] < depth[px]) c = blend(c, skin[px], depth[px] == Float.POSITIVE_INFINITY ? 0.45 : 0.22);
            img.setRGB(px % W, px / W, c);
        }
        // the block's outline and a depth scale
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x505050));
        double[] xs = {-half, half}, zs = {-half, half}, ys = {bottom, top};
        for (double x : xs) for (double z : zs) line(g, proj.at(x, bottom, z), proj.at(x, top, z));
        for (double y : ys) {
            line(g, proj.at(-half, y, -half), proj.at(half, y, -half));
            line(g, proj.at(half, y, -half), proj.at(half, y, half));
            line(g, proj.at(half, y, half), proj.at(-half, y, half));
            line(g, proj.at(-half, y, half), proj.at(-half, y, -half));
        }
        g.setFont(new Font("SansSerif", Font.PLAIN, 15));
        for (int y = (int) Math.ceil(bottom / 200.0) * 200; y <= top; y += 200) {
            double[] p = proj.at(-half, y, -half);
            g.drawLine((int) p[0] - 6, (int) p[1], (int) p[0], (int) p[1]);
            g.drawString("y " + y, (int) p[0] - 62, (int) p[1] + 5);
        }
        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        g.drawString(String.format("seed %d, %d %d, %d blocks across, depth %d..%d%s", seed, cx, cz, size, bottom, top,
                exaggeration != 1 ? ", vertical x" + exaggeration : ""), 16, 26);
        g.setFont(new Font("SansSerif", Font.PLAIN, 15));
        String[] names = {"", "crystal mush", "melt", "aquifer water"};
        for (int m = 1; m <= 3; m++) {
            g.setColor(new Color(COLOURS[m]));
            g.fillRect(16, 30 + m * 22, 16, 16);
            g.setColor(new Color(0x303030));
            g.drawString(names[m], 40, 44 + m * 22);
        }
        g.dispose();
        ImageIO.write(img, "png", new File(out));
        System.out.println(faces + " faces -> " + out);
    }

    interface Projector {
        double[] at(double x, double y, double z);
    }

    /** The four corners of one voxel face, for the face pointing along d. */
    static double[][] face(int[] d, double x, double y, double z, double s, double h) {
        double x1 = x + s, y1 = y + h, z1 = z + s;
        if (d[0] == 1) return new double[][]{{x1, y, z}, {x1, y1, z}, {x1, y1, z1}, {x1, y, z1}};
        if (d[0] == -1) return new double[][]{{x, y, z}, {x, y, z1}, {x, y1, z1}, {x, y1, z}};
        if (d[1] == 1) return new double[][]{{x, y1, z}, {x, y1, z1}, {x1, y1, z1}, {x1, y1, z}};
        if (d[1] == -1) return new double[][]{{x, y, z}, {x1, y, z}, {x1, y, z1}, {x, y, z1}};
        if (d[2] == 1) return new double[][]{{x, y, z1}, {x1, y, z1}, {x1, y1, z1}, {x, y1, z1}};
        return new double[][]{{x, y, z}, {x, y1, z}, {x1, y1, z}, {x1, y, z}};
    }

    /** Fills a projected triangle into a depth and colour buffer (nearest wins). */
    static void fill(double[] a, double[] b, double[] c, int colour, float[] depth, int[] buffer, double unused, Object unused2) {
        int minX = (int) Math.max(0, Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), maxX = (int) Math.min(W - 1, Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int minY = (int) Math.max(0, Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), maxY = (int) Math.min(H - 1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        double area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1]);
        if (Math.abs(area) < 1e-9) return;
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                double px = x + 0.5, py = y + 0.5;
                double w0 = ((b[0] - px) * (c[1] - py) - (c[0] - px) * (b[1] - py)) / area;
                double w1 = ((c[0] - px) * (a[1] - py) - (a[0] - px) * (c[1] - py)) / area;
                double w2 = 1 - w0 - w1;
                if (w0 < -1e-6 || w1 < -1e-6 || w2 < -1e-6) continue;
                float z = (float) (w0 * a[2] + w1 * b[2] + w2 * c[2]);
                int i = y * W + x;
                if (z < depth[i]) {
                    depth[i] = z;
                    buffer[i] = colour;
                }
            }
        }
    }

    static void drawLine(double[] a, double[] b, int c, float[] depth, int[] buffer) {
        int steps = (int) Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])) + 1;
        for (int s = 0; s <= steps; s++) {
            double t = s / (double) steps;
            int x = (int) Math.round(a[0] + (b[0] - a[0]) * t), y = (int) Math.round(a[1] + (b[1] - a[1]) * t);
            if (x >= 0 && x < W && y >= 0 && y < H) buffer[y * W + x] = c;
        }
    }

    static void line(Graphics2D g, double[] a, double[] b) {
        g.drawLine((int) Math.round(a[0]), (int) Math.round(a[1]), (int) Math.round(b[0]), (int) Math.round(b[1]));
    }

    static double[] norm(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }

    static int shadeColour(int c, double f) {
        return (int) Math.min(255, (c >> 16 & 255) * f) << 16 | (int) Math.min(255, (c >> 8 & 255) * f) << 8 | (int) Math.min(255, (c & 255) * f);
    }

    static int blend(int a, int b, double t) {
        int r = (int) ((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t), g = (int) ((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t),
                bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
}
