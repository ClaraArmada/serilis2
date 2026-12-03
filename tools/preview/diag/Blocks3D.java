import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * Exact blocks of a small box drawn in 3D, one voxel per block: to look at boulders, stacked tors, stromatolite heads
 * and ore bodies as they will be in the world.
 * <pre>
 * Blocks3D seed revision x z size yBottom yTop out.png [all|special] [yaw pitch]
 * </pre>
 * {@code all} draws every solid block (water as a translucent tint); {@code special} draws only deposits, melt,
 * mush and ore rocks, with the ground as a translucent skin, to see bodies inside the rock.
 */
public class Blocks3D {
    static final int W = 1600, H = 1200;

    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        int revision = Integer.parseInt(a[1]), cx = Integer.parseInt(a[2]), cz = Integer.parseInt(a[3]), size = Integer.parseInt(a[4]);
        int bottom = Integer.parseInt(a[5]), top = Integer.parseInt(a[6]);
        String out = a[7];
        boolean special = a.length > 8 && a[8].equals("special");
        double yaw = Math.toRadians(a.length > 9 ? Double.parseDouble(a[9]) : 35), pitch = Math.toRadians(a.length > 10 ? Double.parseDouble(a[10]) : 30);
        TectonicTerrain t = new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2), 4, 1, 1, revision);
        TerrainSections sections = new TerrainSections(t, new ClimateModel(t, 63), 63);
        int layers = top - bottom + 1;
        int[][][] grid = new int[size][size][layers]; // colour, 0 empty, -1 water
        int[][] surface = new int[size][size];
        IntStream.range(0, size * size).parallel().forEach(c -> {
            int i = c % size, k = c / size;
            ColumnProfile p = sections.column(t.shape().canonicalX(cx - size / 2 + i), cz - size / 2 + k);
            surface[i][k] = p.height();
            for (int j = 0; j < layers; j++) {
                int y = bottom + j, m = p.material(y);
                grid[i][k][j] = colour(p, y, m, special);
            }
        });
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch), half = size / 2.0, mid = (bottom + top) / 2.0;
        double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
        for (double X : new double[]{-half, half}) for (double Y : new double[]{bottom, top + 1}) for (double Z : new double[]{-half, half}) {
            double x1 = X * cy - Z * sy, z1 = X * sy + Z * cy, y1 = Y - mid;
            minX = Math.min(minX, x1); maxX = Math.max(maxX, x1);
            minY = Math.min(minY, -(y1 * cp + z1 * sp)); maxY = Math.max(maxY, -(y1 * cp + z1 * sp));
        }
        double scale = Math.min((W - 80) / (maxX - minX), (H - 80) / (maxY - minY));
        double offX = 40 - minX * scale + ((W - 80) - (maxX - minX) * scale) / 2, offY = 50 - minY * scale;
        Plumbing3D.Projector proj = (X, Y, Z) -> {
            double x1 = X * cy - Z * sy, z1 = X * sy + Z * cy, y1 = Y - mid;
            return new double[]{offX + x1 * scale, offY - (y1 * cp + z1 * sp) * scale, z1 * cp - y1 * sp};
        };
        double[] view = {sy * cp, -sp, cy * cp};
        double[] light = Plumbing3D.norm(new double[]{-0.4, 0.8, -0.45});
        float[] depth = new float[W * H], waterDepth = new float[W * H];
        Arrays.fill(depth, Float.POSITIVE_INFINITY);
        Arrays.fill(waterDepth, Float.POSITIVE_INFINITY);
        int[] colour = new int[W * H], water = new int[W * H];
        Arrays.fill(colour, 0xf4f2ee);
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int i = 0; i < size; i++) for (int k = 0; k < size; k++) for (int j = 0; j < layers; j++) {
            int m = grid[i][k][j];
            if (m == 0) continue;
            boolean isWater = m == -1;
            for (int[] d : dirs) {
                int ni = i + d[0], nj = j + d[1], nk = k + d[2];
                boolean inside = ni >= 0 && ni < size && nk >= 0 && nk < size && nj >= 0 && nj < layers;
                int n = inside ? grid[ni][nk][nj] : 0;
                if (isWater ? n != 0 : n > 0) continue;
                if (d[0] * view[0] + d[1] * view[1] + d[2] * view[2] >= 0) continue;
                double shade = 0.5 + 0.5 * Math.max(0, d[0] * light[0] + d[1] * light[1] + d[2] * light[2]);
                double[][] q = Plumbing3D.face(d, -half + i, bottom + j, -half + k, 1, 1);
                double[][] pr = new double[4][];
                for (int v = 0; v < 4; v++) pr[v] = proj.at(q[v][0], q[v][1], q[v][2]);
                int c = isWater ? 0x2f78b8 : Plumbing3D.shadeColour(m, shade);
                fill(pr[0], pr[1], pr[2], c, isWater ? waterDepth : depth, isWater ? water : colour);
                fill(pr[0], pr[2], pr[3], c, isWater ? waterDepth : depth, isWater ? water : colour);
            }
        }
        float[] skinDepth = new float[W * H];
        Arrays.fill(skinDepth, Float.POSITIVE_INFINITY);
        int[] skin = new int[W * H];
        if (special) {
            for (int i = 0; i + 1 < size; i++) for (int k = 0; k + 1 < size; k++) {
                double[] p0 = proj.at(-half + i + 0.5, surface[i][k] + 1, -half + k + 0.5), p1 = proj.at(-half + i + 1.5, surface[i + 1][k] + 1, -half + k + 0.5);
                double[] p2 = proj.at(-half + i + 1.5, surface[i + 1][k + 1] + 1, -half + k + 1.5), p3 = proj.at(-half + i + 0.5, surface[i][k + 1] + 1, -half + k + 1.5);
                fill(p0, p1, p2, 0x8a9a6a, skinDepth, skin);
                fill(p0, p2, p3, 0x8a9a6a, skinDepth, skin);
            }
        }
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int px = 0; px < W * H; px++) {
            int c = colour[px];
            if (waterDepth[px] < depth[px]) c = Plumbing3D.blend(c, water[px], 0.45);
            if (skinDepth[px] < depth[px]) c = Plumbing3D.blend(c, skin[px], depth[px] == Float.POSITIVE_INFINITY ? 0.35 : 0.3);
            img.setRGB(px % W, px / W, c);
        }
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x404040));
        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        g.drawString(String.format("seed %d rev %d, %d %d, %d blocks, y %d..%d%s", seed, revision, cx, cz, size, bottom, top, special ? ", bodies only" : ""), 16, 26);
        g.dispose();
        ImageIO.write(img, "png", new File(out));
        System.out.println("-> " + out);
    }

    static void fill(double[] a, double[] b, double[] c, int colour, float[] depth, int[] buffer) {
        int minX = (int) Math.max(0, Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), maxX = (int) Math.min(W - 1, Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int minY = (int) Math.max(0, Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), maxY = (int) Math.min(H - 1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        double area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1]);
        if (Math.abs(area) < 1e-9) return;
        for (int y = minY; y <= maxY; y++) for (int x = minX; x <= maxX; x++) {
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

    /** Display colour of a block (0 for empty, -1 for water). */
    static int colour(ColumnProfile p, int y, int m, boolean special) {
        Material kind = Material.kind(m);
        int v = Material.variant(m);
        boolean ore = kind == Material.ROCK && switch (RockType.byIndex(v)) {
            case KIMBERLITE, PEGMATITE, SKARN, MASSIVE_SULFIDE, PORPHYRY_COPPER, BANDED_IRON -> true;
            default -> false;
        };
        if (special && !(ore || kind == Material.LIFE || kind == Material.DEPOSIT || kind == Material.MOLTEN || kind == Material.MUSH)) return 0;
        return switch (kind) {
            case AIR -> 0;
            case WATER -> special ? 0 : -1;
            case SNOW, FIRN, ICE, PACKED_ICE -> 0xf0f4f6;
            case SOIL -> 0x6b5a3e;
            case SAND -> 0xd8c690;
            case GRAVEL -> 0x9a948c;
            case LOOSE_ROCK, BOULDER -> rock(v & 31);
            case DEPOSIT -> Deposit.values()[v].colour;
            case MOLTEN -> MagmaComposition.ofVariant(v).colour(MagmaComposition.heatOfVariant(v));
            case MUSH -> 0xb0602a;
            case LIFE -> net.github.claraworlddom.serilis.common.world.geology.Organism.values()[v >> 1].colour;
            default -> rock(v);
        };
    }

    static int rock(int index) {
        return switch (RockType.byIndex(index)) {
            case GRANITE -> 0xc8a898;
            case GNEISS -> 0xa8a098;
            case DIORITE -> 0xc9c5be;
            case GABBRO -> 0x4a4e50;
            case QUARTZITE -> 0xd9cec2;
            case LIMESTONE -> 0xb0ab9c;
            case DOLOMITE -> 0xc2ae9a;
            case MARBLE -> 0xe6e3de;
            case SANDSTONE -> 0xc9a574;
            case SHALE, SLATE -> 0x5e5d5a;
            case BASALT -> 0x45474a;
            case KIMBERLITE -> 0x3f7a70;
            case PEGMATITE -> 0xf0b8a8;
            case SKARN -> 0x8c4a3a;
            case MASSIVE_SULFIDE -> 0xb8a040;
            case PORPHYRY_COPPER -> 0x5a9a80;
            default -> 0x8a8680;
        };
    }
}
