package net.github.claraworlddom.serilis.common.world.geology;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Decay rates, corpse lifetimes, what compacted detritus becomes, stromatolite shapes and bubbles. */
class BenthicTest {
    @Test
    void decayFollowsTemperatureAndOxygen() {
        assertEquals(1, Decomposition.rate(20, 1), 1e-9);
        assertEquals(0.25, Decomposition.temperatureFactor(0), 1e-9);
        assertEquals(2, Decomposition.temperatureFactor(30), 1e-9);
        // clamped in the deep cold
        assertEquals(Decomposition.temperatureFactor(-10), Decomposition.temperatureFactor(-40), 1e-12);
        // anoxic water: a third as fast; fully aerobic from 20% saturation up
        assertEquals(1 / 3.0, Decomposition.oxygenFactor(0), 1e-9);
        assertEquals(1, Decomposition.oxygenFactor(0.2), 1e-9);
        assertEquals(1, Decomposition.oxygenFactor(1.3), 1e-9);
        assertTrue(Decomposition.oxygenFactor(0.1) > Decomposition.oxygenFactor(0.05));
        assertTrue(Decomposition.rate(28, 1) > Decomposition.rate(8, 1));
    }

    @Test
    void corpsesLastMinutesToADayBySize() {
        int small = Decomposition.corpseLifetime(0.05f), founder = Decomposition.corpseLifetime(0.15f), big = Decomposition.corpseLifetime(1.2f);
        assertTrue(small >= 3600 && small < 6000, "a small corpse lasts a few minutes: " + small);
        assertTrue(founder > small && founder < big, "bigger lasts longer: " + founder);
        assertEquals(24000, big, "the biggest last about a game day");
        // at 0 °C (a quarter of the rate) a big corpse lasts four days
        assertEquals(4 * 24000, big / Decomposition.rate(0, 1), 1);
    }

    @Test
    void detritusLithifiesByWhereItLies() {
        assertEquals(Decomposition.Sediment.BLACK_SHALE, Decomposition.lithify(true, true, false));
        assertEquals(Decomposition.Sediment.MUDSTONE, Decomposition.lithify(true, false, false));
        assertEquals(Decomposition.Sediment.CARBONATE, Decomposition.lithify(true, true, true));
        assertEquals(Decomposition.Sediment.PEAT, Decomposition.lithify(false, false, false));
    }

    @Test
    void stromatoliteShapesFollowConnections() {
        for (StromatoliteForm f : StromatoliteForm.SHAPED) {
            double head = StromatoliteForm.top(f.core(false, true)), shaft = StromatoliteForm.top(f.core(true, true));
            assertTrue(head < 16 && head >= 10, f + ": a head rises short of the block top, its mat on top: " + head);
            assertEquals(16, shaft, f + ": a shaft reaches the block above");
            // every core piece stands on the block's floor (it grows up from what is below)
            double floor = 16;
            for (double[] b : f.core(false, true)) floor = Math.min(floor, b[1]);
            assertEquals(0, floor, f + " stands on its floor");
            for (double[][] boxes : new double[][][]{f.core(false, false), f.core(true, false), f.side(false),
                    f.core(false, false, 1), f.core(false, true, 1), f.core(false, false, 2), f.core(false, true, 2)}) {
                for (double[] b : boxes) {
                    assertTrue(b[0] >= 0 && b[2] >= 0 && b[3] <= 16 && b[4] <= 16 && b[5] <= 16 && b[0] < b[3] && b[1] < b[4] && b[2] < b[5],
                            f + ": a box inside the block");
                }
            }
            // a side piece reaches its side of the block
            double[][] side = f.side(false);
            assertTrue(side.length > 0 && side[0][2] == 0, f + " joins its north neighbour");
        }
        assertEquals(16, StromatoliteForm.top(StromatoliteForm.MASSIVE.core(false, false)), "massive is the old full block");
        assertEquals(0, StromatoliteForm.DOMAL.side(true).length, "under another block a dome is already full");
        // a dome's head is broad, a cone's narrow at the top
        assertTrue(width(StromatoliteForm.DOMAL.core(false, true)) > width(StromatoliteForm.CONICAL.core(false, true)));
    }

    /** The width of the highest box. */
    private static double width(double[][] boxes) {
        double[] top = boxes[0];
        for (double[] b : boxes) if (b[4] > top[4]) top = b;
        return top[3] - top[0];
    }

