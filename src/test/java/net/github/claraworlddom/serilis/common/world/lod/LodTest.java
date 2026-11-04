package net.github.claraworlddom.serilis.common.world.lod;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The LoD tile keys, the quadtree selection and the two mesh styles, on synthetic columns. */
class LodTest {
    private static final int GRASS = 1, DIRT = 2, STONE = 3, WATER = 4;
    private final LodMesher mesher = new LodMesher(material -> material * 0x404040);

    @Test
    void submergedBedsLoseSkylightWithoutHeightOverflow() {
        assertEquals(LodColumns.SKY,TerrainLodSampler.submergedLight(80,LodColumns.NONE));
        assertEquals(LodColumns.SKY,TerrainLodSampler.submergedLight(80,62));
        assertEquals(12 << 4,TerrainLodSampler.submergedLight(59,62));
        assertEquals(0,TerrainLodSampler.submergedLight(-69,62));
        assertEquals(0,TerrainLodSampler.submergedLight(-1_000_000,1_000_000));
    }

    @Test
    void compiledSectionsDoNotClaimWaterBeforeItsDrawIsAvailable() {
        byte[] mask=new byte[8];
        mask[LodSectionMask.index(0,0,0,2,2)]=(byte)(LodSectionMask.SECTION|LodSectionMask.NATIVE_COLUMN);
        assertTrue(LodSectionMask.covered(mask,0,0,0,2,2));
        assertTrue(LodSectionMask.columnReady(mask,0,0,2,2));
        assertFalse(LodSectionMask.waterCovered(mask,0,0,0,2,2));
        mask[LodSectionMask.index(0,0,0,2,2)] |= LodSectionMask.WATER_SECTION;
        assertTrue(LodSectionMask.waterCovered(mask,0,0,0,2,2));
        assertFalse(LodSectionMask.waterCovered(mask,0,1,0,2,2));
    }

    @Test
    void keysRoundTrip() {
        Random random = new Random(3);
        for (int i = 0; i < 1000; i++) {
            int level = random.nextInt(LodTile.MAX_LEVEL + 1), x = random.nextInt(1 << 20) - (1 << 19), z = random.nextInt(1 << 20) - (1 << 19);
            long key = LodTile.key(level, x, z);
            assertEquals(level, LodTile.level(key));
            assertEquals(x, LodTile.tileX(key));
            assertEquals(z, LodTile.tileZ(key));
        }
    }

    @Test
    void selectionCoversEveryPointOnce() {
        Random random = new Random(5);
        for (int trial = 0; trial < 20; trial++) {
            double cx = random.nextDouble() * 20000 - 10000, cz = random.nextDouble() * 20000 - 10000;
            LodSelector.Params p = new LodSelector.Params(cx, cz, 3000 + random.nextInt(5000), 2 + random.nextDouble() * 2, random.nextInt(3));
            List<Long> leaves = new ArrayList<>();
            LodSelector.select(p, key -> false, leaves::add);
            for (int s = 0; s < 400; s++) {
                double angle = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * p.distance() * 0.98;
                double x = cx + Math.cos(angle) * r, z = cz + Math.sin(angle) * r;
                int covering = 0;
                for (long key : leaves) {
                    int level = LodTile.level(key), span = LodTile.span(level);
                    double minX = (double) LodTile.tileX(key) * span, minZ = (double) LodTile.tileZ(key) * span;
                    if (x >= minX && x < minX + span && z >= minZ && z < minZ + span) covering++;
                }
                assertEquals(1, covering, "point " + x + ", " + z + " in trial " + trial);
            }
            // nearer tiles are never coarser than farther ones by much
            for (long key : leaves) {
                int level = LodTile.level(key);
                double d = LodSelector.distance(p, level, LodTile.tileX(key), LodTile.tileZ(key));
                assertTrue(level == p.minLevel() || d >= p.split() * LodTile.span(level) * 0.999, "tile " + LodTile.toString(key) + " should have split");
            }
        }
    }

    private static LodColumns flat(int level, int height) {
        LodColumns c = new LodColumns(level);
        for (int z = -1; z <= LodTile.CELLS; z++) {
            for (int x = -1; x <= LodTile.CELLS; x++) c.addSpan(LodColumns.cell(x, z), height, LodColumns.DEEP, GRASS, DIRT, LodColumns.SKY);
        }
        return c;
    }

