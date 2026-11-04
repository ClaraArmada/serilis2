package net.github.claraworlddom.serilis.common.world.tectonic;

public class ProfileProfile {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain terrain = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, 63), 63);
        terrain.heightAt(0, 0);
        long sum = 0;
        int[][] cols = new int[40000][];
        for (int k = 0; k < 40000; k++) cols[k] = terrain.lodColumnAt(4000 + (k % 200) * 61, -2000 + (k / 200) * 29);
        long t = System.nanoTime();
        for (int k = 0; k < 40000; k++) sum += sections.profile(4000 + (k % 200) * 61, -2000 + (k / 200) * 29, cols[k][0], cols[k][1]).surfaceMaterial();
        System.out.printf("%.1f us (%d)%n", (System.nanoTime() - t) / 1e3 / 40000, sum & 1);
    }
}
