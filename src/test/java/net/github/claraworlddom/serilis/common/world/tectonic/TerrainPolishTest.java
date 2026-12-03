package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SoilType;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import org.junit.jupiter.api.Test;

import java.util.function.DoubleBinaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class TerrainPolishTest {
    @Test
    void tracedBendsJoinEndpointsAndHaveNoLongStraightReach() {
        RiverCourse c = RiverCourse.trace(0, 0, 128, 0, 1, 0, 1, 0, 40, 0.4);
        assertEquals(0, c.x[0], 1e-10);
        assertEquals(128, c.x[RiverCourse.STEPS], 1e-10);
        assertEquals(0, c.z[0], 1e-10);
        assertEquals(0, c.z[RiverCourse.STEPS], 1e-10);
        double deviation = 0;
        for (int i = 0; i <= RiverCourse.STEPS; i++) {
            RiverCourse.Hit hit = c.nearest(c.x[i], c.z[i], 1);
            assertNotNull(hit);
            assertEquals(0, hit.distance(), 1e-9);
            assertEquals(i / (double) RiverCourse.STEPS, hit.t(), 1e-9);
            deviation = Math.max(deviation, Math.abs(c.z[i]));
        }
        assertTrue(deviation > 15);
        assertNull(c.nearest(500, 500, 10));
    }

    @Test
    void abandonedLoopHasAnOpenNeckAndLiesOffTheActiveStem() {
        RiverCourse c = RiverCourse.oxbow(0, 0, 128, 0, 24, 1);
        assertTrue(Math.hypot(c.x[0] - c.x[RiverCourse.STEPS], c.z[0] - c.z[RiverCourse.STEPS]) > 15);
        for (double z : c.z) assertTrue(z > 15, "oxbow overlaps its straight cutoff");
    }

    @Test
    void smallLakeFloodFindsAnEnclosedPondButNotAnOpenSlope() {
        SmallLakeGrid bowl = new SmallLakeGrid(0, 0, 128, 128,
                (x, z) -> 100 + Math.min(12, 0.01 * ((x - 64) * (x - 64) + (z - 64) * (z - 64))), 0.8);
        assertEquals(112, bowl.level(64, 64), 1e-8);
        assertEquals(bowl.level(64, 64), bowl.level(68, 68), 1e-8);
        assertTrue(Double.isNaN(bowl.level(0, 0)));
        SmallLakeGrid slope = new SmallLakeGrid(0, 0, 128, 128, (x, z) -> x * 0.2 + z * 0.1, 0.8);
        assertTrue(Double.isNaN(slope.level(64, 64)));
        SmallLakeGrid arid = new SmallLakeGrid(0, 0, 128, 128,
                (x, z) -> 100 + Math.min(12, 0.01 * ((x - 64) * (x - 64) + (z - 64) * (z - 64))), 0.1);
        assertTrue(Double.isNaN(arid.level(64, 64)));
    }

    @Test
    void regionalLakeWaterStaysAboveItsFloorAndRiversAreDeterministic() {
        WorldShape shape = new WorldShape(WorldShape.Projection.FLAT, 4096, 1);
        DoubleBinaryOperator height = (x, z) -> 230 - 0.09 * x + 0.000015 * z * z
                - 170 * Math.exp(-(x * x + z * z) / (350.0 * 350));
        Hydrology a = new Hydrology(shape, 63, height, (x, z) -> 0.8, 42);
        Hydrology b = new Hydrology(shape, 63, height, (x, z) -> 0.8, 42);
        assertTrue(a.lakeCells() > 0);
        Hydrology.Column lake = a.column(0, 0, height.applyAsDouble(0, 0));
        assertTrue(lake.waterLevel() > lake.height() + 10);
        float[][] segments = a.segments(), again = b.segments();
        assertTrue(segments.length > 0);
        assertEquals(segments.length, again.length);
        int wet = 0;
        for (int i = 0; i < segments.length; i += 17) {
            assertArrayEquals(segments[i], again[i]);
            double x = (segments[i][0] + segments[i][2]) / 2, z = (segments[i][1] + segments[i][3]) / 2;
            Hydrology.Column c = a.column(x, z, height.applyAsDouble(x, z));
            assertEquals(c, b.column(x, z, height.applyAsDouble(x, z)));
            if (Double.isFinite(c.waterLevel())) {
                assertTrue(c.waterLevel() > c.height());
                wet++;
            }
        }
        assertTrue(wet > 5, "traced courses did not receive water");
    }

    @Test
    void evaporationLeavesAnExposedClosedBasinPlaya() {
        WorldShape shape = new WorldShape(WorldShape.Projection.FLAT, 4096, 1);
        DoubleBinaryOperator height = (x, z) -> {
            double r = Math.hypot(x, z);
            return r < 600 ? 50 + 0.0004 * r * r : 194 - 0.15 * (r - 600);
        };
        Hydrology water = new Hydrology(shape, 63, height, (x, z) -> 0, 17);
        Hydrology.Column floor = water.column(0, 0, height.applyAsDouble(0, 0));
        assertFalse(Double.isFinite(floor.waterLevel()));
        assertEquals(Hydrology.WaterBody.PLAYA, water.waterBody(0, 0, false, floor.height()));
    }

    @Test
    void surfaceFeaturesSeparateLakeMudRiverGravelPlayasAndCliffDebris() {
        ColumnProfile lake = profile(true), river = profile(true), playa = profile(false), desert = profile(false), cliff = profile(false);
        LandformContext flat = new LandformContext(0, 0, 0, 0, 0);
        SurfaceFeatures.WATER_BEDS.apply(surface(lake, flat, Hydrology.WaterBody.LAKE));
        SurfaceFeatures.WATER_BEDS.apply(surface(river, new LandformContext(0.2, 0, 0, 0, 0), Hydrology.WaterBody.RIVER));
        assertEquals(Material.SOIL.with(SoilType.SILT.ordinal()), lake.material(100));
        assertEquals(Material.GRAVEL, Material.kind(river.material(100)));
        SurfaceFeatures.PLAYA.apply(surface(playa, flat, Hydrology.WaterBody.PLAYA));
        SurfaceFeatures.PLAYA.apply(surface(desert, flat, Hydrology.WaterBody.LAND));
        assertEquals(RockType.ROCK_SALT.ordinal(), Material.variant(playa.material(100)));
        assertEquals(RockType.LIMESTONE.ordinal(), Material.variant(desert.material(100)));
        SurfaceFeatures.CLIFF_DEBRIS.apply(surface(cliff, new LandformContext(0.3, 0, 0.03, 0, 0), Hydrology.WaterBody.LAND));
        assertEquals(Material.GRAVEL, Material.kind(cliff.material(100)));
    }

    @Test
    void plutonsHaveFiniteSlopingWallsAndRoofOreAndThrustsFlattenInRanges() {
        TectonicTerrain terrain = new TectonicTerrain(9, 63, WorldShape.UNBOUNDED, 1);
        Geology geology = new Geology(terrain, 63);
        Geology.Setting setting = new Geology.Setting(new Geology.ProvinceRef(1, TectonicTerrain.RegionType.CONTINENTAL),
                null, null, 160, 0, 0.8, 0, 0, 0, 0, 0, 0);
        Geology.Province province = geology.province(setting.province());
        double[] f = new double[Geology.FIELDS];
        Strata.Builder centre = new Strata.Builder().rest(RockType.LIMESTONE);
        f[Geology.F_PLUTON] = 0.9;
        geology.pluton(centre, f, setting, province, 40, 160, false);
        Strata a = centre.build();
        assertEquals(RockType.LIMESTONE.ordinal(), a.rockAt(-300));
        assertEquals(RockType.LIMESTONE.ordinal(), a.rockAt(300));
        assertNotEquals(RockType.LIMESTONE.ordinal(), a.rockAt(0));
        Strata.Builder edge = new Strata.Builder().rest(RockType.LIMESTONE);
        f[Geology.F_PLUTON] = 0.68;
        geology.pluton(edge, f, setting, province, 40, 160, false);
        Strata b = edge.build();
        int ore = 0, differences = 0;
        for (int y = -200; y <= 250; y++) {
            if (b.rockAt(y) == RockType.PORPHYRY_COPPER.ordinal()) ore++;
            if (a.rockAt(y) != b.rockAt(y)) differences++;
        }
        assertTrue(differences > 20, "intrusion wall stayed vertical");
        assertTrue(ore > 0, "arc roof lacks its ore stockwork");
        assertEquals(28, Geology.faultDip(1, true), 1e-10);
        assertEquals(60, Geology.faultDip(1, false), 1e-10);
    }

    @Test
    void solubleCavesRemainSealedRepeatAcrossTheSeamAndLeaveGraniteIntact() {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2);
        SolubleCaves caves = new SolubleCaves(new TectonicTerrain(19, 63, shape, 1), (x, z) -> 1, 63);
        int air = 0;
        for (int x = -96; x <= 96; x++) for (int y = -120; y <= 100; y++) {
            boolean hole = caves.carved(x, y, 32, 100, RockType.LIMESTONE.ordinal());
            if (hole) {
                air++;
                assertTrue(y < 100 - SolubleCaves.ROOF);
            }
            assertFalse(caves.carved(x, y, 32, 100, RockType.GRANITE.ordinal()));
            assertEquals(hole, caves.carved(x + shape.width(), y, 32, 100, RockType.LIMESTONE.ordinal()));
        }
        assertTrue(air > 0, "no passages generated in soluble rock");
    }

    @Test
    void solidSectionShortcutDoesNotFillPotentialCaves() {
        TectonicTerrain terrain = new TectonicTerrain(19, 63, WorldShape.UNBOUNDED, 1);
        TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, 63), 63);
        SolubleCaves caves = new SolubleCaves(terrain);
        ColumnProfile[] columns = new ColumnProfile[256];
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            columns[x * 16 + z] = new ColumnProfile(100, TectonicTerrain.NO_WATER, true,
                    Strata.of(RockType.LIMESTONE), caves, x, z);
        }
        TerrainSections.Footprint footprint = new TerrainSections.Footprint(0, 0, columns, true, true,
                100, 100, 100, TectonicTerrain.NO_WATER, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE);
        assertEquals(TerrainSections.MIXED, sections.uniformMaterial(footprint, 2));
        assertEquals(Material.ROCK.with(RockType.LIMESTONE.ordinal()), sections.uniformMaterial(footprint, -50));
    }

    @Test
    void continentsHaveSeededAxesAndCrustRepeatsAcrossWorldSeam() {
        TectonicTerrain t = new TectonicTerrain(123, 63, TestWorlds.PLANET, 4);
        TectonicTerrain.Plate plate = t.plateAt(0, 0).nearest();
        assertTrue(plate.elongation() > 1);
        assertEquals(1, plate.continentAxis().length(), 1e-9);
        assertEquals(0, plate.continentAxis().dot(TestWorlds.PLANET.up(plate.pos())), 1e-8);
        for (int z = -6000; z <= 6000; z += 1500) {
            assertEquals(t.crustAt(-16384, z), t.crustAt(16384, z), 1e-9);
        }
    }

    private static ColumnProfile profile(boolean wet) {
        return new ColumnProfile(100, wet ? 103 : TectonicTerrain.NO_WATER, true, Strata.of(RockType.LIMESTONE));
    }

    private static SurfaceFeatures.Column surface(ColumnProfile p, LandformContext f, Hydrology.WaterBody body) {
        return new SurfaceFeatures.Column(p, 0, 0, 12, 0.5, f.slope(), false, 0, 63, 1, f, body);
    }
}
