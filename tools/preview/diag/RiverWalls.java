import net.github.claraworlddom.serilis.common.world.tectonic.*;
public class RiverWalls {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        int walls = 0, floating = 0, columns = 0, segs = 0;
        double maxSlope = 0; String worst = "";
        for (float[] s : t.hydrology().segments()) {
            if (segs++ > 300) break;
            double mx = (s[0] + s[2]) / 2, mz = (s[1] + s[3]) / 2, dx = s[2] - s[0], dz = s[3] - s[1], len = Math.hypot(dx, dz);
            double nx = -dz / len, nz = dx / len; // across the river
            int[] prev = null;
            int[] h = new int[161], w = new int[161];
            for (int k = -80; k <= 80; k++) {
                int[] c = t.columnAt((int) Math.floor(mx + nx * k), (int) Math.floor(mz + nz * k));
                h[k + 80] = c[0]; w[k + 80] = c[1];
            }
            for (int k = 2; k < 159; k++) {
                columns++;
                // floating water: a water column whose neighbour across the river is dry and lower than the water
                for (int d : new int[]{-1, 1}) if (w[k] != TectonicTerrain.NO_WATER && w[k + d] == TectonicTerrain.NO_WATER && h[k + d] < w[k]) floating++;
                if (h[k] - Math.max(h[k - 2], h[k + 2]) > 10) walls++;
                maxSlope = Math.max(maxSlope, Math.abs(h[k + 1] - h[k]));
                if (Math.abs(h[k + 1] - h[k]) == maxSlope && maxSlope > 15) worst = String.format("near %.0f,%.0f step %d (%d -> %d)", mx + nx * (k - 80), mz + nz * (k - 80), (int) maxSlope, h[k], h[k + 1]);
            }
        }
        System.out.printf("%d river cross-sections, %d columns: %d thin walls, %d water columns standing above a dry lower neighbour, steepest step %.0f blocks (%s)%n",
                segs, columns, walls, floating, maxSlope, worst);
    }
}
