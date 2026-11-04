package net.github.claraworlddom.serilis.common.world.lod;

import net.github.claraworlddom.serilis.common.world.tectonic.*;
import org.junit.jupiter.api.Test;
import java.util.concurrent.CancellationException;
import static org.junit.jupiter.api.Assertions.*;

class LodSamplerTest {
    @Test void wrappingTilesOutsideTheCanonicalMapStillContainTerrainAtSeveralDetailLevels() {
        var t=new TectonicTerrain(42,63,WorldShape.planet(4128),4,0,0);
        var s=new TerrainSections(t,new ClimateModel(t,63),63);
        var sampler=new TerrainLodSampler(s,i->i);
        for(int level:new int[]{0,2,5}) {
            var columns=new LodColumns(level);
            sampler.fill(columns,LodTile.tileOf(4128/2+256,level),0);
            for(int z=0;z<LodTile.CELLS;z++)for(int x=0;x<LodTile.CELLS;x++)
                assertTrue(columns.spans(LodColumns.cell(x,z))>0,"missing terrain across non-tile-aligned planet seam");
        }
    }

    @Test void cancellationStopsBeforeStartingAHeightOrMaterialRow() {
        var t=new TectonicTerrain(42,63,WorldShape.planet(32768),4);
        var s=new TerrainSections(t,new ClimateModel(t,63),63);
        var sampler=new TerrainLodSampler(s,i->i);
        assertThrows(CancellationException.class,()->sampler.fill(new LodColumns(0),0,0,()->true));
        assertThrows(CancellationException.class,()->sampler.fill(new LodColumns(6),0,0,()->true));
    }
}
