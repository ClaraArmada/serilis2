package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorldShapeTest {
    private static final WorldShape PLANET = TestWorlds.PLANET;

    @Test
    void periodicCellsTileThePlanet() {
        for (double cell : new double[]{40, 80, 160, 320, 640, 384, 1000, 150}) {
            double adjusted = PLANET.periodicCell(cell);
            double count = PLANET.width() / adjusted;
            assertEquals(Math.round(count), count, 1e-9, "cell " + cell);
            assertTrue(Math.abs(adjusted - cell) <= cell / 2, "cell " + cell + " moved to " + adjusted);
            int cells = (int) Math.round(count);
            for (int c = -3; c < 3; c++) assertEquals(PLANET.wrapCellX(c, adjusted), PLANET.wrapCellX(c + cells, adjusted));
        }
    }

    @Test
    void canonicalXStaysOnTheMap() {
        for (int x = -100000; x < 100000; x += 997) {
            int c = PLANET.canonicalX(x);
            assertTrue(c >= -PLANET.width() / 2 && c < PLANET.width() / 2, "x " + x + " -> " + c);
            assertEquals(0, Math.floorMod(x - c, PLANET.width()));
        }
    }

    @Test
    void flatMapsDoNotWrap() {
        WorldShape flat = new WorldShape(WorldShape.Projection.FLAT, 8192, 1);
        assertFalse(flat.wrapsX());
        assertEquals(123.0, flat.periodicCell(123));
        assertEquals(70000, flat.canonicalX(70000));
    }
}
