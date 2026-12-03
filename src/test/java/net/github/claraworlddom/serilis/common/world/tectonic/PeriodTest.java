package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Geological periods: what each allows, the Early Ediacaran's mats and colder climate, and the old setting's mapping. */
class PeriodTest {
    private static TerrainSections ediacaran;

    static synchronized TerrainSections ediacaran() {
        if (ediacaran == null) {
            TectonicTerrain terrain = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, 9, Period.EARLY_EDIACARAN);
            ediacaran = new TerrainSections(terrain, new ClimateModel(terrain, TestWorlds.SEA_LEVEL), TestWorlds.SEA_LEVEL);
        }
        return ediacaran;
    }

    @Test
    void helpersAndNames() {
        assertFalse(Period.CENOZOIC.barren());
        assertTrue(Period.EARLY_EDIACARAN.barren() && Period.TONIAN.barren());
        assertTrue(Period.EARLY_EDIACARAN.nucleation());
        assertFalse(Period.TONIAN.nucleation() || Period.CENOZOIC.nucleation());
        assertEquals(0, Period.CENOZOIC.temperatureOffset());
        assertEquals(0, Period.TONIAN.temperatureOffset());
        assertTrue(Period.EARLY_EDIACARAN.temperatureOffset() <= -2 && Period.EARLY_EDIACARAN.temperatureOffset() >= -3);
        assertEquals(Period.CENOZOIC, Period.fromBiosphere(false));
        assertEquals(Period.TONIAN, Period.fromBiosphere(true));
        for (Period p : Period.values()) assertEquals(p, Period.byName(p.serializedName()));
        assertThrows(IllegalArgumentException.class, () -> Period.byName("jurassic"));
        // the creation screen's button cycles through all three
        assertEquals(Period.CENOZOIC, Period.CENOZOIC.next().next().next());
        // the old boolean constructor is the Cenozoic or the Tonian
        assertEquals(Period.TONIAN, new TectonicTerrain(1, 63, TestWorlds.PLANET, 4, 1, 1, 9, true).period());
        assertEquals(Period.CENOZOIC, new TectonicTerrain(1, 63, TestWorlds.PLANET, 4, 1, 1, 9).period());
    }

    /** The same climate, a few degrees colder; humidity and wind unchanged. */
    @Test
    void theEarlyEdiacaranIsColder() {
        TectonicTerrain modern = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, 9, Period.CENOZOIC);
        TectonicTerrain early = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, 9, Period.EARLY_EDIACARAN);
        ClimateModel a = new ClimateModel(modern, 63), b = new ClimateModel(early, 63);
        for (int i = 0; i < 50; i++) {
            double x = i * 611 - 15000, z = i * 293 - 7000;
            assertEquals(a.temperature(x, z, 80) + Period.EARLY_EDIACARAN.temperatureOffset(), b.temperature(x, z, 80), 1e-9);
        }
    }

    /** No plants or animals, as in the Tonian, but microbial crusts on more ground and mats in ordinary shallow seas. */
    @Test
    void earlyEdiacaranMatsAndNoPlantsOrAnimals() {
        TerrainSections sections = ediacaran();
        int crustEdiacaran = 0, crustTonian = 0;
        TerrainSections tonian = BiotaTest.barren();
        for (int i = 0; i < 400; i++) {
            int x = (int) (i * 7919L % 30000) - 15000, z = (int) (i * 104729L % 12000) - 6000;
            ColumnProfile p = sections.column(x, z);
            for (int y = p.height() - 2; y <= Math.max(p.height(), p.waterLevel()) + 2; y++) {
                int m = p.material(y);
                if (Material.kind(m) == Material.LIFE) {
                    Organism o = Organism.values()[Material.variant(m) >> 1];
                    assertTrue(o.barrenAllowed(), o + " in the Early Ediacaran");
                    if (o == Organism.MICROBIAL_CRUST) crustEdiacaran++;
                }
                if (Material.kind(m) == Material.SOIL && !p.hasWater() && y >= p.height() - 4) fail("soil at " + x + " " + z);
            }
            ColumnProfile q = tonian.column(x, z);
            if (Material.kind(q.material(q.height() + 1)) == Material.LIFE && Organism.values()[Material.variant(q.material(q.height() + 1)) >> 1] == Organism.MICROBIAL_CRUST)
                crustTonian++;
        }
        assertTrue(crustEdiacaran > crustTonian, "crusts: Early Ediacaran " + crustEdiacaran + ", Tonian " + crustTonian);
        var mats = sections.finder().find(FeatureFinder.Feature.STROMATOLITES, 0, 0, 6000, 3);
        assertTrue(mats.stream().anyMatch(f -> f.note().contains("matground")), "no shallow-sea mats: " + mats);
    }
}
