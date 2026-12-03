package net.github.claraworlddom.serilis.client.organisms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OrganismPaletteTest {
    private static float[] rgba(int c) {
        int v = Integer.reverseBytes(c);
        return new float[]{(v >>> 24 & 255) / 255f, (v >>> 16 & 255) / 255f, (v >>> 8 & 255) / 255f, (v & 255) / 255f};
    }

    @Test
    void naturalColoursAreMutedAndNeverBlueOrMagenta() {
        for (int k = 0; k <= 1000; k++) {
            float[] c = rgba(OrganismPalette.colour(k / 1000f, 0.55f, 0, false));
            float max = Math.max(c[0], Math.max(c[1], c[2])), min = Math.min(c[0], Math.min(c[1], c[2]));
            assertTrue((max - min) / max <= 0.62f, "too saturated at hue " + k / 1000f);
            assertTrue(c[2] <= Math.max(c[0], c[1]), "blue dominates at hue " + k / 1000f);
            assertFalse(c[0] > c[1] + 0.05f && c[2] > c[1] + 0.05f, "magenta at hue " + k / 1000f);
        }
        // diet tint stays in the palette too
        for (float diet : new float[]{-1, 1}) {
            float[] c = rgba(OrganismPalette.colour(0.65f, 0.5f, diet, false));
            assertTrue(c[2] <= Math.max(c[0], c[1]));
        }
    }

    @Test
    void theWholeHueRangeStaysDistinguishable() {
        // no clamping: the ring is continuous (0 and 1 meet) and hues a tenth apart look different
        assertEquals(OrganismPalette.colour(0f, 0.5f, 0, false), OrganismPalette.colour(1f, 0.5f, 0, false));
        for (int k = 0; k < 10; k++) {
            float[] a = rgba(OrganismPalette.colour(k / 10f, 0.5f, 0, false)), b = rgba(OrganismPalette.colour((k + 1) / 10f, 0.5f, 0, false));
            float d = Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
            assertTrue(d > 0.04f, "hues " + k / 10f + " and " + (k + 1) / 10f + " look the same");
        }
    }

    @Test
    void translucencyIsTransparency() {
        assertTrue(rgba(OrganismPalette.colour(0.3f, 0.9f, 0, false))[3] < rgba(OrganismPalette.colour(0.3f, 0.1f, 0, false))[3]);
        assertEquals(1f, rgba(OrganismPalette.lineageColour(0.3f, false))[3], 1e-6);
    }
}
