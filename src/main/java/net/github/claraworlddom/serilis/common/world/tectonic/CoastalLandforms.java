package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;

/** Generation-time rocky coast profiles and wave openings. Distances are physical blocks, not a fraction of a
 * planet-sized routing cell. No tides, wave transport or time-stepped retreat simulation is implied. */
final class CoastalLandforms {
    static final int STEP = 32;
    /** @param style revision 13+: the coast style weights ({@link LandStyle#coastWeights}), else null */
    record Sample(double distance, double nx, double nz, RockType rock, long formation, double cliffWeight, double wall,
                  double @org.jspecify.annotations.Nullable [] style) {
        Sample(double distance, double nx, double nz, RockType rock) { this(distance, nx, nz, rock, 0); }
        Sample(double distance, double nx, double nz, RockType rock, long formation) {
            this(distance, nx, nz, rock, formation, cliffRock(rock) ? 1 : 0, rock == RockType.CHALK ? 7 : 12, null);
        }
        Sample(double distance, double nx, double nz, RockType rock, long formation, double cliffWeight, double wall) {
            this(distance, nx, nz, rock, formation, cliffWeight, wall, null);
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
        Sample sample = new Sample(Math.clamp((ocean - 0.5) / Math.max(1e-8, length), -4096, 4096),
                length > 1e-8 ? dx / length : 0, length > 1e-8 ? dz / length : 0,
                RockType.byIndex(strata.rockAt(height)), strata.formationAt(height));
        if (!terrain.variedLand()) return sample;
        // revision 13+: the coast's style; strands, barriers and deltas lose most of the rocky cliff profile
        double[] style = terrain.coastStyleAt(x, z);
        double cliffs = Math.clamp(0.15 + style[LandStyle.CLIFFED] + 0.8 * style[LandStyle.ARCHIPELAGO], 0, 1);
        return new Sample(sample.distance, sample.nx, sample.nz, sample.rock, sample.formation, sample.cliffWeight * cliffs,
                sample.wall, style);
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
                blend(fx, fz, a.wall, b.wall, c.wall, d.wall), blendStyle(fx, fz, a.style, b.style, c.style, d.style));
    }

    private static double @org.jspecify.annotations.Nullable [] blendStyle(double fx, double fz, double[] a, double[] b, double[] c, double[] d) {
        if (a == null || b == null || c == null || d == null) return a != null ? a : b != null ? b : c != null ? c : d;
        double[] out = new double[a.length];
        for (int k = 0; k < out.length; k++) out[k] = blend(fx, fz, a[k], b[k], c[k], d[k]);
        return out;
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
        Sample s = sample(x, z);
        double inland = -s.distance;
        // revision 13+: strands and barrier coasts have wide beaches
        double width = s.style == null ? BEACH_WIDTH : BEACH_WIDTH + 80 * s.style[LandStyle.STRAND] + 40 * s.style[LandStyle.BARRIER];
        double t = Math.clamp((inland - width) / BEACH_FADE, 0, 1);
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
        double profiled = profile(s, height, sea);
        return s.style == null ? profiled : styled(s, x, z, profiled);
    }

    /** Barrier islands stand this far (blocks) off the shore on average, varying by {@link #BARRIER_WANDER}. */
    static final double BARRIER_OFFSET = 280, BARRIER_WANDER = 130, BARRIER_HALF_WIDTH = 55;

    /**
     * Physical-width coast profiles by style (revision 13+), on low coasts only (cliffs and mountains are left alone):
     * <ul>
     *     <li>strand: a clean shoreface, deepening steadily, with no islets in the first few hundred blocks;</li>
     *     <li>barrier: a long low sand island a few hundred blocks off the shore with a shallow lagoon behind it,
     *     broken by tidal inlets (the US Atlantic and Gulf coasts, the Wadden Sea islands);</li>
     *     <li>deltaic: a very flat plain just above the sea, and wide tidal flats and a shallow delta front offshore.</li>
     * </ul>
     * Distances are from the routed shoreline, positive seaward. Ground only ever comes up to just above the sea
     * (barrier crests) or goes down to just below it, so no tall walls appear.
     */
    double styled(Sample s, double x, double z, double h) {
        double d = s.distance;
        if (d < -1600 || d > 2400) return h;
        double low = 1 - smooth((Math.abs(h - sea) - 8) / 8);
        if (low <= 0) return h;
        double[] w = s.style;
        double out = h;
        if (w[LandStyle.STRAND] > 0.02 && d > 0 && d < 900) {
            double fade = 1 - smooth((d - 600) / 300);
            out = TerrainNoise.lerp(w[LandStyle.STRAND] * fade * low, out, Math.min(out, sea - 1.5 - d * 0.012));
        }
        if (w[LandStyle.BARRIER] > 0.02 && d > 0 && d < 800) {
            WorldShape.Vec p = terrain.shape().surfacePoint(x, z);
            double offset = BARRIER_OFFSET + BARRIER_WANDER * noise.fbm(p, 2500, 2, 3);
            double inlet = smooth((noise.fbm(p, 1100, 2, 4) - 0.38) / 0.1);
            double lagoon = smooth((d - 4) / 12) * (1 - smooth((d - (offset - BARRIER_HALF_WIDTH)) / 25));
            double island = smooth(1 - Math.abs(d - offset) / BARRIER_HALF_WIDTH) * (1 - inlet);
            double seaward = smooth((d - offset - 30) / 30) * (1 - smooth((d - 700) / 100));
            double b = out;
            b = TerrainNoise.lerp(lagoon, b, Math.min(b, sea - 2.5));
            b = TerrainNoise.lerp(island, b, Math.max(b, sea + 1.5 + 3 * island));
            b = TerrainNoise.lerp(seaward, b, Math.min(b, sea - 3 - (d - offset) * 0.02));
            out = TerrainNoise.lerp(w[LandStyle.BARRIER] * low, out, b);
        }
        if (w[LandStyle.DELTAIC] > 0.02) {
            if (d <= 0) {
                double fade = 1 - smooth((-d - 1000) / 500);
                if (out > sea + 1 && out < sea + 14) {
                    out = TerrainNoise.lerp(w[LandStyle.DELTAIC] * fade * low, out, sea + 1 + (out - sea - 1) * 0.25);
                }
            } else {
                double fade = 1 - smooth((d - 1500) / 500);
                double flat = Math.clamp(out, sea - 2 - d * 0.004, sea - 1.2);
                out = TerrainNoise.lerp(w[LandStyle.DELTAIC] * fade * low, out, flat);
            }
        }
        return out;
    }

    /** Revision 13+: deltaic mud flats (for the surface rules), by the coast's style near the shoreline. */
    boolean mudflat(double x, double z, int height) {
        if (height > sea + 2 || height < sea - 6) return false;
        Sample s = sample(x, z);
        return s.style != null && s.style[LandStyle.DELTAIC] > 0.45 && s.distance > -1200 && s.distance < 1800;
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
        // revision 13+: anything the coast profiles lowered below the sea on its sea side is open water (lagoons)
        if (s.style != null && height < sea - 1 && s.distance > 0) return true;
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

    private static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double blend(double x, double z, double a, double b, double c, double d) {
        return TerrainNoise.lerp(z, TerrainNoise.lerp(x, a, b), TerrainNoise.lerp(x, c, d));
    }
}
