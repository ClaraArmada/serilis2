package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Revision 13+ stromatolites ({@link TectonicTerrain#REV_STROMATOLITE_RANGE}): reefs as common as the fossil record
 * has them in each period (Tonian most, Early Ediacaran patchy, Cenozoic rare), and living heads only in standing
 * water, never above the water or on the swash of sand flats.
 */
class StromatoliteRangeTest {
    private static final int LIVING = Material.DEPOSIT.with(Deposit.STROMATOLITE.ordinal());
    private static final Map<Period, TerrainSections> WORLDS = new EnumMap<>(Period.class);

    static synchronized TerrainSections world(Period period) {
        return WORLDS.computeIfAbsent(period, p -> {
            TectonicTerrain terrain = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1,
                    TectonicTerrain.REV_STROMATOLITE_RANGE, p);
            return new TerrainSections(terrain, new ClimateModel(terrain, TestWorlds.SEA_LEVEL), TestWorlds.SEA_LEVEL);
        });
    }

    /** Living head columns among shallow (2-5 deep) sea columns sampled across the planet, and checks every head. */
    private static double headShare(Period period) {
        TerrainSections sections = world(period);
        TectonicTerrain t = sections.terrain();
        int shallow = 0, heads = 0;
        for (int i = 0; shallow < 2500 && i < 400_000; i++) {
            int x = (int) (i * 7919L % 32000) - 16000, z = (int) (i * 104729L % 15000) - 7500;
            int[] c = t.lodColumnAt(x, z);
            if (c[1] <= c[0] + 1 || c[1] - c[0] > 5) continue;
            // a small patch, so reefs (heads a few blocks apart) are sampled fairly
            for (int dz = 0; dz < 4; dz++) for (int dx = 0; dx < 4; dx++) {
                ColumnProfile p = sections.column(x + dx * 2, z + dz * 2);
                if (!p.hasWater() || p.waterLevel() - p.height() > 5) continue;
                shallow++;
                if (p.material(p.height() + 1) == LIVING) heads++;
                assertHeadsInWater(p, period + " at " + (x + dx * 2) + ", " + (z + dz * 2));
            }
        }
        assertTrue(shallow > 1000, "too few shallow columns sampled: " + shallow);
        return heads / (double) shallow;
    }

    static void assertHeadsInWater(ColumnProfile p, String where) {
        for (int y = p.height() + 1; y <= p.height() + 8; y++) {
            if (p.material(y) != LIVING) continue;
            assertTrue(p.hasWater(), "living head on dry ground " + where);
            int depth = p.waterLevel() - p.height();
            assertTrue(depth >= SurfaceGeology.MIN_REEF_DEPTH, "living head on a floor " + depth + " deep " + where);
            assertTrue(y <= p.waterLevel() + (depth >= SurfaceGeology.EMERGENT_DEPTH ? 1 : 0), "living head above the water " + where);
        }
    }

    @Test
    void clottedReefsAreNewWorldEdiacaranPatches() {
        for (Period period : Period.values()) {
            org.junit.jupiter.api.Assertions.assertFalse(SurfaceGeology.thrombolite(14, period, 0.5));
            org.junit.jupiter.api.Assertions.assertEquals(period == Period.EARLY_EDIACARAN,
                    SurfaceGeology.thrombolite(15, period, 0.5));
            org.junit.jupiter.api.Assertions.assertFalse(SurfaceGeology.thrombolite(16, period, -0.5));
        }
    }

    @Test
    void reefsFollowThePeriod() {
        double tonian = headShare(Period.TONIAN), ediacaran = headShare(Period.EARLY_EDIACARAN), cenozoic = headShare(Period.CENOZOIC);
        String shares = String.format("heads per shallow column: Tonian %.4f, Early Ediacaran %.4f, Cenozoic %.4f", tonian, ediacaran, cenozoic);
        System.out.println(shares);
        assertTrue(tonian > 1.5 * ediacaran, shares);
        assertTrue(ediacaran > 2 * cenozoic, shares);
        assertTrue(ediacaran > 0.005 && ediacaran < 0.08, "Early Ediacaran reefs should be patchy: " + shares);
        assertTrue(cenozoic < 0.012, "Cenozoic reefs should be rare relicts: " + shares);
    }

    @Test
    void periodsAndRevisions() {
        assertEquals(Period.Reefs.WIDESPREAD, Period.TONIAN.stromatoliteReefs());
        assertEquals(Period.Reefs.PATCHY, Period.EARLY_EDIACARAN.stromatoliteReefs());
        assertEquals(Period.Reefs.RELICT, Period.CENOZOIC.stromatoliteReefs());
        for (int r = 0; r < TectonicTerrain.REV_STROMATOLITE_RANGE; r++) {
            assertFalse(new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, r).periodStromatolites(), "revision " + r);
        }
        assertTrue(world(Period.CENOZOIC).terrain().periodStromatolites());
    }

    /** The finder only reports reefs that generate: each found site has living heads near it. */
    @Test
    void foundReefsHaveHeads() {
        TerrainSections sections = world(Period.EARLY_EDIACARAN);
        var found = sections.finder().find(FeatureFinder.Feature.STROMATOLITES, 0, 0, 12000, 2);
        assertFalse(found.isEmpty(), "no Early Ediacaran reefs on the test planet");
        for (FeatureFinder.Found f : found) {
            int heads = 0;
            for (int dz = -24; dz <= 24; dz++) for (int dx = -24; dx <= 24; dx++) {
                ColumnProfile p = sections.column(f.x() + dx, f.z() + dz);
                if (p.material(p.height() + 1) == LIVING) heads++;
                assertHeadsInWater(p, "near " + f);
            }
            assertTrue(heads > 0, "no heads near " + f);
        }
    }
}
