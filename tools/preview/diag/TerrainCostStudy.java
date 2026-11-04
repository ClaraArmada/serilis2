import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.nio.file.*;
import java.util.*;

/** Cold footprints then complete cached-footprint lookups, not a frame-time or warmed-rebuild benchmark.
 * Args: seed outFile x z */
public class TerrainCostStudy {
    public static void main(String[] args) throws Exception {
        long seed = Long.parseLong(args[0]); int cx = Integer.parseInt(args[2]), cz = Integer.parseInt(args[3]);
        TectonicTerrain t = new TectonicTerrain(seed, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2), 4);
        TerrainSections s = new TerrainSections(t, new ClimateModel(t, 63), 63);
        long init = System.nanoTime(); t.hydrology(); double startup = (System.nanoTime() - init) / 1e9;
        double[][] times = new double[2][16]; int checksum = 0;
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < 16; i++) {
            long start = System.nanoTime();
            var f = s.footprint(Math.floorDiv(cx, 16) + i % 4, Math.floorDiv(cz, 16) + i / 4);
            checksum += f.column(i % 16, i % 16).surfaceMaterial();
            times[pass][i] = (System.nanoTime() - start) / 1e6;
        }
        Arrays.sort(times[0]); Arrays.sort(times[1]);
        String result = String.format(Locale.ROOT,
                "{\"seed\":\"%d\",\"x\":%d,\"z\":%d,\"footprintsPerPass\":16,\"startupSeconds\":%.4f,\"coldLocalMedianMs\":%.4f,\"coldLocalMaxMs\":%.4f,\"warmLocalMedianMs\":%.4f,\"warmLocalMaxMs\":%.4f,\"checksum\":%d}",
                seed, cx, cz, startup, times[0][8], times[0][15], times[1][8], times[1][15], checksum);
        Path out = Path.of(args[1]); Files.createDirectories(out.getParent()); Files.writeString(out, result); System.out.println(result);
    }
}
