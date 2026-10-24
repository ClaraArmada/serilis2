package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Strata built from units and painted intrusions agree with the same operations on a plain array of blocks. */
class StrataTest {
    private static final int LO = -300, HI = 300;

    @Test
    void randomBuildsMatchANaiveColumn() {
        Random random = new Random(42);
        RockType[] rocks = RockType.values();
        for (int trial = 0; trial < 3000; trial++) {
            int[] naive = new int[HI - LO + 1];
            Strata.Builder builder = new Strata.Builder();
            int cursor = HI;
            int units = random.nextInt(6);
            for (int u = 0; u < units; u++) {
                RockType rock = rocks[random.nextInt(rocks.length)];
                int bottom = cursor - random.nextInt(60);
                builder.down(rock, bottom);
                for (int y = Math.max(bottom, LO); y <= Math.min(cursor, HI); y++) naive[y - LO] = rock.ordinal();
                cursor = Math.min(cursor, bottom - 1);
            }
            RockType rest = rocks[random.nextInt(rocks.length)];
            builder.rest(rest);
            for (int y = LO; y <= Math.min(cursor, HI); y++) naive[y - LO] = rest.ordinal();
            int paints = random.nextInt(5);
            for (int p = 0; p < paints; p++) {
                RockType rock = rocks[random.nextInt(rocks.length)];
                int lo = LO + random.nextInt(HI - LO), hi = lo + random.nextInt(80) - 10;
                builder.paint(lo, hi, rock);
                for (int y = Math.max(lo, LO); y <= Math.min(hi, HI); y++) naive[y - LO] = rock.ordinal();
            }
            Strata strata = builder.build();
            for (int y = LO; y <= HI; y++) {
                assertEquals(naive[y - LO], strata.rockAt(y), "trial " + trial + " y " + y);
            }
            int a = LO + random.nextInt(HI - LO), b = Math.min(HI, a + random.nextInt(30));
            int expected = naive[a - LO];
            for (int y = a; y <= b; y++) if (naive[y - LO] != expected) expected = -1;
            assertEquals(expected, strata.uniformRock(a, b), "uniform " + a + ".." + b + " in trial " + trial);
        }
    }

    @Test
    void spliceTakesTheUpperAboveAndTheLowerBelow() {
        Random random = new Random(7);
        RockType[] rocks = RockType.values();
        for (int trial = 0; trial < 2000; trial++) {
            Strata upper = randomStrata(random, rocks), lower = randomStrata(random, rocks);
            int at = LO + random.nextInt(HI - LO);
            Strata spliced = Strata.splice(upper, lower, at);
            for (int y = LO; y <= HI; y++) {
                assertEquals(y >= at ? upper.rockAt(y) : lower.rockAt(y), spliced.rockAt(y), "trial " + trial + " y " + y);
            }
            int a = LO + random.nextInt(HI - LO), b = Math.min(HI, a + random.nextInt(30));
            int expected = spliced.rockAt(a);
            for (int y = a; y <= b; y++) if (spliced.rockAt(y) != expected) expected = -1;
            assertEquals(expected, spliced.uniformRock(a, b), "uniform " + a + ".." + b + " in trial " + trial);
        }
    }

    private static Strata randomStrata(Random random, RockType[] rocks) {
        Strata.Builder builder = new Strata.Builder();
        int cursor = HI;
        for (int u = random.nextInt(6); u > 0; u--) {
            cursor -= random.nextInt(80);
            builder.down(rocks[random.nextInt(rocks.length)], cursor);
            cursor--;
        }
        return builder.rest(rocks[random.nextInt(rocks.length)]).build();
    }
}
