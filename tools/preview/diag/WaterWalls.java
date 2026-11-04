import net.github.claraworlddom.serilis.common.world.tectonic.*;
import java.util.*;
public class WaterWalls {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        // check whole chunks (the generation path) around rivers, lakes and coasts
        List<int[]> chunks = new ArrayList<>();
        int k = 0;
        for (float[] s : t.hydrology().segments()) if (k++ % 3 == 0) chunks.add(new int[]{Math.floorDiv((int) s[0], 16), Math.floorDiv((int) s[1], 16)});
        Random r = new Random(1);
        for (int i = 0; i < 150; i++) chunks.add(new int[]{r.nextInt(2048) - 1024, r.nextInt(1024) - 512});
        int water = 0, walls = 0, riverLake = 0;
        int maxWall = 0;
        for (int[] c : chunks) {
            // a 3x3 block of footprints, so every interior column has its real neighbours
            TerrainSections.Footprint[][] f = new TerrainSections.Footprint[3][3];
            for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++) f[dx][dz] = ts.footprint(c[0] + dx - 1, c[1] + dz - 1);
            for (int x = 16; x < 32; x++) for (int z = 16; z < 32; z++) {
                ColumnProfile col = f[x / 16][z / 16].column(x % 16, z % 16);
                if (!col.hasWater()) continue;
                water++;
                if (col.waterLevel() > 62) riverLake++;
                int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] d : dirs) {
                    int nx = x + d[0], nz = z + d[1];
                    ColumnProfile n = f[nx / 16][nz / 16].column(nx % 16, nz % 16);
                    if (!n.hasWater() && n.height() < col.waterLevel()) { walls++; maxWall = Math.max(maxWall, col.waterLevel() - n.height()); }
                }
            }
        }
        System.out.printf("%d chunks checked: %d water columns (%d rivers/lakes above sea level), %d exposed water faces over lower dry ground (max %d blocks)%n",
                chunks.size(), water, riverLake, walls, maxWall);
    }
}
