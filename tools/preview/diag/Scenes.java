import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;

/**
 * Pinned reference scenes: the same seeds and coordinates rendered the same way before and after a change.
 * <pre>
 * Scenes run     scenes.tsv outDir [revision] [scene...]   map, context, section, heights.bin, metrics.json per scene
 * Scenes compare dirA dirB outDir                           height differences and side-by-side images per scene
 * Scenes scout   seed revision                              bounded search for structural scene candidates
 * Scenes explain seed revision x z                          stage-by-stage breakdown of one column
 * Scenes heights seed width x z [x z...]                    distant-terrain heights at a few points
 * Scenes find    seed revision feature x z [count [radius]]  nearest examples of a volcanic or underground feature
 * </pre>
 * Scenes file: tab-separated {@code name seed width x z dirX dirZ yBottom yTop description}; '#' starts a comment.
 * A section range of 0 0 frames the section automatically.
 * The default Terran planet (equirectangular, 2:1, vertical scale 4) at the given circumference. Revision defaults to
 * {@link TectonicTerrain#LATEST_REVISION}. Run only the scenes a change touches: each one builds the routing once per
 * seed and width (about 10-30 s) and then samples a fixed, small set of columns.
 */
public class Scenes {
    static final int MAP = 192, MAP_BPP = 4, CONTEXT_BPP = 32, SECTION = 192;

    record Scene(String name, long seed, int width, int x, int z, int dirX, int dirZ, int bottom, int top, String description) {}

