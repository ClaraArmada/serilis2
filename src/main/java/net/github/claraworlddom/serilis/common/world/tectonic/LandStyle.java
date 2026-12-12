package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape.Vec;

/**
 * Regional landscape styles (generator revision 13+): what kind of coast a stretch of shoreline is, whether the land is
 * smooth worn plains or rough dissected country, and the large bare rocks that stand out of it. Before, one rule made
 * every coast and every lowland alike: the same hill noise everywhere, and wherever the broad surface sat near sea
 * level, the same maze of islets.
 * <p>
 * <b>Coasts.</b> Real coasts sort by a few controls (Inman and Nordstrom 1971; Davis and FitzGerald, <i>Beaches and
 * Coasts</i>): the tectonic setting (steep, rocky, cliffed collision and arc margins against broad, low passive margins),
 * relative sea level (drowned topography makes rias, fjords and skerry archipelagos), sediment supply (sandy strands,
 * barrier islands and deltas where rivers bring plenty) and wave energy (storm-belt coasts are cliffed and straight,
 * low-swell coasts muddy and deltaic). Each control is a smooth field here (plate-boundary relief, latitude, the
 * provinces' rocks, and slow noise for the history nobody models); a softmax picks a mostly single style per region
 * with gradual changes between them. The styles set the shoreface step (how sharply waves and sediment separate land
 * from sea), how much of the older hill relief coastal sediment buries, how strong the regional relief's shorter
 * octaves are near the coast (islands and inlets), a cliff lift, and a flattening for deltaic plains and tidal flats.
 * {@link CoastalLandforms} adds the physical-width parts (barrier islands and lagoons, strand shorefaces, delta flats).
 * <p>
 * <b>Texture.</b> Old cratons worn down to peneplains, and young sediment plains, are broad and smooth; uplifted,
 * young or arid country is cut into rough, dissected relief. A regional field from the provinces (shields and basins
 * smooth), mountain belts (rough) and slow noise blends broad, low swells into the hills on one side and sharp
 * incised valleys on the other.
 * <p>
 * <b>Rock forms.</b> Inselbergs (bornhardts: bare granite and gneiss domes, like Uluru's neighbour Kata Tjuta, the
 * Sugarloaf or the Namib's inselbergs) and kopjes (smaller rounded piles of boulders, castle koppies) rise from
 * shield plains where deep weathering was stripped off; mesas and buttes stand on flat-lying sedimentary rocks in dry
 * country, held up by their cap. Each sits in a lattice cell; whether a cell has one is decided at its centre (the
 * province there, latitude dryness and a clustering field), so a form is never cut by a province edge. Without land
 * plants (the Precambrian) nothing held regolith on them, so they are bare rock.
 */
final class LandStyle {
    static final int STRAND = 0, ARCHIPELAGO = 1, CLIFFED = 2, BARRIER = 3, DELTAIC = 4, COAST_STYLES = 5;
    static final String[] COAST_NAMES = {"strand", "archipelago", "cliffed", "barrier", "deltaic"};

    // per-style parameters, indexed by style; the defaults are revision 11's
    /** Shoreface step and width (elevation units; see TectonicTerrain.SHOREFACE_STEP). */
    static final double[] SHORE_STEP = {5, 0.8, 4.5, 3.5, 1.2}, SHORE_WIDTH = {2.5, 2, 1, 2, 3};
    /** How much of the hill relief coastal sediment buries near sea level (revision 11: 0.75). */
    static final double[] HILL_BURIAL = {0.97, 0.1, 0.55, 0.95, 0.98};
    /** Gain of the regional relief's short octaves near the coast: inlets, headlands and islands. */
    static final double[] SHORT_GAIN = {0.45, 1.7, 1.1, 0.4, 0.3};
    /** Land lifted just above the sea (elevation units): cliffed coasts stand up out of the water. */
    static final double[] CLIFF_LIFT = {0, 0, 3.5, 0, 0};
    /** Flattening of the ground either side of sea level: tidal flats, delta plains, lagoon shores. */
    static final double[] FLATTEN = {0, 0, 0, 0.35, 0.8};
    static final double DEFAULT_STEP = TectonicTerrain.SHOREFACE_STEP, DEFAULT_WIDTH = TectonicTerrain.SHOREFACE_WIDTH,
            DEFAULT_BURIAL = 0.75;
    /** How sharply the softmax picks one style (larger: purer regions, narrower transitions). */
    static final double STYLE_SHARPNESS = 3.2;
    /** Elevation units (before regional relief) within which coast styles act fully, and over which they fade. */
    static final double COAST_REACH = 8, COAST_FADE = 6;

