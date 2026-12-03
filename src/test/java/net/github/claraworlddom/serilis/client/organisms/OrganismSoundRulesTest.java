package net.github.claraworlddom.serilis.client.organisms;

import net.github.claraworlddom.serilis.client.organisms.OrganismSoundRules.Budget;
import net.github.claraworlddom.serilis.client.organisms.OrganismSoundRules.Kind;
import net.github.claraworlddom.serilis.client.organisms.OrganismSoundRules.Nearest;
import net.github.claraworlddom.serilis.client.organisms.OrganismSoundRules.Voices;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Comparator;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class OrganismSoundRulesTest {
    @Test
    void sizeSetsLoudnessPitchAndRange() {
        float[] sizes = {0.05f, 0.1f, 0.15f, 0.3f, 0.5f, 0.8f, 1.2f};
        for (int k = 1; k < sizes.length; k++) {
            assertTrue(OrganismSoundRules.gain(sizes[k]) >= OrganismSoundRules.gain(sizes[k - 1]), "bigger is louder");
            assertTrue(OrganismSoundRules.pitch(sizes[k]) <= OrganismSoundRules.pitch(sizes[k - 1]), "bigger is lower");
            assertTrue(OrganismSoundRules.range(sizes[k]) > OrganismSoundRules.range(sizes[k - 1]), "bigger carries farther");
        }
        for (float s : sizes) {
            assertTrue(OrganismSoundRules.pitch(s) >= 0.5f && OrganismSoundRules.pitch(s) <= 2f, "within Minecraft's pitch range");
            assertTrue(OrganismSoundRules.gain(s) <= 0.8f);
        }
        assertTrue(OrganismSoundRules.pitch(0.1f) > 1.3f && OrganismSoundRules.pitch(0.8f) < 0.75f);
        assertTrue(OrganismSoundRules.range(0.15f) < 4.5f, "a founder blob is heard from a few blocks: " + OrganismSoundRules.range(0.15f));
        assertTrue(OrganismSoundRules.range(0.8f) > 10f);
    }

    @Test
    void volumeFadesWithDistanceAndStaysSubtle() {
        float last = Float.MAX_VALUE;
        for (float d = 0; d < 6; d += 0.25f) {
            float v = OrganismSoundRules.volume(Kind.STROKE, 0.15f, d, 1, 1);
            assertTrue(v <= last, "fades with distance");
            last = v;
        }
        assertEquals(0, OrganismSoundRules.volume(Kind.STROKE, 0.15f, OrganismSoundRules.range(0.15f) + 0.01f, 1, 1));
        assertEquals(0, OrganismSoundRules.volume(Kind.CILIA, 0.15f, 5, 1, 1), "small ones are silent five blocks off");
        assertTrue(OrganismSoundRules.volume(Kind.STROKE, 0.8f, 5, 1, 1) > 0.2f, "a big one is heard there");
        // subtle: a founder's cilia right beside the player are a whisper next to a vanilla sound at 1
        assertTrue(OrganismSoundRules.volume(Kind.CILIA, 0.15f, 1, 1, 1) < 0.1f);
        assertTrue(OrganismSoundRules.volume(Kind.STROKE, 0.4f, 2, 1, 1) > OrganismSoundRules.volume(Kind.STROKE, 0.2f, 2, 1, 1));
        assertEquals(2 * OrganismSoundRules.volume(Kind.STROKE, 0.3f, 2, 0.5f, 1), OrganismSoundRules.volume(Kind.STROKE, 0.3f, 2, 0.5f, 2), 1e-6);
        assertEquals(0, OrganismSoundRules.volume(Kind.STROKE, 0.3f, 2, 1, 0), "volume setting 0 silences");
    }

    @Test
    void characteristicsChooseTheTimbre() {
        assertEquals(Kind.STROKE, OrganismSoundRules.strokeKind(false, 1));
        assertEquals(Kind.STROKE_SOFT, OrganismSoundRules.strokeKind(true, 1));
        assertEquals(Kind.RIPPLE, OrganismSoundRules.strokeKind(false, 32), "many units ripple");
        assertTrue(OrganismSoundRules.clicks(true, false));
        assertFalse(OrganismSoundRules.clicks(true, true), "jelly round a skeleton doesn't click");
        assertFalse(OrganismSoundRules.clicks(false, false));
        assertTrue(OrganismSoundRules.timbrePitch(true, false) < 1 && OrganismSoundRules.timbrePitch(false, true) > 1);
    }

    @Test
    void nearestMatchesASortAndRespectsTheRange() {
        SplittableRandom r = new SplittableRandom(5);
        int n = 3000;
        double[] xyz = new double[n * 3];
        for (int i = 0; i < xyz.length; i++) xyz[i] = r.nextDouble(-40, 40);
        Nearest nearest = new Nearest(64);
        for (int k : new int[]{1, 7, 24, 64, 100}) {
            int got = nearest.select(xyz, n, 1, 2, 3, 14, k);
            Integer[] expected = IntStream.range(0, n).boxed().filter(i -> d2(xyz, i) <= 14 * 14)
                    .sorted(Comparator.comparingDouble(i -> d2(xyz, i))).limit(Math.min(k, 64)).toArray(Integer[]::new);
            assertEquals(expected.length, got, "k " + k);
            for (int j = 0; j < got; j++) assertEquals(d2(xyz, expected[j]), nearest.distance2[j], 1e-3, "nearest first, k " + k);
        }
        assertEquals(0, nearest.select(xyz, n, 1000, 0, 0, 14, 24), "none in range");
        assertEquals(0, nearest.select(xyz, 0, 0, 0, 0, 14, 24));
    }

    private static double d2(double[] xyz, int i) {
        double dx = xyz[i * 3] - 1, dy = xyz[i * 3 + 1] - 2, dz = xyz[i * 3 + 2] - 3;
        return dx * dx + dy * dy + dz * dz;
    }

    @Test
    void budgetCapsConcurrentAndPerTickSounds() {
        Budget b = new Budget(8, 3);
        b.setCap(4);
        assertTrue(b.tryStart(0, 10));
        assertTrue(b.tryStart(0, 10));
        assertTrue(b.tryStart(0, 10));
        assertFalse(b.tryStart(0, 10), "three a tick");
        assertTrue(b.tryStart(1, 10));
        assertFalse(b.tryStart(1, 10), "four at once");
        assertEquals(4, b.playing(5));
        assertTrue(b.tryStart(10, 5), "a place frees when a sound ends");
        assertTrue(b.tryStart(10, 5));
        assertTrue(b.tryStart(10, 5));
        assertFalse(b.tryStart(10, 5), "the one started at tick 1 still plays");
        assertTrue(b.tryStart(11, 5));
        b.clear();
        assertEquals(0, b.playing(11));
    }

    @Test
    void voicesKeepStateAndCooldownsPerOrganism() {
        Voices v = new Voices(3);
        int a = v.slot(100, 0), b = v.slot(200, 0);
        assertNotEquals(a, b);
        assertEquals(a, v.slot(100, 4), "the same organism keeps its place");
        v.slot(300, 8);
        v.slot(100, 12);
        int d = v.slot(400, 12);
        assertEquals(b, d, "the least recently seen gives up its place");
        assertEquals(-1, v.find(200, 0));
        v.cool(a, Kind.SQUELCH, 12, 40);
        assertFalse(v.ready(a, Kind.SQUELCH, 51));
        assertTrue(v.ready(a, Kind.SQUELCH, 52));
        // a stroke: once as a contraction starts, however long it lasts, after a second's quiet; not on the first look
        int[] pattern = {1, 1, 0, 0, 0, 0, 0, 1, 1, 0, 1, 0, 0, 0, 0, 0, 1};
        boolean[] at = new boolean[pattern.length];
        int strokes = 0;
        for (int k = 0; k < pattern.length; k++) if (at[k] = v.stroke(a, pattern[k] == 1)) strokes++;
        assertEquals(2, strokes, Arrays.toString(at));
        assertTrue(at[7] && at[16], "a wave of contractions close together is one stroke");
        assertTrue(OrganismSoundRules.strokeIntensity(2) < OrganismSoundRules.strokeIntensity(9));
    }
}
