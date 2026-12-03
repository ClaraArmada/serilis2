package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;

/** Generation-time rocky coast profiles and wave openings. Distances are physical blocks, not a fraction of a
 * planet-sized routing cell. No tides, wave transport or time-stepped retreat simulation is implied. */
final class CoastalLandforms {
    static final int STEP = 32;
    record Sample(double distance, double nx, double nz, RockType rock, long formation, double cliffWeight, double wall) {
        Sample(double distance, double nx, double nz, RockType rock) { this(distance, nx, nz, rock, 0); }
        Sample(double distance, double nx, double nz, RockType rock, long formation) {
            this(distance, nx, nz, rock, formation, cliffRock(rock) ? 1 : 0, rock == RockType.CHALK ? 7 : 12);
        }
    }
    private final TectonicTerrain terrain;
    private final Geology geology;
    private final int sea;
    private final TerrainNoise noise;
    private final LossyCache<Sample> samples = new LossyCache<>(2048, this::compute);

    CoastalLandforms(TectonicTerrain terrain, Geology geology, int sea) {
        this.terrain = terrain; this.geology = geology; this.sea = sea;
        noise = new TerrainNoise(terrain.seed() ^ 0x434F415354L);
    }

    private Sample compute(int i, int unused, int j) {
        double step = terrain.shape().periodicCell(STEP), x = i * step, z = j * (double) STEP;
        Hydrology hydro = terrain.hydrology();
        if (hydro == null) return new Sample(-4096, 0, 0, RockType.SHALE);
        double ocean = hydro.oceanWeight(x, z);
        if (ocean < 0.05 || ocean > 0.95) return new Sample(ocean < 0.5 ? -4096 : 4096, 0, 0, RockType.SHALE);
        double dx = (hydro.oceanWeight(x + 8, z) - hydro.oceanWeight(x - 8, z)) / 16;
        double dz = (hydro.oceanWeight(x, z + 8) - hydro.oceanWeight(x, z - 8)) / 16;
        double length = Math.hypot(dx, dz);
        int height = (int) Math.floor(terrain.baseHeight(x, z));
        Strata strata = geology.column(x, z, height);
        return new Sample(Math.clamp((ocean - 0.5) / Math.max(1e-8, length), -4096, 4096),
                length > 1e-8 ? dx / length : 0, length > 1e-8 ? dz / length : 0,
                RockType.byIndex(strata.rockAt(height)), strata.formationAt(height));
    }

    Sample sample(double x, double z) {
        WorldShape shape = terrain.shape(); double step = shape.periodicCell(STEP), gx = x / step, gz = z / STEP;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
        Sample a = samples.get(shape.wrapCellX(i, step), 0, j), b = samples.get(shape.wrapCellX(i + 1, step), 0, j);
        Sample c = samples.get(shape.wrapCellX(i, step), 0, j + 1), d = samples.get(shape.wrapCellX(i + 1, step), 0, j + 1);
        double fx = gx - i, fz = gz - j;
        Sample nearest = fz < 0.5 ? fx < 0.5 ? a : b : fx < 0.5 ? c : d;
        return new Sample(blend(fx, fz, a.distance, b.distance, c.distance, d.distance),
                blend(fx, fz, a.nx, b.nx, c.nx, d.nx), blend(fx, fz, a.nz, b.nz, c.nz, d.nz),
                nearest.rock, nearest.formation,
                blend(fx, fz, a.cliffWeight, b.cliffWeight, c.cliffWeight, d.cliffWeight),
                blend(fx, fz, a.wall, b.wall, c.wall, d.wall));
    }

    /** Beach sand reaches this many blocks inland of the routed shoreline, fading out over {@link #BEACH_FADE} more. */
    static final double BEACH_WIDTH = 40, BEACH_FADE = 24;

    /**
     * The ocean weight that decides beaches (revision 11+), cut to zero more than {@link #BEACH_WIDTH} blocks inland
     * of the shoreline. Real beaches are tens of metres to a few hundred wide; the routing grid's ocean weight falls
     * off over a fraction of a cell, which on an Earth-sized planet is tens of kilometres, so the whole coastal
     * lowland became beach sand. Sea-side columns (islands, the far side of the coarse shoreline) keep their weight.
     */
    double beachOcean(double x, double z, double ocean) {
        if (ocean <= 0 || ocean >= 0.5) return ocean;
        // the weight falls by about one per routing cell: far inland, skip the (cold, costly) shore-distance lattice
        Hydrology hydro = terrain.hydrology();
        if (hydro != null && (0.5 - ocean) * hydro.routingCellSize() * 0.5 > BEACH_WIDTH + BEACH_FADE) return 0;
        double inland = -sample(x, z).distance;
        double t = Math.clamp((inland - BEACH_WIDTH) / BEACH_FADE, 0, 1);
        return ocean * (1 - t * t * (3 - 2 * t));
    }

