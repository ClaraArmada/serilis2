package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Revision 7 (boulders, ore-bearing rocks, gossans, nodules, stromatolites): only from revision 7, findable,
 * consistent between whole chunks and single columns, and placed where the geology says.
 */
class SurfaceGeologyTest {
    private static TerrainSections revision7;

    static synchronized TerrainSections revision7() {
        if (revision7 == null) {
            TectonicTerrain terrain = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, 7);
            revision7 = new TerrainSections(terrain, new ClimateModel(terrain, TestWorlds.SEA_LEVEL), TestWorlds.SEA_LEVEL);
        }
        return revision7;
    }

    private static FeatureFinder.Found first(FeatureFinder.Feature feature) {
        List<FeatureFinder.Found> found = revision7().finder().find(feature, 0, 0, 30000, 1);
        assertFalse(found.isEmpty(), "no " + feature.id() + " on the test planet");
        return found.getFirst();
    }

    @Test
    void onlyRevisionsSevenAndEightHaveSurfaceGeology() {
        for (int revision = 0; revision <= 6; revision++) {
            assertFalse(new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, revision).hasSurfaceGeology(), "revision " + revision);
        }
        assertTrue(revision7().terrain().hasSurfaceGeology());
        TectonicTerrain deep = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, 8);
        assertTrue(deep.hasSurfaceGeology() && deep.deepBasement() && deep.hasVolcanism());
    }

    /** Every feature is findable, and whole chunks agree with single columns where it is. */
    @Test
    void featuresExistAndChunksMatchColumns() {
        TerrainSections sections = revision7();
        for (FeatureFinder.Feature feature : List.of(FeatureFinder.Feature.TOR, FeatureFinder.Feature.KIMBERLITE_PIPE, FeatureFinder.Feature.PEGMATITE,
                FeatureFinder.Feature.MASSIVE_SULFIDE, FeatureFinder.Feature.NODULE_FIELD, FeatureFinder.Feature.STROMATOLITES,
                FeatureFinder.Feature.ANCIENT_STROMATOLITES)) {
            FeatureFinder.Found f = first(feature);
            int sx = Math.floorDiv(f.x(), 16), sz = Math.floorDiv(f.z(), 16);
            TerrainSections.Footprint footprint = sections.footprint(sx, sz);
            for (int lx = 0; lx < 16; lx += 3) {
                for (int lz = 0; lz < 16; lz += 3) {
                    ColumnProfile alone = sections.column(sx * 16 + lx, sz * 16 + lz), inChunk = footprint.column(lx, lz);
                    for (int y = alone.height() - 140; y <= alone.topNonAirY() + 2; y++) {
                        assertEquals(alone.material(y), inChunk.material(y), feature.id() + " at " + (sx * 16 + lx) + ", " + y + ", " + (sz * 16 + lz));
                    }
                }
            }
        }
    }

    /** A tor's stones stand on granite ground, above the surface, made of granite. */
    @Test
    void torsAreGraniteStonesAboveTheGround() {
        TerrainSections sections = revision7();
        FeatureFinder.Found tor = first(FeatureFinder.Feature.TOR);
        int stones = 0;
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                ColumnProfile p = sections.column(tor.x() + dx, tor.z() + dz);
                for (int y = p.height() + 1; y <= p.height() + 14; y++) {
                    int m = p.material(y);
                    if (Material.kind(m) == Material.ROCK) {
                        assertEquals(RockType.GRANITE.ordinal(), Material.variant(m));
                        stones++;
                    }
                }
            }
        }
        assertTrue(stones > 20, "a tor of " + stones + " blocks");
    }

    /** Fossil stromatolites lie only in the ancient dolomite; living ones grow no higher than just above the water. */
    @Test
    void stromatolitesStayWhereTheyBelong() {
        TerrainSections sections = revision7();
        FeatureFinder.Found reef = first(FeatureFinder.Feature.ANCIENT_STROMATOLITES);
        int fossil = 0;
        for (int dx = -40; dx <= 40; dx += 2) {
            for (int dz = -40; dz <= 40; dz += 2) {
                ColumnProfile p = sections.column(reef.x() + dx, reef.z() + dz);
                for (int y = p.height() - 120; y <= p.height(); y++) {
                    if (p.material(y) != Material.DEPOSIT.with(Deposit.FOSSIL_STROMATOLITE.ordinal())) continue;
                    fossil++;
                    assertEquals(RockType.DOLOMITE.ordinal(), p.strata().rockAt(y), "fossil reef outside dolomite");
                    assertEquals(Geology.ANCIENT_ORDER, Formation.order(p.strata().formationAt(y)), "fossil reef in young dolomite");
                }
            }
        }
        assertTrue(fossil > 0, "no fossil stromatolites near " + reef);
        FeatureFinder.Found lagoon = revision7().finder().find(FeatureFinder.Feature.STROMATOLITES, 0, 0, 30000, 4).stream()
                .filter(f -> f.note().contains("lagoon")).findFirst().orElseThrow();
        int living = 0;
        for (int dx = -30; dx <= 30; dx++) {
            for (int dz = -30; dz <= 30; dz++) {
                ColumnProfile p = sections.column(lagoon.x() + dx, lagoon.z() + dz);
                for (int y = p.height(); y <= p.height() + 8; y++) {
                    if (p.material(y) != Material.DEPOSIT.with(Deposit.STROMATOLITE.ordinal())) continue;
                    living++;
                    assertTrue(p.hasWater() && y <= p.waterLevel() + 1, "living stromatolite out of the water at " + y);
                }
            }
        }
        assertTrue(living > 0, "no living stromatolites in the lagoon at " + lagoon);
    }
}
