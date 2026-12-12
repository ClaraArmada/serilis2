package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import java.util.ArrayList;
import java.util.List;

/**
 * Surface and mineral geology of generator revision 7+, everything a closed-form function of the seed:
 * <ul>
 *     <li><b>Large boulders</b>: glacial erratics (foreign crystalline rock left on formerly glaciated ground) and
 *     granite tors (clusters of rounded corestones on granite, some stacked two or three high, a few balanced on a
 *     smaller one).</li>
 *     <li><b>Ore-bearing rocks</b>: kimberlite pipes in stable continental interiors (carrot-shaped, narrowing with
 *     depth); pegmatite dikes in granite and the gneiss and schist around it; skarn where carbonate beds touch an
 *     intrusion; massive sulfide lenses along contacts in volcanic sequences.</li>
 *     <li><b>Signs at the surface</b>: gossan (the rusty cap of weathered sulfide) over shallow sulfide lenses and
 *     porphyry copper; float rocks of kimberlite and pegmatite scattered over their pipes and dikes.</li>
 *     <li><b>Polymetallic nodules</b> covering wide fields of the abyssal sea floor, one to every few blocks, nearly
 *     evenly spaced.</li>
 *     <li><b>Stromatolites</b>. Living ones only where grazers can't live: warm, arid, hypersaline lagoons on the coast
 *     (Shark Bay) and saline crater lakes in dry country (Alchichica), as columns and domes in the shallows, with
 *     sub-fossil heads on a crater lake's old shorelines. Ancient ones only inside the old carbonate platforms
 *     ({@link Geology#ANCIENT_PLATFORM_UNIT}): reef horizons of domes, columns, cones (Conophyton) and branching heads
 *     that follow their bed through its folds and show where it crops out.</li>
 * </ul>
 * Bodies replace rock ({@link #column}); surface features are caps ({@link #surface}), placed before soils.
 */
final class SurfaceGeology {
    private static final int SALT = 0x53474547;
    static final int ERRATIC_CELL = 56, TOR_CELL = 72, PIPE_CELL = 1100, PEGMATITE_CELL = 260, SULFIDE_CELL = 900;

    private final TectonicTerrain terrain;
    private final Geology geology;
    private final ClimateModel climate;
    private final Volcanism volcanism;
    private final WorldShape shape;
    private final TerrainNoise noise;
    private final int seaLevel;
    private final LossyCache<Boulder[]> erratics, tors;
    private final LossyCache<Pipe> pipes;
    private final LossyCache<Dike> dikes;
    private final LossyCache<Lens> lenses;
    private final LossyCache<int[]> grounds;

    /** A boulder: centre, horizontal half-axes {@code a, b} rotated by {@code angle}, vertical half-axis {@code c}. */
    record Boulder(double x, double z, double y, double a, double b, double c, double angle, double roundness, int rock) {
    }

    record Pipe(double x, double z, double radius, long id) {
    }

    record Dike(double x, double z, double angle, double length, double halfWidth, long id) {
    }

    record Lens(double x, double z, double y, double radius, double half, double angle, boolean gossan, long id) {
    }

    SurfaceGeology(TectonicTerrain terrain, Geology geology, ClimateModel climate, int seaLevel) {
        this.terrain = terrain;
        this.geology = geology;
        this.climate = climate;
        this.volcanism = terrain.volcanism();
        this.shape = terrain.shape();
        this.noise = new TerrainNoise(terrain.seed() ^ 0x5355524647454FL);
        this.seaLevel = seaLevel;
        this.grounds = new LossyCache<>(1 << 11, (x, unused, z) -> terrain.groundColumnAt(x, z), 8);
        this.erratics = new LossyCache<>(1 << 11, (x, unused, z) -> computeErratics(x, z), 8);
        this.tors = new LossyCache<>(1 << 10, (x, unused, z) -> computeTor(x, z), 8);
        this.pipes = new LossyCache<>(1 << 8, (x, unused, z) -> computePipe(x, z), 8);
        this.dikes = new LossyCache<>(1 << 10, (x, unused, z) -> computeDike(x, z), 8);
        this.lenses = new LossyCache<>(1 << 9, (x, unused, z) -> computeLens(x, z), 8);
    }

    // ---------------------------------------------------------------- helpers

    private double dx(double x, double from) {
        double d = x - from;
        if (shape.wrapsX()) d -= Math.rint(d / shape.width()) * shape.width();
        return d;
    }

    private static double roll(long h, int salt) {
        return TerrainNoise.unit(TerrainNoise.mix(h + salt * 0x9E3779B97F4A7C15L));
    }

    /** Exact ground {height, water} at a block column (cached). */
    private int[] ground(double x, double z) {
        return grounds.get(shape.canonicalX((int) Math.floor(x)), 0, (int) Math.floor(z));
    }

    /** A site inside a cell: {x, z} jittered, or null if off the map. */
    private double[] site(int cx, int cz, double cell, long h) {
        double cellX = shape.periodicCell(cell);
        double x = (cx + 0.1 + 0.8 * roll(h, 1)) * cellX, z = (cz + 0.1 + 0.8 * roll(h, 2)) * cell;
        if (shape.wrapsX()) x = dx(x, 0);
        if (!shape.contains((int) Math.floor(x), (int) Math.floor(z))) return null;
        return new double[]{x, z};
    }

    private int cellX(double x, double cell) {
        return (int) Math.floor(x / shape.periodicCell(cell));
    }

    private static boolean crystalline(int rock) {
        RockType r = RockType.byIndex(rock);
        return r == RockType.GRANITE || r == RockType.GNEISS || r == RockType.SCHIST;
    }

    private static boolean volcanicHost(int rock) {
        return switch (RockType.byIndex(rock)) {
            case BASALT, ANDESITE, DACITE, RHYOLITE, AMPHIBOLITE -> true;
            default -> false;
        };
    }

    private static boolean carbonate(int rock) {
        RockType r = RockType.byIndex(rock);
        return r == RockType.LIMESTONE || r == RockType.DOLOMITE || r == RockType.MARBLE || r == RockType.CHALK;
    }

    private static boolean intrusion(int rock) {
        RockType r = RockType.byIndex(rock);
        return r == RockType.GRANITE || r == RockType.DIORITE || r == RockType.PORPHYRY_COPPER;
    }

    /** A stable continental interior: no plate boundary activity, not oceanic crust. */
    private boolean craton(double x, double z) {
        double[] s = terrain.tectonicSetting(x, z);
        return s[5] <= 0.5 && s[0] < 0.08 && s[1] < 0.08 && s[2] < 0.15 && s[3] < 0.05 && s[4] < 0.05;
    }

    // ---------------------------------------------------------------- sites

