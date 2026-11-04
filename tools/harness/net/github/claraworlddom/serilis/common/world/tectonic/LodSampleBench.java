package net.github.claraworlddom.serilis.common.world.tectonic;

public class LodSampleBench {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain terrain = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, 63), 63);
        terrain.heightAt(0, 0);
        for (int rep = 0; rep < 2; rep++) {
            long t = System.nanoTime(), sum = 0;
            for (int i = 0; i < 300; i++) for (int j = 0; j < 300; j++) sum += terrain.lodColumnAt(-9000 + rep * 300 + i * 61, -4000 + j * 29)[0];
            System.out.printf("lodColumnAt %.1f us (%d)%n", (System.nanoTime() - t) / 1e3 / 90000, sum & 1);
            t = System.nanoTime();
            for (int i = 0; i < 100; i++) for (int j = 0; j < 100; j++) {
                double x = 4000 + rep * 300 + i * 61, z = -2000 + j * 29;
                int[] c = terrain.lodColumnAt(x, z);
                sum += sections.profile(x, z, c[0], c[1]).surfaceMaterial();
            }
            System.out.printf("lodColumnAt + profile %.1f us (%d)%n", (System.nanoTime() - t) / 1e3 / 10000, sum & 1);
        }
        // accuracy against the exact column, land and sea
        double absSum = 0, max = 0;
        int n = 0, waterDiff = 0;
        for (int i = 0; i < 60; i++) for (int j = 0; j < 60; j++) {
            int x = 2000 + i * 97, z = -3000 + j * 89;
            int[] exact = terrain.columnAt(x, z), lod = terrain.lodColumnAt(x, z);
            double d = Math.abs(exact[0] - lod[0]);
            absSum += d;
            max = Math.max(max, d);
            if ((exact[1] == Integer.MIN_VALUE) != (lod[1] == Integer.MIN_VALUE)) waterDiff++;
            n++;
        }
        System.out.printf("height diff mean %.2f max %.0f, water presence differs %d/%d%n", absSum / n, max, waterDiff, n);
    }
}
