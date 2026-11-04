import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.geology.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Bounded scouts of actual generated systems. Reflection keeps package-private diagnostic access out of the API.
 * Args seed outputDirectory. Images use schematic material colours, not a game renderer. */
public class SystemsStudy {
    static final int SEA = 63;
    static Object call(Object object, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = object.getClass().getDeclaredMethod(name, types); m.setAccessible(true); return m.invoke(object, args);
    }
    static double get(Object object, String name) throws Exception { return ((Number) call(object, name, new Class<?>[0])).doubleValue(); }
    static int colour(int material) {
        return switch (TerrainSections.Material.kind(material)) {
            case AIR -> 0xd2e6f1; case WATER -> 0x226a9b; case SOIL -> 0x796b48; case SAND -> 0xcbb68a;
            case SNOW, ICE, FIRN, PACKED_ICE -> 0xf0f3f4; case GRAVEL, LOOSE_ROCK, BOULDER -> 0x77736b;
            case ROCK -> {
                RockType rock = RockType.byIndex(TerrainSections.Material.variant(material));
                yield switch (rock) {
                    case CHALK, LIMESTONE, MARBLE -> 0xd7d3c4; case COAL, ANTHRACITE, GRAPHITE -> 0x36383c;
                    case BANDED_IRON -> 0x955746; case PORPHYRY_COPPER -> 0x6d9077;
                    default -> java.awt.Color.HSBtoRGB(rock.ordinal() * 0.061f % 1, 0.18f, 0.52f);
                };
            }
        };
    }
    static void section(TerrainSections s, Path out, double ax, double az, double bx, double bz, int bottom, int top,
                        boolean formations) throws Exception {
        int n = 384; BufferedImage im = new BufferedImage(n, top - bottom, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < n; i++) {
            double t = i / (double) (n - 1); ColumnProfile p = s.column((int) Math.floor(ax + (bx - ax) * t), (int) Math.floor(az + (bz - az) * t));
            for (int y = bottom; y < top; y++) {
                int material = p.material(y), c = colour(material);
                if (formations && TerrainSections.Material.kind(material) == TerrainSections.Material.ROCK) {
                    long id = p.strata().formationAt(y);
                    c = java.awt.Color.HSBtoRGB((float) ((id & 0xffffff) / 16777216.0), 0.42f, 0.75f);
                }
                im.setRGB(i, top - 1 - y, c);
            }
        }
        ImageIO.write(im, "png", out.toFile());
    }
    static void map(TerrainSections s, Path out, int cx, int cz) throws Exception {
        int n = 128; BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
            ColumnProfile p = s.column(cx + (x - n / 2) * 2, cz + (z - n / 2) * 2);
            im.setRGB(x, z, colour(p.surfaceMaterial()));
        }
        ImageIO.write(im, "png", out.toFile());
    }
    record Voxel(int x, int y, int z) {}
    static boolean connected(TerrainSections s, Object network, Object[] paths) throws Exception {
        Method carved = network.getClass().getDeclaredMethod("carved", double.class, double.class, double.class); carved.setAccessible(true);
        var air = new HashSet<Voxel>(); var columns = new HashMap<Long, ColumnProfile>();
        for (int k = 0; k < 8; k++) {
            Object p = paths[k];
            double ax = get(p,"ax"), ay = get(p,"ay"), az = get(p,"az"), bx = get(p,"bx"), by = get(p,"by"), bz = get(p,"bz");
            int count = Math.max(1, (int) Math.ceil(Math.hypot(Math.hypot(bx-ax,bz-az),by-ay)));
            int radius = (int) Math.ceil(get(p,"radius")), height = (int) Math.ceil(get(p,"height"));
            for (int i = 0; i <= count; i++) {
                double t = i / (double) count;
                int cx = (int) Math.round(ax + (bx-ax)*t), cy = (int) Math.round(ay + (by-ay)*t), cz = (int) Math.round(az + (bz-az)*t);
                for (int dx=-radius; dx<=radius; dx++) for (int dz=-radius; dz<=radius; dz++) for (int dy=-height; dy<=height; dy++) {
                    int x=cx+dx, y=cy+dy, z=cz+dz;
                    if (!(boolean) carved.invoke(network, (double)x, (double)y, (double)z)) continue;
                    long key = (long)x << 32 | (z & 0xffffffffL);
                    ColumnProfile c = columns.computeIfAbsent(key, unused -> s.column(x,z));
                    if (!TerrainSections.Material.kind(c.material(y)).solid()) air.add(new Voxel(x,y,z));
                }
            }
        }
        Object a=paths[0], b=paths[7];
        Voxel start = new Voxel((int)Math.round(get(a,"ax")),(int)Math.round(get(a,"ay")),(int)Math.round(get(a,"az")));
        Voxel end = new Voxel((int)Math.round(get(b,"bx")),(int)Math.round(get(b,"by")),(int)Math.round(get(b,"bz")));
        var queue = new ArrayDeque<Voxel>(); if (!air.remove(start)) return false; queue.add(start);
        int[][] directions = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
        while (!queue.isEmpty()) {
            Voxel p=queue.remove(); if (p.equals(end)) return true;
            for (int[] d:directions) { Voxel next=new Voxel(p.x+d[0],p.y+d[1],p.z+d[2]); if (air.remove(next)) queue.add(next); }
        }
        return false;
    }
    static void unfolded(TerrainSections s, Object[] paths, Path out) throws Exception {
        int bottom=(int)get(paths[7],"by")-16, top=(int)get(paths[0],"ay")+16, n=384;
        BufferedImage im=new BufferedImage(n,top-bottom,BufferedImage.TYPE_INT_RGB);
        for(int i=0;i<n;i++) {
            double at=i*8.0/(n-1); int k=Math.min(7,(int)at); double t=at-k; Object p=paths[k];
            int x=(int)Math.round(get(p,"ax")+(get(p,"bx")-get(p,"ax"))*t);
            int z=(int)Math.round(get(p,"az")+(get(p,"bz")-get(p,"az"))*t); ColumnProfile c=s.column(x,z);
            for(int y=bottom;y<top;y++) im.setRGB(i,top-1-y,colour(c.material(y)));
        }
        ImageIO.write(im,"png",out.toFile());
    }
    public static void main(String[] args) throws Exception {
        long seed = Long.parseLong(args[0]); Path out = Path.of(args[1]); Files.createDirectories(out);
        var t = new TectonicTerrain(seed, SEA, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2), 4);
        var climate = new ClimateModel(t, SEA); var s = new TerrainSections(t, climate, SEA); Hydrology hydro = t.hydrology();
        var result = new StringBuilder("{\"seed\":\"" + seed + "\",");
        Class<?> karst = Class.forName("net.github.claraworlddom.serilis.common.world.tectonic.KarstNetwork");
        Method build = karst.getDeclaredMethod("build", TectonicTerrain.class, Geology.class, int.class, int.class, double.class); build.setAccessible(true);
        Field passages = karst.getDeclaredField("passages"); passages.setAccessible(true);
        int searched = 0, found = 0, checked = 0, solidCentres = 0, fissureSolid = 0, fissureSamples = 0, disconnected = 0;
        String first = "null";
        for (int i = 0; i < 512; i++) {
            int cx = i % 32 * 2 - 32, cz = i / 32 * 2 - 16; searched++;
            double rain = climate.humidity((cx + 0.5) * 512, (cz + 0.5) * 512);
            Object network = build.invoke(null, t, s.geology(), cx, cz, rain);
            Object[] paths = (Object[]) passages.get(network);
            if (paths.length == 0) continue;
            found++;
            if (!connected(s, network, paths)) disconnected++;
            for (int pathIndex = 0; pathIndex < paths.length; pathIndex++) {
                Object p = paths[pathIndex];
                double ax = get(p, "ax"), az = get(p, "az"), ay = get(p, "ay");
                double bx = get(p, "bx"), bz = get(p, "bz"), by = get(p, "by");
                int count = Math.max(1, (int) Math.ceil(Math.hypot(bx - ax, bz - az)));
                for (int j = 0; j <= count; j++) {
                    double f = j / (double) count;
                    ColumnProfile c = s.column((int) Math.round(ax + (bx - ax) * f), (int) Math.round(az + (bz - az) * f));
                    int y = (int) Math.round(ay + (by - ay) * f);
                    if (y <= c.height()) {
                        boolean solid = TerrainSections.Material.kind(c.material(y)).solid();
                        if (pathIndex < 8) { checked++; if (solid) solidCentres++; }
                        else { fissureSamples++; if (solid) fissureSolid++; }
                    }
                }
            }
            if (found == 1) {
                Object a = paths[0], b = paths[7];
                first = String.format(Locale.ROOT, "{\"regionX\":%d,\"regionZ\":%d,\"inletX\":%.2f,\"inletZ\":%.2f,\"outletX\":%.2f,\"outletZ\":%.2f}",
                        cx, cz, get(a, "ax"), get(a, "az"), get(b, "bx"), get(b, "bz"));
                section(s, out.resolve("karst-section.png"), get(a, "ax"), get(a, "az"), get(b, "bx"), get(b, "bz"),
                        (int) get(b, "by") - 32, (int) get(a, "ay") + 32, false);
                map(s, out.resolve("karst-plan.png"), (int) get(a, "ax"), (int) get(a, "az"));
                unfolded(s, paths, out.resolve("karst-unfolded.png"));
            }
            if (found == 3) break;
        }
        result.append("\"karstRegionsSearched\":").append(searched).append(",\"karstSystemsFound\":").append(found)
                .append(",\"karstCentreSamples\":").append(checked).append(",\"karstSolidCentreSamples\":").append(solidCentres)
                .append(",\"fissureSamples\":").append(fissureSamples).append(",\"fissureSolidCentreSamples\":").append(fissureSolid)
                .append(",\"disconnectedKarstTrunks\":").append(disconnected)
                .append(",\"firstKarst\":").append(first).append(',');
        Field coursesField = Hydrology.class.getDeclaredField("courses"); coursesField.setAccessible(true);
        Object[] courses = (Object[]) coursesField.get(hydro);
        Method catchment = Hydrology.class.getDeclaredMethod("catchment", int.class, int.class, int.class); catchment.setAccessible(true);
        int regions = 0, branches = 0, wetSamples = 0, sideSamples = 0;
        for (int i = 0; i < courses.length && regions < 8; i++) {
            if (courses[i] == null) continue;
            var drainage = (RegionalDrainage) catchment.invoke(hydro, i, 0, 0);
            if (drainage.branches().isEmpty()) continue;
            regions++; branches += drainage.branches().size();
            for (var b : drainage.branches()) {
                int x = (int) Math.round(b.ax()), z = (int) Math.round(b.az()); var c = s.column(x, z);
                sideSamples++; if (c.hasWater()) wetSamples++;
            }
            if (regions == 1) {
                var b = drainage.branches().get(0);
                map(s, out.resolve("tributary-plan.png"), (int) b.ax(), (int) b.az());
            }
        }
        result.append("\"tributaryRegions\":").append(regions).append(",\"tributaryBranches\":").append(branches)
                .append(",\"tributaryHeadSamples\":").append(sideSamples).append(",\"tributaryWetHeadSamples\":").append(wetSamples).append(',');
        int coasts = 0; String coast = "null", chalkCoast = "null"; boolean hardFound = false, chalkFound = false;
        for (int z = -7168; z <= 7168 && !(hardFound && chalkFound); z += 512) {
            double previous = hydro.oceanWeight(-16256, z);
            for (int x = -16000; x < 16300; x += 256) {
                double weight = hydro.oceanWeight(x, z);
                if ((weight >= 0.5) != (previous >= 0.5)) {
                    double a = x - 256, b = x;
                    for (int k = 0; k < 14; k++) {
                        double m = (a + b) / 2;
                        if ((hydro.oceanWeight(m, z) >= 0.5) == (previous >= 0.5)) a = m; else b = m;
                    }
                    double shore = (a + b) / 2;
                    double dx = hydro.oceanWeight(shore + 8, z) - hydro.oceanWeight(shore - 8, z);
                    double dz = hydro.oceanWeight(shore, z + 8) - hydro.oceanWeight(shore, z - 8);
                    double length = Math.hypot(dx, dz); if (length < 1e-8) continue;
                    dx /= length; dz /= length;
                    int px = (int) Math.round(shore - dx * 27), pz = (int) Math.round(z - dz * 27);
                    ColumnProfile p = s.column(px, pz);
                    if (p.height() > 76 && p.material(63) == TerrainSections.Material.AIR.id()) {
                        boolean chalk = p.rockAt(63) == RockType.CHALK.ordinal();
                        if ((chalk && !chalkFound) || (!chalk && !hardFound)) {
                            coasts++; String site = String.format(Locale.ROOT, "{\"x\":%d,\"z\":%d,\"height\":%d,\"rock\":\"%s\"}", px, pz, p.height(), RockType.byIndex(p.rockAt(63)));
                            String prefix = chalk ? "chalk-coast" : "coast";
                            if (chalk) { chalkFound = true; chalkCoast = site; } else { hardFound = true; coast = site; }
                            section(s, out.resolve(prefix + "-section.png"), shore - dx * 128, z - dz * 128, shore + dx * 128, z + dz * 128, 32, Math.max(180, p.height() + 32), false);
                            map(s, out.resolve(prefix + "-plan.png"), px, pz);
                        }
                    }
                }
                previous = weight;
            }
        }
        section(s, out.resolve("formation-section.png"), 472, -2386, 856, -2386, -1024, 350, true);
        result.append("\"coastNotchFound\":").append(coasts > 0).append(",\"firstCoast\":").append(coast)
                .append(",\"chalkCoast\":").append(chalkCoast).append('}');
        Files.writeString(out.resolve("metrics.json"), result); System.out.println(result);
    }
}
