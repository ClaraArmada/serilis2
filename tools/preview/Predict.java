import net.github.claraworlddom.serilis.common.world.tectonic.*;
public class Predict {
    public static void main(String[] a) {
        TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0), 4.0);
        // find extremes in a 6000-block area around spawn on a 64-block grid
        int bx = 0, bz = 0, best = Integer.MIN_VALUE, lx = 0, lz = 0, low = Integer.MAX_VALUE;
        for (int x = -3000; x <= 3000; x += 64) for (int z = -3000; z <= 3000; z += 64) {
            int h = t.heightAt(x, z);
            if (h > best) { best = h; bx = x; bz = z; }
            if (h < low) { low = h; lx = x; lz = z; }
        }
        // refine the peak locally
        for (int x = bx - 64; x <= bx + 64; x += 2) for (int z = bz - 64; z <= bz + 64; z += 2) { int h = t.heightAt(x, z); if (h > best) { best = h; } }
        System.out.println("peak " + bx + " " + bz + " " + t.heightAt(bx, bz));
        System.out.println("low " + lx + " " + lz + " " + low);
        int[][] cols = {{0, 0}, {2000, 300}, {-2500, 1200}, {bx, bz}, {lx, lz}, {bx + 37, bz - 11}};
        for (int[] c : cols) System.out.println("col " + c[0] + " " + c[1] + " " + t.heightAt(c[0], c[1]));
    }
}