    @Test
    void stemmedHeadsAreClubsAndMushrooms() {
        StromatoliteForm f = StromatoliteForm.STEMMED;
        // a lone head: a stem much narrower than its cap; a two-block head: a stem widening upwards (a club) under the cap
        double[][] lone = f.core(false, false);
        assertTrue(widthAt(lone, 3) < 0.6 * widthAt(lone, 8), "a narrow stem under a broad cap");
        double[][] stem = f.core(true, false), club = f.core(true, true);
        assertTrue(widthAt(stem, 8) < widthAt(club, 12), "the stem widens upwards");
        assertTrue(widthAt(club, 12) < widthAt(f.core(false, true), 6), "into a wider cap");
        // neighbouring heads share only a low ridge at their feet: a cap can't reach across open water
        assertTrue(StromatoliteForm.top(f.side(false)) <= 2 && StromatoliteForm.top(f.side(true)) <= 2);
        // never drawn at random for a region
        for (int k = 0; k < 400; k++) assertNotEquals(StromatoliteForm.STEMMED, StromatoliteForm.forRegion(k * 24, k * 48, 99));
    }

    @Test
    void stemmedFormWhereSharkBayHeadsGrow() {
        // intertidal heads of columnar and domal reefs in warm, arid shallows (hypersaline lagoons, saline crater lakes)
        assertEquals(StromatoliteForm.STEMMED, StromatoliteForm.forHead(StromatoliteForm.COLUMNAR, true, 24, 0.3));
        assertEquals(StromatoliteForm.STEMMED, StromatoliteForm.forHead(StromatoliteForm.DOMAL, true, 24, 0.3));
        // subtidal heads keep the reef's form, as do cool or humid places, and the other forms
        assertEquals(StromatoliteForm.DOMAL, StromatoliteForm.forHead(StromatoliteForm.DOMAL, false, 24, 0.3));
        assertEquals(StromatoliteForm.COLUMNAR, StromatoliteForm.forHead(StromatoliteForm.COLUMNAR, true, 15, 0.3), "cool (an Ediacaran matground)");
        assertEquals(StromatoliteForm.COLUMNAR, StromatoliteForm.forHead(StromatoliteForm.COLUMNAR, true, 24, 0.7), "humid");
        assertEquals(StromatoliteForm.CONICAL, StromatoliteForm.forHead(StromatoliteForm.CONICAL, true, 24, 0.3));
        assertEquals(StromatoliteForm.BRANCHING, StromatoliteForm.forHead(StromatoliteForm.BRANCHING, true, 24, 0.3));
    }

    /** The widest box crossing height {@code y} (pixels). */
    private static double widthAt(double[][] boxes, double y) {
        double w = 0;
        for (double[] b : boxes) if (b[1] <= y && b[4] > y) w = Math.max(w, b[3] - b[0]);
        return w;
    }

    @Test
    void stromatolitesJoinOnlyWhereGrownUpFromBelow() {
        StromatoliteForm.Floor ground = StromatoliteForm.floor(null, true), water = StromatoliteForm.floor(null, false);
        // base merging: two heads on the sea floor join at their feet
        assertTrue(StromatoliteForm.joins(ground, ground));
        // two columns side by side, two blocks high: the upper blocks stand on narrow shafts, so no lintel between them
        for (StromatoliteForm f : new StromatoliteForm[]{StromatoliteForm.COLUMNAR, StromatoliteForm.CONICAL, StromatoliteForm.BRANCHING, StromatoliteForm.STEMMED}) {
            StromatoliteForm.Floor shaft = StromatoliteForm.floor(f, false);
            assertEquals(StromatoliteForm.Floor.SHAFT, shaft, f + ": a shaft doesn't fill its block");
            assertFalse(StromatoliteForm.joins(shaft, shaft), f + ": no arch between two columns");
            assertFalse(StromatoliteForm.joins(ground, shaft), f + ": nor from a head on a step to a column's upper block");
        }
        // a block put over the gap between two columns (open water under it) joins neither, nor they it
        assertFalse(StromatoliteForm.joins(water, ground));
        assertFalse(StromatoliteForm.joins(ground, water));
        assertFalse(StromatoliteForm.joins(water, water));
        // domes grown together: the block under each is a filled dome, so the heads above merge sideways
        StromatoliteForm.Floor dome = StromatoliteForm.floor(StromatoliteForm.DOMAL, false);
        assertTrue(StromatoliteForm.joins(dome, dome));
        assertTrue(StromatoliteForm.joins(dome, ground), "a dome on a dome beside one on a step of the floor");
        assertEquals(StromatoliteForm.Floor.FULL, StromatoliteForm.floor(StromatoliteForm.MASSIVE, false), "an old full block is a floor");
        // a join is solid from the floor up: each piece starts on the floor or on top of another piece under all of it
        for (StromatoliteForm f : StromatoliteForm.SHAPED) {
            double[][] side = f.side(false);
            for (double[] b : side) {
                boolean supported = b[1] == 0;
                for (double[] c : side) {
                    supported |= c[4] == b[1] && c[0] <= b[0] && c[2] <= b[2] && c[3] >= b[3] && c[5] >= b[5];
                }
                assertTrue(supported, f + ": a join piece grows up from the floor");
            }
        }
    }

