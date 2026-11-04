import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.util.*;

/** Bounded actual-column survey; sample counts are diagnostics, not calibrated natural deposit/cave frequencies. */
public class RealismSurvey {
    public static void main(String[] args) {
        long seed = Long.parseLong(args[0]);
        int budget = args.length > 1 ? Integer.parseInt(args[1]) : 1024;
        var terrain = new TectonicTerrain(seed, 63,
                new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2), 4, 1);
        var climate = new ClimateModel(terrain, 63);
        var sections = new TerrainSections(terrain, climate, 63);
        var random = new Random(20261025);
        float[] mouth = null;
        for (float[] segment : terrain.hydrology().segments()) {
            int x = Math.round((segment[0] + segment[2]) / 2), z = Math.round((segment[1] + segment[3]) / 2);
            double base = terrain.baseHeight(x, z);
            if (base < 62 || base > 80) continue;
            int[] c = terrain.columnAt(x, z);
            if (c[1] >= 62 && c[1] < 69 && c[1] > c[0] && (mouth == null || segment[4] > mouth[4])) mouth = segment;
        }
        if (mouth != null) System.out.printf("mouth: x=%.0f z=%.0f flow=%.2f%n",
                (mouth[0] + mouth[2]) / 2, (mouth[1] + mouth[3]) / 2, mouth[4]);
        var occurrences = new TreeMap<String, Integer>();
        var examples = new TreeMap<String, String>();
        int sampled = 0, air = 0, soluble = 0, largestRun = 0;
        for (int i = 0; i < budget; i++) {
            int x = random.nextInt(32000) - 16000, z = random.nextInt(14000) - 7000;
            if (terrain.baseHeight(x, z) < 63) continue;
            ColumnProfile column = sections.column(x, z);
            sampled++;
            var seen = new HashSet<String>();
            int run = 0;
            for (int y = column.height() - 20; y >= Math.max(-1024, column.height() - 2000); y--) {
                RockType rock = RockType.byIndex(column.rockAt(y));
                if (rock == RockType.COAL || rock == RockType.ANTHRACITE || rock == RockType.GRAPHITE
                        || rock == RockType.BANDED_IRON || rock == RockType.PORPHYRY_COPPER) {
                    seen.add(rock.id());
                    examples.putIfAbsent(rock.id(), "x=" + x + " z=" + z + " y=" + y + " surface=" + column.height());
                }
                if (!rock.soluble()) { run = 0; continue; }
                soluble++;
                if (TerrainSections.Material.kind(column.material(y)) == TerrainSections.Material.AIR) {
                    air++; run++; seen.add("caves");
                    if (run > largestRun) {
                        largestRun = run;
                        examples.put("longest_vertical_opening", "x=" + x + " z=" + z + " bottom=" + y
                                + " top=" + (y + run - 1) + " surface=" + column.height() + " humidity=" + climate.humidity(x, z));
                    }
                } else run = 0;
            }
            for (String kind : seen) occurrences.merge(kind, 1, Integer::sum);
        }
        System.out.printf("seed=%d candidateBudget=%d sampledLandColumns=%d solubleVoxels=%d caveAir=%d longestVerticalOpening=%d%n",
                seed, budget, sampled, soluble, air, largestRun);
        occurrences.forEach((kind, count) -> System.out.println(kind + " columns=" + count));
        examples.forEach((kind, place) -> System.out.println(kind + ": " + place));
    }
}