    // rock forms
    static final double LARGE_CELL = 640, SMALL_CELL = 200;
    static final int BORNHARDT = 0, MESA = 1, KOPJE = 2, BUTTE = 3;

    private static final int SALT_DROWN = 1, SALT_SUPPLY = 2, SALT_VARIETY = 3, SALT_TEXTURE = 4, SALT_SWELLS = 5,
            SALT_DISSECT = 6, SALT_FORMS = 7, SALT_CLUSTER = 8;

    private final TectonicTerrain terrain;
    private final WorldShape shape;
    private final WorldScales scales;
    private final TerrainNoise noise;
    private final LossyCache<Form> large = new LossyCache<>(1 << 12, (i, unused, j) -> form(i, j, true));
    private final LossyCache<Form> small = new LossyCache<>(1 << 13, (i, unused, j) -> form(i, j, false));

    LandStyle(TectonicTerrain terrain) {
        this.terrain = terrain;
        this.shape = terrain.shape();
        this.scales = terrain.scales();
        this.noise = new TerrainNoise(terrain.seed() ^ 0x4C414E44L);
    }

    // ---------------------------------------------------------------- coasts

    /**
     * Coast parameters at a point, already faded towards revision 11's by {@code near} (1 within reach of the coast).
     *
     * @param weights the style weights (summing to 1), for diagnostics and {@link CoastalLandforms}
     */
    record Coast(double near, double[] weights, double step, double width, double burial, double shortGain, double lift,
                 double flatten) {
        /** The shoreface: ground pushed away from sea level, cliffs lifted, flats flattened (elevation units). */
        double shoreface(double e) {
            double out = e + step * Math.tanh(e / width);
            if (lift > 0) out += lift * smooth(out / 1.5);
            if (flatten > 0) out *= 1 - flatten * (1 - smooth(Math.abs(out) / 8));
            return out;
        }

        int dominant() {
            int best = 0;
            for (int k = 1; k < weights.length; k++) if (weights[k] > weights[best]) best = k;
            return best;
        }
    }

    /** How much coast styles apply at a broad elevation (before regional relief): 1 near sea level, 0 far from it. */
    static double coastReach(double elevation) {
        return 1 - smooth((Math.abs(elevation) - COAST_REACH) / COAST_FADE);
    }

    /**
     * @param latitude  degrees
     * @param mountain  plate-boundary relief strength (active margins: arcs, collision belts, ridges)
     * @param shield    weight of worn-shield provinces, {@code clastic} of clastic basins (0..1)
     */
    Coast coast(Vec p, double latitude, double mountain, double shield, double clastic, double near) {
        double[] w = coastWeights(p, latitude, mountain, shield, clastic);
        double step = 0, width = 0, burial = 0, gain = 0, lift = 0, flatten = 0;
        for (int k = 0; k < COAST_STYLES; k++) {
            step += w[k] * SHORE_STEP[k];
            width += w[k] * SHORE_WIDTH[k];
            burial += w[k] * HILL_BURIAL[k];
            gain += w[k] * SHORT_GAIN[k];
            lift += w[k] * CLIFF_LIFT[k];
            flatten += w[k] * FLATTEN[k];
        }
        return new Coast(near, w, TerrainNoise.lerp(near, DEFAULT_STEP, step), TerrainNoise.lerp(near, DEFAULT_WIDTH, width),
                TerrainNoise.lerp(near, DEFAULT_BURIAL, burial), TerrainNoise.lerp(near, 1, gain), near * lift, near * flatten);
    }

