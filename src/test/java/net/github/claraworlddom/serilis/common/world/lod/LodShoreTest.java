package net.github.claraworlddom.serilis.common.world.lod;

import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Distant terrain at shores (4 December 2026): sand flush with the sea isn't drowned by the smooth mesh's water, and a
 * stromatolite reaching the surface isn't read as ice.
 */
class LodShoreTest {
    /** Water at level 62 has its surface at 62.75; a flush sand cell's top is 63, the channel floor's 62. */
    @Test
    void isolatedReliefIsBoundedButAPlaneIsUnchanged() {
        assertEquals(320, LodMesher.filteredHeight(320, 320, 16));
        assertEquals(108, LodMesher.filteredHeight(320, 100, 16));
        assertEquals(92, LodMesher.filteredHeight(20, 100, 16));
        assertTrue(LodTile.BORDER >= 2);
    }

    @Test
    void flushDryGroundStaysAboveTheWater() {
        double surface = 62 + 1 - 1 / 4.0, average = (62 + 63) / 2.0;
        assertTrue(average < surface, "the plain average drowns the shore");
        assertEquals(63, LodMesher.shore(average, 62, 0.75), 1e-9, "three quarters dry: a quarter block above the surface");
        assertTrue(LodMesher.shore(average, 62, 0.5) > surface, "half dry: just above the surface");
        assertTrue(LodMesher.shore(average, 62, 0.5) < 63, "half dry: not up on the top");
        assertTrue(LodMesher.shore(average, 62, 0.4) < surface && LodMesher.shore(average, 62, 0.6) > surface,
                "the coastline lies where half the land is dry");
        assertTrue(LodMesher.shore(average, 62, 0.55) < LodMesher.shore(average, 62, 0.7), "more dry land, higher shore");
        assertEquals(average, LodMesher.shore(average, 62, 0.25), 1e-9, "mostly wet: the average, already under water");
        assertEquals(64.5, LodMesher.shore(64.5, 62, 0.75), 1e-9, "higher ground is left alone");
    }

    /** Sampled shares are kept, and a cell without one counts as all dry or all wet. */
    @Test
    void dryShares() {
        LodColumns c = new LodColumns(3);
        int dry = LodColumns.cell(0, 0), wet = LodColumns.cell(1, 0), shore = LodColumns.cell(2, 0);
        for (int at : new int[]{dry, wet, shore}) c.addSpan(at, 61, LodColumns.DEEP, 1, 1, LodColumns.SKY);
        c.setWater(wet, 62, 0);
        c.setDryShare(shore, 0.6);
        assertEquals(1, c.dryShare(dry), 1e-9);
        assertEquals(0, c.dryShare(wet), 1e-9);
        assertEquals(0.6, c.dryShare(shore), 0.005);
        c.clear(shore);
        assertEquals(1, c.dryShare(shore), 1e-9, "cleared: unknown again");
    }

    @Test
    void stromatolitesAreNotIce() {
        assertFalse(TerrainLodSampler.frozenSurface(Material.DEPOSIT.with(Deposit.STROMATOLITE.ordinal())));
        assertFalse(TerrainLodSampler.frozenSurface(Material.DEPOSIT.with(Deposit.FOSSIL_STROMATOLITE.ordinal())));
        assertTrue(TerrainLodSampler.frozenSurface(Material.ICE.id()));
        assertTrue(TerrainLodSampler.frozenSurface(Material.PACKED_ICE.id()));
        assertTrue(TerrainLodSampler.frozenSurface(Material.FIRN.id()));
        assertTrue(TerrainLodSampler.stromatolite(Material.DEPOSIT.with(Deposit.STROMATOLITE.ordinal())));
    }
}
