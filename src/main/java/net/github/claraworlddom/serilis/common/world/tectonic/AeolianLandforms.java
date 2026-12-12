package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape.Vec;

/**
 * Wind-shaped ground (generator revision 13+) where the climate is dry and the wind strong. Before land plants (the
 * Precambrian) nothing held loose sediment down, so the wind worked far more ground than on today's vegetated land;
 * barren worlds get it at moderate humidity, living ones only in deserts.
 * <p>
 * What the wind does depends on sand supply and on how steady its direction is (Wasson and Hyde 1983; Fryberger's
 * resultant/total drift ratio): plenty of sand and one wind make <b>transverse</b> ridges across it (gentle windward
 * slopes, steep lee slip faces); scarce sand and one wind make <b>barchans</b>, crescents with horns pointing
 * downwind; two winds make <b>linear</b> (seif) dunes along the resultant; variable winds make crossing
 * <b>networks</b> (star dunes where they meet). Where the supply runs out the wind blows the fines away and leaves a
 * <b>desert pavement</b> of gravel (a reg), or strips the ground to <b>bare rock</b> (a hamada) on higher ground, and in
 * soft low ground carves <b>yardangs</b>, streamlined ridges along the wind. Dust carried out of the dry country
 * settles as <b>loess</b> where the wind slows over moister ground downwind. Thin <b>sand sheets</b> fringe the dune
 * fields.
 * <p>
 * Wind and humidity come from {@link ClimateModel} on a {@value #STEP}-block lattice. Dunes are drawn in one of 16
 * fixed orientations, blended between the two nearest the local wind: rotating one pattern by a direction that
 * varies over the map would shear it into streaks far from the origin (the fault revision 11 fixed for hills). The
 * patterns are in block coordinates, blended across the east-west seam of wrapping maps. Heights are a few blocks,
 * added after interpolation (distant terrain, which samples coarser, leaves them out).
 */
final class AeolianLandforms {
    /** Lattice spacing of the wind/aridity field (blocks). */
    static final int STEP = 64;
    static final int ORIENTATIONS = 16;
    /** Transverse, linear and network dune spacing (blocks), yardang spacing; dune heights (blocks at scale 4). */
    static final double TRANSVERSE_SPACING = 84, LINEAR_SPACING = 190, NETWORK_SPACING = 120, YARDANG_SPACING = 32;
    static final double TRANSVERSE_HEIGHT = 6, LINEAR_HEIGHT = 10, NETWORK_HEIGHT = 8, YARDANG_HEIGHT = 6;
    /** Width (blocks) either side of a wrapping map's seam over which the patterns are blended. */
    static final double SEAM = 512;

    private static final int SALT_SUPPLY = 1, SALT_REGIME = 2, SALT_YARDANG_FIELD = 3, SALT_WARP = 4, SALT_PATTERN = 100;

    private final TectonicTerrain terrain;
    private final ClimateModel climate;
    private final WorldShape shape;
    private final int seaLevel;
    private final TerrainNoise noise;
    private final LossyCache<double[]> nodes = new LossyCache<>(1 << 12, (i, unused, j) -> node(i, j), 4);
    private static final double[] COS = new double[ORIENTATIONS], SIN = new double[ORIENTATIONS];

    static {
        for (int k = 0; k < ORIENTATIONS; k++) {
            COS[k] = Math.cos(2 * Math.PI * k / ORIENTATIONS);
            SIN[k] = Math.sin(2 * Math.PI * k / ORIENTATIONS);
        }
    }

    AeolianLandforms(TectonicTerrain terrain, ClimateModel climate, int seaLevel) {
        this.terrain = terrain;
        this.climate = climate;
        this.shape = terrain.shape();
        this.seaLevel = seaLevel;
        this.noise = new TerrainNoise(terrain.seed() ^ 0x41454F4CL);
    }

    /**
     * The wind's work at a column: {@code activity} (0..1, dryness times windiness), sand {@code supply} (about 0..1),
     * the unit downwind direction, {@code directionality} (1 one steady wind, 0 winds from everywhere), and loess fall.
     */
    record Field(double activity, double supply, double dirX, double dirZ, double directionality, double loess) {
        static final Field NONE = new Field(0, 0, 1, 0, 1, 0);

        double erg() { return activity * smooth((supply - 0.5) / 0.16); }

        double sheet() { return activity * smooth((supply - 0.36) / 0.12); }

        double lag() { return activity - sheet(); }
    }