    /** Style weights (summing to 1) from the coastal controls; see the class comment. */
    double[] coastWeights(Vec p, double latitude, double mountain, double shield, double clastic) {
        double lat = Math.abs(latitude);
        double active = Math.min(1, mountain * 3);
        double polar = smooth((lat - 48) / 14);
        // wave energy: the westerly storm belts; the doldrums have little swell
        double storm = bell(lat, 52, 14), calm = bell(lat, 0, 11);
        double wave = storm - 0.7 * calm;
        double drown = 2.2 * field(p, scales.planet(560), SALT_DROWN);
        double supply = 0.6 * clastic - 0.5 * shield + 2 * field(p, scales.planet(420), SALT_SUPPLY);
        // which of the sediment-rich (or rock) styles a region takes, where the controls above don't decide it
        double variety = 2.4 * field(p, scales.planet(300), SALT_VARIETY);
        double variety2 = 2.4 * field(p, scales.planet(340), SALT_VARIETY + 10);
        double passive = 1 - active;
        double[] logit = {
                0.6 * supply + 0.4 * wave + 0.4 * passive - 0.7 * drown - 0.6 * polar + variety,
                1.3 * drown + 1.0 * polar + 0.3 * shield + 0.3 * active - 0.6 * supply - 0.5,
                1.5 * active + 0.7 * wave + 0.6 * polar - 0.5 * supply - 0.3 * drown - 0.5 + 0.5 * variety2,
                0.6 * supply + 0.5 * passive - 0.5 * storm - 0.7 * drown - 0.9 * polar - variety + 0.4 * variety2 + 0.1,
                0.8 * supply - 0.6 * wave + 0.3 * calm + 0.3 * passive - 0.4 * drown - 0.9 * polar - 0.05 + variety2};
        double max = Double.NEGATIVE_INFINITY, sum = 0;
        for (double l : logit) max = Math.max(max, l);
        double[] w = new double[COAST_STYLES];
        for (int k = 0; k < COAST_STYLES; k++) sum += w[k] = Math.exp(STYLE_SHARPNESS * (logit[k] - max));
        for (int k = 0; k < COAST_STYLES; k++) w[k] /= sum;
        return w;
    }

    // ---------------------------------------------------------------- texture

    /**
     * Regional texture, about -1 (rough, dissected) to 1 (smooth, worn): shields and basins smooth, mountain belts and
     * the land around them rough, varied by slow noise. See {@link #smoothWeight} and {@link #roughWeight}.
     */
    double texture(Vec p, double mountain, double shield, double clastic) {
        return 2.2 * field(p, scales.planet(900), SALT_TEXTURE) + 0.55 * shield + 0.3 * clastic + 0.2
                - 1.8 * Math.min(1, mountain * 2.5);
    }

    static double smoothWeight(double texture) { return smooth((texture + 0.1) / 0.45); }

    static double roughWeight(double texture) { return smooth((-texture - 0.15) / 0.45); }

    /** About the mean of the two-octave ridged noise, so dissection cuts valleys without lowering the land. */
    static final double DISSECT_MEAN = 0.69;

    /** Gain of the regional relief's short octaves inland: damped on smooth plains, stronger in rough country. */
    static double textureGain(double smooth, double rough) {
        return (1 - 0.55 * smooth) * (1 + 0.4 * rough);
    }

    /**
     * Hill noise (roughly -1..1) by texture: smooth regions trade it for broad, low swells; rough ones add sharp
     * incised valleys (inverted ridged noise) between the hills.
     */
    double hills(Vec p, double hills, double smooth, double rough) {
        if (smooth > 1e-3) hills = TerrainNoise.lerp(smooth, hills, 0.75 * field(p, 1400, SALT_SWELLS));
        if (rough > 1e-3) hills = hills * (1 + 0.25 * rough) + rough * 0.7 * (DISSECT_MEAN - noise.ridged(p, 300, 2, SALT_DISSECT));
        return hills;
    }

