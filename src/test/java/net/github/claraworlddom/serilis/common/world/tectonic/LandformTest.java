package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LandformTest {
    @Test
    void planeHasAspectButNoShelter() {
        LandformContext c = LandformContext.sample((x, z) -> 100 + 3 * x + 4 * z, 17, -11, 8);
        assertEquals(5, c.slope(), 1e-10);
        assertEquals(Math.atan2(-4, -3), c.aspect(), 1e-10);
        assertEquals(0, c.curvature(), 1e-10);
        assertEquals(0, c.valleyPosition(1), 1e-10);
    }

    @Test
    void crossSlopeCurvatureFindsChutesInEitherDirection() {
        LandformContext east = LandformContext.sample((x, z) -> 100 + 2 * x + 0.1 * z * z, 0, 0, 8);
        LandformContext south = LandformContext.sample((x, z) -> 100 + 2 * z + 0.1 * x * x, 0, 0, 8);
        LandformContext rib = LandformContext.sample((x, z) -> 100 + 2 * x - 0.1 * z * z, 0, 0, 8);
        assertEquals(0.2, east.crossSlopeCurvature(), 1e-10);
        assertEquals(east.valleyPosition(1), south.valleyPosition(1), 1e-10);
        assertEquals(-east.valleyPosition(1), rib.valleyPosition(1), 1e-10);
        // A convexity along the fall line must not turn an otherwise straight slope into a rib.
        LandformContext roll = LandformContext.sample((x, z) -> 100 + 2 * x - 0.1 * x * x, 0, 0, 8);
        assertEquals(0, roll.crossSlopeCurvature(), 1e-10);
    }

    @Test
    void coldChutesRetainSnowAndSteepRibsExposeRock() {
        for (double scale : new double[]{1, 4}) {
            LandformContext chute = new LandformContext(2 * scale, 0, 0, 0, 0.2 * scale);
            LandformContext rib = new LandformContext(2 * scale, 0, 0, 0, -0.2 * scale);
            assertEquals(Material.SNOW, snow(chute, -8, scale, false));
            assertEquals(Material.ROCK, snow(rib, -8, scale, false));
            assertEquals(Material.ROCK, snow(rib, -30, scale, false));
            assertEquals(Material.ROCK, snow(chute, 3, scale, false));
            assertEquals(Material.WATER, snow(chute, -8, scale, true));
        }
    }

    @Test
    void gentlePolarGroundKeepsItsIceCap() {
        ColumnProfile p = column(false);
        SurfaceFeatures.SNOW.apply(surface(p, new LandformContext(0, 0, 0, 0, 0), -30, 1));
        assertEquals(Material.SNOW, Material.kind(p.material(100)));
        assertEquals(Material.FIRN, Material.kind(p.material(99)));
        assertEquals(Material.PACKED_ICE, Material.kind(p.material(96)));
    }

    @Test
    void contextRepeatsAtThePlanetSeamAndIsContinuousAtGridEdges() {
        TerrainSections sections = TestWorlds.planet();
        for (boolean coarse : new boolean[]{false, true}) {
            for (int z : new int[]{-5000, 0, 3200}) {
                LandformContext a = sections.landform(-16384, z, coarse);
                LandformContext b = sections.landform(16384, z, coarse);
                assertEquals(a, b);
                LandformContext left = sections.landform(-1e-6, z, coarse);
                LandformContext right = sections.landform(1e-6, z, coarse);
                assertEquals(left.slope(), right.slope(), 1e-4);
                assertEquals(left.crossSlopeCurvature(), right.crossSlopeCurvature(), 1e-4);
            }
        }
    }

    private static Material snow(LandformContext context, double temperature, double scale, boolean water) {
        ColumnProfile p = column(water);
        SurfaceFeatures.SNOW.apply(surface(p, context, temperature, scale));
        return Material.kind(p.surfaceMaterial());
    }

    private static ColumnProfile column(boolean water) {
        return new ColumnProfile(100, water ? 110 : TectonicTerrain.NO_WATER, true, Strata.of(RockType.values()[0]));
    }

    private static SurfaceFeatures.Column surface(ColumnProfile p, LandformContext context, double temperature, double scale) {
        return new SurfaceFeatures.Column(p, 0, 0, temperature, 0.5, context.slope(), false, 0, 63, scale, context);
    }
}