    @Test
    void headsAreRoundedNotStepped() {
        for (StromatoliteForm f : StromatoliteForm.SHAPED) {
            for (int v = 0; v < StromatoliteForm.VARIANTS; v++) {
                double[][] head = f.core(false, true, v);
                // narrowing to the top in steps of at most a pixel a side (no 2-3 pixel wedding-cake tiers)
                double top = StromatoliteForm.top(head);
                double last = widthAt(head, top - 0.25);
                for (double y = top - 0.25; y > top - 5; y -= 0.5) {
                    double w = widthAt(head, y);
                    if (w == 0) continue;
                    assertTrue(w - last <= 2 + 1e-9, f + " v" + v + ": a step wider than a pixel a side at y " + y);
                    last = w;
                }
                assertTrue(head.length <= 30, f + " v" + v + ": a reasonable number of model elements: " + head.length);
            }
            // variants differ
            assertFalse(java.util.Arrays.deepEquals(f.core(false, true, 0), f.core(false, true, 1)), f + ": variants differ");
        }
    }

    @Test
    void sidePiecesTurnToEachSide() {
        double[] north = {5, 0, 0, 11, 5, 8};
        assertArrayEquals(new double[]{8, 0, 5, 16, 5, 11}, StromatoliteForm.turn(north, 1), "east");
        assertArrayEquals(new double[]{5, 0, 8, 11, 5, 16}, StromatoliteForm.turn(north, 2), "south");
        assertArrayEquals(new double[]{0, 0, 5, 8, 5, 11}, StromatoliteForm.turn(north, 3), "west");
        assertArrayEquals(north, StromatoliteForm.turn(north, 4));
    }

    @Test
    void oneFormPerReef() {
        long seed = 1234;
        StromatoliteForm here = StromatoliteForm.forRegion(48, 72, seed);
        for (int x = 48; x < 72; x++) for (int z = 72; z < 96; z++) assertEquals(here, StromatoliteForm.forRegion(x, z, seed), "uniform in a cell");
        java.util.EnumSet<StromatoliteForm> seen = java.util.EnumSet.noneOf(StromatoliteForm.class);
        for (int k = 0; k < 400; k++) seen.add(StromatoliteForm.forRegion(k * 24, (k * 7) * 24, seed));
        assertFalse(seen.contains(StromatoliteForm.MASSIVE), "never massive");
        assertEquals(4, seen.size(), "every grown form turns up: " + seen);
    }

    @Test
    void bubblesOnlyFromLivingSubmergedLitStromatolites() {
        assertEquals(0, StromatoliteForm.bubbleChance(StromatoliteForm.production(false, true, 15)), "covered (a shaft): no living mat");
        assertEquals(0, StromatoliteForm.bubbleChance(StromatoliteForm.production(true, false, 15)), "out of the water");
        assertEquals(0, StromatoliteForm.bubbleChance(StromatoliteForm.production(true, true, 2)), "in the dark");
        double dim = StromatoliteForm.bubbleChance(StromatoliteForm.production(true, true, 7));
        double bright = StromatoliteForm.bubbleChance(StromatoliteForm.production(true, true, 15));
        assertTrue(dim > 0 && dim < bright, "more light, more oxygen, more bubbles: " + dim + " " + bright);
        assertEquals(StromatoliteForm.MAX_BUBBLE_CHANCE, bright, 1e-9, "capped at full light");
        assertEquals(5, StromatoliteForm.production(true, true, 12), 1e-9, "as the water chemistry has it (5 g a day at full light)");
    }
}
