package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SoilType;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import java.util.ArrayList;
import java.util.List;

/**
 * Bodies inside the ground and what they do at the surface (generator revision 5+):
 * <ul>
 *     <li>magma bodies of {@link Volcanism} (reservoirs, chambers, sills, conduits, lava lakes);</li>
 *     <li><b>aquifers</b>: lens-shaped reservoirs of groundwater in permeable rock (sandstone, conglomerate,
 *     carbonates, fractured basalt), water below their water table and air above it. Where one lies shallow under
 *     carbonate rock its roof can collapse into a <b>cenote</b>, a sheer shaft open to the sky down to the water; where
 *     the water table meets a valley below the land around it, a <b>spring</b> pool forms, and in dry country an
 *     <b>oasis</b>;</li>
 *     <li><b>hydrothermal features</b> at volcanic vents: fumaroles with sulfur and altered clay, hot springs ringed by
 *     microbial mats and sinter, sinter-coned geysers, and black-smoker chimneys on the sea floor. A vent is not a
 *     block: each has a throat (a rubble pipe, or a water-filled tube or flue) down to where its heat comes in, marked
 *     on its column ({@link ColumnProfile#vent()}); the running world lets steam and hot water climb from there through
 *     whatever is permeable.</li>
 * </ul>
 * Bodies are runs that replace a column's rock ({@link IntervalList}); surface features are caps put on the column
 * before soils and snow, so they win where they meet.
 */
final class Underground {
    /** Aquifer cell size (blocks). */
    static final int AQUIFER_CELL = 560;
    private static final int SALT = 0x61717569;

    private final TectonicTerrain terrain;
    private final Geology geology;
    private final ClimateModel climate;
    private final Volcanism volcanism;
    private final WorldShape shape;
    private final TerrainNoise noise;
    private final int seaLevel;
    private final double cellX;
    /** Boulders, ore bodies, gossans, nodules and stromatolites (revision 7+), else null. */
    final SurfaceGeology surfaceGeology;
    /** Life on the shores, seas and wet ground (revision 9+), else null. */
    final Biota biota;
    private final LossyCache<Aquifer> aquifers = new LossyCache<>(1 << 10, (x, unused, z) -> computeAquifer(x, z), 8);
    /** Ground level at a pool's centre (pools are levelled to it). */
    /** Ground humidity at a column (the sections' own, so a vent's kind matches its soils). */
    java.util.function.DoubleBinaryOperator humidityAt;
    private final LossyCache<int[]> poolLevels = new LossyCache<>(1 << 10, this::groundAt, 8);

    /**
     * @param table  water table (absolute y); water fills the lens up to it
     * @param shaft  cenote shaft radius (0 for none)
     * @param springX spring pool position (NaN if none), with its size (oasis pools are larger)
     */
    record Aquifer(double x, double z, double centreY, double radius, double halfHeight, double table, double shaft,
                   double springX, double springZ, int springSize, boolean oasis, long id) {
    }

    Underground(TectonicTerrain terrain, Geology geology, ClimateModel climate, int seaLevel) {
        this.terrain = terrain;
        this.geology = geology;
        this.climate = climate;
        this.volcanism = terrain.volcanism();
        this.shape = terrain.shape();
        this.noise = new TerrainNoise(terrain.seed() ^ 0x5155494645525321L);
        this.seaLevel = seaLevel;
        this.cellX = shape.periodicCell(AQUIFER_CELL);
        this.surfaceGeology = terrain.hasSurfaceGeology() ? new SurfaceGeology(terrain, geology, climate, seaLevel) : null;
        this.biota = terrain.hasLife() ? new Biota(terrain, climate, seaLevel) : null;
    }

    // ---------------------------------------------------------------- bodies