    private double[] node(int i, int j) {
        double step = shape.periodicCell(STEP), x = i * step, z = j * (double) STEP;
        double humidity = climate.humidity(x, z);
        ClimateModel.Wind wind = climate.wind(x, z);
        double speed = wind.speed(), windy = smooth((speed - 2.5) / 5);
        // dry ground is always worked somewhat (gusts, storms); steady strong winds work it fully
        double activity = dryness(humidity) * (0.35 + 0.65 * windy);
        double ux = speed > 1e-6 ? wind.x() / speed : 1, uz = speed > 1e-6 ? wind.z() / speed : 0;
        Vec p = shape.surfacePoint(x, z);
        // steady trade winds and westerlies; variable winds in the calm belts and where weather systems swirl
        double band = Math.abs(Math.sin(6 * Math.toRadians(Math.abs(shape.latitude(x, z)))));
        double directionality = Math.clamp(1.3 * band - 0.3 + 0.5 * noise.fbm(p, 5000, 2, SALT_REGIME), 0, 1);
        // sand seas gather in some places (river and lake sands, old dune fields), not others
        double supply = 0.5 + 0.55 * noise.fbm(p, 2800, 3, SALT_SUPPLY);
        // dust settles where the wind leaves the dry country for moister ground: the margin just wetter than the
        // wind's own ground (downwind of a desert, since moisture comes with the wind from the other side)
        double loess = windy * (1 - activity) * bump(humidity - dryLimit(), 0.12, 0.1);
        return new double[]{activity, supply, ux, uz, directionality, loess};
    }

    /** Humidity below which the wind works the ground. */
    private double dryLimit() {
        return terrain.barren() ? 0.29 : 0.24;
    }

    /** 1 at {@code centre}, falling to 0 at {@code centre +- width}. */
    private static double bump(double v, double centre, double width) {
        return 1 - smooth(Math.abs(v - centre) / width);
    }

    /** How dry the ground is for the wind: before land plants nothing anchored sand except water. */
    private double dryness(double humidity) {
        return terrain.barren() ? smooth((0.29 - humidity) / 0.15) : smooth((0.24 - humidity) / 0.12);
    }

    /**
     * The field at a column, looked up at a noise-displaced position: the climate is constant over 128-block cells,
     * so the lattice alone draws dune-field and pavement edges as straight lines along the cell grid.
     */
    Field field(double x, double z) {
        Vec p = shape.surfacePoint(x, z);
        return lattice(x + EDGE_WARP * noise.fbm(p, 260, 2, SALT_WARP), z + EDGE_WARP * noise.fbm(p, 260, 2, SALT_WARP + 1));
    }

    /** Blocks the field's edges wander by. */
    static final double EDGE_WARP = 90;

    private Field lattice(double x, double z) {
        double step = shape.periodicCell(STEP), gx = x / step, gz = z / STEP;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
        double fx = gx - i, fz = gz - j;
        double[] a = nodes.get(shape.wrapCellX(i, step), 0, j), b = nodes.get(shape.wrapCellX(i + 1, step), 0, j);
        double[] c = nodes.get(shape.wrapCellX(i, step), 0, j + 1), d = nodes.get(shape.wrapCellX(i + 1, step), 0, j + 1);
        double activity = bilerp(fx, fz, a[0], b[0], c[0], d[0]), loess = bilerp(fx, fz, a[5], b[5], c[5], d[5]);
        if (activity < 0.02 && loess < 0.02) return Field.NONE;
        double dx = bilerp(fx, fz, a[2], b[2], c[2], d[2]), dz = bilerp(fx, fz, a[3], b[3], c[3], d[3]);
        double length = Math.hypot(dx, dz);
        if (length < 1e-6) {
            dx = 1;
            dz = 0;
        } else {
            dx /= length;
            dz /= length;
        }
        return new Field(activity, bilerp(fx, fz, a[1], b[1], c[1], d[1]), dx, dz, bilerp(fx, fz, a[4], b[4], c[4], d[4]), loess);
    }

    // ---------------------------------------------------------------- heights

