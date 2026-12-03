package net.github.claraworlddom.serilis.common.world.wind;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class WindShelterTest {
    static final int GROUND = 64;

    /** Ground (solid below {@code ground(x, z)}) plus placed solid blocks. */
    static class Grid implements WindShelter.Air {
        final Set<Long> solid = new HashSet<>();
        final Map<Long, Integer> tops = new HashMap<>();
        final IntBinaryOperator ground;

        Grid(IntBinaryOperator ground) {
            this.ground = ground;
        }

        Grid() {
            this((x, z) -> GROUND);
        }

        void set(int x, int y, int z) {
            solid.add(key(x, y, z));
            tops.merge(((long) x << 32) ^ (z & 0xFFFFFFFFL), y + 1, Math::max);
        }

        void box(int x0, int y0, int z0, int x1, int y1, int z1) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z);
        }

        void clear(int x, int y, int z) {
            solid.remove(key(x, y, z));
        }

        static long key(int x, int y, int z) {
            return ((long) x & 0x1FFFFF) << 42 | ((long) y & 0x1FFFFF) << 21 | ((long) z & 0x1FFFFF);
        }

        @Override
        public float density(int x, int y, int z) {
            return y < ground.applyAsInt(x, z) || solid.contains(key(x, y, z)) ? 1 : 0;
        }

        @Override
        public boolean liquid(int x, int y, int z) {
            return false;
        }

        @Override
        public int top(int x, int z) {
            int g = ground.applyAsInt(x, z);
            Integer placed = tops.get(((long) x << 32) ^ (z & 0xFFFFFFFFL));
            return placed == null ? g : Math.max(g, placed);
        }
    }

    @Test
    void openGroundGetsFullWind() {
        Grid grid = new Grid();
        assertEquals(1, WindShelter.shelter(grid, 0, GROUND, 0, 7, 3), 1e-6);
        assertEquals(1, WindShelter.shelter(grid, 0, GROUND + 1, 0, -2, 5), 1e-6);
        // at the reference height (1.5 m: the second block up) the profile is 1
        assertEquals(1, WindShelter.exposure(grid, 0, GROUND + 1, 0, 7, 3), 1e-6);
    }

    @Test
    void heightProfileGrowsWithHeight() {
        assertTrue(WindShelter.profile(0.5) < 0.8);
        assertEquals(1, WindShelter.profile(1.5), 1e-6);
        assertTrue(WindShelter.profile(10) > 1.3);
        assertEquals(WindShelter.MAX_PROFILE, WindShelter.profile(1000), 1e-6);
        Grid grid = new Grid();
        assertTrue(WindShelter.exposure(grid, 0, GROUND + 10, 0, 1, 0) > WindShelter.exposure(grid, 0, GROUND + 1, 0, 1, 0));
    }

    @Test
    void enclosedRoomHasNoWind() {
        Grid grid = new Grid();
        // a 9x9 hut, walls 3 high, a roof on top; inside 7x7x3
        grid.box(-4, GROUND, -4, 4, GROUND + 3, 4);
        for (int x = -3; x <= 3; x++) for (int y = GROUND; y < GROUND + 3; y++) for (int z = -3; z <= 3; z++) grid.clear(x, y, z);
        for (double[] w : new double[][]{{8, 0}, {0, -8}, {5, 5}, {-3, 7}}) {
            assertEquals(0, WindShelter.shelter(grid, 0, GROUND, 0, w[0], w[1]), 1e-6);
            assertEquals(0, WindShelter.shelter(grid, 2, GROUND + 1, -3, w[0], w[1]), 1e-6);
        }
    }

    @Test
    void caveTunnelAlongTheWindIsSheltered() {
        // 30 blocks of rock over a 3x3 tunnel running east-west, wind blowing along it
        Grid grid = new Grid((x, z) -> GROUND + 30);
        IntBinaryOperator g = grid.ground;
        Grid tunnel = new Grid(g) {
            @Override
            public float density(int x, int y, int z) {
                if (Math.abs(z) <= 1 && y >= GROUND && y < GROUND + 3) return 0;
                return super.density(x, y, z);
            }
        };
        assertTrue(WindShelter.shelter(tunnel, 0, GROUND, 0, 10, 0) < 0.06);
    }

    @Test
    void leeOfAWallRecoversWithDistance() {
        Grid grid = new Grid();
        int h = 3;
        grid.box(0, GROUND, -80, 0, GROUND + h - 1, 80); // a wall 3 high along z at x = 0
        double wx = 10, wz = 0; // blowing east, so the lee is x > 0
        float at1 = WindShelter.shelter(grid, 1, GROUND, 0, wx, wz);
        float at2h = WindShelter.shelter(grid, 2 * h, GROUND, 0, wx, wz);
        float at5h = WindShelter.shelter(grid, 5 * h, GROUND, 0, wx, wz);
        float at10h = WindShelter.shelter(grid, 10 * h, GROUND, 0, wx, wz);
        float at20h = WindShelter.shelter(grid, 20 * h, GROUND, 0, wx, wz);
        float windward = WindShelter.shelter(grid, -5, GROUND, 0, wx, wz);
        assertTrue(at1 < 0.1, "right behind: " + at1);
        assertTrue(at2h < 0.15, "2H: " + at2h);
        assertTrue(at5h > at2h && at5h < 0.5, "5H: " + at5h);
        assertTrue(at10h > at5h && at10h > 0.5 && at10h < 0.9, "10H: " + at10h);
        assertTrue(at20h > 0.97, "20H: " + at20h);
        assertEquals(1, windward, 1e-6);
        // above the wall's top the wind is back
        assertTrue(WindShelter.shelter(grid, 2 * h, GROUND + h + 1, 0, wx, wz) > 0.9);
        // wind along the wall: no shelter
        assertTrue(WindShelter.shelter(grid, 3, GROUND, 0, 0, 10) > 0.95);
    }

    @Test
    void gentleSlopesDontShelterSteepOnesDo() {
        // ground rising one block every four towards the west (upwind for an east wind)
        Grid gentle = new Grid((x, z) -> GROUND + Math.max(0, -x) / 4);
        assertTrue(WindShelter.shelter(gentle, 0, GROUND, 0, 10, 0) > 0.95);
        // a 45° lee slope 20 high
        Grid steep = new Grid((x, z) -> GROUND + Math.min(20, Math.max(0, -x)));
        assertTrue(WindShelter.shelter(steep, 2, GROUND, 0, 10, 0) < 0.15);
        // one-block steps (a kerb) don't count
        Grid kerb = new Grid();
        kerb.box(0, GROUND, -20, 0, GROUND, 20);
        assertTrue(WindShelter.shelter(kerb, 2, GROUND, 0, 10, 0) > 0.95);
    }

    @Test
    void cacheExpiresAndIsInvalidatedNearby() {
        WindShelterCache cache = new WindShelterCache(40);
        cache.put(10, 64, 10, 3, 100, cache.version(), 0.5f);
        cache.put(500, 64, 500, 3, 100, cache.version(), 0.7f);
        assertEquals(0.5f, cache.get(10, 64, 10, 3, 120));
        assertTrue(Float.isNaN(cache.get(10, 64, 10, 4, 120)), "another wind sector");
        assertTrue(Float.isNaN(cache.get(10, 64, 10, 3, 140)), "expired");
        cache.changed(40, 0, 120); // the next region over
        assertTrue(Float.isNaN(cache.get(10, 64, 10, 3, 120)), "invalidated by a change nearby");
        assertEquals(0.7f, cache.get(500, 64, 500, 3, 120), "far away: kept");
        // recomputed in the same tick as the change: valid
        cache.put(10, 64, 10, 3, 120, cache.version(), 0.4f);
        assertEquals(0.4f, cache.get(10, 64, 10, 3, 121));
        // a change during a computation leaves it stale
        long before = cache.version();
        cache.changed(12, 12, 121);
        cache.put(10, 64, 10, 3, 121, before, 0.3f);
        assertTrue(Float.isNaN(cache.get(10, 64, 10, 3, 121)));
    }
}
