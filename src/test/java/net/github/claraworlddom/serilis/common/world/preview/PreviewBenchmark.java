package net.github.claraworlddom.serilis.common.world.preview;

import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * The world creation preview's pipeline, headless: {@code ./gradlew perfTest --tests *PreviewBenchmark*}. Times the
 * terrain setup, the river routing, and the preview's per-pixel sampling (one thread, the first coarse pass of a
 * 256-pixel-wide map: every 8th pixel) at the default planet size, a large one and Earth's.
 */
@Tag("perf")
class PreviewBenchmark {
    static final long SEED = 6349830439679693665L;

    @Test
    void previewTimings() {
        for (int width : new int[]{32768, 262144, 40_000_000}) {
            WorldShape shape = WorldShape.planet(width);
            long t0 = System.nanoTime();
            TectonicTerrain terrain = new TectonicTerrain(SEED, 63, shape, 4, 1, 1, TectonicTerrain.LATEST_REVISION - 1);
            ClimateModel climate = new ClimateModel(terrain, 63, 65536);
            TerrainSections sections = new TerrainSections(terrain, climate, 63, 4096);
            long t1 = System.nanoTime();
            terrain.hydrology();
            long t2 = System.nanoTime();
            int w = 256, h = 128, step = 8;
            PreviewSampler sampler = new PreviewSampler(sections, climate, w, h, width / (double) w);
            long t3 = System.nanoTime();
            int n = 0;
            for (int z = 0; z < h; z += step) for (int x = 0; x < w; x += step) {
                sampler.sample(x, z);
                n++;
            }
            long t4 = System.nanoTime();
            double perPixel = (t4 - t3) / 1e3 / n;
            long d0 = System.nanoTime();
            for (int i = 0; i < 10; i++) terrain.describe((int) sampler.blockX(i * 23 + 3), (int) sampler.blockZ(i * 11 + 5));
            System.out.printf(Locale.ROOT, "PREVIEW width %d: hover description %.1f ms%n", width, (System.nanoTime() - d0) / 1e7);
            System.out.printf(Locale.ROOT, "PREVIEW width %d: setup %.2f s, routing %.2f s, %.0f us/pixel -> coarse pass %.1f s, full map %.0f s on 2 threads%n",
                    width, (t1 - t0) / 1e9, (t2 - t1) / 1e9, perPixel, perPixel * n / 2e6, perPixel * w * h / 2e6);
            System.out.flush();
        }
    }
}
