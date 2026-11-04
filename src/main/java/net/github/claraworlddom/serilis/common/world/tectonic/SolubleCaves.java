package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape.Vec;
import java.util.function.DoubleBinaryOperator;

/** Generation-only karst. Recharge and regional development gate fracture-guided passages in soluble hosts.
 * These are qualitative development proxies, not a groundwater or cave-age simulation. */
final class SolubleCaves {
    static final int STEP = 8, ROOF = 16;
    private static final int REGION = 256;
    private final WorldShape shape;
    private final TerrainNoise noise;
    private final TectonicTerrain terrain;
    private final DoubleBinaryOperator recharge;
    private final int seaLevel;
    private final double maxDepth, thick;
    private Geology networkGeology;
    private CoastalLandforms coasts;
    private final LossyCache<KarstNetwork> networks;
    private final LossyCache<double[]> grid = new LossyCache<>(1 << 13, this::sample);
    private final LossyCache<double[]> regions = new LossyCache<>(1 << 11, this::region);

    SolubleCaves(TectonicTerrain terrain) {
        this(terrain, new ClimateModel(terrain, 63), 63);
    }

    SolubleCaves(TectonicTerrain terrain, ClimateModel climate, int seaLevel) {
        this(terrain, climate::humidity, seaLevel);
    }

    SolubleCaves(TectonicTerrain terrain, ClimateModel climate, int seaLevel, Geology geology) {
        this(terrain, climate, seaLevel);
        this.networkGeology = geology;
        this.coasts = terrain.coasts();
    }

    SolubleCaves(TectonicTerrain terrain, ClimateModel climate, int seaLevel, Geology geology, int cachedRegions) {
        this(terrain, climate::humidity, seaLevel, cachedRegions, 4);
        this.networkGeology = geology;
        this.coasts = terrain.coasts();
    }

    double canonicalX(double x) {
        return shape.wrapsX() ? x - Math.floor((x + shape.width() / 2.0) / shape.width()) * shape.width() : x;
    }

    int seaLevel() { return seaLevel; }

    KarstNetwork network(double x, double z) {
        if (networkGeology == null) return KarstNetwork.EMPTY;
        return networks.get((int) Math.floor(canonicalX(x) / shape.periodicCell(KarstNetwork.REGION)), 0,
                (int) Math.floor(z / KarstNetwork.REGION));
    }

    private KarstNetwork buildNetwork(int x, int unused, int z) {
        double px = (x + 0.5) * shape.periodicCell(KarstNetwork.REGION), pz = (z + 0.5) * KarstNetwork.REGION;
        return KarstNetwork.build(terrain, networkGeology, x, z, recharge.applyAsDouble(px, pz));
    }

    boolean coastalCarved(double x, int y, double z, int surface, int rock) {
        return coasts != null && coasts.carved(x, y, z, surface, rock);
    }

    boolean mayHaveCoastalCaves(int minY, int maxY, int surface, int rock) {
        return coasts != null && maxY >= seaLevel - 3 && minY <= seaLevel + 9 && surface >= seaLevel + 10
                && CoastalLandforms.cliffRock(RockType.byIndex(rock));
    }

    SolubleCaves(TectonicTerrain terrain, DoubleBinaryOperator recharge, int seaLevel) {
        this(terrain, recharge, seaLevel, 128, 1);
    }

    private SolubleCaves(TectonicTerrain terrain, DoubleBinaryOperator recharge, int seaLevel, int cachedRegions, int ways) {
        this.terrain = terrain;
        this.recharge = recharge;
        this.seaLevel = seaLevel;
        shape = terrain.shape();
        noise = new TerrainNoise(terrain.seed() ^ 0x43415645534C4CL);
        thick = Math.sqrt(terrain.verticalScale());
        maxDepth = 640 * thick;
        networks = new LossyCache<>(cachedRegions, this::buildNetwork, ways);
    }

    boolean mayCarve(int minY, int maxY, int surface, int rock) {
        return RockType.byIndex(rock).soluble() && minY <= surface - ROOF && maxY >= surface - maxDepth;
    }

    boolean carved(double x, int y, double z, int surface, int rock) {
        return carved(x, y, z, surface, rock, null);
    }

