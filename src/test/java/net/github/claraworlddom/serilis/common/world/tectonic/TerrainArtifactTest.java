package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TerrainArtifactTest {
    @Test
    void crestKeepsItsMountainButLosesTheErosionNeedle() {
        TectonicTerrain t = TestWorlds.planet().terrain();
        int peakX = 0, peak = Integer.MIN_VALUE;
        for (int x = 7230; x <= 7300; x++) {
            int h = t.heightAt(x, 790);
            if (h > peak) {
                peak = h;
                peakX = x;
            }
        }
        assertTrue(peak > 600, "mountain was flattened away");
        int prominence = peak - Math.max(t.heightAt(peakX - 16, 790), t.heightAt(peakX + 16, 790));
        assertTrue(prominence <= 30, "crest prominence over 16 blocks: " + prominence + " (previously 66)");
        assertTrue(t.heightAt(7258, 790) - t.baseHeight(7258, 790) < 8, "erosion still raises the narrow crest");
    }

    @Test
    void contactsGoDeeperAsTheirBoundedMigrationLimitIsApproached() {
        assertEquals(0, Geology.contactDepth(0));
        assertTrue(Geology.contactDepth(160) > Geology.contactDepth(80));
        assertTrue(Geology.contactDepth(319) > 100000);
        assertTrue(Double.isInfinite(Geology.contactDepth(320)));
        assertTrue(Double.isInfinite(Geology.contactDepth(321)));
    }

    @Test
    void provinceSearchIncludesAllSitesInsideTheRequestedInfluence() {
        TectonicTerrain t = new TectonicTerrain(19, 63, WorldShape.UNBOUNDED, 1);
        WorldShape.Vec w = new WorldShape.Vec(200, 0, 300);
        double within = 1000, nearest = Double.POSITIVE_INFINITY;
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            nearest = Math.min(nearest, Math.sqrt(w.distSq(t.region(x, 0, z).pos())));
        }
        Set<Long> expected = new HashSet<>();
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            var r = t.region(x, 0, z);
            if (Math.sqrt(w.distSq(r.pos())) <= nearest + within) expected.add(TectonicTerrain.provinceKey(r));
        }
        Set<Long> actual = new HashSet<>();
        for (var r : t.provinceCandidates(w, within).regions()) actual.add(TectonicTerrain.provinceKey(r));
        assertTrue(expected.size() > 9, "fixture must reach beyond the old 3x3 search");
        assertEquals(expected, actual);
    }

    @Test
    void beachWeatheringContainsBothMaterialsInsideItsTransitionBand() {
        int sand = 0, soil = 0;
        for (int x = 0; x < 512; x++) {
            ColumnProfile p = new ColumnProfile(64, TectonicTerrain.NO_WATER, true, Strata.of(RockType.SHALE));
            LandformContext context = new LandformContext(0.8, 0, 0, 0, 0);
            var column = new SurfaceFeatures.Column(p, x, 0, 15, 0.5, 0.8, false, 0.3, 63, 1, context);
            SurfaceFeatures.GROUND.apply(column);
            if (Material.kind(p.material(64)) == Material.SAND) sand++;
            if (Material.kind(p.material(64)) == Material.SOIL) soil++;
            assertEquals(RockType.SHALE.ordinal(), p.rockAt(64), "weathering changed the bedrock");
        }
        assertTrue(sand > 10 && soil > 10, "expected a mixed weathering band: " + sand + " sand, " + soil + " soil");
    }

    @Test
    void riverMapNoLongerHasTheStraightSandSoilStrip() {
        TerrainSections sections = TestWorlds.planet();
        int run = 0, longest = 0;
        for (int z = -988; z <= -952; z++) {
            Material a = Material.kind(sections.column(9903, z).surfaceMaterial());
            Material b = Material.kind(sections.column(9904, z).surfaceMaterial());
            boolean edge = a == Material.SAND && b == Material.SOIL || a == Material.SOIL && b == Material.SAND;
            run = edge ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        assertTrue(longest <= 12, "straight sand/soil edge length: " + longest + " (previously 36)");
    }
}