    private Boulder[] computeErratics(int cx, int cz) {
        long h = noise.hash(cx, 1, cz, SALT);
        if (roll(h, 3) > 0.32) return null;
        double[] p = site(cx, cz, ERRATIC_CELL, h);
        if (p == null) return null;
        int[] g = ground(p[0], p[1]);
        if (g[1] > g[0] || terrain.glacialDebris(p[0], p[1], g[0]) <= 0.5) return null;
        // carried from elsewhere: crystalline rock of the shield the ice came from
        RockType[] foreign = {RockType.GRANITE, RockType.GNEISS, RockType.QUARTZITE, RockType.DIORITE, RockType.GABBRO};
        int rock = foreign[(int) (roll(h, 4) * foreign.length)].ordinal();
        double r = 1.5 + 2.4 * Math.pow(roll(h, 5), 1.6);
        double c = r * (0.65 + 0.3 * roll(h, 8));
        Boulder big = new Boulder(p[0], p[1], g[0] + c * 0.55, r * (1 + 0.35 * roll(h, 6)), r * (0.8 + 0.2 * roll(h, 7)), c,
                roll(h, 9) * Math.PI, 2 + 0.4 * roll(h, 10), rock);
        if (roll(h, 11) > 0.2) return new Boulder[]{big};
        // now and then a smaller erratic dropped beside it
        double a = roll(h, 12) * Math.PI * 2, d = big.a + 1.5;
        double sx = p[0] + Math.cos(a) * d, sz = p[1] + Math.sin(a) * d, sr = r * 0.5;
        int[] sg = ground(sx, sz);
        return new Boulder[]{big, new Boulder(sx, sz, sg[0] + sr * 0.5, sr, sr * 0.85, sr * 0.75, a, 2.2, rock)};
    }

