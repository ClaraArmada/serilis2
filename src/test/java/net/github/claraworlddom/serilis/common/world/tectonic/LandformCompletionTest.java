package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LandformCompletionTest {
    @Test void continentGeometryScalesWithoutChangingHeightOrLocalDetailConstants() {
        TectonicTerrain reference = terrain(32768);
        for (int width : new int[]{16384, 65536, 40_000_000}) {
            TectonicTerrain other = terrain(width);
            double factor = width / 32768.0;
            assertEquals(reference.PLATE_SPACING * factor, other.PLATE_SPACING, 1e-6);
            assertEquals(reference.REGION_SPACING * factor, other.REGION_SPACING, 1e-6);
            assertEquals(reference.verticalScale(), other.verticalScale());
            for (int z : new int[]{-5000, 0, 4500}) {
                assertEquals(reference.crustAt(2100, z), other.crustAt(2100 * factor, z * factor), 1e-8);
            }
        }
        assertEquals(7, TectonicTerrain.DETAIL_SCALE);
    }

    @Test void mapBoundsAndExperimentalWarningsAreExplicit() {
        WorldShape earth = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 40_000_000, 2);
        assertEquals(20_000_000, earth.height());
        assertTrue(WorldScales.experimental(earth));
        assertFalse(WorldScales.experimental(TestWorlds.PLANET));
        assertThrows(IllegalArgumentException.class, () -> new WorldShape(WorldShape.Projection.FLAT, 40_000_000, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new WorldShape(WorldShape.Projection.FLAT, 4096, Double.POSITIVE_INFINITY));
    }

    @Test void hugeWorldsKeepPhysicalLocalDrainageGradients() throws Exception {
        TectonicTerrain earth = terrain(40_000_000);
        var flow = TectonicTerrain.class.getDeclaredMethod("computeFlow", int.class, int.class); flow.setAccessible(true);
        double strongest = 0;
        for (int i = 0; i < 16; i++) {
            double[] gradient = (double[]) flow.invoke(earth, 1000 + i * 127, -1500 + i * 31);
            strongest = Math.max(strongest, Math.hypot(gradient[0], gradient[1]));
        }
        assertTrue(strongest > 0.001, "local drainage disappeared when continental slopes were scaled to Earth size");
    }

    @Test void uTroughHasBroadFloorFiniteWallsAndNoCentrelineMoraineDam() {
        var path = new GlacialLandforms.Path(new double[]{0, 100, 200}, new double[]{0, 0, 0},
                new double[]{300, 280, 260}, new double[]{200, 180, 160}, new double[]{100, 100, 100});
        assertEquals(180, GlacialLandforms.apply(path, 100, 0, 280, true).height());
        assertTrue(GlacialLandforms.apply(path, 100, 30, 280, true).height() < 190);
        assertEquals(280, GlacialLandforms.apply(path, 100, 100, 280, true).height());
        assertEquals(0, GlacialLandforms.apply(path, 100, 0, 280, true).debris());
        assertTrue(GlacialLandforms.apply(path, 100, 112, 220, true).debris() > 0);
        assertEquals(0, GlacialLandforms.apply(path, 200, 112, 200, true).debris(), 1e-10);
        assertEquals(280, GlacialLandforms.apply(path, 100, 151, 280, true).height());
        var bend = new GlacialLandforms.Path(new double[]{0, 100, 100}, new double[]{0, 0, 100},
                new double[]{300, 280, 260}, new double[]{250, 150, 100}, new double[]{100, 100, 100});
        assertEquals(GlacialLandforms.apply(bend, 70, 30 - 1e-4, 300, false).height(),
                GlacialLandforms.apply(bend, 70, 30 + 1e-4, 300, false).height(), 0.01,
                "nearest-segment bisector leaves an artificial step across the valley");
    }

    @Test void coldReliefProducesCoherentDownhillSystemsWithOpenOutlets() {
        TectonicTerrain t = new TectonicTerrain(19, 63, WorldShape.UNBOUNDED, 4, 0, 0);
        GlacialLandforms glaciers = new GlacialLandforms(t, 63, (x, z) -> 1500 + x * 0.2 + z * 0.07);
        int systems = 0;
        for (int x = -2; x <= 2; x++) for (int z = -5; z <= -2; z++) {
            var system = glaciers.build(x, 0, z);
            if (system.main() == null) continue;
            systems++;
            var path = system.main();
            for (int k = 1; k < path.floor().length; k++) {
                assertTrue(path.floor()[k] < path.floor()[k - 1], "uphill glacial floor");
                assertTrue(path.floor()[k] <= path.ground()[k]);
            }
            int last = path.floor().length - 1;
            assertEquals(path.ground()[last], path.floor()[last], 1e-10);
        }
        assertTrue(systems > 0);
        assertTrue(systems < 20, "glaciation fills every district");
        GlacialLandforms flat = new GlacialLandforms(t, 63, (x, z) -> 1500);
        assertNull(flat.build(0, 0, -4).main());
    }

    @Test void landformTransitionIsContinuousAndKeepsExactEndpoints() {
        TerrainSections s = TestWorlds.planet();
        assertEquals(s.landform(6814, 790, false), s.landform(6814, 790, 8));
        assertEquals(s.landform(6814, 790, true), s.landform(6814, 790, 32));
        assertEquals(s.landform(6814, 790, 16 - 1e-6).slope(), s.landform(6814, 790, 16 + 1e-6).slope(), 1e-5);
    }

    @Test void differentialWeatheringRetainsResistantCliffFormers() {
        assertTrue(RockType.SHALE.erosionResistance() < RockType.LIMESTONE.erosionResistance());
        assertTrue(RockType.CLAYSTONE.erosionResistance() < RockType.SANDSTONE.erosionResistance());
        assertTrue(RockType.CHALK.erosionResistance() < RockType.QUARTZITE.erosionResistance());
    }

    @Test void compoundIntrusionsHaveFiniteRoofApophyses() {
        Geology geology = new Geology(new TectonicTerrain(9, 63, WorldShape.UNBOUNDED, 1, 0, 0), 63);
        Geology.Setting s = new Geology.Setting(new Geology.ProvinceRef(1, TectonicTerrain.RegionType.CONTINENTAL),
                null, null, 160, 0, 0.8, 0, 0, 0, 0, 0, 0);
        double[] fields = new double[Geology.FIELDS];
        fields[Geology.F_PLUTON] = 0.9; fields[Geology.F_LOBE] = 0.5; fields[Geology.F_FOLD] = 0.2;
        Strata.Builder builder = new Strata.Builder().rest(RockType.LIMESTONE);
        geology.pluton(builder, fields, s, geology.province(s.province()), 40, 160, false);
        Strata strata = builder.build();
        assertNotEquals(RockType.LIMESTONE.ordinal(), strata.rockAt(200), "roof branch did not extend the parent stock");
        assertEquals(RockType.LIMESTONE.ordinal(), strata.rockAt(300));
        assertEquals(RockType.LIMESTONE.ordinal(), strata.rockAt(-300));
    }

    @Test void largeWorldLocalRiverWindowsShareOutletsAndStayWaterFilled() throws Exception {
        WorldShape shape = new WorldShape(WorldShape.Projection.FLAT, 1_048_576, 2);
        java.util.function.DoubleBinaryOperator height = (x, z) -> 230 - x * 0.0008 + z * z / (1048576.0 * 1048576) * 200;
        Hydrology h = new Hydrology(shape, 63, height, (x, z) -> 0.8, 42);
        assertTrue(h.routingCells() <= 65536);
        assertTrue(h.routingCellSize() > 1024);
        var field = Hydrology.class.getDeclaredField("courses"); field.setAccessible(true);
        RiverCourse[] courses = (RiverCourse[]) field.get(h);
        var refine = Hydrology.class.getDeclaredMethod("refine", int.class, int.class, int.class); refine.setAccessible(true);
        int checked = 0;
        for (int i = 0; i < courses.length && checked < 8; i++) {
            if (courses[i] == null) continue;
            RiverCourse a = (RiverCourse) refine.invoke(h, i, 0, 0), b = (RiverCourse) refine.invoke(h, i, 1, 0);
            assertEquals(a.x[RiverCourse.STEPS], b.x[0], 1e-9);
            assertEquals(a.z[RiverCourse.STEPS], b.z[0], 1e-9);
            Hydrology.Column c = h.column(b.x[0], b.z[0], height.applyAsDouble(b.x[0], b.z[0]));
            assertTrue(c.waterLevel() > c.height());
            checked++;
        }
        assertEquals(8, checked);
    }

    private static TectonicTerrain terrain(int width) {
        return new TectonicTerrain(42, 63, new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, width, 2), 4, 1, 0);
    }
}