    @Test void wideVerticalMeshesKeepSignedHeights() {
        for(int height:new int[]{-40000,-8193,8192,40000})for(var style:LodMesher.Style.values()) {
            LodMesh mesh=mesher.mesh(flat(0,height),style);
            assertTrue(mesh.opaque.length>0);
            boolean top=false;
            for(int v=0;v<mesh.opaque.length;v+=LodMesh.INTS_PER_VERTEX) {
                int y=mesh.opaque[v+3];
                assertTrue(Math.abs(y/(double)LodMesh.Y_UNITS-height)<128,"wrapped vertex at "+height);
                if(y==(height+1)*LodMesh.Y_UNITS)top=true;
            }
            assertTrue(top,"lost the surface at "+height);
        }
    }

    @Test
    void flatGroundIsOneTopQuad() {
        LodMesh mesh = mesher.mesh(flat(0, 64), LodMesher.Style.BLOCKS);
        int[] faces = faceCounts(mesh.opaque);
        assertEquals(1, faces[LodMesh.FACE_UP]);
        // plus a skirt along each edge: a rim of the top material over the side material, merged along the edge
        assertEquals(8, faces[LodMesh.FACE_NORTH] + faces[LodMesh.FACE_SOUTH] + faces[LodMesh.FACE_WEST] + faces[LodMesh.FACE_EAST]);
        assertEquals(0, mesh.waterQuads());
        assertEquals(65, mesh.maxY);
        assertTrue(mesh.minY < 64, "the skirts reach below the ground");
    }

    @Test
    void aRaisedColumnHasFourWalls() {
        LodColumns c = flat(3, 64);
        int cell = LodColumns.cell(10, 10);
        c.clear(cell);
        c.addSpan(cell, 70, LodColumns.DEEP, STONE, STONE, LodColumns.SKY);
        LodMesh mesh = mesher.mesh(c, LodMesher.Style.BLOCKS);
        int[] faces = faceCounts(mesh.opaque);
        assertEquals(4, interiorWalls(mesh.opaque));
        // the plane around it splits into a few rectangles, plus the column's own top
        assertTrue(faces[LodMesh.FACE_UP] >= 5 && faces[LodMesh.FACE_UP] <= 6, "tops: " + faces[LodMesh.FACE_UP]);
    }

    @Test
    void overhangsGetUndersidesAndFloors() {
        LodColumns c = flat(0, 64);
        int cell = LodColumns.cell(5, 5);
        c.clear(cell);
        c.addSpan(cell, 80, 75, STONE, STONE, LodColumns.SKY); // a ledge
        c.addSpan(cell, 64, LodColumns.DEEP, GRASS, DIRT, 7 << 4);
        int[] data = mesher.mesh(c, LodMesher.Style.BLOCKS).opaque;
        int[] faces = faceCounts(data);
        assertEquals(1, faces[LodMesh.FACE_DOWN]);
        assertTrue(faces[LodMesh.FACE_UP] >= 2);
        // the ledge's four sides, all exposed from 75 to 80 (all stone: no rim)
        assertEquals(4, interiorWalls(data));
    }

    @Test
    void waterMergesAndRecordsDepth() {
        LodColumns c = flat(2, 40);
        for (int z = -1; z <= LodTile.CELLS; z++) for (int x = -1; x <= LodTile.CELLS; x++) c.setWater(LodColumns.cell(x, z), 62, WATER);
        LodMesh mesh = mesher.mesh(c, LodMesher.Style.BLOCKS);
        assertEquals(1, mesh.waterQuads());
        assertEquals(22, (mesh.water[2] >>> 24) & 255);
    }

    @Test void transparentDeepWaterRetainsARealSeabedAndDoesNotExpandTranslucentQuads() {
        LodColumns c=flat(4,-220);
        for(int z=-1;z<=LodTile.CELLS;z++)for(int x=-1;x<=LodTile.CELLS;x++)c.setWater(LodColumns.cell(x,z),62,WATER);
        LodMesh mesh=mesher.mesh(c,LodMesher.Style.SMOOTH);
        assertTrue(mesh.opaqueQuads()>0,"transparent water must not expose an omitted ocean floor");
        assertTrue(mesh.minY<=-220);assertEquals(1,mesh.waterQuads());
        for(int v=0;v<mesh.water.length;v+=LodMesh.INTS_PER_VERTEX) {
            assertEquals(0,((mesh.water[v+1]>>>28)&LodMesh.FLAG_EXPAND),"expanded water overlaps and darkens tile joins");
            assertEquals((62+1)*LodMesh.Y_UNITS-1,mesh.water[v+3]);
        }
        assertEquals(0,new LodMesher(m->m*0x404040,false).mesh(c,LodMesher.Style.SMOOTH).opaqueQuads(),"explicit low-cost fallback");
    }

