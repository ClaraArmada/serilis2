package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WaterBoundaryTest {
    @Test void pondUsesTerrainShorelineAndRejectsABankBreachedAfterCoarseSampling() {
        java.util.function.DoubleBinaryOperator bowl=(x,z)->100+Math.min(12,0.01*((x-64)*(x-64)+(z-64)*(z-64)));
        var closed=new SmallLakeGrid(0,0,128,128,bowl,0.8,bowl);
        assertEquals(112,closed.level(64,64)); assertEquals(112,closed.level(68,68));
        // A narrow outlet absent from the flood's coarse nodes invalidates the retained level.
        var breached=new SmallLakeGrid(0,0,128,128,bowl,0.8,
                (x,z)->Math.abs(x-64)<0.5&&z<64?90:bowl.applyAsDouble(x,z));
        assertTrue(Double.isNaN(breached.level(64,64)));
        assertTrue(Double.isNaN(breached.level(68,68)),"validation must not depend on query order");
    }

    @Test void oversizedCoarseCellsDoNotAllocatePlanetSizedPondChecks() {
        var oversized=new SmallLakeGrid(0,0,156250,156250,(x,z)->{fail("oversized pond sampled terrain");return 0;},0.8);
        assertTrue(Double.isNaN(oversized.level(78000,78000)));
    }
    @Test void partialWaveCutFootprintReceivesSeaWaterWithoutRequiringBarePlatformClassification() {
        var mixed = new CoastalLandforms.Sample(-5, 1, 0, RockType.LIMESTONE, 1, 0.5, 12);
        assertTrue(CoastalLandforms.marineOpening(mixed, 61, 63));
        assertFalse(CoastalLandforms.marineOpening(mixed, 62, 63));
        assertFalse(CoastalLandforms.marineOpening(new CoastalLandforms.Sample(-80,1,0,RockType.LIMESTONE),61,63));
        assertFalse(CoastalLandforms.marineOpening(new CoastalLandforms.Sample(-5,1,0,RockType.CLAYSTONE),61,63));
    }

    @Test void riverMouthMeetsSeaPlaneContinuouslyAndReleasesItsConstraintInland() {
        assertEquals(62, CoastalLandforms.riverHead(new CoastalLandforms.Sample(40,1,0,RockType.LIMESTONE),63));
        assertEquals(62, CoastalLandforms.riverHead(new CoastalLandforms.Sample(0,1,0,RockType.LIMESTONE),63));
        double previous = 62;
        for (int distance=1;distance<=64;distance++) {
            double head=CoastalLandforms.riverHead(new CoastalLandforms.Sample(-distance,1,0,RockType.LIMESTONE),63);
            assertTrue(head>previous); assertTrue(head-previous<1);previous=head;
        }
        assertTrue(CoastalLandforms.riverHead(new CoastalLandforms.Sample(-4096,0,0,RockType.LIMESTONE),63)>2031);
    }

    @Test void newlyDryShorelineGetsAtMostOneBlockOfBevelAndNoTallRetainingWall() {
        int[] dry={68,TectonicTerrain.NO_WATER};
        assertArrayEquals(new int[]{69,TectonicTerrain.NO_WATER},TectonicTerrain.shoreBevel(dry,new int[]{66,69}));
        assertSame(dry,TectonicTerrain.shoreBevel(dry,new int[]{60,75}));
        assertSame(dry,TectonicTerrain.shoreBevel(dry,new int[]{68,TectonicTerrain.NO_WATER}));
        int[] wet={66,69}; assertSame(wet,TectonicTerrain.shoreBevel(wet,new int[]{66,70}));
    }

    @Test void pinnedRiverMouthAndCoastHaveNoUnsupportedDryEdgesOrHeadJumpsBeyondBedDescent() {
        var terrain = new TectonicTerrain(42,63,TestWorlds.PLANET,4);
        for (int[] site:new int[][]{{-13446,-756},{-13438,-795},{1216,-7145}}) {
            int minX=Math.floorDiv(site[0],16)*16,minZ=Math.floorDiv(site[1],16)*16;
            var c=terrain.chunkColumns(minX,minZ);
            for(int x=0;x<16;x++)for(int z=0;z<16;z++){
                int i=x*16+z,h=c.heights()[i],w=c.waterLevels()[i];if(w<=h)continue;
                for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
                    int[] n=terrain.columnAt(minX+x+d[0],minZ+z+d[1]);
                    if(n[1]<=n[0])assertTrue(w<=n[0],"unsupported dry edge at "+(minX+x)+","+(minZ+z));
                    else assertTrue(w-n[1]<=Math.max(0,h-n[0])+1,"mouth water level stops above its continuation");
                }
            }
            for(int k=-1;k<=16;k++)for(int side:new int[]{-1,16}){
                assertEquals(terrain.heightAt(minX+k,minZ+side),c.ringHeights()[(k+1)*18+side+1]);
                assertEquals(terrain.heightAt(minX+side,minZ+k),c.ringHeights()[(side+1)*18+k+1]);
            }
        }
    }

    @Test void erodedInlandPondBoundaryDoesNotRetainItsOldUnsupportedWaterCurtain() {
        var terrain=TestWorlds.planet().terrain();
        for(int z=-3370;z<=-3345;z++)for(int x=10182;x<=10200;x++){
            int[] c=terrain.columnAt(x,z);if(c[1]<=c[0])continue;
            for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
                int[] n=terrain.columnAt(x+d[0],z+d[1]);
                if(n[1]<=n[0])assertTrue(c[1]<=n[0],"uncontained pond edge at "+x+","+z);
            }
        }
    }
}
