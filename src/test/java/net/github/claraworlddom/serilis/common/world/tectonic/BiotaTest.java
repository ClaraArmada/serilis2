package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Revision 9 life, and barren worlds (no plants, animals or fungi, nor anything they make). */
class BiotaTest {
    private static TerrainSections alive, barren;

    static synchronized TerrainSections alive() {
        if (alive == null) alive = create(false);
        return alive;
    }

    static synchronized TerrainSections barren() {
        if (barren == null) barren = create(true);
        return barren;
    }

    private static TerrainSections create(boolean barren) {
        TectonicTerrain terrain = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, 9, barren);
        return new TerrainSections(terrain, new ClimateModel(terrain, TestWorlds.SEA_LEVEL), TestWorlds.SEA_LEVEL);
    }

    @Test
    void onlyRevisionsNineAndTenHaveLife() {
        for (int revision = 0; revision <= 8; revision++) {
            assertFalse(new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, revision).hasLife(), "revision " + revision);
        }
        TectonicTerrain deep = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, 10);
        assertTrue(deep.hasLife() && deep.deepBasement() && deep.hasSurfaceGeology() && !deep.barren());
    }

    /** The alive world has its seaweeds, seagrass, sponges and floating mats, and chunks agree with columns there. */
    @Test
    void lifeIsFoundAndChunksMatchColumns() {
        TerrainSections sections = alive();
        for (FeatureFinder.Feature feature : List.of(FeatureFinder.Feature.KELP_FOREST, FeatureFinder.Feature.SEAGRASS_MEADOW,
                FeatureFinder.Feature.SEAWEED, FeatureFinder.Feature.FLOATING_ALGAE)) {
            List<FeatureFinder.Found> found = sections.finder().find(feature, 0, 0, 4000, 1);
            assertFalse(found.isEmpty(), "no " + feature.id() + " within 4000 blocks");
            FeatureFinder.Found f = found.getFirst();
            int sx = Math.floorDiv(f.x(), 16), sz = Math.floorDiv(f.z(), 16);
            TerrainSections.Footprint footprint = sections.footprint(sx, sz);
            int life = 0;
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    ColumnProfile alone = sections.column(sx * 16 + lx, sz * 16 + lz), inChunk = footprint.column(lx, lz);
                    for (int y = alone.height() - 4; y <= Math.max(alone.height(), alone.waterLevel()) + 2; y++) {
                        assertEquals(alone.material(y), inChunk.material(y), feature.id() + " at " + (sx * 16 + lx) + ", " + y);
                        if (Material.kind(alone.material(y)) == Material.LIFE) life++;
                    }
                }
            }
            assertTrue(life > 0, "no living blocks in the chunk of " + f);
        }
    }

    /** A barren world holds none of what plants and animals make, and none of them. */
    @Test
    void barrenWorldsHaveNoPlantsAnimalsOrTheirRocks() {
        TerrainSections sections = barren();
        int land = 0;
        for (int i = 0; i < 500; i++) {
            int x = (int) (i * 7919L % 32768) - 16384, z = (int) (i * 104729L % 15000) - 7500;
            ColumnProfile p = sections.column(sections.terrain().shape().canonicalX(x), z);
            if (!p.onMap()) continue;
            for (int y = p.height() - 250; y <= p.height() + 20; y += (y < p.height() - 6 ? 2 : 1)) {
                int m = p.material(y);
                Material kind = Material.kind(m);
                if (kind == Material.ROCK) {
                    RockType rock = RockType.byIndex(Material.variant(m));
                    assertFalse(rock == RockType.LIMESTONE || rock == RockType.CHALK || rock == RockType.COAL || rock == RockType.ANTHRACITE
                            || rock == RockType.GRAPHITE, rock + " in a barren world at " + x + " " + y + " " + z);
                    if (rock == RockType.CHERT) assertEquals(Geology.ANCIENT_ORDER, Formation.order(p.strata().formationAt(y)), "young chert");
                }
                if (kind == Material.LIFE) assertTrue(Organism.values()[Material.variant(m) >> 1].barrenAllowed(), "a plant or animal in a barren world");
                if (kind == Material.SOIL && !p.hasWater() && y >= p.height() - 4) fail("soil on barren land at " + x + " " + y + " " + z);
            }
            if (!p.hasWater()) land++;
        }
        assertTrue(land > 40, "too little land sampled");
        for (FeatureFinder.Feature feature : List.of(FeatureFinder.Feature.SEAGRASS_MEADOW, FeatureFinder.Feature.SEA_SPONGES, FeatureFinder.Feature.MOSS)) {
            assertTrue(sections.finder().find(feature, 0, 0, 4000, 1).isEmpty(), feature.id() + " found in a barren world");
        }
        assertFalse(sections.finder().find(FeatureFinder.Feature.MICROBIAL_CRUST, 0, 0, 6000, 1).isEmpty(), "no microbial crust in a barren world");
    }

    /** The same world alive still has its limestone (the barren mapping is the barren world's alone). */
    @Test
    void aliveWorldsKeepTheirLimestone() {
        TerrainSections sections = alive();
        boolean limestone = false;
        for (int i = 0; i < 600 && !limestone; i++) {
            int x = (int) (i * 7919L % 32768) - 16384, z = (int) (i * 104729L % 15000) - 7500;
            Strata strata = sections.geology().column(sections.terrain().shape().canonicalX(x), z, 60);
            for (int y = -300; y <= 60 && !limestone; y += 3) limestone = strata.rockAt(y) == RockType.LIMESTONE.ordinal();
        }
        assertTrue(limestone);
    }
}
