import net.github.claraworlddom.serilis.common.world.geology.*;
import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;

/** args: generatedAssets handMadeResources outDir seed "x,z,len,yMin,yMax;..." "cx,cz,n;..." */
public class GeoImages {
    public static void main(String[] a) throws Exception {
        GeoColours.load(new File(a[0]), new File(a[1]));
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[3]), 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        String[] sections = a[4].isEmpty() ? new String[0] : a[4].split(";");
        for (int k = 0; k < sections.length; k++) {
            String[] v = sections[k].split(",");
            int x0 = Integer.parseInt(v[0]), z0 = Integer.parseInt(v[1]), len = Integer.parseInt(v[2]), yMin = Integer.parseInt(v[3]), yMax = Integer.parseInt(v[4]);
            int h = yMax - yMin;
            BufferedImage img = new BufferedImage(len, h, BufferedImage.TYPE_INT_RGB);
            IntStream.range(0, len).parallel().forEach(i -> {
                ColumnProfile col = ts.column(x0 + i, z0);
                for (int y = yMin; y < yMax; y++) img.setRGB(i, yMax - 1 - y, GeoColours.colour(col.material(y)));
            });
            ImageIO.write(img, "png", new File(a[2], "section" + k + ".png"));
            System.out.println("section" + k + " centre: " + t.describe(x0 + len / 2, z0));
        }
        String[] maps = a.length > 5 && !a[5].isEmpty() ? a[5].split(";") : new String[0];
        for (int k = 0; k < maps.length; k++) {
            String[] v = maps[k].split(",");
            int cx = Integer.parseInt(v[0]), cz = Integer.parseInt(v[1]), n = Integer.parseInt(v[2]);
            BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
            int[] top = new int[n * n];
            int[] col = new int[n * n];
            IntStream.range(0, n / 16).parallel().forEach(fz -> {
                for (int fx = 0; fx < n / 16; fx++) {
                    TerrainSections.Footprint f = ts.footprint(Math.floorDiv(cx - n / 2, 16) + fx, Math.floorDiv(cz - n / 2, 16) + fz);
                    for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                        ColumnProfile c = f.column(x, z);
                        int i = (fz * 16 + z) * n + fx * 16 + x;
                        top[i] = c.topSolidY();
                        col[i] = c.material(c.topNonAirY());
                    }
                }
            });
            for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
                int i = z * n + x;
                double sh = x > 0 && z > 0 ? Math.clamp(1 + (top[i] - top[i - n - 1]) * 0.06, 0.6, 1.3) : 1;
                img.setRGB(x, z, Material.kind(col[i]) == Material.WATER ? GeoColours.colour(col[i]) : GeoColours.shade(GeoColours.colour(col[i]), sh));
            }
            ImageIO.write(img, "png", new File(a[2], "map" + k + ".png"));
        }
    }
}

class GeoColours {
    static int[] rock = new int[RockType.values().length], soil = new int[SoilType.values().length], sand = new int[SandType.values().length];

    static int avg(File f) {
        try {
            BufferedImage im = ImageIO.read(f);
            long r = 0, g = 0, b = 0;
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                int p = im.getRGB(x, y);
                r += p >> 16 & 255;
                g += p >> 8 & 255;
                b += p & 255;
            }
            return (int) (r / 256) << 16 | (int) (g / 256) << 8 | (int) (b / 256);
        } catch (Exception e) {
            return 0xFF00FF;
        }
    }

    static void load(File gen, File hand) {
        gen = new File(gen, "assets/serilis/textures/block");
        hand = new File(hand, "assets/serilis/textures/block");
        for (RockType r : RockType.values()) rock[r.ordinal()] = r == RockType.LIMESTONE ? avg(new File(hand, "limestone.png")) : avg(new File(gen, r.id() + "/" + r.id() + ".png"));
        for (SoilType s : SoilType.values()) {
            File f = new File(hand, "soil/" + s.id() + ".png");
            soil[s.ordinal()] = avg(f.exists() ? f : new File(gen, "soil/" + s.id() + ".png"));
        }
        soil[SoilType.CLAY.ordinal()] = 0xA0A6B0;
        for (SandType s : SandType.values()) sand[s.ordinal()] = s == SandType.YELLOW ? 0xDBD3A0 : avg(new File(gen, "soil/" + s.id() + ".png"));
    }

    static int colour(int m) {
        int v = Material.variant(m);
        return switch (Material.kind(m)) {
            case AIR -> 0x9CC4E4;
            case WATER -> 0x2F5FA8;
            case SNOW -> 0xF4F8FC;
            case ICE -> 0xA6C8F0;
            case PACKED_ICE -> 0x8AB0E8;
            case FIRN -> 0xDDE8F0;
            case ROCK -> rock[v];
            case GRAVEL -> shade(rock[v], 0.85);
            case LOOSE_ROCK -> rock[v & 31];
            case BOULDER -> rock[v & 31];
            case SOIL -> soil[v];
            case SAND -> sand[v];
            default -> 0xFF00FF;
        };
    }

    static int shade(int c, double f) {
        int r = (int) Math.min(255, (c >> 16 & 255) * f), g = (int) Math.min(255, (c >> 8 & 255) * f), b = (int) Math.min(255, (c & 255) * f);
        return r << 16 | g << 8 | b;
    }
}
