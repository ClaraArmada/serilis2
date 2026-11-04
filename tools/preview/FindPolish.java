import net.github.claraworlddom.serilis.common.world.tectonic.*;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import java.util.*;

/** Bounded search for actual generated river, lake, evaporite, ore and cave scenes. FindPolish terrainSeed [samples] */
public class FindPolish {
    public static void main(String[] args) {
        long seed = Long.parseLong(args[0]);
        int samples = args.length > 1 ? Integer.parseInt(args[1]) : 4096;
        TectonicTerrain t = new TectonicTerrain(seed, 63,
                new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2), 4, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        Hydrology h = t.hydrology();
        Map<String, String> found = new TreeMap<>();
        float[][] courses = h.segments();
        double flow = 0;
        for (int i = 8; i < courses.length; i += 16) {
            float[] c = courses[i];
            int x = Math.round((c[0] + c[2]) / 2), z = Math.round((c[1] + c[3]) / 2);
            int[] p = t.columnAt(x, z);
            if (p[1] > Math.max(p[0], 62) && c[4] > flow) {
                flow = c[4];
                found.put("river", x + "," + z + " ground=" + p[0] + " water=" + p[1] + " flow=" + flow);
            }
        }
        // Sample routing-cell centres: corners dilute an isolated lake's bilinear weight to at most 1/4.
        for (int z = -8128; z < 8192; z += 128) for (int x = -16320; x < 16384; x += 128) {
            if (!found.containsKey("lake") && h.waterBody(x, z, true, 0) == Hydrology.WaterBody.LAKE) {
                int[] p = t.columnAt(x, z);
                if (p[1] > p[0]) found.put("lake", x + "," + z + " ground=" + p[0] + " water=" + p[1]);
            }
            if (!found.containsKey("playa") && h.waterBody(x, z, false, Double.NEGATIVE_INFINITY) == Hydrology.WaterBody.PLAYA) {
                ColumnProfile p = ts.column(x, z);
                int material = p.surfaceMaterial();
                if (TerrainSections.Material.kind(material) == TerrainSections.Material.ROCK
                        && TerrainSections.Material.variant(material) == RockType.ROCK_SALT.ordinal()) {
                    found.put("playa", x + "," + z + " height=" + p.height());
                }
            }
        }
        Random random = new Random(20261025);
        for (int i = 0; i < samples; i++) {
            int x = random.nextInt(32000) - 16000, z = random.nextInt(14000) - 7000;
            TectonicTerrain.GeoSetting setting = t.geoSetting(x, z);
            if (setting.region() == TectonicTerrain.RegionType.DEEP_SEA) continue;
            ColumnProfile p = ts.column(x, z);
            int surface = p.surfaceMaterial();
            if (TerrainSections.Material.kind(surface) == TerrainSections.Material.SNOW && p.height() > 300) {
                found.putIfAbsent("snow", x + "," + z + " height=" + p.height());
            }
            for (int y = p.height() - 20; y >= p.height() - 400; y -= 4) {
                RockType rock = RockType.byIndex(p.rockAt(y));
                if (rock == RockType.PORPHYRY_COPPER || rock == RockType.BANDED_IRON) {
                    found.putIfAbsent(rock.id(), x + "," + z + " surface=" + p.height() + " oreY=" + y);
                }
                if (rock.soluble() && TerrainSections.Material.kind(p.material(y)) == TerrainSections.Material.AIR) {
                    found.putIfAbsent("cave", x + "," + z + " surface=" + p.height() + " caveY=" + y);
                }
            }
            if (found.containsKey("porphyry_copper") && found.containsKey("banded_iron") && found.containsKey("cave") && found.containsKey("snow")) break;
        }
        System.out.println("terrainSeed=" + seed + " geologySampleBudget=" + samples);
        found.forEach((key, value) -> System.out.println(key + ": " + value));
    }
}