    boolean carved(double x, int y, double z, int surface, int rock, Strata strata) {
        if (!mayCarve(y, y, surface, rock)) return false;
        double rx = shape.periodicCell(REGION), gxRegion = x / rx, gzRegion = z / REGION;
        int ixRegion = (int) Math.floor(gxRegion), izRegion = (int) Math.floor(gzRegion);
        double fxRegion = gxRegion - ixRegion, fzRegion = gzRegion - izRegion;
        double activity = 0, level = 0, large = 0;
        for (int dz = 0; dz <= 1; dz++) for (int dx = 0; dx <= 1; dx++) {
            double w = (dx == 0 ? 1 - fxRegion : fxRegion) * (dz == 0 ? 1 - fzRegion : fzRegion);
            double[] r = regions.get(shape.wrapCellX(ixRegion + dx, rx), 0, izRegion + dz);
            activity += w * r[0];
            level += w * r[1];
            large += w * r[2];
        }
        if (activity < 0.08) return false;
        double stepX = shape.periodicCell(STEP), gx = x / stepX, gy = y / (double) STEP, gz = z / STEP;
        int ix = (int) Math.floor(gx), iy = (int) Math.floor(gy), iz = (int) Math.floor(gz);
        double fx = gx - ix, fy = gy - iy, fz = gz - iz;
        double a = 0, b = 0, c = 0, d = 0;
        for (int dz = 0; dz <= 1; dz++) for (int dy = 0; dy <= 1; dy++) for (int dx = 0; dx <= 1; dx++) {
            double w = (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz);
            double[] f = grid.get(shape.wrapCellX(ix + dx, stepX), iy + dy, iz + dz);
            a += w * f[0];
            b += w * f[1];
            c += w * f[2];
            d += w * f[3];
        }
        // Narrow towards both depth boundaries, retaining a sealed surface and no horizontal cutoff galleries.
        double depth = surface - y;
        double taper = Math.clamp(Math.min((depth - ROOF) / 12, (maxDepth - depth) / 24), 0, 1);
        double width = (rock == RockType.ROCK_SALT.ordinal() ? 0.016 : 0.006) + 0.010 * activity;
        // Narrow joints/vadose slots have more vertical than lateral headroom; near former base levels,
        // phreatic tubes are rounder. Multiple levels avoid one artificial horizontal cavern sheet.
        double levels = Math.pow(Math.cos((y - level) / (22 * thick)), 8);
        double slot = 0.38 + 0.62 * levels;
        double passage = a * a + b * b * slot * slot;
        if (passage < width * width * activity * taper * taper) return true;
        // Rare developed river-passage clusters require sustained recharge and a thick soluble package.
        // Ordinary passages stay confined; large spaces do not occur as independent random spherical rooms.
        int minimumHost = (int) Math.ceil(80 * thick);
        if (large < 0.12 || strata == null || strata.solubleThickness(y, minimumHost) < minimumHost) return false;
        double levelEnvelope = Math.exp(-Math.pow((y - level) / (45 * thick), 2));
        double bigWidth = 0.15 * large * levelEnvelope * taper;
        return c * c + d * d * 0.45 < bigWidth * bigWidth;
    }

    private double[] region(int x, int unused, int z) {
        double px = x * shape.periodicCell(REGION), pz = z * (double) REGION;
        Vec p = shape.surfacePoint(px, pz);
        double recharge = this.recharge.applyAsDouble(px, pz);
        double development = noise.fbm(p, 1250, 3, 11);
        double activity = Math.clamp((recharge - 0.12) * 1.3 + development * 0.7, 0, 1);
        double level = Math.min(terrain.baseHeight(px, pz) - 48 * thick, seaLevel - 24 * thick);
        double large = Math.clamp((development - 0.18) * 5, 0, 1) * Math.clamp((recharge - 0.65) * 4, 0, 1);
        return new double[]{activity, level, large};
    }

    private double[] sample(int x, int y, int z) {
        Vec surface = shape.surfacePoint(x * shape.periodicCell(STEP), z * (double) STEP);
        // Height is a separate displacement, so caves do not collapse onto a 2D surface on spherical maps.
        Vec up = shape.up(surface), p = surface.add(up.scale(y * (double) STEP));
        Vec joints = surface.add(up.scale(y * STEP * 0.3));
        return new double[]{noise.fbm(joints, 72, 2, 1), noise.fbm(p, 64, 2, 2),
                noise.fbm(p, 220, 2, 3), noise.fbm(p, 180, 2, 4)};
    }
}
