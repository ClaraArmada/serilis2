package net.github.claraworlddom.serilis.client.water;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * Offline look at the procedural water (not a test): renders the still-water tile at several wind speeds and
 * directions, 2x2 tiles each (to show it tiles), plain grey and tinted with vanilla's default water colour over a dark
 * sand bed, plus a time strip and a flowing-water tile. Also times the per-tick cost.
 * <p>
 * Run: javac/java with build/classes/java/main and build/classes/java/test on the class path, argument = output dir.
 */
public final class WaterWavesRender {
    private static final int WATER_TINT = 0x3F76E4;
    private static final int BED = 0x5A5040;

    public static void main(String[] args) throws IOException {
        File dir = new File(args.length > 0 ? args[0] : "build/reports/waterfx-2026-12-03");
        dir.mkdirs();
        int size = 128;
        double tile = 4;
        double[] speeds = {0, 4, 8, 12, 18, 25};
        int scale = 2;
        int cell = size * 2 * scale;
        int pad = 18;
        BufferedImage sheet = new BufferedImage(3 * (cell + pad) + pad, speeds.length * (cell + pad) + pad, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(30, 30, 30));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        WaterWaves waves = new WaterWaves(size, tile, 7, 12345L);
        int[] px = new int[size * size];
        for (int r = 0; r < speeds.length; r++) {
            double u = speeds[r];
            // wind from the west-south-west, blowing towards +x and a little +z
            double wd = Math.toRadians(20);
            waves.setWind(u * Math.cos(wd), u * Math.sin(wd));
            int y0 = pad + r * (cell + pad);
            waves.render(10.0, px);
            draw(sheet, px, size, pad, y0, scale, false);
            draw(sheet, px, size, pad + cell + pad, y0, scale, true);
            waves.render(10.5, px);
            draw(sheet, px, size, pad + 2 * (cell + pad), y0, scale, true);
            g.setColor(Color.WHITE);
            g.drawString(String.format("wind %.0f m/s toward 20deg  foam %.1f%%  (grey | tinted t=10s | t=10.5s)", u, waves.foamCover() * 100), pad, y0 - 4);
        }
        ImageIO.write(sheet, "png", new File(dir, "still-wind-speeds.png"));

        // directions at 12 m/s
        double[] dirs = {0, 90, 180, 225};
        BufferedImage dsheet = new BufferedImage(dirs.length * (cell + pad) + pad, cell + 2 * pad, BufferedImage.TYPE_INT_RGB);
        Graphics2D dg = dsheet.createGraphics();
        dg.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        for (int i = 0; i < dirs.length; i++) {
            double a = Math.toRadians(dirs[i]);
            waves.setWind(12 * Math.cos(a), 12 * Math.sin(a));
            waves.render(5, px);
            draw(dsheet, px, size, pad + i * (cell + pad), pad, scale, true);
            dg.setColor(Color.WHITE);
            dg.drawString(String.format("12 m/s toward %.0f deg (+x right, +z down)", dirs[i]), pad + i * (cell + pad), pad - 4);
        }
        ImageIO.write(dsheet, "png", new File(dir, "still-wind-directions.png"));

        // time strip at 10 m/s: 8 frames, 0.1 s apart (two ticks), one tile each
        int frames = 8;
        BufferedImage strip = new BufferedImage(frames * (size * 2 + 6), size * 2, BufferedImage.TYPE_INT_RGB);
        waves.setWind(10, 0);
        for (int f = 0; f < frames; f++) {
            waves.render(3 + 0.1 * f, px);
            drawOne(strip, px, size, f * (size * 2 + 6), 0, 2, true);
        }
        ImageIO.write(strip, "png", new File(dir, "still-time-strip-10ms.png"));

        // flowing water: 64 px over 2 m, flow 1 m/s along +v, wind chop at 0 and 15 m/s
        WaterWaves flow = new WaterWaves(64, 2, 5, 777L);
        int[] fpx = new int[64 * 64];
        BufferedImage fsheet = new BufferedImage(2 * (64 * 4 + pad) + pad, 64 * 4 + 2 * pad, BufferedImage.TYPE_INT_RGB);
        Graphics2D fg = fsheet.createGraphics();
        fg.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        double[] fw = {0, 15};
        for (int i = 0; i < 2; i++) {
            flow.setFlowing(1.0, fw[i], 1);
            flow.render(2, fpx);
            drawOne(fsheet, fpx, 64, pad + i * (64 * 4 + pad), pad, 4, true);
            fg.setColor(Color.WHITE);
            fg.drawString(String.format("flowing, chop for %.0f m/s", fw[i]), pad + i * (64 * 4 + pad), pad - 4);
        }
        ImageIO.write(fsheet, "png", new File(dir, "flow.png"));

        // the placeholder sprites shipped in the mod (overwritten every tick in game)
        if (args.length > 1) {
            File tex = new File(args[1]);
            WaterWaves still = new WaterWaves(128, 4, 7, 20, 0x5E2115L);
            still.setWind(6, 0);
            writeSprite(still, 128, new File(tex, "water_fx_still.png"));
            WaterWaves sheltered = new WaterWaves(128, 4, 7, 16, 0x5E2116L);
            sheltered.setWind(1.5, 0);
            writeSprite(sheltered, 128, new File(tex, "water_fx_still_sheltered.png"));
            WaterWaves flowing = new WaterWaves(64, 2, 5, 14, 0x5E2117L);
            flowing.setFlowing(1, 6, 1);
            writeSprite(flowing, 64, new File(tex, "water_fx_flow.png"));
        }

        // cost
        for (int res : new int[]{64, 128}) {
            WaterWaves hw = new WaterWaves(res, tile, 7, 1L); hw.setWind(12, 0);
            for (int i = 0; i < 300; i++) hw.heights(i * 0.05);
            long h0 = System.nanoTime(); for (int i = 0; i < 400; i++) hw.heights(i * 0.05);
            System.out.printf("size %d heights only: %.1f us%n", res, (System.nanoTime() - h0) / 1e3 / 400);
            WaterWaves w = new WaterWaves(res, tile, 7, 1L);
            for (double u : new double[]{0, 12}) {
                w.setWind(u, 0);
                for (int i = 0; i < 300; i++) w.render(i * 0.05, new int[res * res]);
                int[] buf = new int[res * res];
                long t0 = System.nanoTime();
                int n = 400;
                for (int i = 0; i < n; i++) w.render(i * 0.05, buf);
                double us = (System.nanoTime() - t0) / 1e3 / n;
                System.out.printf("size %d wind %.0f: %d waves, %.1f us per frame%n", res, u, w.waveCount(), us);
            }
        }
    }

