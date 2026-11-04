package net.github.claraworlddom.serilis.common.world.tectonic;

public class HeightProfile {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain terrain = new TectonicTerrain(6349830439679693665L, 63, shape, 4.0, 1);
        terrain.heightAt(0, 0);
        long sum = 0, t = System.nanoTime();
        for (int i = 0; i < 300; i++) for (int j = 0; j < 300; j++) sum += terrain.heightAt(-9000 + i * 61, -4000 + j * 29);
        System.out.printf("%.1f us (%d)%n", (System.nanoTime() - t) / 1e3 / 90000, sum & 1);
    }
}
