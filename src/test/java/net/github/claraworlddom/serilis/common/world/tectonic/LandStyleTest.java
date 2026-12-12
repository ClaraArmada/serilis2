package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Revision 13's regional land styles ({@link LandStyle}) and wind-shaped ground ({@link AeolianLandforms}). */
class LandStyleTest {
    static final WorldShape PLANET = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2);

    @Test
    void onlyNewRevisionsVaryTheLand() {
        assertNull(new TectonicTerrain(42, 63, PLANET, 4, 1, 1, 12).landStyleProbe(0, 0));
        assertNull(new TectonicTerrain(42, 63, PLANET, 4, 1, 1, 11).aeolian());
        TectonicTerrain t = new TectonicTerrain(42, 63, PLANET, 4, 1, 1, 13);
        assertNotNull(t.landStyleProbe(0, 0));
        assertTrue(t.variedLand() && new TectonicTerrain(42, 63, PLANET, 4, 1, 1, 14).deepBasement());
    }

    /** Weights sum to 1, every coast style dominates somewhere, and no one style takes most coasts. */
    @Test
    void everyCoastStyleOccurs() {
        TectonicTerrain t = new TectonicTerrain(42, 63, PLANET, 4, 1, 1, 13);
        int[] dominant = new int[LandStyle.COAST_STYLES];
        int samples = 0;
        for (int i = 0; i < 2500; i++) {
            double x = (i * 7919L % 32768) - 16384, z = (i * 104729L % 15000) - 7500;
            double[] s = t.landStyleProbe(x, z);
            double sum = 0;
            int best = 0;
            for (int k = 0; k < LandStyle.COAST_STYLES; k++) {
                sum += s[k];
                if (s[k] > s[best]) best = k;
            }
            assertEquals(1, sum, 1e-9);
            dominant[best]++;
            samples++;
        }
        for (int k = 0; k < LandStyle.COAST_STYLES; k++) {
            double share = dominant[k] / (double) samples;
            assertTrue(share > 0.03, LandStyle.COAST_NAMES[k] + " coasts are too rare: " + share);
            assertTrue(share < 0.5, LandStyle.COAST_NAMES[k] + " coasts dominate: " + share);
        }
    }

    /** The shoreface never folds over (higher ground stays higher) for any pure style or the revision 11 default. */
    @Test
    void shorefaceIsMonotonic() {
        for (int k = 0; k <= LandStyle.COAST_STYLES; k++) {
            LandStyle.Coast coast = k == LandStyle.COAST_STYLES
                    ? new LandStyle.Coast(0, new double[LandStyle.COAST_STYLES], LandStyle.DEFAULT_STEP, LandStyle.DEFAULT_WIDTH, 0.75, 1, 0, 0)
                    : new LandStyle.Coast(1, new double[LandStyle.COAST_STYLES], LandStyle.SHORE_STEP[k], LandStyle.SHORE_WIDTH[k],
                    LandStyle.HILL_BURIAL[k], LandStyle.SHORT_GAIN[k], LandStyle.CLIFF_LIFT[k], LandStyle.FLATTEN[k]);
            double previous = Double.NEGATIVE_INFINITY;
            for (double e = -40; e <= 40; e += 0.01) {
                double v = coast.shoreface(e);
                assertTrue(v >= previous, "style " + k + " folds at " + e);
                previous = v;
            }
            assertEquals(0, coast.shoreface(0), 1e-9);
        }
    }

    /** Rock-form profiles: full height at the centre, nothing past their apron, no steps at the breaks. */
    @Test
    void rockFormProfilesAreContinuous() {
        for (int kind : new int[]{LandStyle.BORNHARDT, LandStyle.MESA, LandStyle.KOPJE, LandStyle.BUTTE}) {
            assertEquals(1, LandStyle.profile(kind, 0)[0], 1e-9);
            assertEquals(0, LandStyle.profile(kind, 1.5)[0], 1e-9);
            double previous = 1;
            for (double r = 0; r <= 1.6; r += 0.0005) {
                double v = LandStyle.profile(kind, r)[0];
                assertTrue(v <= previous + 1e-9, "kind " + kind + " rises outwards at " + r);
                // the steepest break (a dome's edge) still changes by under 8% over a two-thousandth of the radius
                assertTrue(previous - v < 0.08, "kind " + kind + " steps at " + r);
                previous = v;
            }
        }
    }

    /** Rock forms exist on land, are bounded, and sit in shield or sedimentary country. */
    @Test
    void rockFormsStandOut() {
        TectonicTerrain t = new TectonicTerrain(42, 63, PLANET, 4, 1, 1, 13, Period.EARLY_EDIACARAN);
        int found = 0;
        double tallest = 0;
        for (int i = 0; i < 20000 && found < 20; i++) {
            double x = (i * 7919L % 32768) - 16384, z = (i * 104729L % 15000) - 7500;
            double[] exposure = new double[1];
            double h = t.landStyle().forms(x, z, exposure);
            assertTrue(h >= 0 && h <= 90, "rock form height " + h);
            if (h > 10) {
                found++;
                tallest = Math.max(tallest, h);
                assertTrue(exposure[0] > 0.3, "a rock form's slopes should be bare or bouldery");
            }
        }
        assertTrue(found > 0, "no inselbergs, kopjes, mesas or buttes found");
        assertTrue(tallest > 20, "rock forms too low: " + tallest);
    }

    /**
     * Transverse dunes in a dry, sandy place with one steady wind: never negative, a few blocks tall, and lined up by the wind (transverse
     * crests across it, linear ridges along it): the heights' structure tensor is anisotropic (isotropic noise gives about 1).
     */
    @Test
    void dunesFollowTheWind() {
        TectonicTerrain t = new TectonicTerrain(42, 63, PLANET, 4, 1, 1, 13, Period.EARLY_EDIACARAN);
        AeolianLandforms wind = t.aeolian();
        double[] spot = null;
        for (int i = 0; i < 40000 && spot == null; i++) {
            double x = (i * 7919L % 32768) - 16384, z = (i * 104729L % 12000) - 6000;
            AeolianLandforms.Field f = wind.field(x, z);
            if (f.erg() > 0.6 && f.directionality() > 0.85 && t.baseHeight(x, z) > 70) spot = new double[]{x, z};
        }
        assertNotNull(spot, "no sand sea found on the test planet");
        int n = 96;
        double[] h = new double[n * n];
        double max = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double v = wind.height(spot[0] + i * 2, spot[1] + j * 2, 80, 0);
                assertTrue(v >= 0, "dunes dig hollows");
                h[i * n + j] = v;
                max = Math.max(max, v);
            }
        }
        assertTrue(max > 2 && max < 20, "dune height " + max);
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
        double anisotropy = (mean + spread) / Math.max(1e-9, mean - spread);
        assertTrue(anisotropy > 1.5, "dunes are not aligned: anisotropy " + anisotropy);
    }

    /** Wind-blown ground occurs on a barren world, and less (deserts only) on a living one. */
    @Test
    void windWorksBareLandMore() {
        int barren = windyShare(Period.EARLY_EDIACARAN), alive = windyShare(Period.CENOZOIC);
        assertTrue(barren > 0, "no wind-worked ground on a barren world");
        assertTrue(barren >= alive, "a barren world should have more wind-worked ground: " + barren + " vs " + alive);
    }

    private static int windyShare(Period period) {
        TectonicTerrain t = new TectonicTerrain(42, 63, PLANET, 4, 1, 1, 13, period);
        int windy = 0;
        for (int i = 0; i < 3000; i++) {
            double x = (i * 7919L % 32768) - 16384, z = (i * 104729L % 15000) - 7500;
            if (t.aeolian().kind(x, z, 80, 0.05) != ColumnProfile.Cover.NONE) windy++;
        }
        return windy;
    }
}
