package net.github.claraworlddom.serilis.common.world.tectonic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The planet wraps east-west: the column just west of x = width/2 and the one at x = -width/2 are neighbours, and must
 * differ no more than any other two neighbouring columns (everything laid out on planar grids has to tile the planet).
 */
class SeamTest {
    private static final int HALF = TestWorlds.PLANET.width() / 2;

    /** Mean height step and fraction of differing blocks (60 below the ground) between two lines of columns. */
    private static double[] compare(TerrainSections sections, int xa, int xb) {
        double steps = 0, differing = 0, blocks = 0;
        int rows = 0;
        for (int z = -7000; z <= 7000; z += 47) {
            ColumnProfile a = sections.column(xa, z), b = sections.column(xb, z);
            steps += Math.abs(a.height() - b.height());
            int top = Math.max(a.height(), b.height()) + 2;
            for (int y = top - 60; y <= top; y++) {
                if (a.material(y) != b.material(y)) differing++;
                blocks++;
            }
            rows++;
        }
        return new double[]{steps / rows, differing / blocks};
    }

    @Test
    void seamIsAnOrdinaryLineOfColumns() {
        TerrainSections sections = TestWorlds.planet();
        double[] seam = compare(sections, HALF - 1, -HALF);
        // neighbouring lines on both sides of the seam, the local baseline
        double[] east = compare(sections, HALF - 2, HALF - 1), west = compare(sections, -HALF, -HALF + 1);
        double stepBaseline = Math.max(east[0], west[0]), blockBaseline = Math.max(east[1], west[1]);
        assertTrue(seam[0] <= stepBaseline * 1.6 + 0.3, String.format("height step across the seam %.2f vs %.2f nearby", seam[0], stepBaseline));
        assertTrue(seam[1] <= blockBaseline * 1.6 + 0.01, String.format("blocks differing across the seam %.3f vs %.3f nearby", seam[1], blockBaseline));
    }

    @Test
    void surfacePointRepeatsEveryPeriod() {
        WorldShape shape = TestWorlds.PLANET;
        for (double x = -20000; x < 20000; x += 777.7) {
            WorldShape.Vec a = shape.surfacePoint(x, 1234), b = shape.surfacePoint(x + shape.width(), 1234);
            assertEquals(0, Math.sqrt(a.distSq(b)), 1e-6, "x = " + x);
        }
    }
}
