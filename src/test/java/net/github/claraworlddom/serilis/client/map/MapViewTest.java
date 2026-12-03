package net.github.claraworlddom.serilis.client.map;

import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The debug map's view maths: pixel and block positions, zooming around the cursor, dragging, wrapping, teleports. */
class MapViewTest {
    static final WorldShape EARTH = WorldShape.planet(40_000_000), PLANET = WorldShape.planet(32768);

    static MapView view(WorldShape shape, double x, double z, int level) {
        MapView view = new MapView(shape, x, z, level, 480);
        view.resize(480, 270);
        return view;
    }

    @Test
    void pixelsAndBlocksRoundTripAtHugeCoordinates() {
        MapView view = view(EARTH, 790_123.5, -4_321_987.25, 0);
        for (double sx : new double[]{0, 0.5, 123.25, 479.75}) {
            assertEquals(sx, view.screenX(view.blockX(sx)), 1e-6);
            assertEquals(sx, view.screenY(view.blockZ(sx)), 1e-6);
        }
        // one block a pixel: neighbouring pixels are neighbouring blocks, even 790 000 blocks out
        assertEquals(1, Math.floor(view.blockX(101)) - Math.floor(view.blockX(100)));
        assertEquals(790_123.5, view.blockX(240), 1e-9);
    }

    @Test
    void zoomKeepsTheBlockUnderTheCursor() {
        MapView view = view(EARTH, 790_000, 1_200_000, 6);
        double sx = 37, sy = 211;
        double bx = view.blockX(sx), bz = view.blockZ(sy);
        for (int step : new int[]{-1, -1, -3, 2, 5, -2}) {
            assertTrue(view.zoomAt(sx, sy, step));
            assertEquals(bx, view.blockX(sx), view.blocksPerPixel() * 1e-9 + 1e-6, "x after zooming by " + step);
            assertEquals(bz, view.blockZ(sy), view.blocksPerPixel() * 1e-9 + 1e-6, "z after zooming by " + step);
        }
        // in and back out returns to the same view
        MapView a = view(PLANET, 1000, 500, 4);
        a.zoomAt(100, 50, -2);
        a.zoomAt(100, 50, 2);
        assertEquals(1000, a.centerX(), 1e-9);
        assertEquals(500, a.centerZ(), 1e-9);
    }

    @Test
    void zoomIsClampedToItsLevels() {
        MapView view = view(PLANET, 0, 0, 0);
        assertFalse(view.zoomAt(10, 10, -1));
        assertEquals(0, view.level());
        while (view.zoomAt(10, 10, 1)) {
        }
        assertEquals(view.maxLevel(), view.level());
        // the whole planet fits across the screen at the coarsest level, on Earth too
        assertTrue(PLANET.width() / view.blocksPerPixel() <= 480);
        assertTrue(EARTH.width() / (double) (1L << MapView.maxLevel(EARTH, 480)) <= 480);
        assertEquals(10, MapView.maxLevel(WorldShape.UNBOUNDED, 480));
    }

    @Test
    void dragMovesTheGroundWithTheCursor() {
        MapView view = view(EARTH, 790_000, 0, 3);
        double before = view.blockX(100);
        view.drag(25, -10);
        assertEquals(before, view.blockX(125), 1e-6);
        assertEquals(790_000 - 25 * 8, view.centerX(), 1e-9);
        assertEquals(80, view.centerZ(), 1e-9);
    }

    @Test
    void tilesMeetWithoutGapsAndCoverTheScreen() {
        MapView view = view(EARTH, 790_011.3, -1_234_567.7, 5);
        int[] r = view.visibleTiles();
        assertTrue(view.tileScreenX(r[0]) <= 0 && view.tileScreenX(r[2]) + MapTileRenderer.TILE >= 480);
        assertTrue(view.tileScreenY(r[1]) <= 0 && view.tileScreenY(r[3]) + MapTileRenderer.TILE >= 270);
        for (int tx = r[0]; tx < r[2]; tx++) assertEquals(MapTileRenderer.TILE, view.tileScreenX(tx + 1) - view.tileScreenX(tx));
        for (int tz = r[1]; tz < r[3]; tz++) assertEquals(MapTileRenderer.TILE, view.tileScreenY(tz + 1) - view.tileScreenY(tz));
    }

    @Test
    void teleportTargetsWrapAroundThePlanetAndStayOnTheMap() {
        MapView view = view(PLANET, 16384 + 100, 0, 0); // just past the east edge: the west edge
        int[] target = view.teleportTarget(240, 135);
        assertEquals(-16384 + 100, target[0]);
        assertEquals(0, target[1]);
        // beyond the pole: clamped to the last row
        MapView north = view(PLANET, 0, -8192, 4);
        assertEquals(-8192, north.teleportTarget(240, 0)[1]);
        // unbounded worlds keep the clicked column
        MapView flat = view(WorldShape.UNBOUNDED, 790_000, -790_000, 2);
        assertArrayEquals(new int[]{790_000 + 40, -790_000 - 20}, flat.teleportTarget(250, 130));
    }

    @Test
    void theViewStaysOverTheMap() {
        MapView view = view(PLANET, 0, 0, 4);
        view.drag(0, 10_000); // far north
        assertEquals(-8192, view.centerZ(), 1e-9);
        // round and round a wrapping planet: the centre is brought back by whole turns
        for (int i = 0; i < 100; i++) view.drag(-480, 0);
        assertTrue(Math.abs(view.centerX()) <= PLANET.width() * 1.5);
        assertEquals(Math.floorMod((long) (100 * 480 * 16), PLANET.width()), Math.floorMod((long) view.centerX(), PLANET.width()));
    }
}
