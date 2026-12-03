package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Revision 11's Earth-scale relief fixes. Before it, hills on an Earth-sized planet were one noise sampled at a blended
 * wavelength, which squeezed them ~30-fold across region blends into parallel streaks (user screenshots, 2026-12-03,
 * at the location below). Measured: revision 10 3.0, revision 11 1.1.
 */
class EarthScaleReliefTest {
    static final long SEED = 5357740972244755353L;
    static final WorldShape EARTH = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, WorldScales.EARTH_WIDTH, 2);

    @Test
    void earthHillsAreNotStreaked() {
        double before = anisotropy(10), after = anisotropy(11);
        System.out.printf("hill anisotropy at the reported place: revision 10 %.1f, revision 11 %.1f%n", before, after);
        assertTrue(after < 1.8, "revision 11 hills are still stretched: " + after);
    }

    /** Ratio of the structure tensor's eigenvalues of the hills stage over a 768-block patch (1 = isotropic). */
    static double anisotropy(int revision) {
        TectonicTerrain t = new TectonicTerrain(SEED, 63, EARTH, 4, 1, 1, revision);
        int n = 128, step = 6, x0 = -30693 - n * step / 2, z0 = 790341 - n * step / 2;
        double[] h = new double[n * n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) h[i * n + j] = t.hillsStage(x0 + i * step, z0 + j * step);
        double xx = 0, zz = 0, xz = 0;
        for (int i = 0; i + 1 < n; i++) {
            for (int j = 0; j + 1 < n; j++) {
                double gx = h[(i + 1) * n + j] - h[i * n + j], gz = h[i * n + j + 1] - h[i * n + j];
                xx += gx * gx;
                zz += gz * gz;
                xz += gx * gz;
            }
        }
        double mean = (xx + zz) / 2, spread = Math.sqrt((xx - zz) * (xx - zz) / 4 + xz * xz);
        return (mean + spread) / Math.max(1e-9, mean - spread);
    }
}