    /** The bodies in a column as packed runs (see {@link IntervalList}), or null. */
    int[] column(double x, double z, int height, Strata strata) {
        IntervalList runs = new IntervalList();
        if (volcanism != null) volcanism.column(x, z, height, strata, runs);
        if (surfaceGeology != null) surfaceGeology.column(x, z, height, strata, runs);
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / AQUIFER_CELL);
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                Aquifer a = aquifer(cx + dx, cz + dz);
                if (a != null) aquiferColumn(a, x, z, height, strata, runs);
            }
        }
        return runs.toArray();
    }

    private Aquifer aquifer(int cx, int cz) {
        return aquifers.get(shape.wrapCellX(cx, cellX), 0, cz);
    }

    private double dx(double x, double from) {
        double d = x - from;
        if (shape.wrapsX()) d -= Math.rint(d / shape.width()) * shape.width();
        return d;
    }

    private Aquifer computeAquifer(int cx, int cz) {
        long h = noise.hash(cx, 0, cz, SALT);
        double x = (cx + 0.15 + 0.7 * roll(h, 1)) * cellX, z = (cz + 0.15 + 0.7 * roll(h, 2)) * AQUIFER_CELL;
        if (shape.wrapsX()) x = dx(x, 0);
        if (!shape.contains((int) Math.floor(x), (int) Math.floor(z))) return null;
        int[] surface = terrain.lodColumnAt(x, z);
        if (surface[0] < seaLevel + 4 || surface[1] > surface[0]) return null;
        double humidity = climate.humidity(x, z);
        boolean arid = humidity < 0.25;
        double chance = arid ? 0.3 : 0.25 + 0.5 * humidity;
        if (roll(h, 3) >= chance) return null;
        double depth = 25 + 170 * roll(h, 4), centre = surface[0] - depth;
        double radius = 35 + 80 * roll(h, 5), half = 6 + 14 * roll(h, 6);
        RockType host = RockType.byIndex(geology.column(x, z, surface[0]).rockAt((int) Math.floor(centre)));
        if (!permeable(host)) return null;
        double table = centre - 0.6 * half + 1.6 * half * (0.45 + 0.5 * roll(h, 7));
        boolean carbonate = host == RockType.LIMESTONE || host == RockType.DOLOMITE || host == RockType.CHALK;
        double shaft = carbonate && depth - half < 50 && roll(h, 8) < 0.55 ? Math.max(5, 0.28 * radius) : 0;
        // a spring where the water table reaches the lowest ground around the lens
        double springX = Double.NaN, springZ = Double.NaN;
        int lowest = Integer.MAX_VALUE;
        for (int k = 0; k < 24; k++) {
            double a = (k + roll(h, 9)) / 12 * Math.PI * 2, d = radius * (k < 12 ? 1.15 : 1.8) * (1 + 0.3 * roll(h, 10 + k));
            double px = x + Math.cos(a) * d, pz = z + Math.sin(a) * d;
            if (!shape.contains((int) Math.floor(shape.wrapsX() ? dx(px, 0) : px), (int) Math.floor(pz))) continue;
            int[] c = terrain.lodColumnAt(px, pz);
            if (c[1] > c[0]) continue;
            if (c[0] < lowest) {
                lowest = c[0];
                springX = px;
                springZ = pz;
            }
        }
        if (lowest > table + 3 || lowest <= seaLevel) springX = springZ = Double.NaN;
        return new Aquifer(x, z, centre, radius, half, table, shaft, springX, springZ, arid ? 3 : 1 + (int) (roll(h, 30) * 2), arid, h);
    }

    private static boolean permeable(RockType rock) {
        return switch (rock) {
            case SANDSTONE, CONGLOMERATE, LIMESTONE, DOLOMITE, CHALK, BASALT -> true;
            default -> false;
        };
    }

    private void aquiferColumn(Aquifer a, double x, double z, int height, Strata strata, IntervalList out) {
        double ex = dx(x, a.x), ez = z - a.z, d = Math.hypot(ex, ez);
        if (d > a.radius * 1.25) return;
        double r = a.radius * (1 + 0.2 * noise.noise(ex / 30.0, ez / 30.0, a.id & 1023, SALT + 1));
        int water = Material.WATER.id(), air = Material.AIR.id();
        if (d < r) {
            double f = Math.sqrt(1 - (d / r) * (d / r));
            // ragged roof and floor: dissolution and fracturing open the host unevenly
            double top = a.centreY + a.halfHeight * Math.pow(f, 0.6) * (0.6 + 0.8 * (0.5 + 0.5 * noise.noise(ex / 22.0, ez / 22.0, a.id & 255, SALT + 3)));
            double bottom = a.centreY - 0.6 * a.halfHeight * f * (0.5 + 1.0 * (0.5 + 0.5 * noise.noise(ex / 26.0, ez / 26.0, a.id & 255, SALT + 4)));
            top = Math.min(top, height - 6); // a roof of rock stays over the lens
            int table = (int) Math.floor(Math.min(a.table, top));
            if (a.shaft > 0 && d < a.shaft * (1 + 0.25 * noise.noise(ex / 8.0, ez / 8.0, a.id & 511, SALT + 2))) {
                // cenote: the collapsed roof leaves a shaft open to the sky down to the water
                if (table < height) out.add(table + 1, height, air);
                out.add((int) Math.floor(bottom), table, water);
                return;
            }
            if (top - bottom < 1.5) return;
            // groundwater fills the pores and fissures of its permeable layers only: the reservoir takes the shape of
            // its host beds, pinching out where the layer ends against tighter rock
            int runStart = Integer.MIN_VALUE, runMaterial = 0;
            int lo = (int) Math.floor(bottom), hi = (int) Math.floor(top);
            for (int y = lo; y <= hi + 1; y++) {
                boolean open = y <= hi && (strata == null || permeable(RockType.byIndex(strata.rockAt(y))));
                int material = y > table ? air : water;
                if (open && runStart != Integer.MIN_VALUE && material != runMaterial) {
                    out.add(runStart, y - 1, runMaterial);
                    runStart = Integer.MIN_VALUE;
                }
                if (open && runStart == Integer.MIN_VALUE) {
                    runStart = y;
                    runMaterial = material;
                }
                if (!open && runStart != Integer.MIN_VALUE) {
                    out.add(runStart, y - 1, runMaterial);
                    runStart = Integer.MIN_VALUE;
                }
            }
        }
    }

    /**
     * Aquifer features (cenotes, springs, oases, any aquifer) within {@code radius} of a point, searched in rings of
     * aquifer cells outwards until {@code limit} are found and no nearer one can turn up.
     */
    void findAquifers(FeatureFinder.Feature feature, int x, int z, int radius, int limit, List<FeatureFinder.Found> out) {
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / AQUIFER_CELL);
        int rings = (int) Math.ceil(radius / (double) AQUIFER_CELL) + 1;
        for (int ring = 0; ring <= rings; ring++) {
            if (out.size() >= limit && (ring - 1) * AQUIFER_CELL > out.get(limit - 1).distance()) return;
            for (int dz = -ring; dz <= ring; dz++) {
                for (int dx = -ring; dx <= ring; dx++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    Aquifer a = aquifer(cx + dx, cz + dz);
                    if (a == null) continue;
                    double px = a.x, pz = a.z;
                    String note = String.format(java.util.Locale.ROOT, "water table y %.0f, lens centre y %.0f, radius %.0f", a.table, a.centreY, a.radius);
                    boolean match = switch (feature) {
                        case CENOTE -> a.shaft > 0;
                        case SPRING -> !Double.isNaN(a.springX) && !a.oasis;
                        case OASIS -> !Double.isNaN(a.springX) && a.oasis;
                        default -> true;
                    };
                    if (!match) continue;
                    if (feature == FeatureFinder.Feature.SPRING || feature == FeatureFinder.Feature.OASIS) {
                        px = a.springX;
                        pz = a.springZ;
                    }
                    double d = Math.hypot(dx(x, px), z - pz);
                    if (d > radius) continue;
                    int fx = shape.canonicalX((int) Math.floor(px)), fz = (int) Math.floor(pz);
                    int y = feature == FeatureFinder.Feature.AQUIFER ? (int) Math.floor(a.table) : terrain.groundColumnAt(fx, fz)[0];
                    out.add(new FeatureFinder.Found(feature, fx, y, fz, d, note));
                }
            }
            out.sort(java.util.Comparator.comparingDouble(FeatureFinder.Found::distance));
        }
    }

    /** Diagnostics: aquifers with their centre within a box, one line each. */
    List<String> listAquifers(double x0, double z0, double x1, double z1) {
        List<String> lines = new ArrayList<>();
        for (int cz = (int) Math.floor(z0 / AQUIFER_CELL); cz <= (int) Math.floor(z1 / AQUIFER_CELL); cz++) {
            for (int cx = (int) Math.floor(x0 / cellX); cx <= (int) Math.floor(x1 / cellX); cx++) {
                Aquifer a = aquifer(cx, cz);
                if (a == null) continue;
                lines.add(String.format(java.util.Locale.ROOT, "aquifer %d %d centre y %.0f radius %.0f table %.0f%s%s", Math.round(a.x), Math.round(a.z),
                        a.centreY, a.radius, a.table, a.shaft > 0 ? " cenote" : "",
                        Double.isNaN(a.springX) ? "" : String.format(java.util.Locale.ROOT, " %s at %d %d", a.oasis ? "oasis" : "spring",
                                Math.round(a.springX), Math.round(a.springZ))));
            }
        }
        return lines;
    }

    // ---------------------------------------------------------------- surface features

    /**
     * Puts hydrothermal features and springs on a column (as caps, before soils and snow).
     *
     * @param humidity the ground's humidity at the column
     */
    void surface(double x, double z, ColumnProfile profile, double humidity) {
        if (!profile.onMap()) return;
        if (surfaceGeology != null) profile.allowMoreCaps();
        int height = profile.height();
        // volcanic vents within the widest feature's reach
        if (volcanism != null) {
            List<Volcanism.Vent> vents = new ArrayList<>(2);
            volcanism.vents(x, z, 9, vents);
            for (Volcanism.Vent v : vents) {
                // the vent's throat is one column; rings are measured from that column
                double vx = Math.floor(v.x()), vz = Math.floor(v.z());
                double ex = volcanism.dx(x, vx), ez = z - vz, d = Math.hypot(ex, ez);
                boolean throat = Math.abs(ex) < 0.5 && Math.abs(ez) < 0.5;
                long cellHash = TerrainNoise.mix(Double.doubleToLongBits(x * 31 + z) ^ (long) v.x());
                double patch = TerrainNoise.unit(cellHash);
                switch (kind(v)) {
                    case BLACK_SMOKER -> smoker(profile, d, throat, 3 + 3 * v.size(), v.size(), patch);
                    case FUMAROLE -> fumarole(profile, d, throat, v.size(), patch);
                    case LAKE_VENT -> sublacustrine(profile, d, throat, v.size(), patch);
                    case GEYSER -> geyser(profile, d, throat, v.size(), patch);
                    case HOT_SPRING -> hotSpring(profile, d, throat, v, patch);
                }
            }
        }
        if (surfaceGeology != null) surfaceGeology.surface(x, z, profile, humidity);
        // cold springs and oases from aquifers
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / AQUIFER_CELL);
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                Aquifer a = aquifer(cx + dx, cz + dz);
                if (a == null || Double.isNaN(a.springX)) continue;
                double d = Math.hypot(dx(x, a.springX), z - a.springZ);
                double radius = 1.5 + a.springSize;
                if (d > radius + 3 || profile.hasWater()) continue;
                int level = poolLevel(a.springX, a.springZ);
                // a barren world has no peat (nothing to make it): a sandy margin instead
                int soil = profile.barren() ? Material.SAND.with(net.github.claraworlddom.serilis.common.world.geology.SandType.YELLOW.ordinal())
                        : Material.SOIL.with((a.oasis ? SoilType.SILT : SoilType.PEAT).ordinal());
                pool(profile, d, radius, level, soil, soil, -1, -1);
            }
        }
    }

    /** Living things on the finished surface (revision 9+): after soils, sediments and snow, so they see what they stand on. */
    void afterFeatures(double x, double z, ColumnProfile profile) {
        if (biota != null && profile.onMap()) biota.surface(x, z, profile);
    }

    private int[] groundAt(int x, int unused, int z) {
        return terrain.groundColumnAt(x, z);
    }

    private int poolLevel(double x, double z) {
        int px = shape.canonicalX((int) Math.floor(x)), pz = (int) Math.floor(z);
        return poolLevels.get(px, 0, pz)[0];
    }

    /**
     * A level pool of radius {@code radius} at ground level {@code level}: carved down where the ground is higher,
     * walled up to the level with its rim material where it is lower, so the water never spills.
     */
    private static void pool(ColumnProfile p, double d, double radius, int level, int floor, int rim, int innerRing, int outerRing) {
        int h = p.height(), water = Material.WATER.id(), air = Material.AIR.id();
        if (Math.abs(h - level) > 5) return; // too steep for a pool here
        if (d < radius) {
            int depth = d < radius - 1 ? 2 : 1;
            int top = Math.max(h, level);
            int[] layers = new int[top - (level - depth) + 1];
            for (int k = 0; k < layers.length; k++) {
                int y = top - k;
                layers[k] = y > level ? air : y > level - depth ? water : floor;
            }
            p.cap(top, layers);
        } else if (d < radius + 1.2) {
            int top = Math.max(h, level);
            int[] layers = new int[top - h + 1];
            java.util.Arrays.fill(layers, innerRing >= 0 ? innerRing : rim);
            p.cap(top, layers);
        } else if (d < radius + 2.6) {
            p.cap(h, outerRing >= 0 ? outerRing : rim);
        } else if (d < radius + 3) {
            p.cap(h, rim);
        }
    }

    /**
     * What a vent becomes where it reaches the surface. Decided from the vent's own position (its throat column's
     * water), so every column of one vent agrees.
     */
    VentKind kind(Volcanism.Vent v) {
        double humidity = humidityAt.applyAsDouble(Math.floor(v.x()), Math.floor(v.z()));
        int[] centre = poolLevels.get(shape.canonicalX((int) Math.floor(v.x())), 0, (int) Math.floor(v.z()));
        boolean wet = centre[1] > centre[0];
        return switch (v.role()) {
            case SMOKER -> wet && centre[1] - centre[0] >= 3 * v.size() + 6 ? VentKind.BLACK_SMOKER : wet ? VentKind.LAKE_VENT : VentKind.FUMAROLE;
            case GAS -> wet ? VentKind.LAKE_VENT : VentKind.FUMAROLE;
            case GEYSER -> wet ? VentKind.LAKE_VENT : VentKind.GEYSER;
            case SPRING -> wet ? VentKind.LAKE_VENT : humidity < 0.2 ? VentKind.FUMAROLE : VentKind.HOT_SPRING;
        };
    }

    /**
     * A vent's throat: a pipe of rubble (the host rock broken up by the rising fluid) from {@code top} down, which the
     * steam or water climbs. Marks the column with where it is fed from.
     */
    private static void throat(ColumnProfile p, VentKind kind, int top, int length, int size) {
        int[] layers = new int[length];
        for (int k = 0; k < length; k++) layers[k] = Material.GRAVEL.with(p.strata().rockAt(Math.min(top - k, p.height())));
        p.cap(top, layers);
        p.markVent(kind, top - length, size);
    }

    private void hotSpring(ColumnProfile p, double d, boolean throat, Volcanism.Vent v, double patch) {
        double radius = 1.5 + v.size();
        if (d > radius + 4.5) return;
        int level = poolLevel(v.x(), v.z());
        int sinter = Material.DEPOSIT.with(Deposit.SINTER.ordinal());
        // the spring rises through a rubble pipe into the bottom of its pool (the pool's floor is two blocks down)
        if (throat && Math.abs(p.height() - level) <= 5) throat(p, VentKind.HOT_SPRING, level - 2, 8 + 4 * v.size(), v.size());
        if (d < radius + 3) {
            // hot centre, then orange iron/bacterial mats, then cooler green-brown mats, inside a sinter apron
            pool(p, d, radius, level, sinter, sinter, Material.DEPOSIT.with(Deposit.OCHRE_MAT.ordinal()),
                    Material.DEPOSIT.with(Deposit.ALGAL_MAT.ordinal()));
        } else if (patch < 0.8) {
            p.cap(p.height(), sinter);
        }
    }

    /** A fumarole: steam breathing out of a rubble-filled throat, crusted with sulfur in rotted, clay-altered ground. */
    private static void fumarole(ColumnProfile p, double d, boolean throat, int size, double patch) {
        int h = p.height();
        int clay = Material.DEPOSIT.with(Deposit.ALTERED_CLAY.ordinal());
        if (throat) throat(p, VentKind.FUMAROLE, h, 12 + 6 * size, size);
        else if (d < 2.6 && patch < 0.75) p.cap(h, Material.DEPOSIT.with(Deposit.SULFUR.ordinal()), clay);
        else if (d < 6 && patch < 0.85 - (d - 2.6) / 5) p.cap(h, clay, clay);
    }

    /** A vent on a lake or sea floor (a flooded caldera's springs): it bubbles out of a pit in a low sinter mound. */
    private static void sublacustrine(ColumnProfile p, double d, boolean throat, int size, double patch) {
        int h = p.height(), sinter = Material.DEPOSIT.with(Deposit.SINTER.ordinal());
        if (throat) throat(p, VentKind.LAKE_VENT, h, 10 + 4 * size, size);
        else if (d < 2.2 && p.waterLevel() - h > 2) p.cap(h + 1, sinter, sinter);
        else if (d < 4 && patch < 0.7) p.cap(h, sinter);
    }

    /**
     * A geyser: a sinter cone around a narrow tube full of water down to where the heat comes in. The water sits a
     * block below the cone's rim, held in by the sinter around it; the eruptions come from the running world.
     */
    private static void geyser(ColumnProfile p, double d, boolean throat, int size, double patch) {
        int h = p.height(), sinter = Material.DEPOSIT.with(Deposit.SINTER.ordinal());
        if (throat) {
            int length = 16 + 6 * size;
            int[] tube = new int[length];
            java.util.Arrays.fill(tube, Material.WATER.id());
            p.cap(h + 1, tube);
            p.markVent(VentKind.GEYSER, h + 1 - length, size);
        } else if (d < 1.9) p.cap(h + 1, sinter, sinter);
        else if (d < 4.8) p.cap(h, sinter);
        else if (d < 7 && patch < 0.5) p.cap(h, Material.DEPOSIT.with((patch < 0.25 ? Deposit.OCHRE_MAT : Deposit.ALGAL_MAT).ordinal()));
    }

    /**
     * A black smoker: a sulfide chimney whose open flue (sea water down to a rubble throat in the sea floor) carries the
     * vent fluid up and out of its top.
     */
    private static void smoker(ColumnProfile p, double d, boolean throat, int chimney, int size, double patch) {
        int h = p.height(), sulfide = Material.DEPOSIT.with(Deposit.SULFIDE.ordinal());
        if (throat) {
            int below = 6 + 2 * size;
            int[] flue = new int[chimney + 1 + below];
            for (int k = 0; k < flue.length; k++) {
                flue[k] = k <= chimney ? Material.WATER.id() : Material.GRAVEL.with(p.strata().rockAt(Math.min(h, h + chimney - k)));
            }
            p.cap(h + chimney, flue);
            p.markVent(VentKind.BLACK_SMOKER, h + chimney - flue.length, size);
        } else if (d < 1.5) {
            // the chimney wall around the flue
            int[] layers = new int[chimney + 1];
            java.util.Arrays.fill(layers, sulfide);
            p.cap(h + chimney, layers);
        } else if (d < 2.3 && chimney > 4) {
            int base = chimney / 2;
            int[] layers = new int[base + 1];
            java.util.Arrays.fill(layers, sulfide);
            p.cap(h + base, layers);
        } else if (d < 4 && patch < 0.75) {
            p.cap(h + 1, sulfide, sulfide);
        } else if (d < 6.5 && patch < 0.6) {
            p.cap(h, sulfide);
        }
    }

    private static double roll(long h, int salt) {
        return TerrainNoise.unit(TerrainNoise.mix(h + salt * 0x9E3779B97F4A7C15L));
    }
}
