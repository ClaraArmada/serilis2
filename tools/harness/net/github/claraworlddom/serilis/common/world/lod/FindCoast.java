package net.github.claraworlddom.serilis.common.world.lod;

import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;

/** From (x0, z0), walks out in eight directions to the first sea, and prints the shelf profile there. */
public class FindCoast {
    public static void main(String[] a) {
        TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0), 4.0, 1);
        int x0 = Integer.parseInt(a[0]), z0 = Integer.parseInt(a[1]);
        for (int dir = 0; dir < 8; dir++) {
            double ang = dir * Math.PI / 4, dx = Math.cos(ang), dz = Math.sin(ang);
            for (int r = 0; r < 6000; r += 25) {
                int x = (int) (x0 + dx * r), z = (int) (z0 + dz * r);
                int[] c = t.lodColumnAt(x, z);
                if (c[1] == 62) {
                    StringBuilder sb = new StringBuilder();
                    for (int k = 0; k <= 400; k += 50) sb.append(62 - t.lodColumnAt(x + dx * k, z + dz * k)[0]).append(' ');
                    System.out.printf("dir %d: sea at %d,%d (r=%d), depths every 50: %s%n", dir, x, z, r, sb);
                    break;
                }
            }
        }
    }
}
