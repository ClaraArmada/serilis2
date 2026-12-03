package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Revision 5 (volcanoes, magma bodies, aquifers, hydrothermal features): present only from revision 5, continuous,
 * consistent between whole chunks and single columns, and honest about the section shortcuts.
 */
class VolcanismTest {
    private static TerrainSections revision5;

    static synchronized TerrainSections revision5() {
        if (revision5 == null) {
            TectonicTerrain terrain = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, 5);
            revision5 = new TerrainSections(terrain, new ClimateModel(terrain, TestWorlds.SEA_LEVEL), TestWorlds.SEA_LEVEL);
        }
        return revision5;
    }

    /** {kind, composition, active, x, z} of every volcano, parsed from the diagnostics listing. */
    private static List<String[]> volcanoes() {
        return revision5().terrain().listVolcanoes().stream().map(line -> line.split(" ")).toList();
    }

    @Test
    void onlyRevisionFiveAndSixHaveVolcanism() {
        for (int revision = 0; revision <= 4; revision++) {
            TectonicTerrain t = new TectonicTerrain(TestWorlds.SEED, TestWorlds.SEA_LEVEL, TestWorlds.PLANET, 4, 1, 1, revision);
            assertFalse(t.hasVolcanism(), "revision " + revision);
            assertTrue(t.listVolcanoes().isEmpty());
        }
        assertTrue(revision5().terrain().hasVolcanism());
        assertTrue(new TectonicTerrain(TestWorlds.SEED, 63, TestWorlds.PLANET, 4, 1, 1, 6).deepBasement());
    }

    @Test
    void volcanoesOfSeveralKindsExist() {
        List<String[]> all = volcanoes();
        assertTrue(all.size() >= 8, all.size() + " volcanoes");
        assertTrue(all.stream().map(v -> v[0]).distinct().count() >= 3, "kinds: " + all.stream().map(v -> v[0]).distinct().toList());
        assertTrue(all.stream().anyMatch(v -> v[2].equals("active")));
    }

    @Test
    void edificesAreContinuous() {
        // steps the volcano adds: compared with the same line before volcanism (sea floors have their own scarps)
        TectonicTerrain t = revision5().terrain();
        TectonicTerrain before = StructuralReliefTest.revision3().terrain();
        for (String[] v : volcanoes()) {
            if (v[0].equals("ridge_vents")) continue;
            int x = Integer.parseInt(v[3]), z = Integer.parseInt(v[4]);
            int previous = t.lodColumnAt(t.shape().canonicalX(x - 1600), z)[0];
            int previousBefore = before.lodColumnAt(t.shape().canonicalX(x - 1600), z)[0];
            for (int k = -1599; k <= 1600; k += 2) {
                int px = t.shape().canonicalX(x + k);
                int h = t.lodColumnAt(px, z)[0], hb = before.lodColumnAt(px, z)[0];
                // caldera ring walls are cliffs by design; everything else must stay a slope
                int allowed = v[0].equals("caldera") ? 48 : 24;
                assertTrue(Math.abs(h - previous) < allowed + Math.abs(hb - previousBefore),
                        "step " + previous + " -> " + h + " crossing " + String.join(" ", v) + " at offset " + k);
                previous = h;
                previousBefore = hb;
            }
        }
    }

    @Test
    void activeVolcanoesHaveMoltenChambersAndDormantOnesMush() {
        TerrainSections sections = revision5();
        int molten = 0, mush = 0;
        for (String[] v : volcanoes()) {
            if (v[0].equals("ridge_vents") || v[0].equals("cinder_field")) continue;
            int x = Integer.parseInt(v[3]), z = Integer.parseInt(v[4]);
            ColumnProfile p = sections.column(sections.terrain().shape().canonicalX(x), z);
            boolean foundMolten = false, foundMush = false;
            for (int y = -1024; y < p.height(); y++) {
                Material kind = Material.kind(p.material(y));
                foundMolten |= kind == Material.MOLTEN;
                foundMush |= kind == Material.MUSH;
            }
            if (foundMolten) molten++;
            if (foundMush) mush++;
            if (v[2].equals("dormant")) assertFalse(foundMolten && !v[0].equals("shield"), "molten under dormant " + String.join(" ", v));
        }
        assertTrue(molten > 0, "no molten chamber found under any active volcano");
        assertTrue(mush > 0, "no crystal mush found");
    }

    @Test
    void volcanicChunksMatchColumnsAndUniformSectionsAreUniform() {
        TerrainSections sections = revision5();
        String[] v = volcanoes().stream().filter(s -> s[2].equals("active") && !s[0].equals("ridge_vents") && !s[0].equals("cinder_field"))
                .findFirst().orElseThrow();
        int x = Integer.parseInt(v[3]), z = Integer.parseInt(v[4]);
        int checkedSections = 0;
        for (int[] offset : new int[][]{{0, 0}, {24, -40}, {-70, 30}}) {
            int sx = Math.floorDiv(x + offset[0], 16), sz = Math.floorDiv(z + offset[1], 16);
            TerrainSections.Footprint footprint = sections.footprint(sx, sz);
            for (int lx = 0; lx < 16; lx += 5) {
                for (int lz = 0; lz < 16; lz += 5) {
                    ColumnProfile alone = sections.column(sx * 16 + lx, sz * 16 + lz), inChunk = footprint.column(lx, lz);
                    for (int y = -1024; y <= alone.topNonAirY() + 2; y += 3) {
                        assertEquals(alone.material(y), inChunk.material(y), "material at " + (sx * 16 + lx) + ", " + y + ", " + (sz * 16 + lz));
                    }
                }
            }
            for (int sectionY = -64; sectionY < (footprint.highestTop() >> 4) + 1; sectionY++) {
                int uniform = sections.uniformMaterial(footprint, sectionY);
                if (uniform == TerrainSections.MIXED) continue;
                checkedSections++;
                for (int bx = 0; bx < 16; bx += 3) for (int bz = 0; bz < 16; bz += 3) for (int by = 0; by < 16; by += 3) {
                    assertEquals(uniform, sections.materialAt(footprint, bx, sectionY * 16 + by, bz), "section " + sectionY);
                }
            }
        }
        assertTrue(checkedSections > 0);
    }

    @Test
    void aquifersHoldWaterUnderARoofOrInACenote() {
        TerrainSections sections = revision5();
        List<String> aquifers = sections.listAquifers(-16000, -7000, 16000, 7000);
        assertTrue(aquifers.size() >= 10, aquifers.size() + " aquifers");
        int underground = 0;
        for (String line : aquifers.subList(0, Math.min(12, aquifers.size()))) {
            String[] f = line.split(" ");
            int x = Integer.parseInt(f[1]), z = Integer.parseInt(f[2]);
            ColumnProfile p = sections.column(sections.terrain().shape().canonicalX(x), z);
            boolean cenote = line.contains("cenote");
            for (int y = p.height() - 260; y < p.height() - 2; y++) {
                if (p.material(y) == Material.WATER.id() && (cenote || Material.kind(p.material(p.height())).solid())) {
                    underground++;
                    break;
                }
            }
        }
        assertTrue(underground > 0, "no aquifer water found under any of the first aquifers");
    }

    /** The bodies below are on the scale of the volcano: a caldera's chamber is about as wide as the caldera. */
    @Test
    void plumbingIsOnTheScaleOfTheVolcano() {
        Volcanism volcanism = revision5().terrain().volcanism();
        int checked = 0;
        for (String[] s : volcanoes()) {
            Volcanism.Volcano v = volcanism.nearest(Integer.parseInt(s[3]), Integer.parseInt(s[4]));
            if (v == null || v.kind == Volcanism.Kind.RIDGE_VENTS || v.kind == Volcanism.Kind.CINDER_FIELD) continue;
            double widest = 0;
            for (Volcanism.Lens l : v.plumbing.lenses()) widest = Math.max(widest, l.radius() * l.aspect());
            double expected = switch (v.kind) {
                case CALDERA -> 0.7 * v.radius;
                case STRATO -> 0.4 * v.radius;
                default -> 0.06 * v.radius;
            };
            assertTrue(widest >= expected, v.kind + " at " + s[3] + " " + s[4] + ": widest body " + widest + " for radius " + v.radius);
            if (v.kind == Volcanism.Kind.SHIELD) assertTrue(v.plumbing.rifts().length >= 2 && v.plumbing.sills().length >= 6, "shield without rifts or deep sills");
            if (v.plume) assertTrue(v.plumbing.pipes().length >= 3, "plume without a stem");
            checked++;
        }
        assertTrue(checked > 4);
    }

    /** Vents are not blocks: each has a throat of rubble or water up from a source below the surface. */
    @Test
    void ventsHaveThroatsFromASource() {
        TerrainSections sections = revision5();
        int sites = 0;
        for (String[] v : volcanoes()) {
            if (!v[2].equals("active") && !v[0].equals("caldera")) continue;
            int x = Integer.parseInt(v[3]), z = Integer.parseInt(v[4]);
            for (int cz = (z >> 4) - 70; cz <= (z >> 4) + 70 && sites < 12; cz += 1) {
                for (int cx = (x >> 4) - 70; cx <= (x >> 4) + 70 && sites < 12; cx += 1) {
                    if (Math.hypot(cx * 16 - x, cz * 16 - z) > 1100) continue;
                    for (TerrainSections.VentSite site : sections.ventSites(sections.terrain().shape().canonicalX(cx * 16) >> 4, cz)) {
                        ColumnProfile p = sections.column(site.x(), site.z());
                        assertEquals(site.kind(), p.vent());
                        assertTrue(site.sourceY() < Math.max(p.height(), p.waterLevel()), "source above the surface: " + site);
                        Material above = Material.kind(p.material(site.sourceY() + 1));
                        assertTrue(above == Material.GRAVEL || above == Material.WATER, site + " throat starts with " + above);
                        sites++;
                    }
                }
            }
            if (sites >= 12) break;
        }
        assertTrue(sites > 0, "no vent sites found");
    }

    @Test
    void finderFindsFeaturesNearestFirst() {
        FeatureFinder finder = revision5().finder();
        var volcanoes = finder.find(FeatureFinder.Feature.VOLCANO, 0, 0, 30000, 5);
        assertEquals(5, volcanoes.size());
        for (int k = 1; k < volcanoes.size(); k++) assertTrue(volcanoes.get(k).distance() >= volcanoes.get(k - 1).distance());
        assertFalse(finder.find(FeatureFinder.Feature.FUMAROLE, 0, 0, 30000, 2).isEmpty(), "no fumarole anywhere");
        assertFalse(finder.find(FeatureFinder.Feature.AQUIFER, 0, 0, 6000, 2).isEmpty(), "no aquifer near the origin");
    }

    @Test
    void moltenRockColourAndHeatAreOrdered() {
        for (MagmaComposition c : MagmaComposition.values()) {
            int previous = -1;
            for (int heat = 0; heat < MagmaComposition.HEAT_STEPS; heat++) {
                assertEquals(c, MagmaComposition.ofVariant(c.variant(heat)));
                assertEquals(heat, MagmaComposition.heatOfVariant(c.variant(heat)));
                int colour = c.colour(heat), brightness = (colour >> 16 & 255) + (colour >> 8 & 255) + (colour & 255);
                assertTrue(brightness > previous, c + " heat " + heat + " not brighter");
                previous = brightness;
                if (heat > 0) assertTrue(c.temperature(heat) > c.temperature(heat - 1));
            }
            assertTrue(c.temperature(MagmaComposition.HEAT_STEPS - 1) <= c.liquidus);
        }
        // silica-rich melt is cooler and stiffer
        assertTrue(MagmaComposition.RHYOLITIC.liquidus < MagmaComposition.BASALTIC.liquidus);
        assertTrue(MagmaComposition.RHYOLITIC.tickDelay > MagmaComposition.BASALTIC.tickDelay);
    }
}
