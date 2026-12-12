package net.github.claraworlddom.serilis.common.world.lod;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SandType;
import net.github.claraworlddom.serilis.common.world.geology.SoilType;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds the LoD tiles a camera would show and draws them with a small software rasteriser.
 * Usage: LodRenderHarness colours.json out.png camX camZ camY yawDeg pitchDeg distance [blockMaxLevel] [minLevel]
 */
public class LodRenderHarness {
    static Map<String, Integer> blockColours = new HashMap<>();
    static final boolean EXPAND = Boolean.getBoolean("expand");
    /** Water opacity per pixel from the bed behind it, as the game's shader (-DquadWater=true: the old per-quad alpha). */
    static final boolean PIXEL_WATER = !Boolean.getBoolean("quadWater");
    /** A label drawn in the image's top left corner (-Dlabel=...). */
    static final String LABEL = System.getProperty("label") == null ? null : System.getProperty("label").replace('"'"'_'"'"', '"'"' '"'"');

    public static void main(String[] a) throws Exception {
        Matcher m = Pattern.compile("\"serilis:([a-z_/]+)\": \"#([0-9A-F]{6})\"").matcher(Files.readString(Path.of(a[0])));
        while (m.find()) blockColours.put(m.group(1), Integer.parseInt(m.group(2), 16));
        double camX = Double.parseDouble(a[2]), camZ = Double.parseDouble(a[3]), camY = Double.parseDouble(a[4]);
        double yaw = Math.toRadians(Double.parseDouble(a[5])), pitch = Math.toRadians(Double.parseDouble(a[6]));
        double distance = Double.parseDouble(a[7]);
        int blockMax = a.length > 8 ? Integer.parseInt(a[8]) : 2;
        int minLevel = a.length > 9 ? Integer.parseInt(a[9]) : 0;

        // -Dseed= -Dwidth= -Drevision= -Dperiod= for other worlds (default: seed 777's terran world)
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, Integer.getInteger("width", 32768), 2.0);
        TectonicTerrain terrain = System.getProperty("revision") == null ? new TectonicTerrain(Long.getLong("seed", 6349830439679693665L), 63, shape, 4.0, 1)
                : new TectonicTerrain(Long.getLong("seed", 6349830439679693665L), 63, shape, 4.0, 1, 1, Integer.getInteger("revision"),
                net.github.claraworlddom.serilis.common.world.tectonic.Period.byName(System.getProperty("period", "cenozoic")));
        TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, 63), 63);
        long t0 = System.nanoTime();
        terrain.heightAt(0, 0);
        System.out.printf("terrain ready in %.1f s%n", (System.nanoTime() - t0) / 1e9);
        if (camY < 0) camY = terrain.heightAt((int) camX, (int) camZ) + (-camY);

        TerrainLodSampler sampler = new TerrainLodSampler(sections, id -> id);
        LodMesher mesher = new LodMesher(LodRenderHarness::colour);
        LodSelector.Params params = new LodSelector.Params(camX, camZ, distance, 2.5, minLevel);
        List<Long> leaves = new ArrayList<>();
        LodSelector.select(params, k -> false, leaves::add);
        int[] perLevel = new int[LodTile.MAX_LEVEL + 1];
        for (long k : leaves) perLevel[LodTile.level(k)]++;
        System.out.println("tiles " + leaves.size() + " per level " + Arrays.toString(perLevel));

        Map<Long, LodMesh> meshes = new ConcurrentHashMap<>();
        long[] sampleNanos = new long[LodTile.MAX_LEVEL + 1], meshNanos = new long[LodTile.MAX_LEVEL + 1];
        long[] quads = new long[LodTile.MAX_LEVEL + 1];
        t0 = System.nanoTime();
        leaves.parallelStream().forEach(key -> {
            int level = LodTile.level(key);
            LodColumns c = new LodColumns(level);
            long s = System.nanoTime();
            sampler.fill(c, LodTile.tileX(key), LodTile.tileZ(key));
            long mid = System.nanoTime();
            LodMesh mesh = mesher.mesh(c, level <= blockMax ? LodMesher.Style.BLOCKS : LodMesher.Style.SMOOTH);
            long end = System.nanoTime();
            synchronized (sampleNanos) {
                sampleNanos[level] += mid - s;
                meshNanos[level] += end - mid;
                quads[level] += mesh.opaqueQuads() + mesh.waterQuads();
            }
            meshes.put(key, mesh);
        });
        System.out.printf("built in %.1f s on %d threads%n", (System.nanoTime() - t0) / 1e9, Runtime.getRuntime().availableProcessors());
        long totalQuads = 0;
        for (int l = 0; l <= LodTile.MAX_LEVEL; l++) {
            if (perLevel[l] == 0) continue;
            totalQuads += quads[l];
            System.out.printf("  L%d: %d tiles, sample %.0f ms/tile, mesh %.1f ms/tile, %d quads/tile%n", l, perLevel[l],
                    sampleNanos[l] / 1e6 / perLevel[l], meshNanos[l] / 1e6 / perLevel[l], quads[l] / perLevel[l]);
        }
        System.out.println("total quads " + totalQuads);

        Raster r = new Raster(1400, 600, camX, camY, camZ, yaw, pitch, distance);
        for (int pass = 0; pass < 2; pass++) {
            for (Map.Entry<Long, LodMesh> e : meshes.entrySet()) {
                long key = e.getKey();
                int level = LodTile.level(key), cell = LodTile.cellSize(level);
                double ox = (double) LodTile.tileX(key) * LodTile.span(level) - LodTile.BORDER * cell;
                double oz = (double) LodTile.tileZ(key) * LodTile.span(level) - LodTile.BORDER * cell;
                r.draw(pass == 0 ? e.getValue().opaque : e.getValue().water, ox, oz, cell, pass == 1, 0);
            }
        }
        if (LABEL != null) {
            java.awt.Graphics2D g = r.image.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 20));
            g.setColor(new java.awt.Color(0, 0, 0, 150));
            g.fillRect(0, 0, g.getFontMetrics().stringWidth(LABEL) + 16, 30);
            g.setColor(java.awt.Color.WHITE);
            g.drawString(LABEL, 8, 22);
            g.dispose();
        }
        ImageIO.write(r.image, "png", new File(a[1]));
        System.out.println("camera at y " + (int) camY);
    }

    static int colour(int material) {
        Material kind = Material.kind(material);
        int v = Material.variant(material);
        return switch (kind) {
            case WATER -> 0x3F76E4;
            case SNOW, FIRN -> 0xF0F4F8;
            case ICE -> 0x91B4F0;
            case PACKED_ICE -> 0x8DB0E8;
            case ROCK -> blockColours.getOrDefault(RockType.byIndex(v).id() + "/" + RockType.byIndex(v).id(), 0x808080);
            case GRAVEL -> blockColours.getOrDefault(RockType.byIndex(v).id() + "/" + RockType.byIndex(v).id() + "_gravel", 0x808080);
            case SOIL -> blockColours.getOrDefault("soil/" + SoilType.values()[v].id(), 0x6B5030);
            case SAND -> blockColours.getOrDefault("soil/" + SandType.values()[v].id(), 0xD8C890);
            case DEPOSIT -> blockColours.getOrDefault(net.github.claraworlddom.serilis.common.world.geology.Deposit.values()[v].path(), 0x8F8A6A);
            default -> 0xFF00FF;
        };
    }

    /** A tiny z-buffered perspective rasteriser. */
    static final class Raster {
        final BufferedImage image;
        final float[] depth;
        final int w, h;
        final double cx, cy, cz, sinYaw, cosYaw, sinPitch, cosPitch, focal, far;
        static final int SKY = 0x9CC4E8;

        Raster(int w, int h, double cx, double cy, double cz, double yaw, double pitch, double far) {
            this.w = w;
            this.h = h;
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
            this.sinYaw = Math.sin(yaw);
            this.cosYaw = Math.cos(yaw);
            this.sinPitch = Math.sin(pitch);
            this.cosPitch = Math.cos(pitch);
            this.focal = w / 2.0 / Math.tan(Math.toRadians(35));
            this.far = far;
            image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            depth = new float[w * h];
            Arrays.fill(depth, Float.MAX_VALUE);
            for (int i = 0; i < w * h; i++) image.setRGB(i % w, i / w, SKY);
        }

        /** Camera space: x right, y up, z forward. yaw 0 looks north (-z). */
        double[] project(double x, double y, double z) {
            double dx = x - cx, dy = y - cy, dz = z - cz;
            double fx = -sinYaw, fz = -cosYaw; // forward on the ground
            double rx = cosYaw, rz = -sinYaw;  // right
            double right = dx * rx + dz * rz, fwd = dx * fx + dz * fz;
            double camZ = fwd * cosPitch + dy * sinPitch, camY = dy * cosPitch - fwd * sinPitch;
            return new double[]{right, camY, camZ};
        }

        void draw(int[] data, double ox, double oz, int cell, boolean water, double morphEnd) {
            double[][] v = new double[4][];
            int[] col = new int[4];
            double[] alpha = new double[4];
            int st = LodMesh.INTS_PER_VERTEX;
            for (int q = 0; q + 4 * st <= data.length; q += 4 * st) {
                for (int k = 0; k < 4; k++) {
                    int w0 = data[q + k * st], w1 = data[q + k * st + 1], w2 = data[q + k * st + 2];
                    double x = ox + (w0 & 0xFFFF) / (double) LodTile.UNITS * cell, z = oz + (w0 >>> 16) / (double) LodTile.UNITS * cell;
                    double y = data[q + k * st + 3] / (double) LodMesh.Y_UNITS;
                    int shade = (w1 >> 16) & 255, face = (w1 >> 24) & 15, flags = (w1 >>> 28);
                    int rgb;
                    if ((flags & LodMesh.FLAG_RGB) != 0) {
                        int c565 = w2 & 0xFFFF;
                        rgb = ((c565 >> 11) & 31) * 255 / 31 << 16 | ((c565 >> 5) & 63) * 255 / 63 << 8 | (c565 & 31) * 255 / 31;
                    } else {
                        rgb = colour(w2 & 0xFFFF);
                    }
                    double s = switch (face) {
                        case LodMesh.FACE_DOWN -> 0.5;
                        case LodMesh.FACE_UP -> 1.0;
                        case LodMesh.FACE_NORTH, LodMesh.FACE_SOUTH -> 0.8;
                        case LodMesh.FACE_WEST, LodMesh.FACE_EAST -> 0.6;
                        default -> shade / 255.0;
                    };
                    int depthBlocks = (w2 >>> 24) & 255;
                    alpha[k] = water ? Math.min(0.95, 0.55 + depthBlocks / 24.0) : 1;
                    col[k] = scale(rgb, s);
                    if ((flags & LodMesh.FLAG_EXPAND) != 0 && EXPAND) {
                        double dist = Math.sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz));
                        double e = 0.0005 + 0.0004 * dist * 1400.0 / w; // same angular size as in game at this width
                        double sa = (flags & LodMesh.FLAG_CORNER_A) != 0 ? e : -e, sb = (flags & LodMesh.FLAG_CORNER_B) != 0 ? e : -e;
                        if (face <= LodMesh.FACE_UP) { x += sa; z += sb; }
                        else if (face <= LodMesh.FACE_SOUTH) { x += sa; }
                        else { z += sa; }
                    }
                    v[k] = project(x, y, z);
                }
                tri(v[0], v[1], v[2], col[0], col[1], col[2], alpha[0], water);
                tri(v[0], v[2], v[3], col[0], col[2], col[3], alpha[0], water);
            }
        }

        static int scale(int rgb, double s) {
            int r = (int) (((rgb >> 16) & 255) * s), g = (int) (((rgb >> 8) & 255) * s), b = (int) ((rgb & 255) * s);
            return r << 16 | g << 8 | b;
        }

        void tri(double[] a, double[] b, double[] c, int ca, int cb, int cc, double alpha, boolean blend) {
            if (a[2] < 1 || b[2] < 1 || c[2] < 1) return; // crude near clip
            double ax = w / 2.0 + a[0] / a[2] * focal, ay = h / 2.0 - a[1] / a[2] * focal;
            double bx = w / 2.0 + b[0] / b[2] * focal, by = h / 2.0 - b[1] / b[2] * focal;
            double cxp = w / 2.0 + c[0] / c[2] * focal, cyp = h / 2.0 - c[1] / c[2] * focal;
            int minX = (int) Math.max(0, Math.floor(Math.min(ax, Math.min(bx, cxp)))), maxX = (int) Math.min(w - 1, Math.ceil(Math.max(ax, Math.max(bx, cxp))));
            int minY = (int) Math.max(0, Math.floor(Math.min(ay, Math.min(by, cyp)))), maxY = (int) Math.min(h - 1, Math.ceil(Math.max(ay, Math.max(by, cyp))));
            double area = (bx - ax) * (cyp - ay) - (by - ay) * (cxp - ax);
            if (Math.abs(area) < 1e-9) return;
            for (int py = minY; py <= maxY; py++) {
                for (int px = minX; px <= maxX; px++) {
                    double sx = px + 0.5, sy = py + 0.5;
                    double w0 = ((bx - sx) * (cyp - sy) - (by - sy) * (cxp - sx)) / area;
                    double w1 = ((cxp - sx) * (ay - sy) - (cyp - sy) * (ax - sx)) / area;
                    double w2 = 1 - w0 - w1;
                    if (w0 < -1e-6 || w1 < -1e-6 || w2 < -1e-6) continue;
                    double iz = w0 / a[2] + w1 / b[2] + w2 / c[2];
                    float z = (float) (1 / iz);
                    int i = py * w + px;
                    if (z >= depth[i]) continue;
                    double pa = w0 / a[2] / iz, pb = w1 / b[2] / iz, pc = w2 / c[2] / iz;
                    int r = (int) (((ca >> 16) & 255) * pa + ((cb >> 16) & 255) * pb + ((cc >> 16) & 255) * pc);
                    int g = (int) (((ca >> 8) & 255) * pa + ((cb >> 8) & 255) * pb + ((cc >> 8) & 255) * pc);
                    int bl = (int) ((ca & 255) * pa + (cb & 255) * pb + (cc & 255) * pc);
                    double fog = Math.clamp((z - far * 0.6) / (far * 0.4), 0, 1);
                    r = (int) (r + (((SKY >> 16) & 255) - r) * fog);
                    g = (int) (g + (((SKY >> 8) & 255) - g) * fog);
                    bl = (int) (bl + ((SKY & 255) - bl) * fog);
                    if (blend) {
                        // as the game's shader: opacity from the water this pixel's ray crosses (bed depth minus the
                        // surface's), not from a merged quad's corners (which drew tile-shaped rectangles)
                        if (PIXEL_WATER) {
                            double segment = depth[i] == Float.MAX_VALUE ? 64 : Math.max(0, depth[i] - z);
                            alpha = 0.55 + 0.4 * (1 - Math.exp(-segment / 12.0));
                        }
                        int old = image.getRGB(px, py);
                        r = (int) (r * alpha + ((old >> 16) & 255) * (1 - alpha));
                        g = (int) (g * alpha + ((old >> 8) & 255) * (1 - alpha));
                        bl = (int) (bl * alpha + (old & 255) * (1 - alpha));
                    } else {
                        depth[i] = z;
                    }
                    image.setRGB(px, py, Math.clamp(r, 0, 255) << 16 | Math.clamp(g, 0, 255) << 8 | Math.clamp(bl, 0, 255));
                }
            }
        }
    }
}