    /**
     * Blocks (at vertical scale 4) that dunes or yardangs add to a column whose interpolated ground is {@code ground}
     * with the given slope. Never negative, so no new hollows open under water levels.
     */
    double height(double x, double z, double ground, double slope) {
        if (ground < seaLevel + 1) return 0;
        Field f = field(x, z);
        if (f.activity() < 0.03) return 0;
        double fade = smooth((ground - seaLevel - 1) / 5) * (1 - smooth((slope - 0.25) / 0.3));
        if (fade <= 0) return 0;
        double sheet = f.sheet(), lag = f.lag();
        double yardangField = lag > 0.05 && ground < seaLevel + 60 ? yardangField(x, z) * lag : 0;
        if (sheet < 0.03 && yardangField < 0.03) return 0;
        double xc = canonical(x);
        double v = pattern(xc, z, f, sheet, yardangField);
        if (shape.wrapsX()) {
            double edge = shape.width() / 2.0 - Math.abs(xc);
            if (edge < SEAM) v = TerrainNoise.lerp(0.5 * (1 - edge / SEAM), v, pattern(xc - Math.signum(xc) * shape.width(), z, f, sheet, yardangField));
        }
        return v * fade;
    }

    private double yardangField(double x, double z) {
        return smooth((noise.fbm(shape.surfacePoint(x, z), 1800, 2, SALT_YARDANG_FIELD) - 0.02) / 0.22);
    }

    private double pattern(double x, double z, Field f, double sheet, double yardangField) {
        double angle = Math.atan2(f.dirZ(), f.dirX()) / (2 * Math.PI) * ORIENTATIONS;
        int k0 = (int) Math.floor(angle);
        double t = smooth((angle - k0 - 0.25) / 0.5);
        double total = 0;
        for (int n = 0; n <= 1; n++) {
            double w = n == 0 ? 1 - t : t;
            if (w < 1e-3) continue;
            total += w * oriented(Math.floorMod(k0 + n, ORIENTATIONS), x, z, f, sheet, yardangField);
        }
        return total;
    }

    /** Dune and yardang heights for one fixed orientation (k: the downwind direction). */
    private double oriented(int k, double x, double z, Field f, double sheet, double yardangField) {
        double a = x * COS[k] + z * SIN[k], c = -x * SIN[k] + z * COS[k];
        double erg = f.erg();
        double steady = smooth((f.directionality() - 0.5) / 0.2), variable = smooth((0.3 - f.directionality()) / 0.15);
        double two = Math.max(0, 1 - steady - variable);
        double h = 0;
        if (erg > 0.02) {
            if (steady > 0.01) h += steady * erg * TRANSVERSE_HEIGHT * transverse(k, a, c, TRANSVERSE_SPACING);
            if (two > 0.01) h += two * erg * LINEAR_HEIGHT * linear(k, a, c);
            if (variable > 0.01) {
                int across = (k + 5) % ORIENTATIONS;
                double a2 = x * COS[across] + z * SIN[across], c2 = -x * SIN[across] + z * COS[across];
                h += variable * erg * NETWORK_HEIGHT * 0.62 * (transverse(k, a, c, NETWORK_SPACING) + transverse(across, a2, c2, NETWORK_SPACING));
            }
        }
        // barchans where sand is short: the sheet beyond the sand sea's edge
        double scarce = sheet - erg;
        if (scarce > 0.02 && steady > 0.01) h += steady * Math.min(1, scarce * 2.5) * barchan(k, a, c);
        if (yardangField > 0.02) h = Math.max(h, yardangField * YARDANG_HEIGHT * yardang(k, a, c));
        return h;
    }

    /** Transverse ridges, 0..1: a gentle windward (stoss) slope, a steep slip face downwind, sinuous crests. */
    private double transverse(int k, double a, double c, double spacing) {
        int salt = SALT_PATTERN + k * 8;
        double warp = 16 * n2(c / 130, a / 400, salt);
        double phase = (a + warp) / spacing;
        phase -= Math.floor(phase);
        double s = phase < 0.7 ? phase / 0.7 : (1 - phase) / 0.3;
        double amplitude = 0.6 + 0.4 * n2(c / 170, a / 170, salt + 1);
        return s * s * (3 - 2 * s) * amplitude;
    }

    /** Linear (seif) dunes along the wind: sharp-crested ridges that end and join (Y junctions). */
    private double linear(int k, double a, double c) {
        int salt = SALT_PATTERN + k * 8 + 2;
        double warp = 35 * n2(a / 700, c / 500, salt);
        double phase = (c + warp) / LINEAR_SPACING;
        phase -= Math.floor(phase);
        double ridge = 1 - Math.abs(2 * phase - 1);
        double along = smooth(n2(a / 450, c / 190, salt + 1) * 1.4 + 0.55);
        return Math.pow(ridge, 2.2) * along;
    }

