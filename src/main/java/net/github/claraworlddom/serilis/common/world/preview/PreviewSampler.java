package net.github.claraworlddom.serilis.common.world.preview;

import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;

/**
 * What the world creation preview samples at each pixel: ground and water heights, the surface material, and the
 * climate (temperature, humidity, wind). Pure Java; filled by worker threads, one pixel each, read once published.
 */
public final class PreviewSampler implements ProgressivePreview.Sampler {
    public final int width, height;
    public final double blocksPerPixel;
    public final double[] heights;
    public final int[] waterLevels, surfaces;
    public final float[] temperature, humidity, windX, windZ;
    private final TerrainSections terrain;
    private final ClimateModel climate;

    public PreviewSampler(TerrainSections terrain, ClimateModel climate, int width, int height, double blocksPerPixel) {
        this.terrain = terrain;
        this.climate = climate;
        this.width = width;
        this.height = height;
        this.blocksPerPixel = blocksPerPixel;
        int n = width * height;
        heights = new double[n];
        waterLevels = new int[n];
        surfaces = new int[n];
        temperature = new float[n];
        humidity = new float[n];
        windX = new float[n];
        windZ = new float[n];
    }

    public double blockX(double pixelX) {
        return (pixelX + 0.5 - width / 2.0) * blocksPerPixel;
    }

    public double blockZ(double pixelZ) {
        return (pixelZ + 0.5 - height / 2.0) * blocksPerPixel;
    }

    @Override
    public void sample(int x, int z) {
        int i = z * width + x;
        double bx = blockX(x), bz = blockZ(z), bpp = blocksPerPixel;
        int[] column = terrain.terrain().sampleColumn(bx, bz);
        heights[i] = column[0];
        waterLevels[i] = column[1];
        // the surface rules only: the full profile's underground (caves, aquifers, bodies) can't show on a preview
        // pixel and cost ~50 ms a pixel at preview spacing; the landform (slope for scree, snow and the like) is the
        // distant-terrain one at the nearest grid point (pixels are at least 128 blocks apart)
        surfaces[i] = terrain.mapSurface(bx, bz, column[0], column[1], bpp >= 32 ? terrain.landformNear(bx, bz) : terrain.landform(bx, bz, Math.max(8, bpp)));
        ClimateModel.Climate c = climate.climateAt(bx, bz, Math.max(column[0], column[1]));
        temperature[i] = (float) c.temperature();
        humidity[i] = (float) c.humidity();
        windX[i] = (float) c.wind().x();
        windZ[i] = (float) c.wind().z();
    }
}