    static boolean cliffRock(RockType rock) {
        return switch (rock) {
            case SHALE, CLAYSTONE, ROCK_SALT, COAL, ANTHRACITE, GRAPHITE -> false;
            default -> true;
        };
    }

    double height(double x, double z, double height) {
        Sample s = sample(x, z);
        return profile(s, height, sea);
    }

    static double profile(Sample s, double height, int sea) {
        if (s.cliffWeight <= 0 || s.distance < -40 || s.distance > 64 || height < sea - 3) return height;
        // A short foreshore bench grades into a steep retreating wall; soft clay coasts retain ordinary slopes.
        double t = Math.clamp((-s.distance - 12) / s.wall, 0, 1);
        double cut = Math.min(height, TerrainNoise.lerp(t * t * (3 - 2 * t), sea - 2.5, height));
        double outer = Math.clamp((64 - s.distance) / 24, 0, 1);
        return TerrainNoise.lerp(s.cliffWeight * outer * outer * (3 - 2 * outer), height, cut);
    }

    boolean platform(double x, double z, int height) {
        Sample s = sample(x, z);
        return s.cliffWeight > 0.75 && s.distance > -12 && s.distance < 48 && height >= sea - 4 && height <= sea;
    }

    /** Carving can lower a partially weighted bench below sea level even when it is not classified as bare platform.
     * Use the full connected wave-cut footprint for water, not the narrower sediment/material predicate. */
    boolean marineOpening(double x, double z, int height) {
        return marineOpening(sample(x, z), height, sea);
    }

    static boolean marineOpening(Sample s, int height, int sea) {
        return height < sea - 1 && s.cliffWeight > 0 && s.distance > -24 && s.distance < 64;
    }

    double riverHead(double x, double z) { return riverHead(sample(x, z), sea); }

    static double riverHead(Sample s, int sea) {
        double inland = Math.max(0, -s.distance);
        // Match the sea plane offshore and approach it gently on land. The cubic releases the constraint inland
        // without a finite-radius switch that would create another water-level step.
        return sea - 1 + 0.2 * inland + inland * inland * inland / (128 * 128);
    }

    boolean carved(double x, int y, double z, int surface, int rock) {
        if (y < sea - 3 || y > sea + 9 || surface < sea + 10 || !cliffRock(RockType.byIndex(rock))) return false;
        Sample s = sample(x, z);
        if (!cliffRock(s.rock) || s.distance > -12 || s.distance < -58) return false;
        double wave = noise.fbm(terrain.shape().surfacePoint(x, z), 140, 2, 1);
        // Notches follow the toe. Wider sea caves exploit selected joints and can occur in non-soluble rocks too.
        double notchDepth = 5 + 3 * wave;
        if (s.distance > -24 - notchDepth && Math.abs(y - sea + 0.5) < 1.8) return true;
        // A formation has one seeded structural grain. Using x*nz-z*nx would rotate the plane around the
        // world origin whenever the shoreline normal changed, fragmenting caves far from the origin.
        double strike = TerrainNoise.unit(TerrainNoise.mix(s.formation)) * Math.PI;
        double kx = Math.cos(strike) / 42;
        if (terrain.shape().wrapsX()) kx = Math.round(terrain.shape().width() * kx) / (double) terrain.shape().width();
        double joint = Math.sin(2 * Math.PI * (x * kx + z * Math.sin(strike) / 42) + wave * 0.4);
        double reach = Math.clamp((-s.distance - 20) / 38, 0, 1);
        return joint * joint / 0.025 + Math.pow((y - sea - 3) / 3.5, 2) + reach * reach < 1;
    }

    private static double blend(double x, double z, double a, double b, double c, double d) {
        return TerrainNoise.lerp(z, TerrainNoise.lerp(x, a, b), TerrainNoise.lerp(x, c, d));
    }
}
