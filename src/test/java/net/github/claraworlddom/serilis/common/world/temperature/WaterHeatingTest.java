package net.github.claraworlddom.serilis.common.world.temperature;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Water heated and boiled by hot blocks ({@link WaterHeating}). */
class WaterHeatingTest {
    /** Seconds of world time between random ticks of one block at the default tick speed (3). */
    private static final double INTERVAL = 4096.0 / 3 / TemperatureModel.DAY_TICKS * 86400;

    @Test
    void filmBoilingFluxesAreRealistic() {
        // film boiling plus radiation: a few hundred kW/m² from lava and magma
        assertEquals(470e3, WaterHeating.flux(1150), 20e3);
        assertEquals(300e3, WaterHeating.flux(900), 15e3);
        assertTrue(WaterHeating.flux(1150) > WaterHeating.flux(900) && WaterHeating.flux(900) > WaterHeating.flux(700));
        assertEquals(0, WaterHeating.flux(20), 1e-9);
    }

    @Test
    void boilingABlockTakesItsSensibleAndLatentHeat() {
        // a cubic metre at 15 °C: 85 K of heating and 2.26 GJ of vaporisation
        assertEquals(2.61e9, WaterHeating.boilEnergy(15, 1), 0.01e9);
        assertTrue(WaterHeating.boilEnergy(90, 1) < WaterHeating.boilEnergy(10, 1));
    }

    @Test
    void magmaBlocksBoilAPuddleAtABoundedRate() {
        double magma = WaterHeating.boilChance(900, 15, 0, INTERVAL, 1), lava = WaterHeating.boilChance(1150, 15, 0, INTERVAL, 1);
        assertTrue(magma > 0.4 && magma < 0.7, "a magma block boils a puddle off in about two random ticks: " + magma);
        assertTrue(lava > magma && lava <= 1, "lava faster: " + lava);
        assertEquals(0, WaterHeating.boilChance(900, 15, 0, 0, 1), "no random ticks, no boiling");
    }

    @Test
    void deeperWaterBoilsLessAndTheBodyNotAtAll() {
        double prev = 2;
        for (int k = 0; k <= WaterHeating.REACH; k++) {
            double p = WaterHeating.boilChance(900, 15, k, INTERVAL, 1);
            assertTrue(p > 0 && p < prev, "less at " + k + " blocks: " + p);
            prev = p;
        }
        assertEquals(0, WaterHeating.boilChance(1150, 15, WaterHeating.REACH + 1, INTERVAL, 1), "the body of a deep lake or the sea");
    }

    @Test
    void aPlumeIsAtTheBoilAtTheContactAndMixesAwayAbove() {
        assertEquals(WaterHeating.BOILING, WaterHeating.plume(12, 0), 1e-9);
        assertTrue(WaterHeating.plume(12, 1) < 100 && WaterHeating.plume(12, 1) > WaterHeating.plume(12, 3));
        assertTrue(WaterHeating.plume(12, 12) < 14, "far up it is nearly the lake's own temperature");
    }
}
