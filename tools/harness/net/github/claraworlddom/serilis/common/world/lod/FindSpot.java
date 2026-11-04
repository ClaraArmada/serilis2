package net.github.claraworlddom.serilis.common.world.lod;

import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;

/** Lists temperate spots with high relief within a few km (land, mountains in view). */
public class FindSpot {
    public static void main(String[] a) {
        TectonicTerrain t = new TectonicTerrain(6349830439679693665L, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0), 4.0, 1);
        for (int z = -2000; z <= 2000; z += 1000) {
            for (int x = -14000; x < 14000; x += 2000) {
                int h = t.lodColumnAt(x, z)[0];
                int max = h;
                for (int k = 1; k <= 8; k++) max = Math.max(max, t.lodColumnAt(x, z - k * 300)[0]);
                if (h > 70 && max > h + 150) System.out.println(x + " " + z + " h=" + h + " maxNorth=" + max);
            }
        }
    }
}
