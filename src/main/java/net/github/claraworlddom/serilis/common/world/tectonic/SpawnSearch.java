package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.function.BiPredicate;

/** Bounded coarse-to-local spawn search: Earth-sized oceans must not cause billions of 256-block probes. */
public final class SpawnSearch {
    private SpawnSearch() {}
    public record Point(int x, int z) {}

    public static Point find(WorldShape shape, BiPredicate<Integer,Integer> suitable) {
        int extent = shape.bounded() ? Math.max(shape.width(), shape.height()) : 32768;
        int step = Math.max(256, (int) Math.ceil(extent / 128.0 / 16) * 16);
        int rings = Math.min(64, (extent / 2 + step - 1) / step);
        Point found = null;
        search: for (int ring=0;ring<=rings;ring++) {
            for(int x=-ring;x<=ring;x++) for(int z=-ring;z<=ring;z++) {
                if(Math.max(Math.abs(x),Math.abs(z))!=ring) continue;
                int bx=x*step,bz=z*step;
                if(shape.contains(bx,bz) && suitable.test(bx,bz)) { found=new Point(bx,bz); break search; }
            }
        }
        if(found==null) return null;
        // Retain the known safe candidate while seeking closer safe ground at progressively finer scales.
        for(int local=step/2;local>=256;local/=2) {
            Point best=found;
            for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++) {
                int bx=found.x+x*local,bz=found.z+z*local;
                if((double)bx*bx+(double)bz*bz >= (double)best.x*best.x+(double)best.z*best.z) continue;
                if(shape.contains(bx,bz) && suitable.test(bx,bz)) best=new Point(bx,bz);
            }
            found=best;
        }
        return found;
    }
}