    /** One barchan per lattice cell (in the orientation's frame), blocks at scale 4: a crescent, horns downwind. */
    private double barchan(int k, double a, double c) {
        double cellA = 130, cellC = 110;
        int ia = (int) Math.floor(a / cellA), ic = (int) Math.floor(c / cellC);
        long h = noise.hash(ia, k, ic, SALT_PATTERN + 999);
        if (TerrainNoise.unit(h) > 0.75) return 0;
        long h2 = TerrainNoise.mix(h);
        double ca = (ia + 0.5 + 0.3 * (TerrainNoise.unit(h2) - 0.5)) * cellA;
        double cc = (ic + 0.5 + 0.3 * (TerrainNoise.unit(TerrainNoise.mix(h2 + 1)) - 0.5)) * cellC;
        double r = 16 + 14 * TerrainNoise.unit(TerrainNoise.mix(h2 + 2));
        double da = (a - ca) / r, dc = (c - cc) / r;
        double dome = 1 - (da / 1.1) * (da / 1.1) - dc * dc;
        double body = dome > 0 ? Math.pow(dome, 0.6) : 0;
        // the lee hollow under the slip face, cut from the downwind side, leaves the crescent
        double hollow = 1 - Math.pow((da - 0.75) / 0.9, 2) - Math.pow(dc / 0.72, 2);
        if (hollow > 0) body = Math.max(0, body - 1.3 * hollow);
        double horn = 1 - Math.pow((Math.abs(dc) - 0.78) / 0.18, 2) - Math.pow((da - 0.5) / 0.9, 2);
        return Math.max(body, 0.45 * Math.max(0, horn)) * 0.38 * r;
    }

    /** Yardangs, 0..1: narrow streamlined ridges along the wind, broken into blunt-headed bodies. */
    private double yardang(int k, double a, double c) {
        int salt = SALT_PATTERN + (k % (ORIENTATIONS / 2)) * 8 + 4;
        double warp = 5 * n2(a / 260, c / 90, salt);
        double across = (c + warp) / YARDANG_SPACING, phase = across - Math.floor(across);
        double body = 1 - Math.abs(2 * phase - 1);
        double ridge = smooth((body - 0.4) / 0.35);
        double segment = n2(a / 120, Math.floor(across) * 1.37, salt + 1);
        return ridge * smooth((segment + 0.05) / 0.25);
    }

    // ---------------------------------------------------------------- surface

    /** What the wind leaves at a dry column: dune sand, a sand sheet, pavement, bare rock, yardangs, loess or nothing. */
    ColumnProfile.Cover kind(double x, double z, double ground, double slope) {
        if (ground < seaLevel + 1) return ColumnProfile.Cover.NONE;
        Field f = field(x, z);
        // patchy edges: sand fingers out and gravel shows through over tens of blocks
        double dither = 0.12 * noise.fbm(shape.surfacePoint(x, z), 45, 2, SALT_WARP + 2);
        if (f.activity() < 0.05) return f.loess() + dither > 0.3 ? ColumnProfile.Cover.LOESS : ColumnProfile.Cover.NONE;
        if (f.erg() + dither > 0.3) return ColumnProfile.Cover.DUNES;
        if (f.sheet() + dither > 0.3) return ColumnProfile.Cover.SAND_SHEET;
        double lag = f.lag() + dither;
        if (lag > 0.3) {
            if (ground < seaLevel + 60 && lag * yardangField(x, z) > 0.3) return ColumnProfile.Cover.YARDANGS;
            return slope > 0.12 || ground > seaLevel + 80 ? ColumnProfile.Cover.BARE_ROCK : ColumnProfile.Cover.PAVEMENT;
        }
        return f.loess() > 0.3 ? ColumnProfile.Cover.LOESS : ColumnProfile.Cover.NONE;
    }

    // ---------------------------------------------------------------- helpers

    private double canonical(double x) {
        if (!shape.wrapsX()) return x;
        double w = shape.width();
        return x - w * Math.floor((x + w / 2) / w);
    }

    /** 2D gradient noise in the orientation's frame. */
    private double n2(double u, double v, int salt) {
        return noise.noise(u, 0.5, v, salt);
    }

    private static double bilerp(double fx, double fz, double a, double b, double c, double d) {
        return TerrainNoise.lerp(fz, TerrainNoise.lerp(fx, a, b), TerrainNoise.lerp(fx, c, d));
    }

    static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