    // ---------------------------------------------------------------- rock forms

    /** One inselberg, kopje, mesa or butte: centre, radius, height (blocks at vertical scale 4), plan shape. */
    record Form(int kind, double x, double z, double radius, double height, double cos, double sin, double elongation,
                double lobe1, double lobe2, double phase1, double phase2) {
    }

    private Form form(int i, int j, boolean isLarge) {
        double cell = isLarge ? LARGE_CELL : SMALL_CELL, stepX = shape.periodicCell(cell);
        long h = noise.hash(i, isLarge ? 1 : 2, j, SALT_FORMS);
        double u = TerrainNoise.unit(h);
        // the most a cell can have (below): reject before looking up its province
        if (u >= (isLarge ? 0.7 : 0.25)) return null;
        long h2 = TerrainNoise.mix(h);
        double cx = (i + 0.25 + 0.5 * TerrainNoise.unit(h2)) * stepX, cz = (j + 0.25 + 0.5 * TerrainNoise.unit(TerrainNoise.mix(h2 + 1))) * cell;
        Vec p = shape.surfacePoint(cx, cz);
        // inselberg landscapes come in clusters (inselberg fields, mesa country); dry country keeps its rocks bare
        // and has more of them. Which kind stands depends on the rocks (shields: domes; flat-lying beds: mesas),
        // weighed where the form is (see forms), so a province edge shrinks forms gradually instead of cutting them.
        double wetness = ClimateModel.latitudeWetness(Math.abs(shape.latitude(cx, cz)));
        double dry = Math.clamp((1.1 - wetness) / 0.5, 0, 1);
        double cluster = smooth(noise.noise(p.x() / scales.planet(260), p.y() / scales.planet(260), p.z() / scales.planet(260), SALT_CLUSTER) * 2.6);
        double chance = (isLarge ? 0.7 : 0.25) * cluster * (0.45 + 0.55 * dry);
        if (u >= chance) return null;
        boolean rounded = TerrainNoise.unit(TerrainNoise.mix(h2 + 7)) < 0.5;
        double r1 = TerrainNoise.unit(TerrainNoise.mix(h2 + 2)), r2 = TerrainNoise.unit(TerrainNoise.mix(h2 + 3));
        double r3 = TerrainNoise.unit(TerrainNoise.mix(h2 + 4)), r4 = TerrainNoise.unit(TerrainNoise.mix(h2 + 5));
        double angle = Math.PI * r2;
        int kind;
        double radius, height, elongation;
        if (isLarge && rounded) {
            kind = BORNHARDT;
            radius = 90 + 140 * r1;
            height = Math.min(85, radius * (0.28 + 0.17 * r3));
            elongation = 1 + 0.7 * r4;
        } else if (isLarge) {
            kind = MESA;
            radius = 140 + 180 * r1;
            height = 22 + 23 * r3;
            elongation = 1 + 0.5 * r4;
        } else if (rounded) {
            kind = KOPJE;
            radius = 18 + 22 * r1;
            height = radius * (0.45 + 0.35 * r3);
            elongation = 1 + 0.5 * r4;
        } else {
            kind = BUTTE;
            radius = 28 + 32 * r1;
            height = 22 + 28 * r3;
            elongation = 1 + 0.3 * r4;
        }
        // lobed outlines for the large forms (embayed mesas, whalebacks); small ones are nearly round
        double lobes = isLarge ? 1 : 0.35;
        return new Form(kind, cx, cz, radius, height, Math.cos(angle), Math.sin(angle), elongation,
                lobes * (0.08 + 0.1 * r3), lobes * (0.05 + 0.08 * r1), 2 * Math.PI * r4, 2 * Math.PI * r2);
    }

    /**
     * Height (blocks at vertical scale 4) that rock forms add at a point, the tallest one's; {@code exposure}, if not
     * null, receives how bare the ground is there: above 0.75 bare rock, 0.35-0.75 a boulder apron or talus.
     */
    double forms(double x, double z, double[] exposure) {
        return forms(x, z, 1, 1, exposure);
    }

