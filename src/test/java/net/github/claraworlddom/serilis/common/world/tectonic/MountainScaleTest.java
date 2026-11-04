package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MountainScaleTest {
    @Test void hugeWorldSpawnSearchHasBoundedWorkAndKeepsASafeCandidate() {
        int[] probes={0};
        assertNull(SpawnSearch.find(WorldShape.planet(40_000_000),(x,z)->{probes[0]++;return false;}));
        assertTrue(probes[0]<=16641,"unbounded search across a huge ocean");
        var found=SpawnSearch.find(WorldShape.planet(40_000_000),(x,z)->x>1_000_000 && x<4_000_000 && Math.abs(z)<1_000_000);
        assertNotNull(found); assertTrue(found.x()>1_000_000 && found.x()<4_000_000 && Math.abs(found.z())<1_000_000);
    }
    @Test void circumferenceControlBuildsCompleteChunkAlignedPlanets() {
        for(int width : new int[]{4096,32768,65536,40_000_000}) {
            var shape=WorldShape.planet(width);
            assertEquals(width/2,shape.height()); assertTrue(shape.wrapsX());
        }
        for(int width : new int[]{0,4095,32769,40_000_032}) assertThrows(IllegalArgumentException.class,()->WorldShape.planet(width));
    }

    @Test void mountainsBroadenProgressivelyWithoutStretchingBlockDetailOrHeight() {
        double previous=0;
        for(int width : new int[]{32768,65536,131072,1048576,40_000_000}) {
            var scales=WorldScales.forShape(WorldShape.planet(width));
            assertTrue(scales.mountain(340)>previous);
            assertTrue(scales.massif(1100)/scales.mountain(340)>=1100.0/340-1e-8);
            previous=scales.mountain(340);
        }
        var earth=WorldScales.forShape(WorldShape.planet(40_000_000));
        assertTrue(earth.mountain(340)>10_000); assertTrue(earth.massif(1100)>70_000);
        assertEquals(7,TectonicTerrain.DETAIL_SCALE);
        assertEquals(340,WorldScales.forShape(WorldShape.planet(40_000_000),false).mountain(340));
    }

    @Test void referencePlanetRetainsItsPreviousReliefAndRevisionsStaySeamless() {
        var shape=WorldShape.planet(32768);
        var old=new TectonicTerrain(42,63,shape,4,1,1,0);
        var current=new TectonicTerrain(42,63,shape,4,1,1,1);
        for(int i=0;i<24;i++) assertEquals(old.baseHeight(-14000+i*79,5000+i*31),current.baseHeight(-14000+i*79,5000+i*31));
        for(int revision=0;revision<=1;revision++) {
            var earth=new TectonicTerrain(42,63,WorldShape.planet(40_000_000),4,0,0,revision);
            for(int z:new int[]{-4000000,0,3100000}) assertEquals(earth.baseHeight(-20000000,z),earth.baseHeight(20000000,z),1e-5);
        }
    }
}
