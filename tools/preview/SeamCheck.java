import net.github.claraworlddom.serilis.common.world.tectonic.*;

/** Height and surface steps across the east-west seam vs ordinary neighbouring columns: SeamCheck seed */
public class SeamCheck {
    public static void main(String[] a) {
        WorldShape shape = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
        TectonicTerrain t = new TectonicTerrain(Long.parseLong(a[0]), 63, shape, 4.0, 1);
        TerrainSections ts = new TerrainSections(t, new ClimateModel(t, 63), 63);
        int half = 16384;
        double seamSum = 0, normalSum = 0, seamMax = 0, normalMax = 0;
        int n = 0, surfaceDiff = 0, normalSurfaceDiff = 0, water = 0;
        for (int z = -7000; z <= 7000; z += 23) {
            int east = t.heightAt(half - 1, z), west = t.heightAt(-half, z);
            int inner1 = t.heightAt(half - 2, z);
            int[] ce = t.sampleColumn(half - 1, z), cw = t.sampleColumn(-half, z), ci = t.sampleColumn(half - 2, z);
            double seam = Math.abs(east - west), normal = Math.abs(east - inner1);
            seamSum += seam; normalSum += normal; seamMax = Math.max(seamMax, seam); normalMax = Math.max(normalMax, normal);
            if (ts.profile(half - 1, z, ce[0], ce[1]).surfaceMaterial() != ts.profile(-half, z, cw[0], cw[1]).surfaceMaterial()) surfaceDiff++;
            if (ts.profile(half - 1, z, ce[0], ce[1]).surfaceMaterial() != ts.profile(half - 2, z, ci[0], ci[1]).surfaceMaterial()) normalSurfaceDiff++;
            if ((ce[1] > ce[0]) != (cw[1] > cw[0])) water++;
            n++;
        }
        System.out.printf("%d rows: height step across seam mean %.2f max %.0f; ordinary neighbours mean %.2f max %.0f%n",
                n, seamSum / n, seamMax, normalSum / n, normalMax);
        System.out.printf("surface material differs across seam %d, between ordinary neighbours %d; water/dry mismatch %d%n",
                surfaceDiff, normalSurfaceDiff, water);
    }
}
