package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class PreviewClimateCacheTest {
    @Test void retainsCollidingWorkingSetAndReplacesWithinItsCapacity() {
        var evaluations=new AtomicInteger();
        var cache=new LossyCache<Integer>(4,(x,y,z)->{evaluations.incrementAndGet();return x;},4);
        for(int pass=0;pass<3;pass++)for(int x=0;x<4;x++)assertEquals(x,cache.get(x,0,0));
        assertEquals(4,evaluations.get());
        assertEquals(4,cache.get(4,0,0));
        assertEquals(0,cache.get(0,0,0));assertEquals(6,evaluations.get());
    }
    @Test void cacheSizeAndAssociativityDoNotChangeClimateValues() {
        var terrain=new TectonicTerrain(6349830439679693665L,63,
                new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,32768,2),4,1,1,2);
        var ordinary=new ClimateModel(terrain,63);var preview=new ClimateModel(terrain,63,65536);
        for(int i=0;i<192;i++) {
            int x=Math.floorMod(i*3877,32768)-16384,z=Math.floorMod(i*1993,16384)-8192;
            assertEquals(ordinary.climateAt(x,z,20+i*7),preview.climateAt(x,z,20+i*7));
        }
    }
}
