package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Generation cost regression check: {@code ./gradlew perfTest}. Not part of {@code test}, because timings depend on
 * the machine and its load. Measures routing startup, cold chunk footprints (the chunk generation path), distant-terrain
 * columns and sparse surface profiles for the current and the original generator revision, writes them to
 * {@code build/reports/perf/terrain.properties} and fails when one is more than {@link #TOLERANCE} times its recorded
 * baseline ({@code src/test/resources/perf-baseline.properties}). To accept new costs, copy the report over the baseline.
 */
@Tag("perf")
class TerrainPerformanceTest {
    static final double TOLERANCE = 1.75;
    /** A mountain patch and a coast, so both relief and water paths are measured. */
    static final int[][] PATCHES = {{8704, -512}, {11799, -6033}};

    @Test
    void generationCostsStayNearBaseline() throws IOException {
        Properties results = new Properties();
        // each revision twice, keeping the second pass: the first also pays for JIT warm-up
        for (int revision : new int[]{1, TectonicTerrain.LATEST_REVISION - 1, 1, TectonicTerrain.LATEST_REVISION - 1}) {
            measure(revision, results);
        }
        Path out = Path.of("build/reports/perf/terrain.properties");
        Files.createDirectories(out.getParent());
        try (var writer = Files.newBufferedWriter(out)) {
            results.store(writer, "terrain generation costs; copy to src/test/resources/perf-baseline.properties to accept");
        }
        Properties baseline = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/perf-baseline.properties")) {
            if (in == null) {
                System.out.println("no baseline recorded; results in " + out.toAbsolutePath());
                return;
            }
            baseline.load(in);
        }
        List<String> regressions = new ArrayList<>();
        for (String key : results.stringPropertyNames().stream().sorted().toList()) {
            double now = Double.parseDouble(results.getProperty(key));
            String recorded = baseline.getProperty(key);
            String line = String.format(Locale.ROOT, "%-34s %10.3f", key, now);
            if (recorded != null) {
                double before = Double.parseDouble(recorded);
                line += String.format(Locale.ROOT, "  baseline %10.3f  (%.2fx)", before, now / before);
                if (now > before * TOLERANCE) regressions.add(line);
            }
            System.out.println(line);
        }
        assertTrue(regressions.isEmpty(), "slower than " + TOLERANCE + "x baseline:\n" + String.join("\n", regressions));
    }

    private static void measure(int revision, Properties results) {
        String prefix = "r" + revision + ".";
        long start = System.nanoTime();
        TectonicTerrain terrain = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, revision);
        terrain.hydrology();
        results.setProperty(prefix + "routingStartupSeconds", fmt((System.nanoTime() - start) / 1e9));
        TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, TestWorlds.SEA_LEVEL), TestWorlds.SEA_LEVEL);

        // cold footprints: 4x4 adjacent chunks per patch, each timed separately (median and slowest)
        double[] footprints = new double[16 * PATCHES.length];
        int k = 0, checksum = 0;
        for (int[] patch : PATCHES) {
            for (int i = 0; i < 16; i++) {
                long t0 = System.nanoTime();
                var footprint = sections.footprint(Math.floorDiv(patch[0], 16) + i % 4, Math.floorDiv(patch[1], 16) + i / 4);
                footprints[k++] = (System.nanoTime() - t0) / 1e6;
                checksum += footprint.column(i, 15 - i).height();
            }
        }
        Arrays.sort(footprints);
        results.setProperty(prefix + "footprintMedianMs", fmt(footprints[footprints.length / 2]));
        results.setProperty(prefix + "footprintMaxMs", fmt(footprints[footprints.length - 1]));

        // distant terrain: sparse columns across the planet
        int n = 1500;
        start = System.nanoTime();
        for (int i = 0; i < n; i++) {
            checksum += terrain.lodColumnAt(-16000 + (i * 7919L % 32000), -8000 + (i * 104729L % 16000))[0];
        }
        results.setProperty(prefix + "lodColumnMicros", fmt((System.nanoTime() - start) / 1e3 / n));

        // sparse surface profiles (the far-tile material path)
        n = 400;
        start = System.nanoTime();
        for (int i = 0; i < n; i++) {
            double x = -16000 + (i * 6151L % 32000), z = -8000 + (i * 3571L % 16000);
            int[] c = terrain.lodColumnAt(x, z);
            checksum += sections.profile(x, z, c[0], c[1], 64).surfaceMaterial();
        }
        results.setProperty(prefix + "sparseProfileMicros", fmt((System.nanoTime() - start) / 1e3 / n));
        System.out.println("revision " + revision + " checksum " + checksum);
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.4f", v);
    }
}
