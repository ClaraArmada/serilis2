package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.Organism;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Revision 13 microbial crusts on land (4 December 2026): the ground they cover follows moisture, smoothly, with edges
 * that don't run along the climate's 128-block cells; revisions before 13 place them exactly as before.
 */
class BiotaCrustTest {
    private static final int SALT = 0x42494F54 + Organism.MICROBIAL_CRUST.ordinal() * 7;

    private static Biota biota(int revision, Period period) {
        TectonicTerrain terrain = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, revision, period);
        return new TerrainSections(terrain, new ClimateModel(terrain, TestWorlds.SEA_LEVEL), TestWorlds.SEA_LEVEL).underground().biota;
    }

    @Test
    void coverRisesWithMoisture() {
        assertEquals(0, Organism.crustCover(0.1, 0.8));
        assertEquals(0, Organism.crustCover(0.76, 0.8));
        double previous = 0;
        for (double h = 0.15; h <= 0.62; h += 0.01) {
            double c = Organism.crustCover(h, 0.8);
            assertTrue(c >= previous, "at " + h);
            previous = c;
        }
        assertTrue(Organism.crustCover(0.35, 0.8) > 0.15 && Organism.crustCover(0.35, 0.8) < 0.4, "a desert's crust: " + Organism.crustCover(0.35, 0.8));
    }

    /** The patch field's spread matches the constant its levels are cut with. */
    @Test
    void fieldSpreadIsCalibrated() {
        Biota b = biota(13, Period.EARLY_EDIACARAN);
        double sum = 0, sq = 0;
        int n = 0;
        for (int i = 0; i < 300; i++) for (int j = 0; j < 300; j++) {
            double f = b.crustField(i * 13.7 + 5000, j * 11.3 - 3000, SALT);
            sum += f;
            sq += f * f;
            n++;
        }
        double sd = Math.sqrt(sq / n - (sum / n) * (sum / n));
        System.out.printf(Locale.ROOT, "crust patch field: mean %.3f, sd %.3f (constant %.3f)%n", sum / n, sd, Biota.CRUST_FIELD_SD);
        assertEquals(Biota.CRUST_FIELD_SD, sd, 0.03);
    }

    /** Over the whole planet, the share of ground in crust in each humidity band is what {@link Organism#crustCover} asks. */
    @Test
    void coverFollowsMoistureOverThePlanet() {
        Biota b = biota(13, Period.EARLY_EDIACARAN);
        int bins = 16;
        int[] count = new int[bins];
        double[] crust = new double[bins], target = new double[bins];
        ClimateModel climate = b.climate();
        for (int i = 0; i < 640; i++) for (int j = 0; j < 320; j++) {
            double x = -16384 + i * 51.2 + 7.3, z = -8192 + j * 51.2 + 3.1;
            double h = climate.smoothHumidity(x, z);
            int k = Math.min(bins - 1, (int) (h * bins));
            count[k]++;
            crust[k] += b.patch(Organism.MICROBIAL_CRUST, x, z);
            target[k] += Organism.crustCover(h, 0.8);
        }
        StringBuilder report = new StringBuilder("crust cover by humidity (band: samples, generated, asked):\n");
        for (int k = 0; k < bins; k++) {
            if (count[k] == 0) continue;
            double got = crust[k] / count[k], want = target[k] / count[k];
            report.append(String.format(Locale.ROOT, "  %.2f-%.2f: %6d  %.3f  %.3f%n", k / (double) bins, (k + 1.0) / bins, count[k], got, want));
            if (count[k] > 2000) assertEquals(want, got, 0.07, "band " + k + "\n" + report);
            if ((k + 1.0) / bins <= 0.15) assertEquals(0, got, "hyperarid band " + k);
        }
        System.out.print(report);
    }

    /** Crust edges cross climate cell edges no more often than anywhere else (they used to follow them). */
    @Test
    void edgesDontFollowTheCellGrid() {
        Biota b = biota(13, Period.EARLY_EDIACARAN);
        long atCellEdge = 0, elsewhere = 0, edgeColumns = 0, otherColumns = 0;
        for (int row = 0; row < 200; row++) {
            double z = -6000 + row * 61.3;
            boolean last = b.patch(Organism.MICROBIAL_CRUST, -12000, z) > 0;
            for (int x = -11999; x < 12000; x++) {
                boolean now = b.patch(Organism.MICROBIAL_CRUST, x, z) > 0;
                boolean edge = Math.floorMod(x, ClimateModel.CELL_SIZE) == 0;
                if (edge) edgeColumns++;
                else otherColumns++;
                if (now != last) {
                    if (edge) atCellEdge++;
                    else elsewhere++;
                }
                last = now;
            }
        }
        double rateEdge = atCellEdge / (double) edgeColumns, rateElsewhere = elsewhere / (double) otherColumns;
        System.out.printf(Locale.ROOT, "crust edges: %.4f per column at cell edges, %.4f elsewhere%n", rateEdge, rateElsewhere);
        assertTrue(rateElsewhere > 0.005, "crust has edges at all");
        assertTrue(rateEdge < rateElsewhere * 1.5, "edges at cell boundaries " + rateEdge + " vs " + rateElsewhere);
    }

    /** Revision 12 and older: the same patch field as before, threshold and all. */
    @Test
    void olderRevisionsUnchanged() {
        TerrainNoise noise = new TerrainNoise(TestWorlds.SEED ^ 0x42494F5441L);
        for (Period period : Period.values()) {
            Biota b = biota(12, period);
            double threshold = period.abundantMats() ? -0.45 : period.barren() ? -0.1 : 0.25;
            for (int i = 0; i < 2000; i++) {
                double x = i * 37.1 - 20000, z = i * 13.9 - 9000;
                double old = noise.noise(x / 22.0, z / 22.0, 9, SALT) > threshold ? (threshold < -0.2 ? 0.85 : 0.7) : 0;
                assertEquals(old, b.patch(Organism.MICROBIAL_CRUST, x, z), period + " at " + x + ", " + z);
            }
        }
    }
}