    /**
     * @param rounded how much the ground suits inselbergs and kopjes (shield provinces), {@code layered} mesas and
     *                buttes (flat-lying sedimentary provinces), 0..1
     */
    double forms(double x, double z, double rounded, double layered, double[] exposure) {
        if (rounded < 0.02 && layered < 0.02) {
            if (exposure != null) exposure[0] = 0;
            return 0;
        }
        double best = 0, bare = 0;
        for (int pass = 0; pass < 2; pass++) {
            boolean isLarge = pass == 0;
            double cell = isLarge ? LARGE_CELL : SMALL_CELL, stepX = shape.periodicCell(cell);
            int ci = (int) Math.floor(x / stepX), cj = (int) Math.floor(z / cell);
            LossyCache<Form> cache = isLarge ? large : small;
            for (int di = -1; di <= 1; di++) {
                for (int dj = -1; dj <= 1; dj++) {
                    Form f = cache.get(shape.wrapCellX(ci + di, stepX), 0, cj + dj);
                    if (f == null) continue;
                    double dx = x - f.x(), dz = z - f.z();
                    if (shape.wrapsX()) dx -= Math.rint(dx / shape.width()) * shape.width();
                    double reach = f.radius() * f.elongation() * 1.5;
                    if (dx * dx + dz * dz >= reach * reach) continue;
                    double a = (dx * f.cos() + dz * f.sin()) / (f.radius() * f.elongation());
                    double c = (-dx * f.sin() + dz * f.cos()) / f.radius();
                    double r = Math.sqrt(a * a + c * c);
                    if (r >= 1.5) continue;
                    // lobed plan: a whaleback or a mesa's embayed outline rather than a perfect ellipse
                    double theta = Math.atan2(c, a);
                    r /= 1 + f.lobe1() * Math.sin(3 * theta + f.phase1()) + f.lobe2() * Math.sin(5 * theta + f.phase2());
                    double[] shaped = profile(f.kind(), r);
                    double v = shaped[0] * f.height() * Math.min(1, f.kind() == BORNHARDT || f.kind() == KOPJE ? rounded : layered);
                    if (v > best) {
                        best = v;
                        bare = shaped[1];
                    }
                }
            }
        }
        if (exposure != null) exposure[0] = bare;
        return best;
    }

    /** {height fraction, exposure} of a form's profile at normalised radius r. */
    static double[] profile(int kind, double r) {
        return switch (kind) {
            // steep-sided dome on a short debris apron (pediment)
            case BORNHARDT -> r < 1 ? new double[]{Math.max(Math.pow(1 - r * r, 0.32), 0.05 * (1.35 - r) / 0.35), 1}
                    : r < 1.35 ? new double[]{0.05 * (1.35 - r) / 0.35, 0.5} : new double[]{0, 0};
            // a rounded pile of corestones
            case KOPJE -> r < 1 ? new double[]{Math.max(Math.pow(1 - r * r, 0.6), 0.04 * (1.3 - r) / 0.3), 0.9}
                    : r < 1.3 ? new double[]{0.04 * (1.3 - r) / 0.3, 0.5} : new double[]{0, 0};
            // a flat cap, a steep scarp and a talus slope
            default -> r < 0.86 ? new double[]{1, 0.6}
                    : r < 1 ? new double[]{1 - 0.62 * smooth((r - 0.86) / 0.14), 1}
                    : r < 1.45 ? new double[]{0.38 * Math.pow((1.45 - r) / 0.45, 2), 0.5} : new double[]{0, 0};
        };
    }

    // ---------------------------------------------------------------- helpers

    /** One octave of gradient noise at a wavelength (regional fields are smooth; a second octave added nothing). */
    private double field(Vec p, double wavelength, int salt) {
        return noise.noise(p.x() / wavelength, p.y() / wavelength, p.z() / wavelength, salt);
    }

    static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double bell(double x, double centre, double width) {
        double d = (x - centre) / width;
        return Math.exp(-d * d);
    }
}
