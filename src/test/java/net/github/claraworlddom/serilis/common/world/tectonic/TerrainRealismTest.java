package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class TerrainRealismTest {
    @Test void coldCubePaletteIncludesEverySampledMaterial() {
        var terrain=new TectonicTerrain(42,63,TestWorlds.PLANET,4);
        var sections=new TerrainSections(terrain,new ClimateModel(terrain,63),63);
        for(int cx:new int[]{0,53,177}) {
            var footprint=sections.footprint(cx,83);
            for(int sy:new int[]{-120,-64,0,4,32,112}) {
                var possible=new HashSet<Integer>();
                for(int x=0;x<16;x++)for(int z=0;z<16;z++)footprint.column(x,z).anyMaterial(sy*16,sy*16+15,m->{possible.add(m);return false;});
                for(int x=0;x<16;x+=5)for(int z=0;z<16;z+=5)for(int y=0;y<16;y+=3)
                    assertTrue(possible.contains(sections.materialAt(footprint,x,sy*16+y,z)),"cold metadata omitted a real block");
            }
        }
    }

    @Test void deeperRevisionRetainsSurfaceAndAddsBasementDomains() {
        var before=new TectonicTerrain(9,63,WorldShape.UNBOUNDED,4,1,1,1);
        var after=new TectonicTerrain(9,63,WorldShape.UNBOUNDED,4,1,1,2);
        var geology=new Geology(after,63);
        int deepDomains=0;
        for(int x=-2048;x<=2048;x+=512)for(int z=-1024;z<=1024;z+=512) {
            assertEquals(before.baseHeight(x,z),after.baseHeight(x,z),0,"deep revision changed the land surface");
            Strata rocks=geology.column(x,z,160);
            for(int y=-2032;y<=-1100;y+=32) {
                long formation=rocks.formationAt(y);
                if(Formation.origin(formation)==Formation.Origin.BASEMENT && Formation.order(formation)>=20)deepDomains++;
            }
        }
        assertTrue(deepDomains>0,"new playable depth never reaches the deeper geological domains");
    }

    @Test
    void carbonRankRetainsItsCompositionAndPackedIdsFit() {
        assertEquals(RockType.COAL, RockType.COAL.metamorphosed(1));
        assertEquals(RockType.ANTHRACITE, RockType.COAL.metamorphosed(2));
        assertEquals(RockType.GRAPHITE, RockType.COAL.metamorphosed(3));
        assertEquals(RockType.GRAPHITE, RockType.ANTHRACITE.metamorphosed(3));
        assertEquals("minecraft:coal", RockType.ANTHRACITE.miningProduct());
        assertNull(RockType.GRAPHITE.miningProduct());
        assertEquals(RockType.ROCK_SALT, RockType.ROCK_SALT.metamorphosed(3));
        assertEquals(RockType.AMPHIBOLITE, RockType.BASALT.metamorphosed(3));
        assertTrue(RockType.values().length <= 32);
    }

    @Test
    void chemicalDepositionHistoryDoesNotRequireShieldExposure() {
        Geology geology = new Geology(new TectonicTerrain(9, 63, WorldShape.UNBOUNDED, 1), 63);
        boolean buriedIron = false, shieldWithoutIron = false;
        for (long key = 0; key < 128; key++) {
            Geology.Province p = geology.province(new Geology.ProvinceRef(key, TectonicTerrain.RegionType.CONTINENTAL));
            buriedIron |= !p.shield() && p.history().ancientChemicalBasin();
            shieldWithoutIron |= p.shield() && !p.history().ancientChemicalBasin();
        }
        assertTrue(buriedIron);
        assertTrue(shieldWithoutIron);
    }

    @Test
    void deepColumnsContainBasementComplexesRatherThanOneEndlessRock() {
        TectonicTerrain terrain = new TectonicTerrain(42, 63, TestWorlds.PLANET, 4);
        Geology geology = new Geology(terrain, 63);
        var regionalRocks = new HashSet<Integer>();
        int variedColumns = 0;
        for (int x : new int[]{2837, 856, 15255}) {
            int surface = (int) terrain.baseHeight(x, 1337);
            Strata strata = geology.column(x, 1337, surface);
            var rocks = new HashSet<Integer>();
            for (int y = surface - 600; y >= surface - 2300; y -= 4) rocks.add(strata.rockAt(y));
            regionalRocks.addAll(rocks);
            if (rocks.size() >= 3) variedColumns++;
            assertTrue(strata.layers() < 160, "unbounded interval growth");
        }
        assertTrue(variedColumns >= 2, "most sampled basement columns remain monotonous");
        assertTrue(regionalRocks.size() >= 4, "no regional basement diversity");
    }

    @Test
    void copperNeedsMineralizingHistoryAndLeavesBarrenStockworkGaps() {
        Geology geology = new Geology(new TectonicTerrain(9, 63, WorldShape.UNBOUNDED, 1), 63);
        Geology.Setting setting = new Geology.Setting(new Geology.ProvinceRef(1, TectonicTerrain.RegionType.CONTINENTAL),
                null, null, 160, 0, 0.8, 0, 0, 0, 0, 0, 0);
        Geology.Province p = geology.province(setting.province());
        double[] fields = new double[Geology.FIELDS];
        fields[Geology.F_PLUTON] = 0.72;
        int[] counts = new int[2];
        for (int state = 0; state < 2; state++) {
            var history = new Geology.History(false, 0.5, 1, state, 0);
            var province = new Geology.Province(p.sequence(), p.shield(), p.cover(), p.thickness(), p.basement(),
                    p.coal(), p.salt(), p.dioriteArc(), p.chalkSea(), p.dikeAngle(), history);
            var builder = new Strata.Builder().rest(RockType.LIMESTONE);
            geology.pluton(builder, fields, setting, province, 40, 160, false);
            Strata strata = builder.build();
            int first = Integer.MAX_VALUE, last = Integer.MIN_VALUE;
            for (int y = -200; y < 300; y++) if (strata.rockAt(y) == RockType.PORPHYRY_COPPER.ordinal()) {
                counts[state]++;
                first = Math.min(first, y);
                last = Math.max(last, y);
            }
            if (state == 1) assertTrue(counts[state] < last - first, "ore is a continuous roof rind");
        }
        assertEquals(0, counts[0]);
        assertTrue(counts[1] > 2);
    }

    @Test
    void caveFrequencyRespondsToRechargeAndOrdinaryAperturesStayConfined() {
        TectonicTerrain terrain = new TectonicTerrain(19, 63, WorldShape.UNBOUNDED, 1);
        SolubleCaves dry = new SolubleCaves(terrain, (x, z) -> 0, 63);
        SolubleCaves wet = new SolubleCaves(terrain, (x, z) -> 1, 63);
        int dryAir = 0, wetAir = 0, apertures = 0, totalWidth = 0;
        for (int z = 0; z < 96; z += 16) for (int y = -160; y < 80; y += 3) {
            for (int x = 0; x < 160; x++) {
                if (dry.carved(x, y, z, 100, RockType.LIMESTONE.ordinal())) dryAir++;
                boolean hole = wet.carved(x, y, z, 100, RockType.LIMESTONE.ordinal());
                if (hole) {
                    wetAir++;
                    if (wetAir % 8 == 0) {
                        // A row can follow a passage along its length. Use its narrower horizontal axis.
                        int wx = 1, wz = 1;
                        for (int sign : new int[]{-1, 1}) {
                            for (int d = 1; d < 16 && wet.carved(x + sign * d, y, z, 100, RockType.LIMESTONE.ordinal()); d++) wx++;
                            for (int d = 1; d < 16 && wet.carved(x, y, z + sign * d, 100, RockType.LIMESTONE.ordinal()); d++) wz++;
                        }
                        totalWidth += Math.min(wx, wz);
                        apertures++;
                    }
                }
            }
        }
        assertTrue(wetAir > 100);
        assertTrue(dryAir * 4 < wetAir, "dry and wet districts have similar cave frequency");
        assertTrue(totalWidth / (double) apertures < 6, "ordinary transverse apertures are too broad");
        System.out.printf("controlled caves: wet=%d dry=%d mean horizontal aperture=%.2f blocks (%d samples)%n",
                wetAir, dryAir, totalWidth / (double) apertures, apertures);
    }

    @Test
    void largePassagesRequireAThickContinuousSolublePackage() {
        Strata host = new Strata.Builder().down(RockType.GRANITE, 80).down(RockType.LIMESTONE, 30)
                .down(RockType.MARBLE, 0).rest(RockType.GRANITE).build();
        assertEquals(80, host.solubleThickness(40, 256));
        assertEquals(80, host.solubleThickness(10, 256));
        assertEquals(0, host.solubleThickness(-1, 256));
        assertEquals(256, Strata.of(RockType.LIMESTONE).solubleThickness(-10000, 256));
    }

    @Test
    void developedDistrictsCanEnlargePassagesButThinBedsCannot() {
        TectonicTerrain terrain = new TectonicTerrain(19, 63, WorldShape.UNBOUNDED, 1);
        SolubleCaves caves = new SolubleCaves(terrain, (x, z) -> 1, 63);
        Strata thick = Strata.of(RockType.LIMESTONE);
        Strata thin = new Strata.Builder().down(RockType.GRANITE, 40).down(RockType.LIMESTONE, -39)
                .rest(RockType.GRANITE).build();
        int enlarged = 0;
        for (int z = -4096; z <= 4096; z += 512) for (int x = -8192; x <= 8192; x += 128) {
            for (int y = -36; y < 36; y += 4) {
                boolean ordinary = caves.carved(x, y, z, 200, RockType.LIMESTONE.ordinal());
                boolean developed = caves.carved(x, y, z, 200, RockType.LIMESTONE.ordinal(), thick);
                // Exactly 80 blocks is eligible; this 79-block bed is not, even where recharge is high.
                assertEquals(ordinary, caves.carved(x, y, z, 200, RockType.LIMESTONE.ordinal(), thin));
                if (developed && !ordinary) enlarged++;
            }
        }
        assertTrue(enlarged > 0, "rare enlarged passage branch never activates in developed wet districts");
    }

    @Test
    void softMouthsFlareWithoutChangingRoutingOrRaisingDams() {
        WorldShape shape = new WorldShape(WorldShape.Projection.FLAT, 4096, 1);
        java.util.function.DoubleBinaryOperator height = (x, z) -> 230 - 0.09 * x + 0.000015 * z * z
                - 170 * Math.exp(-(x * x + z * z) / (350.0 * 350));
        Hydrology rock = new Hydrology(shape, 63, height, (x, z) -> 0.8, 42, (x, z) -> 0);
        Hydrology soft = new Hydrology(shape, 63, height, (x, z) -> 0.8, 42, (x, z) -> 1);
        float[][] segments = rock.segments(), softSegments = soft.segments();
        assertEquals(segments.length, softSegments.length);
        int changed = 0;
        for (int i = 0; i < segments.length; i++) {
            assertArrayEquals(segments[i], softSegments[i]);
            float[] s = segments[i];
            double x = (s[0] + s[2]) / 2, z = (s[1] + s[3]) / 2;
            if (height.applyAsDouble(x, z) > 85) continue;
            for (int offset = -48; offset <= 48; offset += 4) {
                double base = height.applyAsDouble(x, z + offset);
                Hydrology.Column a = rock.column(x, z + offset, base), b = soft.column(x, z + offset, base);
                assertTrue(b.height() <= a.height() + 1e-8, "soft outlet created a raised apron");
                if (b.height() < a.height() - 0.5) changed++;
                if (Double.isFinite(b.waterLevel())) assertTrue(b.waterLevel() > b.height());
            }
        }
        assertTrue(changed > 20, "soft substrate did not affect any mouth banks");
    }
}