    /**
     * A tor: a cluster of rounded granite corestones left standing when the weathered rock around them was stripped
     * away; some lie stacked two or three high, and a few rest on a smaller stone below (balancing rocks).
     */
    private Boulder[] computeTor(int cx, int cz) {
        long h = noise.hash(cx, 2, cz, SALT);
        double[] p = site(cx, cz, TOR_CELL, h);
        if (p == null) return null;
        int[] g = ground(p[0], p[1]);
        if (g[1] > g[0] || g[0] < seaLevel + 2) return null;
        double humidity = climate.humidity(p[0], p[1]);
        double chance = humidity < 0.5 ? 0.55 : 0.3;
        if (roll(h, 3) > chance) return null;
        if (geology.column(p[0], p[1], g[0]).rockAt(g[0] - 2) != RockType.GRANITE.ordinal()) return null;
        // on gentle ground only (a tor on a cliff would be scree)
        for (int k = 0; k < 4; k++) {
            double a = k * Math.PI / 2;
            if (Math.abs(ground(p[0] + Math.cos(a) * 8, p[1] + Math.sin(a) * 8)[0] - g[0]) > 6) return null;
        }
        int rock = RockType.GRANITE.ordinal();
        List<Boulder> stones = new ArrayList<>();
        int n = 3 + (int) (roll(h, 4) * 6);
        List<Boulder> bases = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            double r = (k == 0 ? 3 : 1.8) + 2.2 * roll(h, 60 + k);
            // stones of a tor touch but stay separate: try a few spots until one doesn't run into the others
            double bx = p[0], bz = p[1];
            boolean placed = k == 0;
            for (int attempt = 0; attempt < 6 && !placed; attempt++) {
                double a = roll(h, 20 + 7 * k + attempt) * Math.PI * 2, d = 3 + 9 * roll(h, 40 + 7 * k + attempt);
                bx = p[0] + Math.cos(a) * d;
                bz = p[1] + Math.sin(a) * d;
                placed = true;
                for (Boulder o : bases) if (Math.hypot(bx - o.x, bz - o.z) < (r + Math.max(o.a, o.b)) * 0.92) placed = false;
            }
            if (!placed) continue;
            double c = r * (0.6 + 0.3 * roll(h, 80 + k));
            Boulder base = new Boulder(bx, bz, ground(bx, bz)[0] + c * 0.75, r * (1 + 0.3 * roll(h, 100 + k)), r * (0.85 + 0.15 * roll(h, 120 + k)), c,
                    roll(h, 140 + k) * Math.PI, 2.0 + 0.5 * roll(h, 160 + k), rock);
            bases.add(base);
            stones.add(base);
            // stacked stones, smaller as they go up; sometimes a larger one balanced on a narrow contact
            Boulder below = base;
            int stack = roll(h, 180 + k) < 0.5 ? 1 + (roll(h, 200 + k) < 0.35 ? 1 : 0) : 0;
            for (int s = 0; s < stack; s++) {
                boolean balancing = roll(h, 220 + 7 * k + s) < 0.2;
                double scale = balancing ? 1.05 + 0.3 * roll(h, 240 + 7 * k + s) : 0.55 + 0.35 * roll(h, 260 + 7 * k + s);
                double ur = Math.min(below.a, below.b) * scale, uc = ur * (0.6 + 0.3 * roll(h, 280 + 7 * k + s));
                double off = (roll(h, 300 + 7 * k + s) - 0.5) * 0.5 * below.a, oa = roll(h, 320 + 7 * k + s) * Math.PI * 2;
                // resting on the stone below: overlapping by a sliver so the contact is a block or two wide
                Boulder up = new Boulder(below.x + Math.cos(oa) * off, below.z + Math.sin(oa) * off, below.y + below.c + uc - Math.min(1.0, uc * 0.3),
                        ur * (1 + 0.25 * roll(h, 340 + 7 * k + s)), ur, uc, roll(h, 360 + 7 * k + s) * Math.PI, 2.0 + 0.4 * roll(h, 380 + 7 * k + s), rock);
                stones.add(up);
                below = up;
            }
        }
        return stones.toArray(Boulder[]::new);
    }

    private Pipe computePipe(int cx, int cz) {
        long h = noise.hash(cx, 3, cz, SALT);
        if (roll(h, 3) > 0.4) return null;
        double[] p = site(cx, cz, PIPE_CELL, h);
        if (p == null || !craton(p[0], p[1])) return null;
        return new Pipe(p[0], p[1], 9 + 16 * roll(h, 4), h);
    }

    private Dike computeDike(int cx, int cz) {
        long h = noise.hash(cx, 4, cz, SALT);
        if (roll(h, 3) > 0.55) return null;
        double[] p = site(cx, cz, PEGMATITE_CELL, h);
        if (p == null) return null;
        int g = ground(p[0], p[1])[0];
        if (!crystalline(geology.column(p[0], p[1], g).rockAt(g - 6))) return null;
        return new Dike(p[0], p[1], roll(h, 4) * Math.PI, 25 + 60 * roll(h, 5), 0.8 + 1.8 * roll(h, 6), h);
    }

    private Lens computeLens(int cx, int cz) {
        long h = noise.hash(cx, 5, cz, SALT);
        if (roll(h, 3) > 0.5) return null;
        double[] p = site(cx, cz, SULFIDE_CELL, h);
        if (p == null) return null;
        int[] ground = ground(p[0], p[1]);
        int g = ground[0];
        double depth = 18 + 130 * roll(h, 4), y = g - depth;
        if (!volcanicHost(geology.column(p[0], p[1], g).rockAt((int) Math.floor(y)))) return null;
        return new Lens(p[0], p[1], y, 18 + 34 * roll(h, 5), 2.5 + 4.5 * roll(h, 6), roll(h, 7) * Math.PI, depth < 60 && ground[1] <= g, h);
    }

    // ---------------------------------------------------------------- bodies

    /** Adds this column's ore bodies and fossil reefs to {@code out}, earlier runs winning. */
    void column(double x, double z, int height, Strata strata, IntervalList out) {
        // kimberlite pipes: carrot-shaped, wide at the top and narrowing to a root deep down
        int pcx = cellX(x, PIPE_CELL), pcz = (int) Math.floor(z / PIPE_CELL);
        for (int dz = -1; dz <= 1; dz++) for (int dxc = -1; dxc <= 1; dxc++) {
            Pipe pipe = pipes.get(shape.wrapCellX(pcx + dxc, shape.periodicCell(PIPE_CELL)), 0, pcz + dz);
            if (pipe == null) continue;
            double ex = dx(x, pipe.x), ez = z - pipe.z;
            double lean = 0.04 + 0.06 * roll(pipe.id, 8), la = roll(pipe.id, 9) * Math.PI * 2;
            if (Math.hypot(ex, ez) > pipe.radius * 1.4 + 520 * lean + 14) continue;
            // it leans, wanders, pinches and swells on its way down, narrowing to a root
            int runTop = Integer.MIN_VALUE, kimberlite = Material.ROCK.with(RockType.KIMBERLITE.ordinal());
            for (int t = 3; t <= 522; t += 2) {
                double wx = Math.cos(la) * lean * t + 8 * noise.noise(t / 90.0, pipe.id & 1023, 4, SALT + 15);
                double wz = Math.sin(la) * lean * t + 8 * noise.noise(pipe.id & 1023, t / 90.0, 5, SALT + 16);
                double r = pipe.radius * (0.3 + 0.7 * Math.exp(-t / 120.0)) * (1 + 0.18 * noise.noise(t / 40.0, pipe.id & 511, 6, SALT + 17));
                double lx = ex - wx, lz = ez - wz;
                double lobe = 1 + 0.15 * noise.noise(Math.atan2(lz, lx) * 1.3, pipe.id & 1023, 1, SALT + 1);
                boolean inside = t < 522 && Math.hypot(lx, lz) < r * lobe;
                if (inside && runTop == Integer.MIN_VALUE) runTop = height - t;
                if (!inside && runTop != Integer.MIN_VALUE) {
                    out.add(height - t + 1, runTop, kimberlite);
                    runTop = Integer.MIN_VALUE;
                }
            }
        }
        // pegmatite dikes: thin vertical sheets cropping out as a line of giant-crystal rock
        int dcx = cellX(x, PEGMATITE_CELL), dcz = (int) Math.floor(z / PEGMATITE_CELL);
        for (int dz = -1; dz <= 1; dz++) for (int dxc = -1; dxc <= 1; dxc++) {
            Dike dike = dikes.get(shape.wrapCellX(dcx + dxc, shape.periodicCell(PEGMATITE_CELL)), 0, dcz + dz);
            if (dike == null) continue;
            double w = dikeWidth(dike, x, z);
            if (w > 0) out.add(height - 70, height, Material.ROCK.with(RockType.PEGMATITE.ordinal()));
        }
        // massive sulfide lenses along a contact in the volcanic pile
        int lcx = cellX(x, SULFIDE_CELL), lcz = (int) Math.floor(z / SULFIDE_CELL);
        for (int dz = -1; dz <= 1; dz++) for (int dxc = -1; dxc <= 1; dxc++) {
            Lens lens = lenses.get(shape.wrapCellX(lcx + dxc, shape.periodicCell(SULFIDE_CELL)), 0, lcz + dz);
            if (lens == null) continue;
            double f = lensFraction(lens, x, z);
            if (f <= 0) continue;
            double half = lens.half * Math.sqrt(f);
            int contact = strata == null ? Integer.MIN_VALUE : strata.contactNear((int) Math.round(lens.y), 15);
            double y = contact == Integer.MIN_VALUE ? lens.y : contact - half;
            int hi = (int) Math.min(Math.round(y + half), height - 4);
            out.add((int) Math.round(y - half), hi, Material.ROCK.with(RockType.MASSIVE_SULFIDE.ordinal()));
        }
        if (strata == null) return;
        // skarn and ancient reefs: read from the column's own layers
        for (int k = 1; k < strata.layers(); k++) {
            int rock = strata.layerRock(k), bottom = strata.layerBottom(k), top = Math.min(strata.layerTop(k), height);
            if (bottom > height) break;
            if (carbonate(rock)) skarn(strata, k, x, z, bottom, top, out);
            if (rock == RockType.DOLOMITE.ordinal() && Formation.order(strata.layerFormation(k)) == Geology.ANCIENT_ORDER
                    && strata.layerFormation(k) != 0) {
                ancientReefs(strata.layerFormation(k), x, z, bottom, top, height, out);
            }
        }
    }

    /** Half-width of a pegmatite dike at a column (0 outside it). */
    private double dikeWidth(Dike dike, double x, double z) {
        double ex = dx(x, dike.x), ez = z - dike.z;
        if (Math.abs(ex) > dike.length && Math.abs(ez) > dike.length) return 0;
        double ca = Math.cos(dike.angle), sa = Math.sin(dike.angle);
        double along = ex * ca + ez * sa;
        if (Math.abs(along) > dike.length / 2) return 0;
        double across = -ex * sa + ez * ca - 3 * noise.noise(along / 20.0, dike.id & 1023, 2, SALT + 2);
        double taper = 1 - Math.pow(2 * along / dike.length, 4);
        double w = dike.halfWidth * taper * (0.7 + 0.6 * (0.5 + 0.5 * noise.noise(along / 6.0, dike.id & 511, 3, SALT + 3)));
        return Math.abs(across) < w ? w : 0;
    }

    /** How far inside a sulfide lens a column is, 1 at its middle, 0 at or beyond its edge. */
    private double lensFraction(Lens lens, double x, double z) {
        double ex = dx(x, lens.x), ez = z - lens.z;
        if (Math.abs(ex) > lens.radius * 2 || Math.abs(ez) > lens.radius * 2) return 0;
        double ca = Math.cos(lens.angle), sa = Math.sin(lens.angle);
        double u = (ex * ca + ez * sa) / 1.6, w = -ex * sa + ez * ca;
        double r = lens.radius * (1 + 0.25 * noise.noise(u / 15.0, w / 15.0, lens.id & 1023, SALT + 4));
        double d = Math.hypot(u, w);
        return d < r ? 1 - (d / r) * (d / r) : 0;
    }

    /** Skarn: the carbonate within a few blocks of an intrusion above or below it is turned to skarn, in patches. */
    private void skarn(Strata strata, int k, double x, double z, int bottom, int top, IntervalList out) {
        double patch = noise.noise(x / 28.0, z / 28.0, bottom * 0.01, SALT + 5);
        if (patch < -0.25) return;
        int width = (int) Math.round(2 + 5 * (0.5 + 0.5 * patch));
        if (k + 1 < strata.layers() && intrusion(strata.layerRock(k + 1))) {
            out.add(Math.max(bottom, top - width + 1), top, Material.ROCK.with(RockType.SKARN.ordinal()));
        }
        if (intrusion(strata.layerRock(k - 1))) {
            out.add(bottom, Math.min(top, bottom + width - 1), Material.ROCK.with(RockType.SKARN.ordinal()));
        }
    }

    /** The forms an ancient reef horizon is built of. */
    enum ReefForm { DOME, COLUMN, CONE, BRANCHING }

    /**
     * Fossil stromatolite reefs inside an ancient dolomite bed: one to three horizons through the bed (so they follow
     * it through its folds), each a field of heads of one form, its spacing and sizes varying from place to place.
     */
    private void ancientReefs(long formation, double x, double z, int bottom, int top, int height, IntervalList out) {
        int thickness = top - bottom + 1;
        if (thickness < 6) return;
        int horizons = Math.min(3, 1 + thickness / 14);
        int fossil = Material.DEPOSIT.with(Deposit.FOSSIL_STROMATOLITE.ordinal());
        for (int k = 0; k < horizons; k++) {
            long hh = TerrainNoise.mix(formation * 31 + k);
            int horizonHeight = Math.min((int) Math.round(5 + 4 * roll(hh, 2)), Math.max(3, thickness / horizons - 1));
            int base = bottom + (int) Math.round(thickness * (k + 0.5) / horizons) - horizonHeight / 2;
            // one lattice per horizon (so neighbouring columns agree on every head); each head takes its form and size
            // from where it stands, the forms changing across the platform in broad patches
            double spacing = 9 + 3 * roll(hh, 3);
            int gx = (int) Math.floor(x / spacing), gz = (int) Math.floor(z / spacing);
            for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
                long ch = noise.hash(gx + i, k, gz + j, SALT + 8 + (int) (hh & 0xFFFF));
                if (roll(ch, 1) > 0.7) continue;
                double hx = (gx + i + 0.2 + 0.6 * roll(ch, 2)) * spacing, hz = (gz + j + 0.2 + 0.6 * roll(ch, 3)) * spacing;
                double field = noise.noise(hx / 340.0, hz / 340.0, (hh & 1023) * 0.37, SALT + 6);
                ReefForm form = ReefForm.values()[Math.floorMod((int) Math.floor(field * 2.2 + 4 * roll(hh, 1)), 4)];
                double size = 0.75 + 0.5 * (0.5 + 0.5 * noise.noise(hx / 120.0, hz / 120.0, (hh & 511) * 0.21, SALT + 7));
                double hs = Math.min(spacing / 11, size * (0.75 + 0.5 * roll(ch, 4)));
                double d = Math.hypot(x - hx, z - hz);
                double h = horizonHeight * (0.8 + 0.4 * roll(ch, 5));
                switch (form) {
                    case DOME -> {
                        double r = 5 * hs;
                        if (d < r) run(base, h * Math.sqrt(1 - (d / r) * (d / r)), bottom, top, height, fossil, out);
                    }
                    case COLUMN -> {
                        // columns widen a little upwards and end in a convex cap
                        double r = 2.0 * hs;
                        if (d < r) {
                            double cap = Math.sqrt(Math.max(0, 1 - (d / r) * (d / r)));
                            run(base + (int) Math.round((d / r) * (d / r) * h * 0.35), h * (0.65 + 0.35 * cap) - (d / r) * (d / r) * h * 0.35, bottom, top, height, fossil, out);
                        }
                    }
                    case CONE -> {
                        double r = 4 * hs;
                        if (d < r) run(base, h * (1 - d / r) + 0.6, bottom, top, height, fossil, out);
                    }
                    case BRANCHING -> {
                        // a trunk that forks into two columns half way up
                        double a = roll(ch, 6) * Math.PI, ox = Math.cos(a) * 2.2 * hs, oz = Math.sin(a) * 2.2 * hs;
                        if (d < 2.2 * hs) run(base, h * 0.55, bottom, top, height, fossil, out);
                        for (int s = -1; s <= 1; s += 2) {
                            double bd = Math.hypot(x - hx - s * ox, z - hz - s * oz);
                            if (bd < 1.6 * hs) out.add(clampIn(base + (int) Math.round(h * 0.45), bottom, top, height),
                                    clampIn(base + (int) Math.round(h - (bd / (1.6 * hs)) * 1.2), bottom, top, height), fossil);
                        }
                    }
                }
            }
        }
    }

    private static int clampIn(int y, int bottom, int top, int height) {
        return Math.max(bottom, Math.min(y, Math.min(top, height)));
    }

    private static void run(int base, double h, int bottom, int top, int height, int material, IntervalList out) {
        if (h < 0.5) return;
        out.add(clampIn(base, bottom, top, height), clampIn(base + (int) Math.round(h) - 1, bottom, top, height), material);
    }

    // ---------------------------------------------------------------- surface

    /** Puts boulders, gossans, float rocks, living stromatolites and nodules on a column (caps, before soils). */
    void surface(double x, double z, ColumnProfile p, double humidity) {
        if (!p.onMap()) return;
        int height = p.height();
        boolean wet = p.hasWater() && p.waterLevel() > height;
        if (!wet) boulders(x, z, p);
        if (!wet) signs(x, z, p);
        if (wet) {
            int depth = p.waterLevel() - height;
            if (depth > 120) nodules(x, z, p);
            else if (depth <= 5) livingStromatolites(x, z, p, humidity, depth);
        } else {
            craterShores(x, z, p, humidity);
        }
    }

    private void boulders(double x, double z, ColumnProfile p) {
        List<Boulder> near = new ArrayList<>(4);
        gather(erratics, ERRATIC_CELL, x, z, near);
        gather(tors, TOR_CELL, x, z, near);
        if (near.isEmpty()) return;
        int height = p.height(), lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
        int[] runs = new int[near.size() * 3];
        int n = 0;
        for (Boulder b : near) {
            double ex = dx(x + 0.5, b.x), ez = z + 0.5 - b.z;
            double ca = Math.cos(b.angle), sa = Math.sin(b.angle);
            double u = (ex * ca + ez * sa) / b.a, w = (-ex * sa + ez * ca) / b.b;
            double f = Math.pow(Math.abs(u), b.roundness) + Math.pow(Math.abs(w), b.roundness);
            if (f >= 1) continue;
            double hz = b.c * Math.pow(1 - f, 1 / b.roundness);
            int lo = (int) Math.round(b.y - hz), hi = (int) Math.round(b.y + hz) - 1;
            if (hi < lo || hi <= height) continue;
            lo = Math.max(lo, height - 1);
            runs[n++] = lo;
            runs[n++] = hi;
            runs[n++] = b.rock;
            lowest = Math.min(lowest, lo);
            highest = Math.max(highest, hi);
        }
        if (n == 0) return;
        int[] layers = new int[highest - lowest + 1];
        for (int k = 0; k < layers.length; k++) {
            int y = highest - k, m = y <= height ? Material.ROCK.with(p.strata().rockAt(y)) : Material.AIR.id();
            for (int r = 0; r < n; r += 3) if (y >= runs[r] && y <= runs[r + 1]) m = Material.ROCK.with(runs[r + 2]);
            layers[k] = m;
        }
        p.cap(highest, layers);
    }

    private void gather(LossyCache<Boulder[]> cache, int cell, double x, double z, List<Boulder> out) {
        double cellX = shape.periodicCell(cell);
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / cell);
        for (int dz = -1; dz <= 1; dz++) for (int dxc = -1; dxc <= 1; dxc++) {
            Boulder[] stones = cache.get(shape.wrapCellX(cx + dxc, cellX), 0, cz + dz);
            if (stones == null) continue;
            for (Boulder b : stones) {
                double reach = Math.max(b.a, b.b) + 1;
                if (Math.abs(dx(x, b.x)) < reach && Math.abs(z - b.z) < reach) out.add(b);
            }
        }
    }

    /** Gossan over shallow sulfide and porphyry copper; float rocks over kimberlite pipes and along pegmatite dikes. */
    private void signs(double x, double z, ColumnProfile p) {
        int height = p.height();
        long ch = TerrainNoise.mix(Double.doubleToLongBits(x * 7919 + z) ^ SALT);
        double patch = noise.noise(x / 9.0, z / 9.0, 0, SALT + 9);
        int gossan = Material.DEPOSIT.with(Deposit.GOSSAN.ordinal());
        boolean porphyry = p.strata().rockAt(height - 2) == RockType.PORPHYRY_COPPER.ordinal();
        if (porphyry && patch > 0.1) {
            p.cap(height, gossan, gossan);
            return;
        }
        int lcx = cellX(x, SULFIDE_CELL), lcz = (int) Math.floor(z / SULFIDE_CELL);
        for (int dz = -1; dz <= 1; dz++) for (int dxc = -1; dxc <= 1; dxc++) {
            Lens lens = lenses.get(shape.wrapCellX(lcx + dxc, shape.periodicCell(SULFIDE_CELL)), 0, lcz + dz);
            if (lens == null || !lens.gossan) continue;
            if (lensFraction(lens, x, z) > 0.25 && patch > -0.2) {
                p.cap(height, gossan, gossan, gossan);
                return;
            }
        }
        if (TerrainNoise.unit(ch) > 0.12) return;
        int facing = (int) (TerrainNoise.mix(ch) & 3);
        int pcx = cellX(x, PIPE_CELL), pcz = (int) Math.floor(z / PIPE_CELL);
        for (int dz = -1; dz <= 1; dz++) for (int dxc = -1; dxc <= 1; dxc++) {
            Pipe pipe = pipes.get(shape.wrapCellX(pcx + dxc, shape.periodicCell(PIPE_CELL)), 0, pcz + dz);
            if (pipe != null && Math.hypot(dx(x, pipe.x), z - pipe.z) < pipe.radius * 1.6) {
                p.cap(height + 1, Material.LOOSE_ROCK.with(RockType.KIMBERLITE.ordinal() | facing << 5));
                return;
            }
        }
        int dcx = cellX(x, PEGMATITE_CELL), dcz = (int) Math.floor(z / PEGMATITE_CELL);
        for (int dz = -1; dz <= 1; dz++) for (int dxc = -1; dxc <= 1; dxc++) {
            Dike dike = dikes.get(shape.wrapCellX(dcx + dxc, shape.periodicCell(PEGMATITE_CELL)), 0, dcz + dz);
            if (dike == null) continue;
            // float within a few blocks of the outcrop line
            for (int s = -4; s <= 4; s += 2) {
                if (dikeWidth(dike, x - Math.sin(dike.angle) * s, z + Math.cos(dike.angle) * s) > 0) {
                    p.cap(height + 1, Material.LOOSE_ROCK.with(RockType.PEGMATITE.ordinal() | facing << 5));
                    return;
                }
            }
        }
    }

    /**
     * Polymetallic nodules: wide fields on the abyssal plains, away from ridges and volcanoes, one nodule to each two-by-two
     * patch of floor, so they lie almost evenly spaced.
     */
    private void nodules(double x, double z, ColumnProfile p) {
        double field = noise.noise(x / 700.0, z / 700.0, 3, SALT + 10) + 0.3 * noise.noise(x / 160.0, z / 160.0, 4, SALT + 11);
        if (field < 0.1) return;
        if (volcanism != null && !volcanism.near(x, z).isEmpty()) return;
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        long ch = noise.hash(Math.floorDiv(ix, 2), 7, Math.floorDiv(iz, 2), SALT + 12);
        if ((ch & 3) != (Math.floorMod(ix, 2) + 2 * Math.floorMod(iz, 2))) return;
        if (roll(ch, 1) > Math.min(0.85, (field - 0.1) * 3)) return;
        p.cap(p.height() + 1, Material.DEPOSIT.with(Deposit.POLYMETALLIC_NODULE.ordinal()));
    }

    /** Living stromatolites in the shallows of warm, arid, hypersaline lagoons and of saline crater lakes. */
    private void livingStromatolites(double x, double z, ColumnProfile p, double groundHumidity, int depth) {
        int height = p.height(), water = p.waterLevel();
        // the climate's own humidity (not the ground's, which is displaced to bend soil boundaries), as the finder uses
        double humidity = climate.humidity(x, z);
        boolean lagoon = lagoon(x, z, water, humidity);
        boolean crater = !lagoon && humidity < 0.5 && inCraterLake(x, z);
        if (terrain.periodStromatolites()) {
            periodReefs(x, z, p, lagoon, crater, depth);
            return;
        }
        if (!lagoon && !crater && !matground(x, z, water)) return;
        Head head = head(x, z, crater ? 5.0 : 4.0);
        if (head == null) return;
        // heads grow up to the surface (some stand out of it at low water) but no higher
        int top = Math.min(height + (int) Math.round(head.height), water + (head.emergent ? 1 : 0));
        if (top <= height) return;
        int[] layers = new int[top - height];
        java.util.Arrays.fill(layers, Material.DEPOSIT.with(Deposit.STROMATOLITE.ordinal()));
        p.cap(top, layers);
    }

    /**
     * Early Ediacaran shallow seas ({@link Period#abundantMats}): with nothing yet grazing or burrowing, microbial mats
     * and stromatolites covered ordinary warm-to-temperate shallow sea floors, not just hypersaline refuges (the
     * Proterozoic "matground"; Seilacher 1999, Bottjer et al. 2000). Wide patches, still not everywhere.
     */
    private boolean matground(double x, double z, int water) {
        return terrain.period().abundantMats() && water <= seaLevel && water >= seaLevel - 1
                && climate.temperature(x, z, seaLevel) > 12 && noise.noise(x / 90.0, z / 90.0, 5, SALT + 13) > -0.25;
    }

    // ---------------------------------------------------------------- stromatolites by period (revision 13+)

    /**
     * Living stromatolites from {@link TectonicTerrain#REV_STROMATOLITE_RANGE}: where and how thickly reefs grow follows
     * the period ({@link Period#stromatoliteReefs}), and heads grow only in standing water.
     * <ul>
     *     <li>Hypersaline lagoons and saline crater lakes keep their reefs in every period: grazers can't live there.</li>
     *     <li>Ordinary shallow seas ({@link #platformReef}): the Tonian's broad carbonate platforms, the Early
     *     Ediacaran's patchy reefs on them, the Cenozoic's rare subtidal heads.</li>
     *     <li>Not where the floor is under a single block of water: Minecraft has no tides, so that is the swash at
     *     the edge of a sand flat or a pit in it, and heads there stood on dry sand. A head reaches a block out of the
     *     water (the intertidal heads of Hamelin Pool, wetted by every tide) only where it stands in three or more.</li>
     * </ul>
     */
    private void periodReefs(double x, double z, ColumnProfile p, boolean lagoon, boolean crater, int depth) {
        if (depth < MIN_REEF_DEPTH) return;
        double occupancy = lagoon || crater ? 0.8 : platformReef(x, z, p);
        boolean clotted = !lagoon && !crater && occupancy > 0 && thrombolite(terrain.generationRevision(),
                terrain.period(), noise.noise(x / 54.0, z / 54.0, 4, SALT + 91));
        if (clotted) occupancy = 0.82;
        if (occupancy <= 0) return;
        Head head = head(x, z, clotted ? 3.5 : crater ? 5.0 : lagoon ? 4.0 : PLATFORM_SPACING, occupancy);
        if (head == null) return;
        int height = p.height(), water = p.waterLevel();
        int top = Math.min(height + (int) Math.round(head.height), water + (head.emergent && depth >= EMERGENT_DEPTH ? 1 : 0));
        if (top <= height) return;
        int[] layers = new int[top - height];
        if (clotted) {
            top = Math.min(Math.min(top, height + 2), water);
            layers = new int[top - height];
        }
        java.util.Arrays.fill(layers, Material.DEPOSIT.with((clotted ? Deposit.THROMBOLITE : Deposit.STROMATOLITE).ordinal()));
        p.cap(top, layers);
    }

    static boolean thrombolite(int revision, Period period, double patch) {
        return revision >= 15 && period == Period.EARLY_EDIACARAN && patch > -0.05;
    }

    /**
     * A warm, arid, hypersaline coastal lagoon (Shark Bay). From revision 13 its warmth is judged before the period's
     * cooling ({@link Period#temperatureOffset}): the same arid coasts stay hypersaline refuges in a slightly cooler
     * world (evaporation, not a degree or two, makes them hypersaline), so the earlier periods keep them too; in the
     * Cenozoic only the more restricted half of them hold reefs.
     */
    private boolean lagoon(double x, double z, int water, double humidity) {
        boolean byPeriod = terrain.periodStromatolites();
        double warmth = climate.temperature(x, z, seaLevel) - (byPeriod ? terrain.period().temperatureOffset() : 0);
        // today only the most restricted lagoons keep them (Hamelin Pool, not the rest of Shark Bay)
        double patch = byPeriod && terrain.period().stromatoliteReefs() == Period.Reefs.RELICT ? 0.3 : 0.05;
        return water <= seaLevel && water >= seaLevel - 1 && humidity < 0.36 && warmth > 21
                && noise.noise(x / 90.0, z / 90.0, 5, SALT + 13) > patch;
    }

    /** Revision 13+: living heads only where the floor has at least this much water over it. */
    static final int MIN_REEF_DEPTH = 2;
    /** Revision 13+: a head may stand a block out of the water only where the floor is this deep. */
    static final int EMERGENT_DEPTH = 3;
    /** Head spacing in an open-sea reef (blocks; hypersaline ones are packed closer, 4). */
    static final double PLATFORM_SPACING = 5.0;

    /**
     * Whether an ordinary shallow sea floor (not a hypersaline refuge) holds a stromatolite reef, and how thickly
     * (the share of head sites taken; 0 for none). Reefs need warm water at sea level and, except in the Tonian, a
     * carbonate platform under them (a limestone or dolomite floor: stromatolites built the Proterozoic platforms).
     * <ul>
     *     <li>{@link Period.Reefs#WIDESPREAD} (Tonian): stromatolites were still near their peak (their diversity
     *     peaked about 1.25 Ga and fell through the Neoproterozoic; Awramik 1971, Grotzinger 1990): most warm carbonate
     *     platforms are covered, with patches on other shallow floors.</li>
     *     <li>{@link Period.Reefs#PATCHY} (Early Ediacaran): fewer and more restricted, as grazing and burrowing began
     *     and thrombolites rose (Walter and Heys 1985; Riding 2006): patch reefs on warm carbonate platforms, with bare
     *     floor between them and whole platforms without any.</li>
     *     <li>{@link Period.Reefs#RELICT} (Cenozoic): rare relicts; beyond the hypersaline lagoons only the odd subtidal
     *     reef on a hot carbonate platform, swept by tidal currents and ooid sand (the Exuma Cays, Bahamas: Dill et al.
     *     1986, Reid et al. 1995).</li>
     * </ul>
     */
    double platformReef(double x, double z, ColumnProfile p) {
        int water = p.waterLevel();
        if (water > seaLevel || water < seaLevel - 1) return 0;
        double temperature = climate.temperature(x, z, seaLevel);
        boolean carbonate = carbonate(p.strata().rockAt(p.height())) || carbonate(p.strata().rockAt(p.height() - 3));
        double patch = noise.noise(x / 90.0, z / 90.0, 5, SALT + 13);
        return switch (terrain.period().stromatoliteReefs()) {
            case WIDESPREAD -> temperature <= 12 ? 0 : carbonate ? (patch > -0.25 ? 0.8 : 0) : patch > 0.35 ? 0.5 : 0;
            case PATCHY -> temperature > 15 && carbonate && patch > 0.1
                    && noise.noise(x / 1400.0, z / 1400.0, 6, SALT + 15) > -0.15 ? 0.6 : 0;
            case RELICT -> temperature > 24 && carbonate && patch > 0.6
                    && noise.noise(x / 1400.0, z / 1400.0, 6, SALT + 15) > 0.35 ? 0.4 : 0;
        };
    }

    /** Sub-fossil heads on the dry shore terraces of a saline crater lake, left as its water fell. */
    private void craterShores(double x, double z, ColumnProfile p, double groundHumidity) {
        if (volcanism == null || climate.humidity(x, z) >= 0.5) return;
        Volcanism.Volcano v = volcanism.nearest(x, z);
        if (v == null || v.kind != Volcanism.Kind.CALDERA || Math.hypot(dx(x, v.x), z - v.z) > v.craterRadius()) return;
        int[] centre = ground(v.x, v.z);
        if (centre[1] <= centre[0]) return;
        int above = p.height() - centre[1];
        if (above < 0 || above > 5) return;
        Head head = head(x, z, 5.0);
        if (head == null) return;
        int top = p.height() + Math.max(1, (int) Math.round(head.height * 0.7));
        int[] layers = new int[top - p.height()];
        java.util.Arrays.fill(layers, Material.DEPOSIT.with(Deposit.FOSSIL_STROMATOLITE.ordinal()));
        p.cap(top, layers);
    }

    private boolean inCraterLake(double x, double z) {
        if (volcanism == null) return false;
        Volcanism.Volcano v = volcanism.nearest(x, z);
        return v != null && v.kind == Volcanism.Kind.CALDERA && Math.hypot(dx(x, v.x), z - v.z) < v.craterRadius();
    }

    record Head(double height, boolean emergent) {
    }

    /** The head of a living stromatolite field covering a column, if any: columns, clubs and domes on a jittered grid. */
    private Head head(double x, double z, double spacing) {
        return head(x, z, spacing, 0.8);
    }

    /** {@link #head} with {@code occupancy} of the grid's sites taken by a head. */
    private Head head(double x, double z, double spacing, double occupancy) {
        int gx = (int) Math.floor(x / spacing), gz = (int) Math.floor(z / spacing);
        for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
            long ch = noise.hash(gx + i, 9, gz + j, SALT + 14);
            if (roll(ch, 1) > occupancy) continue;
            double hx = (gx + i + 0.25 + 0.5 * roll(ch, 2)) * spacing, hz = (gz + j + 0.25 + 0.5 * roll(ch, 3)) * spacing;
            boolean dome = roll(ch, 4) < 0.35;
            double r = dome ? 1.6 + 0.8 * roll(ch, 5) : 0.9 + 0.7 * roll(ch, 5);
            double d = Math.hypot(x + 0.5 - hx, z + 0.5 - hz);
            if (d >= r) continue;
            double h = (dome ? 1.5 : 2.5) + 1.5 * roll(ch, 6);
            if (dome) h *= Math.sqrt(1 - (d / r) * (d / r));
            return new Head(h, roll(ch, 7) < 0.3);
        }
        return null;
    }

    // ---------------------------------------------------------------- finding

    /** Sites of a cell-placed feature within a radius, for the finder: {x, y, z, note} nearest first. */
    void find(FeatureFinder.Feature feature, int x, int z, int radius, int limit, List<FeatureFinder.Found> out, FeatureFinder finder) {
        this.finder = finder;
        switch (feature) {
            case ERRATIC, TOR -> {
                int cell = feature == FeatureFinder.Feature.TOR ? TOR_CELL : ERRATIC_CELL;
                LossyCache<Boulder[]> cache = feature == FeatureFinder.Feature.TOR ? tors : erratics;
                ring(cell, x, z, radius, limit, out, (cx, cz) -> {
                    Boulder[] b = cache.get(shape.wrapCellX(cx, shape.periodicCell(cell)), 0, cz);
                    if (b == null) return null;
                    return new FeatureFinder.Found(feature, shape.canonicalX((int) Math.floor(b[0].x)), (int) Math.ceil(b[0].y + b[0].c) + 1,
                            (int) Math.floor(b[0].z), 0, b.length + " stone" + (b.length > 1 ? "s" : "") + ", " + RockType.byIndex(b[0].rock).id());
                });
            }
            case KIMBERLITE_PIPE -> ring(PIPE_CELL, x, z, radius, limit, out, (cx, cz) -> {
                Pipe pipe = pipes.get(shape.wrapCellX(cx, shape.periodicCell(PIPE_CELL)), 0, cz);
                return pipe == null ? null : found(feature, pipe.x, pipe.z, String.format(java.util.Locale.ROOT, "radius %.0f at the surface", pipe.radius));
            });
            case PEGMATITE -> ring(PEGMATITE_CELL, x, z, radius, limit, out, (cx, cz) -> {
                Dike dike = dikes.get(shape.wrapCellX(cx, shape.periodicCell(PEGMATITE_CELL)), 0, cz);
                return dike == null ? null : found(feature, dike.x, dike.z, String.format(java.util.Locale.ROOT, "dike %.0f blocks long", dike.length));
            });
            case MASSIVE_SULFIDE, GOSSAN -> ring(SULFIDE_CELL, x, z, radius, limit, out, (cx, cz) -> {
                Lens lens = lenses.get(shape.wrapCellX(cx, shape.periodicCell(SULFIDE_CELL)), 0, cz);
                if (lens == null || feature == FeatureFinder.Feature.GOSSAN && !lens.gossan) return null;
                FeatureFinder.Found f = found(feature, lens.x, lens.z, String.format(java.util.Locale.ROOT, "lens at about y %.0f, radius %.0f", lens.y, lens.radius));
                return feature == FeatureFinder.Feature.MASSIVE_SULFIDE ? new FeatureFinder.Found(feature, f.x(), (int) lens.y, f.z(), 0, f.note()) : f;
            });
            default -> sampled(feature, x, z, radius, limit, out);
        }
    }

    private FeatureFinder.Found found(FeatureFinder.Feature feature, double x, double z, String note) {
        int bx = shape.canonicalX((int) Math.floor(x)), bz = (int) Math.floor(z);
        int[] g = ground(bx, bz);
        return new FeatureFinder.Found(feature, bx, Math.max(g[0], g[1]), bz, 0, note);
    }

    /** The finder of the search running now (for its time limit). */
    private FeatureFinder finder;

    private boolean timeUp() {
        return finder != null && finder.timeUp();
    }

    interface CellProbe {
        FeatureFinder.Found at(int cx, int cz);
    }

    /** Cell sites searched ring by ring outwards. */
    private void ring(int cell, int x, int z, int radius, int limit, List<FeatureFinder.Found> out, CellProbe probe) {
        double cellX = shape.periodicCell(cell);
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / cell);
        int rings = (int) Math.ceil(radius / (double) cell) + 1;
        for (int ring = 0; ring <= rings && !timeUp(); ring++) {
            if (out.size() >= limit && (ring - 1) * cell > out.get(limit - 1).distance()) return;
            for (int dz = -ring; dz <= ring; dz++) for (int dxc = -ring; dxc <= ring; dxc++) {
                if (Math.max(Math.abs(dxc), Math.abs(dz)) != ring) continue;
                FeatureFinder.Found f = probe.at(cx + dxc, cz + dz);
                if (f == null) continue;
                double d = Math.hypot(dx(f.x(), x), f.z() - z);
                if (d <= radius) out.add(new FeatureFinder.Found(f.feature(), f.x(), f.y(), f.z(), d, f.note()));
            }
            out.sort(java.util.Comparator.comparingDouble(FeatureFinder.Found::distance));
        }
    }

    /**
     * Features that depend on the ground itself (nodule fields, living stromatolites, ancient reef outcrops): found by
     * sampling the terrain on a grid outwards.
     */
    private void sampled(FeatureFinder.Feature feature, int x, int z, int radius, int limit, List<FeatureFinder.Found> out) {
        if (feature == FeatureFinder.Feature.STROMATOLITES && volcanism != null) {
            // saline crater lakes first: few, and known from the volcano list
            for (Volcanism.Volcano v : volcanism.around(x, z, radius)) {
                if (v.kind != Volcanism.Kind.CALDERA || climate.humidity(v.x, v.z) >= 0.5) continue;
                int[] centre = ground(v.x, v.z);
                if (centre[1] <= centre[0]) continue;
                // the lake's shallow margin lies just inside the ring wall
                double a = 0, r = v.craterRadius() * 0.9;
                FeatureFinder.Found f = found(feature, v.x + Math.cos(a) * r, v.z + Math.sin(a) * r, "saline crater lake (microbialites in the shallows, old heads on the shore)");
                out.add(new FeatureFinder.Found(feature, f.x(), f.y(), f.z(), Math.hypot(dx(v.x, x), v.z - z), f.note()));
            }
        }
        int step = switch (feature) {
            case NODULE_FIELD -> 192;
            case ANCIENT_STROMATOLITES -> 128;
            default -> 96;
        };
        radius = Math.min(radius, feature == FeatureFinder.Feature.NODULE_FIELD ? 16000 : 8000);
        int rings = radius / step;
        for (int ring = 0; ring <= rings && !timeUp(); ring++) {
            if (out.size() >= limit) return;
            for (int dz = -ring; dz <= ring; dz++) for (int dxc = -ring; dxc <= ring; dxc++) {
                if (Math.max(Math.abs(dxc), Math.abs(dz)) != ring) continue;
                int px = shape.canonicalX(x + dxc * step), pz = z + dz * step;
                if (!shape.contains(px, pz)) continue;
                String note = sampleMatches(feature, px, pz);
                if (note == null) continue;
                int[] g = ground(px, pz);
                out.add(new FeatureFinder.Found(feature, px, Math.max(g[0], g[1]), pz, Math.hypot(dxc * step, dz * step), note));
                if (out.size() >= limit) return;
            }
        }
    }

    private String sampleMatches(FeatureFinder.Feature feature, int x, int z) {
        int[] g = terrain.lodColumnAt(x, z);
        switch (feature) {
            case NODULE_FIELD -> {
                if (g[1] <= g[0] || g[1] - g[0] <= 120) return null;
                double field = noise.noise(x / 700.0, z / 700.0, 3, SALT + 10) + 0.3 * noise.noise(x / 160.0, z / 160.0, 4, SALT + 11);
                return field > 0.25 && (volcanism == null || volcanism.near(x, z).isEmpty()) ? "abyssal floor " + (g[1] - g[0]) + " blocks down" : null;
            }
            case STROMATOLITES -> {
                if (g[1] <= g[0]) return null;
                int depth = g[1] - g[0];
                boolean byPeriod = terrain.periodStromatolites();
                if (depth < (byPeriod ? MIN_REEF_DEPTH : 1) || depth > 5) return null;
                double humidity = climate.humidity(x, z);
                boolean lagoon = lagoon(x, z, g[1], humidity);
                if (lagoon) return "hypersaline lagoon";
                if (humidity < 0.5 && inCraterLake(x, z)) return "saline crater lake";
                if (byPeriod) {
                    ColumnProfile floor = new ColumnProfile(g[0], g[1], true, geology.column(x, z, g[0]));
                    if (platformReef(x, z, floor) <= 0) return null;
                    return switch (terrain.period().stromatoliteReefs()) {
                        case WIDESPREAD -> "carbonate platform reef";
                        case PATCHY -> "patch reef on a carbonate platform";
                        case RELICT -> "subtidal reef (relict)";
                    };
                }
                return matground(x, z, g[1]) ? "shallow sea matground" : null;
            }
            case ANCIENT_STROMATOLITES -> {
                if (g[1] > g[0]) return null;
                Strata strata = geology.column(x, z, g[0]);
                for (int depth = 0; depth <= 8; depth += 2) {
                    int y = g[0] - depth;
                    long formation = strata.formationAt(y);
                    if (strata.rockAt(y) == RockType.DOLOMITE.ordinal() && Formation.order(formation) == Geology.ANCIENT_ORDER) {
                        return depth == 0 ? "ancient dolomite at the surface" : "ancient dolomite " + depth + " blocks down";
                    }
                }
                return null;
            }
            default -> {
                return null;
            }
        }
    }
}
