package net.github.claraworlddom.serilis.common.world.weather;

import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.github.claraworlddom.serilis.common.world.temperature.TemperatureModel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * The atmosphere on real planets (the climate model on the tectonic terrain), headless:
 * {@code ./gradlew perfTest --tests *AtmosphereBenchmark*}. Times sampling the surface and a step at three sizes, and
 * prints what the weather looks like after a game day: how much of the planet has cloud, rain, thunderstorms, and
 * where (sea or land, mountains).
 */
@Tag("perf")
class AtmosphereBenchmark {
    static final long SEED = 6349830439679693665L;

    @Test
    void realPlanets() {
        for (int width : new int[]{8192, 32768, 40_000_000}) {
            long t0 = System.nanoTime();
            TectonicTerrain terrain = new TectonicTerrain(SEED, 63, WorldShape.planet(width), 4, 1, 1, TectonicTerrain.LATEST_REVISION);
            ClimateModel climate = new ClimateModel(terrain, 63);
            Atmosphere.Grid grid = Atmosphere.Grid.forShape(terrain.shape());
            long t1 = System.nanoTime();
            Atmosphere.Surface surface = Atmosphere.Surface.build(grid, 63, Atmosphere.climateSampler(climate, 63));
            long t2 = System.nanoTime();
            Atmosphere a = new Atmosphere(grid, surface, TemperatureModel.Settings.EARTH, SEED, Atmosphere.Params.DEFAULT);
            Atmosphere.State s = a.run(a.initial(0), 72);
            long t3 = System.nanoTime();
            s = a.run(s, 240); // a game day
            long t4 = System.nanoTime();
            int n = grid.cells(), raining = 0, stormy = 0, landRain = 0, land = 0;
            double cover = 0, maxRain = 0, mountainRain = 0, lowRain = 0;
            int mountains = 0, lows = 0;
            for (int i = 0; i < n; i++) {
                cover += s.cover[i];
                if (s.rain[i] > 0.1) raining++;
                if (s.storm[i] > 0.2) stormy++;
                maxRain = Math.max(maxRain, s.rain[i]);
                if (surface.sea[i] < 0.5) {
                    land++;
                    if (s.rain[i] > 0.1) landRain++;
                    if (surface.height[i] > 300) {
                        mountains++;
                        mountainRain += s.rain[i];
                    } else {
                        lows++;
                        lowRain += s.rain[i];
                    }
                }
            }
            System.out.printf(Locale.ROOT, "WEATHER width %d: %dx%d cells of %.0f blocks; terrain %.2f s, surface %.2f s, spin-up %.1f ms/step, a step %.2f ms; "
                            + "after a day: cover %.2f, raining %.1f%% (land %.1f%%), thunderstorms %.1f%%, max %.1f mm/h, mean rain mountains %.2f vs lowland %.2f mm/h, %d lows forming%n",
                    width, grid.nx(), grid.nz(), grid.cellX(), (t1 - t0) / 1e9, (t2 - t1) / 1e9, (t3 - t2) / 1e6 / 72, (t4 - t3) / 1e6 / 240,
                    cover / n, 100.0 * raining / n, 100.0 * landRain / Math.max(1, land), 100.0 * stormy / n, maxRain,
                    mountainRain / Math.max(1, mountains), lowRain / Math.max(1, lows), s.lows.size());
        }
    }
}
