package net.github.claraworlddom.serilis.common.world;

import net.github.claraworlddom.serilis.common.world.HeatSolver.Product;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** What quenched melt becomes by how it met the water, and when it bursts ({@link MeltWater}). */
class MeltWaterTest {
    private static final MagmaComposition B = MagmaComposition.BASALTIC, A = MagmaComposition.ANDESITIC;

    @Test
    void gentleBasalticMeltUnderWaterMakesPillows() {
        MeltWater.Outcome o = MeltWater.quench(B, Product.PILLOW, true, false, 3);
        assertEquals(Product.PILLOW, o.product());
        assertEquals(0, o.burstChance(), "pillows form quietly");
        assertEquals(Product.PILLOW, MeltWater.quench(B, Product.PILLOW, true, false, 1).product(), "a block down is enough");
    }

    @Test
    void gentleMeltAtTheSurfaceGetsAGlassyRind() {
        assertEquals(Product.GLASSY, MeltWater.quench(B, Product.PILLOW, true, false, 0).product());
        assertEquals(Product.GLASSY, MeltWater.quench(B, Product.GLASSY, false, false, 0).product(), "and in air");
        assertEquals(Product.GLASSY, MeltWater.quench(B, Product.GLASSY, false, true, 0).product(), "flowing in air too");
    }

    @Test
    void fastMeltShattersAndBurstsOnlyInShallowWater() {
        MeltWater.Outcome shallow = MeltWater.quench(B, Product.PILLOW, true, true, 1);
        assertEquals(Product.HYALOCLASTITE, shallow.product());
        assertEquals(MeltWater.BURST_CHANCE, shallow.burstChance(), 1e-12);
        assertTrue(MeltWater.quench(B, Product.PILLOW, true, true, MeltWater.SHALLOW).burstChance() > 0, "at the shallow limit");
        MeltWater.Outcome deep = MeltWater.quench(B, Product.PILLOW, true, true, MeltWater.SHALLOW + 1);
        assertEquals(Product.HYALOCLASTITE, deep.product(), "deeper, it still shatters");
        assertEquals(0, deep.burstChance(), "but the water's weight holds the steam down");
        // stiffer, cooler andesitic melt bursts half as often
        assertEquals(MeltWater.BURST_CHANCE / 2, MeltWater.quench(A, Product.PILLOW, true, true, 0).burstChance(), 1e-12);
    }

    @Test
    void viscousAndSilicicMeltDontMakePillows() {
        assertEquals(Product.HYALOCLASTITE, MeltWater.quench(A, Product.PILLOW, true, false, 3).product(), "andesite breaks up instead");
        for (MagmaComposition c : new MagmaComposition[]{MagmaComposition.DACITIC, MagmaComposition.RHYOLITIC}) {
            for (boolean flowing : new boolean[]{false, true}) {
                MeltWater.Outcome o = MeltWater.quench(c, Product.OBSIDIAN, true, flowing, 1);
                assertEquals(Product.OBSIDIAN, o.product(), c + " quenches to obsidian");
                assertEquals(0, o.burstChance(), c + " doesn't burst");
            }
        }
    }

    @Test
    void slowCoolingIsUnchanged() {
        for (Product p : new Product[]{Product.EXTRUSIVE, Product.INTRUSIVE}) {
            MeltWater.Outcome o = MeltWater.quench(B, p, true, true, 0);
            assertEquals(p, o.product());
            assertEquals(0, o.burstChance());
        }
    }
}