    @Test void nativeColumnReadinessDoesNotClaimUnmeshedVerticalSections() {
        int side=3,layers=5;byte[] mask=new byte[side*side*layers];
        for(int y=0;y<layers;y++)mask[LodSectionMask.index(1,y,1,side,layers)]=(byte)LodSectionMask.NATIVE_COLUMN;
        mask[LodSectionMask.index(1,2,1,side,layers)] |= LodSectionMask.SECTION;
        assertTrue(LodSectionMask.columnReady(mask,1,1,side,layers));
        assertTrue(LodSectionMask.covered(mask,1,2,1,side,layers));
        assertFalse(LodSectionMask.covered(mask,1,1,1,side,layers));
        assertFalse(LodSectionMask.columnCovered(mask,1,1,side,layers));
        assertFalse(LodSectionMask.columnReady(mask,0,1,side,layers));
        assertFalse(LodSectionMask.columnReady(mask,-1,1,side,layers));
    }

    @Test
    void smoothFlatGroundIsOneQuadPlusSkirts() {
        LodMesh mesh = mesher.mesh(flat(5, 100), LodMesher.Style.SMOOTH);
        int[] faces = faceCounts(mesh.opaque);
        assertEquals(mesh.opaqueQuads(), faces[LodMesh.FACE_SMOOTH]);
        // one top quad and one skirt quad per edge cell
        assertEquals(1 + 4 * LodTile.CELLS, mesh.opaqueQuads());
    }

    @Test
    void smoothMeshCoversItsAreaOnce() {
        Random random = new Random(11);
        LodColumns c = new LodColumns(4);
        double[] bumps = new double[6];
        for (int k = 0; k < bumps.length; k++) bumps[k] = random.nextDouble() * 6;
        for (int z = -1; z <= LodTile.CELLS; z++) {
            for (int x = -1; x <= LodTile.CELLS; x++) {
                int h = (int) (80 + 30 * Math.sin(x / 5.0 + bumps[0]) * Math.cos(z / 7.0 + bumps[1]) + (x > 20 && z < 8 ? 0 : 6 * Math.sin(x * 1.3 + z)));
                c.addSpan(LodColumns.cell(x, z), h, LodColumns.DEEP, GRASS, DIRT, LodColumns.SKY);
            }
        }
        LodMesh mesh = mesher.mesh(c, LodMesher.Style.SMOOTH);
        // the projected area of the top surface (skirts are vertical: zero area) equals the tile's
        double area = 0;
        for (int q = 0; q < mesh.opaque.length; q += 4 * LodMesh.INTS_PER_VERTEX) {
            double[] xs = new double[4], zs = new double[4];
            for (int k = 0; k < 4; k++) {
                xs[k] = mesh.opaque[q + k * LodMesh.INTS_PER_VERTEX] & 0xFFFF;
                zs[k] = mesh.opaque[q + k * LodMesh.INTS_PER_VERTEX] >>> 16;
            }
            double a = 0;
            for (int k = 0; k < 4; k++) a += xs[k] * zs[(k + 1) % 4] - xs[(k + 1) % 4] * zs[k];
            area += a / 2;
        }
        double expected = Math.pow(LodTile.CELLS * LodTile.UNITS, 2);
        assertEquals(expected, Math.abs(area), expected * 1e-9, "area of the smooth surface");
    }

    /** Walls not on the tile's edge (where the skirts are). */
    private static int interiorWalls(int[] data) {
        int edgeLo = LodTile.BORDER * LodTile.UNITS, edgeHi = (LodTile.CELLS + LodTile.BORDER) * LodTile.UNITS, n = 0;
        for (int q = 0; q < data.length; q += 4 * LodMesh.INTS_PER_VERTEX) {
            int face = (data[q + 1] >>> 24) & 15;
            if (face < LodMesh.FACE_NORTH || face > LodMesh.FACE_EAST) continue;
            boolean onEdge = true;
            for (int k = 0; k < 4 && onEdge; k++) {
                int x = data[q + k * LodMesh.INTS_PER_VERTEX] & 0xFFFF, z = data[q + k * LodMesh.INTS_PER_VERTEX] >>> 16;
                int along = face <= LodMesh.FACE_SOUTH ? z : x;
                onEdge = along == edgeLo || along == edgeHi;
            }
            if (!onEdge) n++;
        }
        return n;
    }

    private static int[] faceCounts(int[] data) {
        int[] counts = new int[8];
        for (int q = 0; q < data.length; q += 4 * LodMesh.INTS_PER_VERTEX) counts[(data[q + 1] >>> 24) & 15]++;
        return counts;
    }
}
