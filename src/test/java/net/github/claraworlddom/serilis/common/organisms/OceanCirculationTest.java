package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OceanCirculationTest {
    private static float[] flow(OceanCirculation.Surface sample, double depth, long time) {
        float[] v = new float[3];
        new OceanCirculation(sample).at(0, 0, depth, time, v, null);
        return v;
    }

    @Test void windAndOffshoreUpwelling() {
        OceanCirculation.Surface coast = (x,z) -> new OceanCirculation.Site(x < 0 ? 0 : 32, 15, 35, 6, 0, 35);
        assertTrue(flow(coast, 0, 0)[0] > flow(coast, 16, 0)[0]);
        assertTrue(flow(coast, 16, 0)[1] > 0);
        assertEquals(0, flow(coast, 0, 0)[1]);
        assertEquals(0, flow(coast, 32, 0)[1]);
    }

    @Test void tidalRaceAndReversal() {
        OceanCirculation.Surface bay = (x,z) -> new OceanCirculation.Site(z == 0 ? 32 : 0, 15, 35, 0, 0, 0);
        OceanCirculation.Surface sea = (x,z) -> new OceanCirculation.Site(32, 15, 35, 0, 0, 0);
        assertTrue(flow(bay, 0, 3000)[0] > flow(sea, 0, 3000)[0]);
        assertEquals(-flow(bay, 0, 3000)[0], flow(bay, 0, 9000)[0], 1e-6);
    }

    @Test void densityFrontHasReturnFlow() {
        OceanCirculation.Surface front = (x,z) -> new OceanCirculation.Site(32, 15-x/32., 35+x/64., 0, 0, 0);
        assertTrue(flow(front, 0, 0)[0] > 0);
        assertTrue(flow(front, 32, 0)[0] < 0);
    }
}
