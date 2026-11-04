import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
public class Preview {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]); int blocksPerPixel = Integer.parseInt(a[1]); int size = Integer.parseInt(a[2]);
        WorldShape shape = a.length > 6 ? new WorldShape(WorldShape.Projection.valueOf(a[6]), Integer.parseInt(a[7]), Double.parseDouble(a[8])) : WorldShape.UNBOUNDED;
        TectonicTerrain t = new TectonicTerrain(seed, 63, shape, a.length > 9 ? Double.parseDouble(a[9]) : 1.0, a.length > 10 ? Double.parseDouble(a[10]) : 1.0);
        int sizeZ = shape.bounded() ? (int) Math.round(size / shape.aspectRatio()) : size;
        BufferedImage img = new BufferedImage(size, sizeZ, BufferedImage.TYPE_INT_RGB);
        long start = System.nanoTime(); int min = 999, max = -999, land = 0;
        for (int px = 0; px < size; px++) for (int pz = 0; pz < sizeZ; pz++) {
            int x = (px - size / 2) * blocksPerPixel + Integer.parseInt(a[4]), z = (pz - sizeZ / 2) * blocksPerPixel + Integer.parseInt(a[5]);
            int h = t.heightAt(x, z); min = Math.min(min, h); max = Math.max(max, h);
            int rgb;
            if (h < 63) { double d = Math.clamp((63 - h) / 90.0, 0, 1); rgb = col(20 + 60 * (1 - d), 60 + 110 * (1 - d), 120 + 100 * (1 - d)); }
            else { land++; double e = Math.clamp((h - 63) / (160.0 * t.verticalScale()), 0, 1);
                rgb = e < 0.15 ? col(70 + 300 * e, 140, 60) : e < 0.5 ? col(120 + 100 * e, 120 - 30 * e, 70) : col(110 + 120 * e, 105 + 120 * e, 100 + 120 * e); }
            // hillshade: light from the north-west
            double slope = (h - t.heightAt(x - blocksPerPixel, z - blocksPerPixel)) / (double) blocksPerPixel / Math.sqrt(t.verticalScale());
            double shade = Math.clamp(1 + slope * 0.9, 0.45, 1.35);
            rgb = col(((rgb >> 16) & 255) * shade, ((rgb >> 8) & 255) * shade, (rgb & 255) * shade);
            // plate edges in black
            if (t.plateAt(x, z).edgeDistance() < blocksPerPixel) rgb = 0;
            img.setRGB(px, pz, rgb);
        }
        ImageIO.write(img, "png", new File(a[3]));
        System.out.printf("%.1f us/column, height %d..%d, land %.0f%%%n", (System.nanoTime() - start) / 1000.0 / size / sizeZ, min, max, 100.0 * land / size / sizeZ);
    }
    static int col(double r, double g, double b) { return ((int) Math.clamp(r, 0, 255) << 16) | ((int) Math.clamp(g, 0, 255) << 8) | (int) Math.clamp(b, 0, 255); }
}
