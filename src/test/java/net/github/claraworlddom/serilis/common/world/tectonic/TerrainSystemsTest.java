package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TerrainSystemsTest {
    @Test void erosionSignalsShareTheDisplacementTraversalAndRemainBounded() {
        ErosionFilter filter = new ErosionFilter(42, TestWorlds.PLANET);
        boolean hollow = false, rib = false;
        for (int x = -2048; x <= 2048; x += 17) {
            var s = filter.sample(x, 251, 0.4, 0.2, 0.8);
            assertEquals(filter.erode(x, 251, 300, 0.4, 0.2, 63, 900, 0.8), s.displacement(), 0);
            assertTrue(Math.abs(s.position()) <= 1);
            hollow |= s.position() > 0.1; rib |= s.position() < -0.1;
        }
        assertTrue(hollow && rib);
        assertEquals(0, filter.sample(12, 251, 0.4, 0.2, 0).position());
    }

    @Test void formationIdentitySurvivesAlterationSplicingAndSameRockContacts() {
        long a = Formation.id(42, Formation.Origin.SEDIMENTARY, 20, 1);
        long b = Formation.id(42, Formation.Origin.SEDIMENTARY, 20, 2);
        var builder = new Strata.Builder().down(RockType.LIMESTONE, 0, a).rest(RockType.LIMESTONE, b);
        builder.alter(-8, 8, RockType.MARBLE);
        Strata s = builder.build();
        assertEquals(a, s.formationAt(4)); assertEquals(b, s.formationAt(-4));
        assertEquals(RockType.MARBLE.ordinal(), s.uniformRock(-4, 4));
        assertEquals(Formation.Origin.SEDIMENTARY, Formation.origin(a)); assertEquals(20, Formation.order(a));
        Strata other = new Strata.Builder().rest(RockType.MARBLE, b).build();
        Strata joined = Strata.splice(s, other, 2);
        assertEquals(b, joined.formationAt(1)); assertEquals(a, joined.formationAt(2));
        assertEquals(RockType.MARBLE.ordinal(), joined.uniformRock(0, 5));
    }

    @Test void youngerIntrusionReplacesProvenanceOnlyInsideItsFiniteBody() {
        long bed = Formation.id(3, Formation.Origin.SEDIMENTARY, 20, 0);
        long stock = Formation.id(3, Formation.Origin.INTRUSIVE, 50, 0);
        Strata s = new Strata.Builder().rest(RockType.LIMESTONE, bed)
                .paint(-10, 10, RockType.GRANITE, stock).build();
        assertEquals(stock, s.formationAt(0)); assertEquals(bed, s.formationAt(11)); assertEquals(bed, s.formationAt(-11));
        assertTrue(Formation.order(s.formationAt(0)) > Formation.order(s.formationAt(11)));
    }

    @Test void regionalTributariesHaveDownhillLevelsAndConnectToKnownTrunkOutlets() {
        RiverCourse trunk = RiverCourse.trace(0, 0, 512, 0, 1, 0, 1, 0, 0, 0);
        var h = (java.util.function.DoubleBinaryOperator) (x, z) -> 120 - x * 0.02 + z * z * 0.002;
        var wet = RegionalDrainage.build(trunk, 110, 100, h, 1, 42);
        assertFalse(wet.branches().isEmpty());
        assertEquals(wet.branches(), RegionalDrainage.build(trunk, 110, 100, h, 1, 42).branches());
        assertTrue(RegionalDrainage.build(trunk, 110, 100, h, 0, 42).branches().isEmpty());
        for (var branch : wet.branches()) {
            assertTrue(branch.upper() > branch.lower());
            var at = branch; int steps = 0;
            while (Math.abs(at.bz()) > 1e-8) {
                double x = at.bx(), z = at.bz();
                var next = wet.branches().stream().filter(b -> b.ax() == x && b.az() == z).findFirst();
                assertTrue(next.isPresent(), "tributary terminates before reaching the trunk");
                assertEquals(at.lower(), next.get().upper()); at = next.get();
                assertTrue(++steps < RegionalDrainage.N, "routing cycle");
            }
            assertEquals(110 - at.bx() / 512 * 10, at.lower(), 1e-8);
        }
    }

    @Test void coastProfilesKeepCliffTopsAndDoNotGiveClayTheSameRockBench() {
        assertEquals(150, CoastalLandforms.profile(new CoastalLandforms.Sample(-80, 1, 0, RockType.CHALK), 150, 63));
        assertEquals(60.5, CoastalLandforms.profile(new CoastalLandforms.Sample(0, 1, 0, RockType.CHALK), 150, 63));
        assertEquals(150, CoastalLandforms.profile(new CoastalLandforms.Sample(0, 1, 0, RockType.CLAYSTONE), 150, 63));
        assertEquals(40, CoastalLandforms.profile(new CoastalLandforms.Sample(0, 1, 0, RockType.GRANITE), 40, 63));
        double before = CoastalLandforms.profile(new CoastalLandforms.Sample(-19 - 1e-5, 1, 0, RockType.CHALK), 150, 63);
        double after = CoastalLandforms.profile(new CoastalLandforms.Sample(-19 + 1e-5, 1, 0, RockType.CHALK), 150, 63);
        assertEquals(before, after, 0.001);
        // A change of the nearest 32-block donor must not switch the whole cliff on/off at a grid line.
        double mixedA = CoastalLandforms.profile(new CoastalLandforms.Sample(-16, 1, 0, RockType.CHALK, 1, 0.5, 9.5), 150, 63);
        double mixedB = CoastalLandforms.profile(new CoastalLandforms.Sample(-16, 1, 0, RockType.CLAYSTONE, 2, 0.5, 9.5), 150, 63);
        assertEquals(mixedA, mixedB);
        assertEquals(150, CoastalLandforms.profile(new CoastalLandforms.Sample(64 - 1e-5, 1, 0, RockType.GRANITE), 150, 63), 1e-6);
    }

    @Test void connectedConduitsRetainConfinedCrossSectionsAndMeetAtTheirNodes() {
        var network = new KarstNetwork(new KarstNetwork.Passage[]{
                new KarstNetwork.Passage(0, 100, 0, 24, 80, 8, 1.2, 1.8),
                new KarstNetwork.Passage(24, 80, 8, 48, 60, 16, 1.2, 1.8)});
        for (int k = 0; k <= 96; k++) {
            double t = k / 96.0;
            assertTrue(network.carved(t * 48, 100 - t * 40, t * 16));
        }
        assertFalse(network.carved(24, 80, 12));
        assertTrue(KarstNetwork.carbonate(RockType.MARBLE));
        assertFalse(KarstNetwork.carbonate(RockType.GRANITE));
    }
}
