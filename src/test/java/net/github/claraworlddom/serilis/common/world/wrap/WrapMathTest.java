package net.github.claraworlddom.serilis.common.world.wrap;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class WrapMathTest {
    private static final int W = 32768;

    @Test
    void wrapLandsInCanonicalRange() {
        Random random = new Random(3);
        for (int i = 0; i < 10000; i++) {
            int x = random.nextInt(10 * W) - 5 * W;
            int c = WrapMath.wrap(x, W);
            assertFalse(WrapMath.outside(c, W), x + " -> " + c);
            assertEquals(0, Math.floorMod(x - c, W));
            double d = x + random.nextDouble();
            double cd = WrapMath.wrap(d, W);
            assertFalse(WrapMath.outside(cd, W), d + " -> " + cd);
            assertEquals(0, Math.floorMod(Math.round(d - cd), W));
        }
        assertEquals(-W / 2, WrapMath.wrap(W / 2, W));
        assertEquals(W / 2 - 1, WrapMath.wrap(-W / 2 - 1, W));
    }

    @Test
    void nearestCopyIsWithinHalfAPeriod() {
        Random random = new Random(4);
        for (int i = 0; i < 10000; i++) {
            double x = random.nextDouble() * 20 * W - 10 * W, ref = random.nextDouble() * 20 * W - 10 * W;
            double n = WrapMath.nearest(x, ref, W);
            assertTrue(Math.abs(n - ref) <= W / 2.0 + 1e-6, "nearest " + n + " to " + ref);
            assertEquals(0, Math.floorMod(Math.round(n - x), W));
            int cx = random.nextInt(20000) - 10000, refChunk = random.nextInt(20000) - 10000;
            int nc = WrapMath.nearestChunk(cx, refChunk, W);
            assertTrue(Math.abs(nc - refChunk) <= (W >> 4) / 2, "chunk " + nc + " to " + refChunk);
            assertEquals(0, Math.floorMod(nc - cx, W >> 4));
        }
    }

    @Test
    void deltaTakesTheShortWayRound() {
        assertEquals(2, WrapMath.delta(W / 2 - 1, -W / 2 + 1, W), 1e-9);
        assertEquals(-2, WrapMath.delta(-W / 2 + 1, W / 2 - 1, W), 1e-9);
        assertEquals(100, WrapMath.delta(0, 100, W), 1e-9);
        assertEquals(100, WrapMath.delta(0, 100, 0), 1e-9);
    }
}
