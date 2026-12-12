import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Exact top materials against what distant terrain's sampled levels see (a profile at lodColumnAt heights, as
 * TerrainLodSampler.fillSampled): LodSurface seed revision period width x z size cell outPrefix
 */
public class LodSurface {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        TectonicTerrain t = new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, Integer.parseInt(a[3]), 2), 4, 1, 1, Integer.parseInt(a[1]), Period.byName(a[2]));
        TerrainSections s = new TerrainSections(t, new ClimateModel(t, 63), 63);
        int x0 = Integer.parseInt(a[4]), z0 = Integer.parseInt(a[5]), n = Integer.parseInt(a[6]), cell = Integer.parseInt(a[7]);
        int cells = n / cell;
        BufferedImage exact = new BufferedImage(cells, cells, BufferedImage.TYPE_INT_RGB), lod = new BufferedImage(cells, cells, BufferedImage.TYPE_INT_RGB);
        Map<String, int[]> hist = new TreeMap<>();
        int agree = 0, wetE = 0, wetL = 0, wetBoth = 0;
        long dh = 0;
        for (int j = 0; j < cells; j++) for (int i = 0; i < cells; i++) {
            int bx = x0 - n / 2 + i * cell + cell / 2, bz = z0 - n / 2 + j * cell + cell / 2;
            ColumnProfile e = s.column(bx, bz);
            int[] c = t.lodColumnAt(bx, bz);
            ColumnProfile l = s.profile(bx, bz, c[0], c[1], cell);
            int me = top(e), ml = top(l);
            exact.setRGB(i, j, colour(me, e));
            lod.setRGB(i, j, colour(ml, l));
            hist.computeIfAbsent(name(me), k -> new int[2])[0]++;
            hist.computeIfAbsent(name(ml), k -> new int[2])[1]++;
            if (me == ml) agree++;
            boolean we = e.hasWater(), wl = c[1] != TectonicTerrain.NO_WATER && c[1] > c[0];
            if (we) wetE++;
            if (wl) wetL++;
            if (we && wl) wetBoth++;
            dh += Math.abs(e.height() - c[0]);
        }
        ImageIO.write(exact, "png", new File(a[8] + "_exact.png"));
        ImageIO.write(lod, "png", new File(a[8] + "_lod" + cell + ".png"));
        System.out.printf(Locale.ROOT, "wet exact %d, wet lod %d, both %d, mean |dh| %.2f%n", wetE, wetL, wetBoth, dh / (double) cells / cells);
        System.out.printf(Locale.ROOT, "cell %d: same top material %.0f%%%n  %-28s %7s %7s%n", cell, 100.0 * agree / cells / cells, "material", "exact", "lod");
        hist.forEach((k, v) -> System.out.printf(Locale.ROOT, "  %-28s %7d %7d%n", k, v[0], v[1]));
    }

    /** As TerrainLodSampler.apply: a solid cap block over the ground if any (loose rocks aside), else the ground. */
    static int top(ColumnProfile p) {
        for (int y = p.height() + 3; y > p.height(); y--) {
            int m = p.material(y);
            Material k = Material.kind(m);
            if (k.solid() && k != Material.LOOSE_ROCK && k != Material.BOULDER) return m;
        }
        return p.material(p.height());
    }

    static String name(int m) {
        return Material.kind(m) + "/" + Material.variant(m);
    }

    static int colour(int m, ColumnProfile p) {
        int base = switch (Material.kind(m)) {
            case SAND -> Material.variant(m) == 0 ? 0xe0d8b8 : 0xc87a40 + Material.variant(m) * 0x0a0400;
            case GRAVEL -> 0x9a8f86;
            case DEPOSIT -> 0x3f7f2a;
            case LIFE -> 0x6a9a3a;
            case ROCK -> 0x6f6d6a;
            default -> 0x808080;
        };
        if (p.hasWater()) base = (base >> 1 & 0x7f7f7f) + 0x203070;
        return base;
    }
}
