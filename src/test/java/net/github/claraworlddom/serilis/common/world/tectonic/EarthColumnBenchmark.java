package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Costs of sampling one column on an Earth-sized planet (the Early Ediacaran play-test world of 4 December 2026, world
 * seed 0x35d8a120381bdfff, revision 12), and how often the cheap distant-view column agrees with the exact one on
 * whether there is sea: {@code ./gradlew perfTest --tests "*EarthColumnBenchmark*"}. Measured then: exact column
 * ~45 ms, cheap ~60 us (agreeing on 298 of 300), climate temperature ~2 us, a humidity cell ~1.5 ms.
 */
@Tag("perf")
class EarthColumnBenchmark {
    static long mix(long z) {
        z = (z ^ z >>> 30) * -4658895280553007687L;
        z = (z ^ z >>> 27) * -7723592293110705685L;
        return z ^ z >>> 31;
    }

    static final class X {
        long lo, hi;
        X(long lo, long hi) { this.lo = lo; this.hi = hi; if ((lo | hi) == 0) { this.lo = -7046029254386353131L; this.hi = 7640891576956012809L; } }
        long next() { long s0 = lo, s1 = hi, r = Long.rotateLeft(s0 + s1, 17) + s0; s1 ^= s0; lo = Long.rotateLeft(s0, 49) ^ s1 ^ s1 << 21; hi = Long.rotateLeft(s1, 28); return r; }
    }

    /** As SLChunkGenerator#terrainSeed: Xoroshiro(worldSeed).forkPositional().fromHashOf("serilis:terrain").forkPositional().at(0,0,0).nextLong(). */
    static long terrainSeed(long worldSeed) {
        long lo = worldSeed ^ 7640891576956012809L, hi = lo + -7046029254386353131L;
        X a = new X(mix(lo), mix(hi));
        long pLo = a.next(), pHi = a.next();
        byte[] md5;
        try { md5 = java.security.MessageDigest.getInstance("MD5").digest("serilis:terrain".getBytes(java.nio.charset.StandardCharsets.UTF_8)); } catch (Exception e) { throw new RuntimeException(e); }
        long hLo = java.nio.ByteBuffer.wrap(md5, 0, 8).getLong(), hHi = java.nio.ByteBuffer.wrap(md5, 8, 8).getLong();
        X b = new X(hLo ^ pLo, hHi ^ pHi);
        long qLo = b.next(), qHi = b.next();
        return new X(0 ^ qLo, qHi).next();
    }

    @Test
    void columnCosts() {
        long seed = terrainSeed(0x35d8a120381bdfffL);
        TectonicTerrain terrain = new TectonicTerrain(seed, 63, WorldShape.planet(40_000_000), 4, 1, 1, 12, Period.EARLY_EDIACARAN);
        ClimateModel climate = new ClimateModel(terrain, 63);
        int n = 300, agree = 0, seaExact = 0;
        long tg = 0, tl = 0, tt = 0, th = 0;
        java.util.Random r = new java.util.Random(1);
        for (int k = 0; k < n; k++) {
            int x = -372344 + r.nextInt(4000), z = 539567 + r.nextInt(4000);
            long a = System.nanoTime();
            int[] g = terrain.groundColumnAt(x, z);
            long b = System.nanoTime();
            int[] l = terrain.lodColumnAt(x, z);
            long c = System.nanoTime();
            climate.temperature(x, z, 70);
            long d = System.nanoTime();
            climate.humidity(x, z);
            long e = System.nanoTime();
            tg += b - a; tl += c - b; tt += d - c; th += e - d;
            boolean se = g[1] > g[0] && g[1] <= 63, sl = l[1] > l[0] && l[1] <= 63;
            if (se) seaExact++;
            if (se == sl) agree++;
        }
        System.out.printf(Locale.ROOT, "earth columns: groundColumnAt %.0f us, lodColumnAt %.0f us, temperature %.1f us, humidity %.0f us; sea %d of %d, lod agrees %d%n",
                tg / 1e3 / n, tl / 1e3 / n, tt / 1e3 / n, th / 1e3 / n, seaExact, n, agree);
    }
}