    public static void main(String[] a) throws Exception {
        switch (a[0]) {
            case "run" -> run(a);
            case "compare" -> compare(Path.of(a[1]), Path.of(a[2]), Path.of(a[3]));
            case "scout" -> scout(Long.parseLong(a[1]), Integer.parseInt(a[2]));
            case "heights" -> {
                TectonicTerrain t = terrain(Long.parseLong(a[1]), Integer.parseInt(a[2]), TectonicTerrain.LATEST_REVISION);
                for (int i = 3; i + 1 < a.length; i += 2) {
                    int[] c = t.lodColumnAt(Integer.parseInt(a[i]), Integer.parseInt(a[i + 1]));
                    System.out.println(a[i] + "," + a[i + 1] + " height " + c[0] + (c[1] == TectonicTerrain.NO_WATER ? "" : " water " + c[1]));
                }
            }
            case "relief" -> {
                // neutral hillshade (no materials) of distant-terrain heights: seed revision x z bpp out.png [size]
                TectonicTerrain t = terrain(Long.parseLong(a[1]), 32768, Integer.parseInt(a[2]));
                int x = Integer.parseInt(a[3]), z = Integer.parseInt(a[4]), bpp = Integer.parseInt(a[5]);
                int n = a.length > 7 ? Integer.parseInt(a[7]) : 256;
                int[] h = new int[n * n], w = new int[n * n];
                IntStream.range(0, n).parallel().forEach(row -> {
                    for (int col = 0; col < n; col++) {
                        int[] c = t.lodColumnAt(t.shape().canonicalX(x + (col - n / 2) * bpp), z + (row - n / 2) * bpp);
                        h[row * n + col] = c[0];
                        w[row * n + col] = c[1];
                    }
                });
                BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
                for (int i = 0; i < n * n; i++) {
                    int c = i % n, r = i / n;
                    if (w[i] != TectonicTerrain.NO_WATER && w[i] > h[i]) { img.setRGB(c, r, 0x3a6d9a); continue; }
                    int hw = c > 0 ? h[i - 1] : h[i], hn = r > 0 ? h[i - n] : h[i];
                    double shade = Math.clamp(0.85 + 0.8 * ((h[i] - hw) + (h[i] - hn)) / (double) bpp, 0.2, 1.5);
                    double tone = 110 + 80 * Math.clamp((h[i] - 63) / 900.0, 0, 1);
                    // contour every 50 blocks, so cones and calderas read even where shading is flat
                    boolean contour = Math.floorDiv(h[i], 50) != Math.floorDiv(hw, 50) || Math.floorDiv(h[i], 50) != Math.floorDiv(hn, 50);
                    double heightTint = Math.clamp((h[i] - 63) / 700.0, 0, 1);
                    img.setRGB(c, r, contour ? 0x7a3a20 : rgb(tone * shade * (1.05 - 0.15 * heightTint), tone * shade * (0.95 + 0.05 * heightTint), tone * shade * (0.85 + 0.15 * heightTint)));
                }
                ImageIO.write(img, "png", new File(a[6]));
            }
            case "transect" -> {
                // stage values along a line: seed revision x z dx dz steps
                TectonicTerrain t = terrain(Long.parseLong(a[1]), 32768, Integer.parseInt(a[2]));
                int x = Integer.parseInt(a[3]), z = Integer.parseInt(a[4]), dx = Integer.parseInt(a[5]), dz = Integer.parseInt(a[6]);
                for (int k = 0; k < Integer.parseInt(a[7]); k++) {
                    int px = t.shape().canonicalX(x + k * dx), pz = z + k * dz;
                    StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "%6d %6d", px, pz));
                    for (TectonicTerrain.Stage st : t.explain(px, pz)) {
                        if (st.name().equals("plate boundaries") || st.name().equals("structural relief") || st.name().equals("mountain relief")
                                || st.name().equals("final column"))
                            line.append(String.format(Locale.ROOT, " | %s %.0f %s", st.name().split(" ")[0], st.value(), st.note()));
                    }
                    System.out.println(line);
                }
            }
            case "streams" -> {
                // local stream branches per routing cell around a point: seed revision x z cellsRadius
                TectonicTerrain t = terrain(Long.parseLong(a[1]), 32768, Integer.parseInt(a[2]));
                Hydrology h = t.hydrology();
                int x = Integer.parseInt(a[3]), z = Integer.parseInt(a[4]), r = Integer.parseInt(a[5]);
                double cell = h.routingCellSize();
                long start = System.nanoTime();
                int tiles = 0, withStreams = 0, branches = 0;
                StringBuilder grid = new StringBuilder();
                for (int dz = -r; dz <= r; dz++) {
                    for (int dx = -r; dx <= r; dx++) {
                        int b = h.localStreamBranches(t.shape().canonicalX((int) (x + dx * cell)), z + dz * cell);
                        tiles++;
                        if (b > 0) withStreams++;
                        branches += b;
                        grid.append(b == 0 ? " ." : String.format("%2d", Math.min(b, 99)));
                    }
                    grid.append(System.lineSeparator());
                }
                System.out.print(grid);
                System.out.printf(Locale.ROOT, "%d cells, %d with streams, %d branches, %.1f ms per cell%n", tiles, withStreams, branches,
                        (System.nanoTime() - start) / 1e6 / tiles);
            }
            case "coverage" -> {
                // how much land carries structural relief: seed revision
                TectonicTerrain t = terrain(Long.parseLong(a[1]), 32768, Integer.parseInt(a[2]));
                int land = 0, s10 = 0, s30 = 0, s60 = 0, mountains = 0;
                for (int z = -7000; z <= 7000; z += 250) {
                    for (int x = -16000; x < 16384; x += 250) {
                        int[] c = t.lodColumnAt(x, z);
                        if (c[0] < 63) continue;
                        land++;
                        double h = Math.abs(t.structuralHeight(x, z));
                        if (h > 10) s10++;
                        if (h > 30) s30++;
                        if (h > 60) s60++;
                        if (c[0] > 400) mountains++;
                    }
                }
                System.out.printf(Locale.ROOT, "land samples %d, above y400 %.1f%%, structure >10: %.1f%%, >30: %.1f%%, >60: %.1f%%%n",
                        land, 100.0 * mountains / land, 100.0 * s10 / land, 100.0 * s30 / land, 100.0 * s60 / land);
            }
            case "volcanoes" -> {
                // every volcano on the planet: seed revision [width]
                TectonicTerrain t = terrain(Long.parseLong(a[1]), a.length > 3 ? Integer.parseInt(a[3]) : 32768, Integer.parseInt(a[2]));
                List<String> all = t.listVolcanoes();
                all.forEach(System.out::println);
                Map<String, Integer> kinds = new TreeMap<>();
                for (String line : all) kinds.merge(line.split(" ")[0], 1, Integer::sum);
                System.out.println(all.size() + " volcanoes " + kinds);
            }
            case "deepsection" -> {
                // a deep east-west section: seed revision x z widthBlocks yBottom yTop out.png (2 blocks per pixel)
                TectonicTerrain t = terrain(Long.parseLong(a[1]), 32768, Integer.parseInt(a[2]));
                TerrainSections sections = new TerrainSections(t, new ClimateModel(t, 63), 63);
                int x = Integer.parseInt(a[3]), z = Integer.parseInt(a[4]), w = Integer.parseInt(a[5]);
                int bottom = Integer.parseInt(a[6]), top = Integer.parseInt(a[7]), cols = w / 2, rows = (top - bottom) / 2;
                BufferedImage img = new BufferedImage(cols, rows, BufferedImage.TYPE_INT_RGB);
                IntStream.range(0, cols).parallel().forEach(k -> {
                    ColumnProfile p = sections.column(t.shape().canonicalX(x - w / 2 + k * 2), z);
                    for (int r = 0; r < rows; r++) {
                        int y = top - r * 2, m = p.material(y);
                        int colour = switch (Material.kind(m)) {
                            case MOLTEN -> net.github.claraworlddom.serilis.common.world.geology.MagmaComposition.ofVariant(Material.variant(m))
                                    .colour(net.github.claraworlddom.serilis.common.world.geology.MagmaComposition.heatOfVariant(Material.variant(m)));
                            case MUSH -> 0xb0602a;
                            case DEPOSIT -> 0xe0d040;
                            default -> materialColour(p, y);
                        };
                        img.setRGB(k, r, colour);
                    }
                });
                ImageIO.write(img, "png", new File(a[8]));
            }
            case "surface" -> {
                // exact surface materials, 1 block per pixel: seed revision x z size out.png
                TectonicTerrain t = terrain(Long.parseLong(a[1]), 32768, Integer.parseInt(a[2]));
                TerrainSections sections = new TerrainSections(t, new ClimateModel(t, 63), 63);
                int x = Integer.parseInt(a[3]), z = Integer.parseInt(a[4]), n = Integer.parseInt(a[5]);
                int[] tops = new int[n * n], mats = new int[n * n];
                IntStream.range(0, n).parallel().forEach(r -> {
                    for (int c = 0; c < n; c++) {
                        ColumnProfile p = sections.column(t.shape().canonicalX(x - n / 2 + c), z - n / 2 + r);
                        int top = p.topNonAirY();
                        tops[r * n + c] = top;
                        // under water, show the floor (marked as submerged with a high bit)
                        int floor = top;
                        while (floor > top - 80 && Material.kind(p.material(floor)) == Material.WATER) floor--;
                        mats[r * n + c] = floor < top ? p.material(floor) | 1 << 30 : p.material(top);
                    }
                });
                BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
                for (int i = 0; i < n * n; i++) {
                    int c = i % n, r = i / n, m = mats[i] & ~(1 << 30);
                    boolean submerged = (mats[i] & 1 << 30) != 0;
                    int hw = c > 0 ? tops[i - 1] : tops[i], hn = r > 0 ? tops[i - n] : tops[i];
                    double shade = Math.clamp(0.9 + 0.12 * ((tops[i] - hw) + (tops[i] - hn)), 0.55, 1.3);
                    int base = switch (Material.kind(m)) {
                        case MOLTEN -> net.github.claraworlddom.serilis.common.world.geology.MagmaComposition.ofVariant(Material.variant(m))
                                .colour(net.github.claraworlddom.serilis.common.world.geology.MagmaComposition.heatOfVariant(Material.variant(m)));
                        case DEPOSIT -> net.github.claraworlddom.serilis.common.world.geology.Deposit.values()[Material.variant(m)].colour;
                        case MUSH -> 0xb0602a;
                        case WATER -> 0x3a78c0;
                        case SNOW, FIRN, ICE, PACKED_ICE -> 0xe8eef2;
                        case SOIL -> 0x7c8a5c;
                        case SAND -> 0xc8b585;
                        case GRAVEL, LOOSE_ROCK, BOULDER -> 0x8d8984;
                        default -> 0x7d7c78;
                    };
                    boolean flat = Material.kind(m) == Material.WATER || Material.kind(m) == Material.MOLTEN;
                    int colour = flat ? base : rgb((base >> 16 & 255) * shade, (base >> 8 & 255) * shade, (base & 255) * shade);
                    if (submerged) colour = rgb((colour >> 16 & 255) * 0.45 + 0x20, (colour >> 8 & 255) * 0.5 + 0x40, (colour & 255) * 0.5 + 0x80);
                    img.setRGB(c, r, colour);
                }
                ImageIO.write(img, "png", new File(a[6]));
                Map<String, Integer> counts = new TreeMap<>();
                for (int m : mats) {
                    int k = m & ~(1 << 30);
                    if (Material.kind(k) == Material.DEPOSIT) counts.merge(net.github.claraworlddom.serilis.common.world.geology.Deposit.values()[Material.variant(k)].id(), 1, Integer::sum);
                    if (Material.kind(k) == Material.MOLTEN) counts.merge("molten", 1, Integer::sum);
                }
                System.out.println("surface deposits " + counts);
            }
            case "aquifers" -> {
                // aquifers in a box: seed revision x0 z0 x1 z1
                TectonicTerrain t = terrain(Long.parseLong(a[1]), 32768, Integer.parseInt(a[2]));
                TerrainSections sections = new TerrainSections(t, new ClimateModel(t, 63), 63);
                List<String> all = sections.listAquifers(Double.parseDouble(a[3]), Double.parseDouble(a[4]), Double.parseDouble(a[5]), Double.parseDouble(a[6]));
                all.forEach(System.out::println);
                System.out.printf("%d aquifers, %d cenotes, %d springs, %d oases%n", all.size(), all.stream().filter(l -> l.contains("cenote")).count(),
                        all.stream().filter(l -> l.contains("spring")).count(), all.stream().filter(l -> l.contains("oasis")).count());
            }
            case "find" -> {
                // examples of a feature near a point: seed revision feature x z [count [radius]]
                TectonicTerrain t = terrain(Long.parseLong(a[1]), 32768, Integer.parseInt(a[2]));
                TerrainSections sections = new TerrainSections(t, new ClimateModel(t, 63), 63);
                FeatureFinder.Feature feature = FeatureFinder.Feature.byId(a[3]);
                if (feature == null) throw new IllegalArgumentException("feature: " + Arrays.toString(FeatureFinder.Feature.values()).toLowerCase(Locale.ROOT));
                int count = a.length > 6 ? Integer.parseInt(a[6]) : 5, radius = a.length > 7 ? Integer.parseInt(a[7]) : 24000;
                sections.finder().find(feature, Integer.parseInt(a[4]), Integer.parseInt(a[5]), radius, count).forEach(System.out::println);
            }
            case "explain" -> explain(Long.parseLong(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]));
            default -> throw new IllegalArgumentException("mode: run, compare, scout or explain");
        }
    }

    static List<Scene> read(Path file) throws IOException {
        List<Scene> scenes = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] f = line.split("\t");
            scenes.add(new Scene(f[0], Long.parseLong(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]),
                    Integer.parseInt(f[5]), Integer.parseInt(f[6]), Integer.parseInt(f[7]), Integer.parseInt(f[8]), f.length > 9 ? f[9] : ""));
        }
        return scenes;
    }

    static TectonicTerrain terrain(long seed, int width, int revision) {
        return new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, width, 2), 4, 1, 1, revision);
    }

    static void run(String[] a) throws Exception {
        List<Scene> scenes = read(Path.of(a[1]));
        Path out = Path.of(a[2]);
        int revision = a.length > 3 ? Integer.parseInt(a[3]) : TectonicTerrain.LATEST_REVISION;
        Set<String> only = new HashSet<>(Arrays.asList(a).subList(Math.min(a.length, 4), a.length));
        Map<String, TerrainSections> worlds = new HashMap<>();
        StringBuilder summary = new StringBuilder("[");
        for (Scene s : scenes) {
            if (!only.isEmpty() && !only.contains(s.name)) continue;
            Path dir = out.resolve(s.name);
            Files.createDirectories(dir);
            long startup = System.nanoTime();
            TerrainSections sections = worlds.computeIfAbsent(s.seed + ":" + s.width, k -> {
                TectonicTerrain t = terrain(s.seed, s.width, revision);
                t.hydrology(); // routing startup, timed separately from the scene
                return new TerrainSections(t, new ClimateModel(t, 63), 63);
            });
            double startupSeconds = (System.nanoTime() - startup) / 1e9;
            String metrics = scene(s, sections, dir, revision, startupSeconds);
            Files.writeString(dir.resolve("metrics.json"), metrics);
            if (summary.length() > 1) summary.append(",\n");
            summary.append(metrics);
            System.out.println(metrics);
        }
        Files.writeString(out.resolve("summary.json"), summary.append("]\n"));
    }

    static String scene(Scene s, TerrainSections sections, Path dir, int revision, double startupSeconds) throws IOException {
        TectonicTerrain t = sections.terrain();
        WorldShape shape = t.shape();
        // exact columns over the scene, as chunk generation makes them
        int[] heights = new int[MAP * MAP], water = new int[MAP * MAP], surface = new int[MAP * MAP];
        long start = System.nanoTime();
        IntStream.range(0, MAP).parallel().forEach(row -> {
            for (int col = 0; col < MAP; col++) {
                int x = shape.canonicalX(s.x + (col - MAP / 2) * MAP_BPP), z = s.z + (row - MAP / 2) * MAP_BPP;
                int[] c = t.columnAt(x, z);
                int i = row * MAP + col;
                heights[i] = c[0];
                water[i] = c[1];
                surface[i] = sections.profile(x, z, c[0], c[1], MAP_BPP).surfaceMaterial();
            }
        });
        double mapSeconds = (System.nanoTime() - start) / 1e9;
        ImageIO.write(relief(heights, water, surface, MAP, MAP_BPP), "png", dir.resolve("map.png").toFile());
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(dir.resolve("heights.bin"))))) {
            for (int i = 0; i < heights.length; i++) { o.writeInt(heights[i]); o.writeInt(water[i]); }
        }
        // regional context from distant-terrain columns
        int[] ch = new int[MAP * MAP], cw = new int[MAP * MAP], cs = new int[MAP * MAP];
        start = System.nanoTime();
        IntStream.range(0, MAP).parallel().forEach(row -> {
            for (int col = 0; col < MAP; col++) {
                int x = shape.canonicalX(s.x + (col - MAP / 2) * CONTEXT_BPP), z = s.z + (row - MAP / 2) * CONTEXT_BPP;
                int i = row * MAP + col;
                if (!shape.contains(x, z)) { ch[i] = Integer.MIN_VALUE; continue; }
                int[] c = t.lodColumnAt(x, z);
                ch[i] = c[0];
                cw[i] = c[1];
                cs[i] = sections.profile(x, z, c[0], c[1], CONTEXT_BPP).surfaceMaterial();
            }
        });
        double contextSeconds = (System.nanoTime() - start) / 1e9;
        BufferedImage context = relief(ch, cw, cs, MAP, CONTEXT_BPP);
        // mark the detailed map's extent
        int lo = MAP / 2 - MAP * MAP_BPP / CONTEXT_BPP / 2, hi = MAP / 2 + MAP * MAP_BPP / CONTEXT_BPP / 2;
        for (int k = lo; k <= hi; k++) {
            context.setRGB(k, lo, 0xff3030); context.setRGB(k, hi, 0xff3030);
            context.setRGB(lo, k, 0xff3030); context.setRGB(hi, k, 0xff3030);
        }
        ImageIO.write(context, "png", dir.resolve("context.png").toFile());
        // vertical section through the scene centre, one block per column, actual materials and rock types
        start = System.nanoTime();
        ColumnProfile[] profiles = new ColumnProfile[SECTION];
        IntStream.range(0, SECTION).parallel().forEach(k -> profiles[k] = sections.column(
                shape.canonicalX(s.x + (k - SECTION / 2) * s.dirX), s.z + (k - SECTION / 2) * s.dirZ));
        double sectionSeconds = (System.nanoTime() - start) / 1e9;
        int bottom = s.bottom, top = s.top;
        if (bottom == 0 && top == 0) {
            // automatic framing: the section's own ground, with some rock below and air above
            int lowGround = Integer.MAX_VALUE, highGround = Integer.MIN_VALUE;
            for (ColumnProfile p : profiles) { lowGround = Math.min(lowGround, p.height()); highGround = Math.max(highGround, p.height()); }
            bottom = Math.min(lowGround, 63) - 60;
            top = Math.max(highGround, 63) + 16;
        }
        BufferedImage section = new BufferedImage(SECTION, top - bottom + 1, BufferedImage.TYPE_INT_RGB);
        for (int k = 0; k < SECTION; k++) {
            for (int y = bottom; y <= top; y++) section.setRGB(k, top - y, materialColour(profiles[k], y));
        }
        ImageIO.write(section, "png", dir.resolve("section.png").toFile());
        // stage breakdown of the centre column
        StringBuilder stages = new StringBuilder();
        for (TectonicTerrain.Stage st : t.explain(shape.canonicalX(s.x), s.z)) {
            if (stages.length() > 0) stages.append(',');
            stages.append(String.format(Locale.ROOT, "{\"stage\":\"%s\",\"%s\":%.2f,\"note\":\"%s\"}", st.name(),
                    st.absolute() ? "y" : "delta", st.value(), st.note().replace("\"", "'")));
        }
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE, wet = 0;
        long sum = 0, hash = 1125899906842597L;
        for (int i = 0; i < heights.length; i++) {
            min = Math.min(min, heights[i]); max = Math.max(max, heights[i]); sum += heights[i];
            if (water[i] != TectonicTerrain.NO_WATER) wet++;
            hash = 31 * hash + heights[i] * 1_000_003L + water[i];
        }
        return String.format(Locale.ROOT, "{\"scene\":\"%s\",\"description\":\"%s\",\"seed\":\"%d\",\"width\":%d,\"revision\":%d,\"x\":%d,\"z\":%d,"
                        + "\"mapBlocks\":%d,\"minHeight\":%d,\"maxHeight\":%d,\"meanHeight\":%.2f,\"wetFraction\":%.4f,\"checksum\":\"%016x\","
                        + "\"routingStartupSeconds\":%.2f,\"mapSeconds\":%.3f,\"contextSeconds\":%.3f,\"sectionSeconds\":%.3f,"
                        + "\"usedHeapMiB\":%d,\"centre\":[%s]}",
                s.name, s.description.replace("\"", "'"), s.seed, s.width, revision, s.x, s.z, MAP * MAP_BPP, min, max,
                sum / (double) heights.length, wet / (double) heights.length, hash, startupSeconds, mapSeconds, contextSeconds,
                sectionSeconds, (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20, stages);
    }

    // ---------------------------------------------------------------- images

    static int rgb(double r, double g, double b) {
        return (int) Math.clamp(r, 0, 255) << 16 | (int) Math.clamp(g, 0, 255) << 8 | (int) Math.clamp(b, 0, 255);
    }

    static BufferedImage relief(int[] heights, int[] water, int[] surface, int n, int bpp) {
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int i = z * n + x;
                if (heights[i] == Integer.MIN_VALUE) { img.setRGB(x, z, 0x202428); continue; }
                boolean wet = water[i] != TectonicTerrain.NO_WATER && water[i] > heights[i];
                if (wet) {
                    double depth = Math.clamp((water[i] - heights[i]) / 40.0, 0, 1);
                    img.setRGB(x, z, rgb(60 - 30 * depth, 130 - 60 * depth, 200 - 60 * depth));
                    continue;
                }
                int w = x > 0 && heights[i - 1] != Integer.MIN_VALUE ? heights[i - 1] : heights[i];
                int nn = z > 0 && heights[i - n] != Integer.MIN_VALUE ? heights[i - n] : heights[i];
                double shade = Math.clamp(0.9 + 0.55 * ((heights[i] - w) + (heights[i] - nn)) / (double) bpp, 0.3, 1.5);
                int base = switch (Material.kind(surface[i])) {
                    case SNOW, FIRN, ICE, PACKED_ICE -> 0xe6ecf0;
                    case SAND -> 0xc8b585;
                    case GRAVEL, LOOSE_ROCK, BOULDER -> 0x8d8984;
                    case SOIL -> heights[i] < 63 + 300 ? 0x7c9a5c : 0x92886c;
                    default -> 0x7d7c78;
                };
                img.setRGB(x, z, rgb((base >> 16 & 255) * shade, (base >> 8 & 255) * shade, (base & 255) * shade));
            }
        }
        return img;
    }

    static final int[] ROCK_COLOURS = new int[RockType.values().length];

    static {
        for (RockType r : RockType.values()) {
            // a stable, distinguishable colour per rock, grouped by family so a section reads at a glance
            long h = r.ordinal() * 0x9E3779B97F4A7C15L;
            int jitter = (int) ((h >>> 40) & 63) - 32;
            int base = switch (r.category()) {
                case SEDIMENTARY -> 0xc4a876;
                case METAMORPHIC -> 0x8a7f9c;
                case INTRUSIVE -> 0xc98a80;
                case EXTRUSIVE -> 0x5c5c66;
            };
            ROCK_COLOURS[r.ordinal()] = rgb((base >> 16 & 255) + jitter, (base >> 8 & 255) - jitter / 2.0, (base & 255) + ((h >>> 20) & 31) - 16);
        }
    }

    static int materialColour(ColumnProfile p, int y) {
        int m = p.material(y);
        return switch (Material.kind(m)) {
            case AIR -> 0xcfe3ee;
            case WATER -> 0x2f78b8;
            case SNOW, FIRN, ICE, PACKED_ICE -> 0xf0f4f6;
            case SOIL -> 0x6b5a3e;
            case SAND -> 0xd8c690;
            case GRAVEL, LOOSE_ROCK, BOULDER -> 0x9a948c;
            default -> ROCK_COLOURS[Math.min(ROCK_COLOURS.length - 1, p.rockAt(y))];
        };
    }

    // ---------------------------------------------------------------- compare

    static int[] heights(Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            int[] v = new int[MAP * MAP * 2];
            for (int i = 0; i < v.length; i++) v[i] = in.readInt();
            return v;
        }
    }

    static void compare(Path a, Path b, Path out) throws IOException {
        Files.createDirectories(out);
        StringBuilder summary = new StringBuilder("[");
        try (var dirs = Files.list(a)) {
            for (Path sceneA : dirs.sorted().toList()) {
                Path sceneB = b.resolve(sceneA.getFileName());
                if (!Files.exists(sceneA.resolve("heights.bin")) || !Files.exists(sceneB.resolve("heights.bin"))) continue;
                int[] ha = heights(sceneA.resolve("heights.bin")), hb = heights(sceneB.resolve("heights.bin"));
                BufferedImage diff = new BufferedImage(MAP, MAP, BufferedImage.TYPE_INT_RGB);
                int changed = 0, waterChanged = 0, maxAbs = 0;
                double absSum = 0;
                for (int i = 0; i < MAP * MAP; i++) {
                    int d = hb[2 * i] - ha[2 * i];
                    if (d != 0) changed++;
                    if (hb[2 * i + 1] != ha[2 * i + 1]) waterChanged++;
                    maxAbs = Math.max(maxAbs, Math.abs(d));
                    absSum += Math.abs(d);
                    double v = Math.clamp(Math.abs(d) / 60.0, 0, 1);
                    diff.setRGB(i % MAP, i / MAP, d > 0 ? rgb(235, 235 - 200 * v, 235 - 200 * v) : rgb(235 - 200 * v, 235 - 200 * v, 235));
                }
                String name = sceneA.getFileName().toString();
                ImageIO.write(diff, "png", out.resolve(name + "-diff.png").toFile());
                ImageIO.write(sideBySide(sceneA, sceneB, diff), "png", out.resolve(name + ".png").toFile());
                String line = String.format(Locale.ROOT, "{\"scene\":\"%s\",\"changedColumns\":%.4f,\"waterChanged\":%.4f,\"meanAbsChange\":%.2f,\"maxAbsChange\":%d}",
                        name, changed / (double) (MAP * MAP), waterChanged / (double) (MAP * MAP), absSum / (MAP * MAP), maxAbs);
                System.out.println(line);
                if (summary.length() > 1) summary.append(",\n");
                summary.append(line);
            }
        }
        Files.writeString(out.resolve("compare.json"), summary.append("]\n"));
    }

    /** Before | after | difference for the map, with the context maps and sections below. */
    static BufferedImage sideBySide(Path a, Path b, BufferedImage diff) throws IOException {
        BufferedImage ma = ImageIO.read(a.resolve("map.png").toFile()), mb = ImageIO.read(b.resolve("map.png").toFile());
        BufferedImage ca = ImageIO.read(a.resolve("context.png").toFile()), cb = ImageIO.read(b.resolve("context.png").toFile());
        BufferedImage sa = ImageIO.read(a.resolve("section.png").toFile()), sb = ImageIO.read(b.resolve("section.png").toFile());
        int gap = 6, w = 3 * MAP + 2 * gap, h = 2 * MAP + Math.max(sa.getHeight(), sb.getHeight()) + 2 * gap;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(new java.awt.Color(0x1c1f22));
        g.fillRect(0, 0, w, h);
        g.drawImage(ma, 0, 0, null);
        g.drawImage(mb, MAP + gap, 0, null);
        g.drawImage(diff, 2 * (MAP + gap), 0, null);
        g.drawImage(ca, 0, MAP + gap, null);
        g.drawImage(cb, MAP + gap, MAP + gap, null);
        g.drawImage(sa, 0, 2 * (MAP + gap), null);
        g.drawImage(sb, MAP + gap, 2 * (MAP + gap), null);
        g.dispose();
        return img;
    }

    // ---------------------------------------------------------------- scout and explain

    /**
     * Coarse search for structural candidates (fold belt, rift fault blocks, range spine) and dry basins, from each
     * column's own stage breakdown. Prints the best match per kind found within the budget; a missing kind is reported
     * as not found rather than substituted.
     */
    static void scout(long seed, int revision) {
        TectonicTerrain t = terrain(seed, 32768, revision);
        Hydrology h = t.hydrology();
        String[] kinds = {"fold-belt", "fault-blocks", "range-spine", "dry-basin"};
        double[] best = new double[kinds.length];
        int[][] at = new int[kinds.length][];
        for (int iz = -7; iz <= 7; iz++) {
            for (int ix = -31; ix <= 31; ix++) {
                int x = ix * 512, z = iz * 1024 + (ix & 1) * 512;
                int[] col = t.lodColumnAt(x, z);
                boolean land = col[0] > 66 && (col[1] == TectonicTerrain.NO_WATER || col[1] <= col[0]);
                if (!land) continue;
                double structure = 0, folds = 0, spine = 0;
                String kind = "";
                for (TectonicTerrain.Stage st : t.explain(x, z)) {
                    if (st.name().equals("plate boundaries")) kind = st.note();
                    if (st.name().equals("structural relief")) {
                        structure = st.value();
                        String[] f = st.note().split("[ ,]+");
                        spine = Double.parseDouble(f[1]);
                        folds = Double.parseDouble(f[4]);
                    }
                }
                double[] score = {folds * (1 + Math.abs(structure) / 80), kind.startsWith("rift") ? structure : 0, spine * col[0] / 600.0,
                        h != null && h.waterBody(x, z, false, Double.NEGATIVE_INFINITY) == Hydrology.WaterBody.PLAYA ? 1 : 0};
                for (int k = 0; k < kinds.length; k++) {
                    if (score[k] > best[k]) { best[k] = score[k]; at[k] = new int[]{x, z, col[0]}; }
                }
            }
        }
        for (int k = 0; k < kinds.length; k++) {
            System.out.println(at[k] == null ? kinds[k] + ": not found in 945 probes"
                    : String.format(Locale.ROOT, "%s: x %d z %d height %d score %.2f", kinds[k], at[k][0], at[k][1], at[k][2], best[k]));
        }
    }

    static void explain(long seed, int revision, int x, int z) {
        TectonicTerrain t = terrain(seed, 32768, revision);
        for (TectonicTerrain.Stage st : t.explain(x, z)) {
            System.out.printf(Locale.ROOT, "%-20s %s%9.2f  %s%n", st.name(), st.absolute() ? "y " : "Δ ", st.value(), st.note());
        }
    }
}
