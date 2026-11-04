package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Renders vertical east-west sections across province contacts and faults. Usage: SectionHarness <colours.json> <outdir> */
public class SectionHarness {
    public static void main(String[] args) throws Exception {
        Map<String, Integer> colours = new HashMap<>();
        Matcher m = Pattern.compile("\"serilis:([a-z_]+)/[a-z_]+\": \"#([0-9A-F]{6})\"").matcher(Files.readString(Path.of(args[0])));
        while (m.find()) colours.putIfAbsent(m.group(1), Integer.parseInt(m.group(2), 16));
        File out = new File(args[1]);
        out.mkdirs();
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain terrain = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        Geology geo = new Geology(terrain, 63);
        int contacts = 0, faults = 0;
        for (int z = -6000; z <= 6000 && (contacts < 3 || faults < 3); z += 517) {
            long lastKey = 0;
            double lastSide = 0;
            for (int x = -12000; x < 12000; x += 8) {
                double[] f = geo.fields(x, z);
                Geology.Setting s = geo.setting(x, z, f);
                if (s.province().region() == TectonicTerrain.RegionType.DEEP_SEA) {
                    lastKey = 0;
                    continue;
                }
                long key = s.province().key();
                double side = f[Geology.F_FAULT_SIDE];
                if (lastKey != 0 && key != lastKey && contacts < 3) {
                    render(terrain, geo, colours, x, z, new File(out, "contact" + contacts++ + ".png"));
                    x += 600;
                } else if (lastSide != 0 && Math.signum(side) != Math.signum(lastSide) && faults < 3) {
                    render(terrain, geo, colours, x, z, new File(out, "fault" + faults++ + ".png"));
                    x += 600;
                }
                lastKey = key;
                lastSide = side;
            }
        }
    }

    static void render(TectonicTerrain terrain, Geology geo, Map<String, Integer> colours, int cx, int z, File file) throws Exception {
        int w = 240, depth = 200, scale = 2;
        int centreH = terrain.heightAt(cx, z);
        BufferedImage img = new BufferedImage(w * scale, (depth + 40) * scale, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < w; i++) {
            int x = cx - w / 2 + i;
            int h = terrain.heightAt(x, z);
            Strata strata = geo.column(x, z, h);
            for (int row = 0; row < depth + 40; row++) {
                int y = centreH + 40 - row;
                int rgb = y > h ? 0x9CC4E8 : colours.getOrDefault(RockType.byIndex(strata.rockAt(y)).id(), 0xFF00FF);
                for (int a = 0; a < scale; a++) for (int b = 0; b < scale; b++) img.setRGB(i * scale + a, row * scale + b, rgb);
            }
        }
        ImageIO.write(img, "png", file);
        System.out.println(file.getName() + " at " + cx + ", " + z);
    }
}