    private static void writeSprite(WaterWaves waves, int size, File file) throws IOException {
        int[] px = new int[size * size];
        waves.render(1, px);
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, size, size, px, 0, size);
        ImageIO.write(img, "png", file);
    }

    private static void draw(BufferedImage img, int[] px, int size, int x0, int y0, int scale, boolean tinted) {
        for (int ty = 0; ty < 2; ty++)
            for (int tx = 0; tx < 2; tx++)
                drawOne(img, px, size, x0 + tx * size * scale, y0 + ty * size * scale, scale, tinted);
    }

    private static void drawOne(BufferedImage img, int[] px, int size, int x0, int y0, int scale, boolean tinted) {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                int p = px[y * size + x];
                int a = p >>> 24, grey = p & 0xFF;
                int rgb;
                if (tinted) {
                    // vanilla: texture grey times the biome tint, alpha-blended over what lies below
                    int r = blend((WATER_TINT >> 16 & 0xFF) * grey / 255, BED >> 16 & 0xFF, a);
                    int gg = blend((WATER_TINT >> 8 & 0xFF) * grey / 255, BED >> 8 & 0xFF, a);
                    int b = blend((WATER_TINT & 0xFF) * grey / 255, BED & 0xFF, a);
                    rgb = r << 16 | gg << 8 | b;
                } else {
                    rgb = grey << 16 | grey << 8 | grey;
                }
                for (int sy = 0; sy < scale; sy++)
                    for (int sx = 0; sx < scale; sx++)
                        img.setRGB(x0 + x * scale + sx, y0 + y * scale + sy, rgb);
            }
    }

    private static int blend(int top, int bottom, int alpha) {
        return (top * alpha + bottom * (255 - alpha)) / 255;
    }
}
