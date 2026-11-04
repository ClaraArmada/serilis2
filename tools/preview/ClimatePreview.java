import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
public class ClimatePreview {
    public static void main(String[] a) throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(777, 63, shape, 4.0);
        ClimateModel c = new ClimateModel(t, 63);
        int w = 512, h = 256; double bpp = 64;
        BufferedImage temp = new BufferedImage(w, h, 1), hum = new BufferedImage(w, h, 1), wind = new BufferedImage(w, h, 1);
        long start = System.nanoTime();
        for (int px = 0; px < w; px++) for (int pz = 0; pz < h; pz++) {
            double x = (px + 0.5 - w / 2.0) * bpp, z = (pz + 0.5 - h / 2.0) * bpp;
            double ht = t.sampleHeight(x, z);
            double surface = Math.max(ht, 62);
            double T = c.temperature(x, z, surface), H = c.humidity(x, z);
            boolean land = ht >= 62;
            double tn = Math.clamp((T + 25) / 55, 0, 1);
            temp.setRGB(px, pz, rgb(255 * tn, 255 * (1 - Math.abs(tn - 0.5) * 2) * 0.9 + 20, 255 * (1 - tn), land ? 1 : 0.7));
            hum.setRGB(px, pz, land ? rgb(200 - 170 * H, 150 + 60 * H, 60 + 120 * H, 1) : rgb(30, 60, 120, 1));
            ClimateModel.Wind wd = c.wind(x, z);
            double s = Math.clamp(wd.speed() / 16, 0, 1);
            wind.setRGB(px, pz, land ? rgb(90 + 120 * s, 110 + 100 * s, 90, 1) : rgb(40, 60 + 80 * s, 110 + 100 * s, 1));
        }
        // arrows every 16 px
        for (int px = 8; px < w; px += 16) for (int pz = 8; pz < h; pz += 16) {
            double x = (px - w / 2.0) * bpp, z = (pz - h / 2.0) * bpp;
            ClimateModel.Wind wd = c.wind(x, z);
            double sp = wd.speed(); if (sp < 0.3) continue;
            double len = Math.min(7, 2 + sp / 3), dx = wd.x() / sp, dz = wd.z() / sp;
            for (double k = -len; k <= len; k += 0.5) set(wind, px + dx * k, pz + dz * k, 0xFFFFFF);
            for (double k = 0; k < 3; k += 0.5) { set(wind, px + dx * len - (dx + dz) * k * 0.7, pz + dz * len - (dz - dx) * k * 0.7, 0xFFFFFF); set(wind, px + dx * len - (dx - dz) * k * 0.7, pz + dz * len - (dz + dx) * k * 0.7, 0xFFFFFF); }
        }
        System.out.printf("%.1f us/pixel%n", (System.nanoTime() - start) / 1000.0 / w / h);
        ImageIO.write(temp, "png", new File(a[0] + "/clim_temp.png")); ImageIO.write(hum, "png", new File(a[0] + "/clim_hum.png")); ImageIO.write(wind, "png", new File(a[0] + "/clim_wind.png"));
    }
    static void set(BufferedImage i, double x, double y, int c) { int ix = (int) Math.round(x), iy = (int) Math.round(y); if (ix >= 0 && iy >= 0 && ix < i.getWidth() && iy < i.getHeight()) i.setRGB(ix, iy, c); }
    static int rgb(double r, double g, double b, double k) { return ((int) Math.clamp(r * k, 0, 255) << 16) | ((int) Math.clamp(g * k, 0, 255) << 8) | (int) Math.clamp(b * k, 0, 255); }
}
