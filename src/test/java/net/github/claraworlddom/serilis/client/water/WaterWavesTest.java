package net.github.claraworlddom.serilis.client.water;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaterWavesTest {
    @Test
    void heightsTileAcrossTheEdges() {
        for (int size : new int[]{64, 128}) {
            WaterWaves waves = new WaterWaves(size, 4, 7, 1L);
            for (double[] wind : new double[][]{{0, 0}, {12, 5}, {-20, 3}}) {
                waves.setWind(wind[0], wind[1]);
                float[] h = waves.heights(7.3);
                double inner = 0, edge = 0;
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size - 1; x++) inner += Math.abs(h[y * size + x + 1] - h[y * size + x]);
                    edge += Math.abs(h[y * size] - h[y * size + size - 1]);
                }
                inner /= size * (size - 1);
                edge /= size;
                // the step across the seam is like any other step between neighbours
                assertTrue(edge < inner * 1.6, "seam step " + edge + " vs " + inner + " at size " + size);
                double vInner = 0, vEdge = 0;
                for (int x = 0; x < size; x++) {
                    for (int y = 0; y < size - 1; y++) vInner += Math.abs(h[(y + 1) * size + x] - h[y * size + x]);
                    vEdge += Math.abs(h[x] - h[(size - 1) * size + x]);
                }
                assertTrue(vEdge / size < vInner / (size * (size - 1)) * 1.6);
            }
        }
    }

    @Test
    void heightsAreNormalised() {
        WaterWaves waves = new WaterWaves(128, 4, 7, 2L);
        waves.setWind(10, 0);
        float[] h = waves.heights(3);
        double sum = 0, sum2 = 0;
        for (float v : h) {
            sum += v;
            sum2 += v * v;
        }
        double mean = sum / h.length, rms = Math.sqrt(sum2 / h.length - mean * mean);
        assertEquals(0, mean, 0.05);
        assertEquals(1, rms, 0.2);
    }

    @Test
    void pixelsStayInRangeAndNearVanillaWater() {
        WaterWaves waves = new WaterWaves(128, 4, 7, 3L);
        int[] px = new int[128 * 128];
        for (double u : new double[]{0, 4, 8, 15, 25, 40}) {
            for (double strength : new double[]{0, 1, 2}) {
                waves.setWind(u * 0.6, u * -0.8, strength);
                waves.render(11, px);
                double grey = 0, alpha = 0;
                for (int p : px) {
                    int a = p >>> 24, r = p >> 16 & 0xFF, g = p >> 8 & 0xFF, b = p & 0xFF;
                    assertEquals(r, g);
                    assertEquals(g, b);
                    assertTrue(a >= 150 && a <= 255, "alpha " + a);
                    grey += g;
                    alpha += a;
                }
                grey /= px.length;
                alpha /= px.length;
                // vanilla water: grey 177 on average, alpha 180; the biome tint and translucency must still read
                assertTrue(grey > 140 && grey < 215, "mean grey " + grey + " at " + u + " m/s");
                assertTrue(alpha > 170 && alpha < 215, "mean alpha " + alpha + " at " + u + " m/s");
            }
        }
    }

    @Test
    void foamGrowsWithWindAndIsAbsentInACalm() {
        WaterWaves waves = new WaterWaves(128, 4, 7, 4L);
        double last = -1;
        for (double u = 0; u <= 30; u += 3) {
            waves.setWind(u, 0);
            assertTrue(waves.foamCover() >= last);
            last = waves.foamCover();
        }
        waves.setWind(0, 0);
        assertEquals(0, waves.foamCover(), 1e-6);
        assertTrue(last > 0.05);
        // whitecaps: about 1% at 10 m/s (Monahan and O'Muircheartaigh), drawn twice that
        waves.setWind(10, 0);
        assertEquals(0.02, waves.foamCover(), 0.008);
    }

    @Test
    void wavesLineUpAcrossTheWind() {
        // crests lie across the wind: heights change faster along the wind than across it
        int size = 128;
        WaterWaves waves = new WaterWaves(size, 4, 7, 5L);
        for (boolean alongX : new boolean[]{true, false}) {
            waves.setWind(alongX ? 15 : 0, alongX ? 0 : 15);
            float[] h = waves.heights(2);
            double dx = 0, dz = 0;
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++) {
                    float v = h[y * size + x];
                    dx += Math.abs(h[y * size + (x + 1) % size] - v);
                    dz += Math.abs(h[((y + 1) % size) * size + x] - v);
                }
            double ratio = alongX ? dx / dz : dz / dx;
            assertTrue(ratio > 1.5, "along/across " + ratio);
        }
        // in a calm the ripples have no preferred direction
        waves.setWind(0, 0);
        float[] h = waves.heights(2);
        double dx = 0, dz = 0;
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                dx += Math.abs(h[y * size + (x + 1) % size] - h[y * size + x]);
                dz += Math.abs(h[((y + 1) % size) * size + x] - h[y * size + x]);
            }
        assertTrue(dx / dz < 1.6 && dz / dx < 1.6);
    }

    @Test
    void wavesMove() {
        WaterWaves waves = new WaterWaves(64, 4, 5, 6L);
        waves.setWind(8, 0);
        float[] a = waves.heights(1).clone();
        float[] b = waves.heights(1.05);
        double diff = 0;
        for (int i = 0; i < a.length; i++) diff += Math.abs(a[i] - b[i]);
        assertTrue(diff / a.length > 0.01);
        assertEquals(1.2815, WaterWaves.inverseNormalTail(0.1), 0.002);
    }
}
