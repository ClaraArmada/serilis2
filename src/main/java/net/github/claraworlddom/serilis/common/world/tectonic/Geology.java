package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain.GeoSetting;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain.RegionType;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape.Vec;

import static net.github.claraworlddom.serilis.common.world.geology.RockType.*;

/**
 * Which rock is where, inspired by TerraFirmaCraft's rock layers but driven by the plate tectonics: every column gets
 * a {@link Strata} (its rock layers), built from the geological setting.
 * <ul>
 *     <li><b>Provinces</b> (the terrain's region cells) each have a rock sequence: a sedimentary cover of a few units
 *     (marine platform: limestone, chalk, dolomite, shale; clastic: sandstone, shale, claystone, conglomerate; or
 *     mixed) over a basement of gneiss, granite, schist or diorite. Some are shields, where the basement is bare.</li>
 *     <li>The cover lies flat-ish against the <b>broad surface</b> (no relief), so valleys cut down through the units
 *     and hills keep the upper ones: the layers show in every slope.</li>
 *     <li><b>Mountains</b> (continental collision) lift the sequence: deep units and the basement come to the surface
 *     in the ranges, strata are folded, metamorphic grade rises towards the core (shale becomes slate, phyllite,
 *     schist; limestone marble; sandstone quartzite; granite gneiss), granite plutons pierce the cover, and
 *     conglomerate and sandstone fill the foreland basins either side.</li>
 *     <li><b>Volcanic arcs</b> (subduction, island arcs) are capped with andesite (dacite where strong, rhyolite in the
 *     back-arc), with volcanic necks and diorite plutons; <b>hotspots</b> with flood basalt; <b>rifts</b> with
 *     conglomerate fill, basalt flows, sills and dike swarms.</li>
 *     <li><b>Oceanic crust</b>: a thin drape of chert (deep) or chalk over pillow basalt over gabbro, bare basalt at
 *     mid-ocean ridges, and folded mudstones in the accretionary wedge at trenches.</li>
 *     <li><b>Faults</b> offset the whole sequence up or down across sinuous lines (with larger throws near transform
 *     boundaries and rifts); the fault plane dips at 60° under the hanging wall (the raised side where plates
 *     converge, the dropped side in rifts), so the offset sequence lies over the other at depth.</li>
 *     <li><b>Contacts</b> between provinces are inclined too: each province has a stacking rank, and the contact
 *     between two dips under the higher-ranked one (steeply for close ranks, down to ~40°), so formations pass under
 *     their neighbours and crop out beyond them; <b>coal seams</b> run through clastic provinces; <b>salt</b> layers in some provinces
 *     rise into salt domes; plutons bake a rim of their host into marble or quartzite.</li>
 * </ul>
 * Smooth quantities come from a coarse cached lattice of {@link GeoSetting}s, interpolated; the province is the
 * terrain's own region cell, with its contacts warped further ({@link TectonicTerrain#provinceRegionAt}). Pure Java
 * and thread-safe.
 */
public final class Geology {
    /** Spacing of the setting lattice, in blocks. */
    static final int LATTICE = 32;
    static final int DIKE_SPACING = 150, PLUG_CELL = 384;

    private static final int SALT_WARP = 1, SALT_FAULT = 3, SALT_THROW = 5, SALT_FOLD = 6, SALT_PLUTON = 7,
            SALT_DIKE = 8, SALT_DOME = 9, SALT_SILL = 10;

    private final TectonicTerrain terrain;
    private final WorldShape shape;
    private final TerrainNoise noise;
    private final int seaLevel;
    /** verticalScale (uplift scales with it, like the relief) and its square root (layer thicknesses). */
    private final double vertical, thick;
    private final LossyCache<GeoSetting> lattice;
    private final LossyCache<Province> provinces;
    private final LossyCache<double[]> fieldGrid;
    private final LossyCache<TectonicTerrain.ProvinceHit> provinceGrid;
    /**
     * Grid lookups at least this far from a contact (blocks, after warping) vouch for the columns between them: a
     * column's frayed lookup point is within ~{@value} blocks of a corner's (grid spacing, warp change across it, jitter).
     */
    static final double PROVINCE_SAFE_MARGIN = 24;
    /** Deeper than this below the surface, nobody looks: contacts and faults aren't followed further down. */
    private static final double SPLICE_DEPTH = 320;
    /** Cotangent of a contact's dip per unit of rank difference (a full rank apart: ~40 degrees). */
    private static final double CONTACT_SLOPE = 1.2;
    /** Columns this far (blocks, warped) from a province contact may have a neighbour's rocks under them. */
    static final double CONTACT_REACH = SPLICE_DEPTH * CONTACT_SLOPE * 1.3;
    /** Fault planes dip at 60 degrees. */
    private static final double FAULT_TAN = Math.tan(Math.toRadians(60));

    /** Smooth noise fields (scales of 140+ blocks), evaluated on a {@value #FIELD_STEP}-block grid and interpolated. */
    static final int FIELD_STEP = 4;
    static final int F_GRADE = 0, F_FOLD = 1, F_DOME = 2, F_SILL = 3, F_FAULT_SIDE = 4, F_FAULT_SIZE = 5, F_PLUTON = 6,
            F_DIKE_WOBBLE = 7, F_DIKE_GATE = 8, FIELDS = 9;

    public Geology(TectonicTerrain terrain, int seaLevel) {
        this.terrain = terrain;
        this.shape = terrain.shape();
        this.noise = new TerrainNoise(terrain.seed() ^ 0x6A09E667F3BCC909L);
        this.seaLevel = seaLevel;
        this.vertical = terrain.verticalScale();
        this.thick = Math.sqrt(vertical);
        this.lattice = new LossyCache<>(1 << 12, (i, unused, j) -> terrain.geoSetting(i * (double) LATTICE, j * (double) LATTICE));
        this.provinces = new LossyCache<>(1 << 10, (hi, region, lo) -> computeProvince(((long) hi << 32) | (lo & 0xFFFFFFFFL), RegionType.values()[region]));
        this.fieldGrid = new LossyCache<>(1 << 14, (i, unused, j) -> computeFields(i * FIELD_STEP, j * FIELD_STEP));
        this.provinceGrid = new LossyCache<>(1 << 14, (i, unused, j) -> terrain.provinceHit(i * FIELD_STEP, j * FIELD_STEP));
    }

    // ---------------------------------------------------------------- settings

    private double[] computeFields(double x, double z) {
        Vec p = shape.surfacePoint(x, z);
        double[] f = new double[FIELDS];
        f[F_GRADE] = 0.7 * noise.fbm(p, 300, 2, SALT_WARP + 2);
        f[F_FOLD] = noise.fbm(p, 520, 2, SALT_FOLD);
        f[F_DOME] = noise.fbm(p, 380, 2, SALT_DOME);
        f[F_SILL] = noise.fbm(p, 500, 2, SALT_SILL);
        f[F_FAULT_SIDE] = noise.fbm(p, 2600, 2, SALT_FAULT);
        f[F_FAULT_SIZE] = noise.fbm(p, 1800, 2, SALT_THROW) * 0.5 + 0.5;
        f[F_PLUTON] = noise.fbm(p, 900, 3, SALT_PLUTON) * 0.5 + 0.5;
        f[F_DIKE_WOBBLE] = noise.fbm(p, 600, 2, SALT_DIKE);
        f[F_DIKE_GATE] = noise.fbm(p, 180, 2, SALT_DIKE + 1);
        return f;
    }

    /** The noise fields at a column, interpolated from the grid (the same for every caller, so results agree). */
    double[] fields(double x, double z) {
        double gx = x / FIELD_STEP, gz = z / FIELD_STEP;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
        double fx = gx - i, fz = gz - j;
        double[] a = fieldGrid.get(i, 0, j), b = fieldGrid.get(i + 1, 0, j), c = fieldGrid.get(i, 0, j + 1), d = fieldGrid.get(i + 1, 0, j + 1);
        double[] out = new double[FIELDS];
        for (int k = 0; k < FIELDS; k++) out[k] = bilerp(fx, fz, a[k], b[k], c[k], d[k]);
        return out;
    }

    /** The province a column belongs to: its region cell's key and type. */
    record ProvinceRef(long key, RegionType region) {
    }

    /**
     * The setting at a column: smooth fields interpolated, its province (and region cell), and the nearby province
     * cells when the column is within reach of a contact (else null).
     */
    record Setting(ProvinceRef province, TectonicTerrain.Region region, TectonicTerrain.ProvinceCandidates near, double datum,
                   double collision, double arc, double rift, double ridge, double transform, double wedge, double hotspot,
                   double gradeNoise) {
        /** The same column, as if it belonged to {@code other}'s province. */
        Setting withRegion(TectonicTerrain.Region other) {
            return new Setting(new ProvinceRef(TectonicTerrain.provinceKey(other), other.type()), other, near, datum, collision, arc,
                    rift, ridge, transform, wedge, hotspot, gradeNoise);
        }
    }

    /** How high a province stacks over its neighbours: contacts dip under the higher-ranked side. */
    private static double rank(long key) {
        return TerrainNoise.unit(TerrainNoise.mix(key ^ 0x5DEECE66DL));
    }

    Setting setting(double x, double z, double[] f) {
        double gx = x / LATTICE, gz = z / LATTICE;
        int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
        double fx = gx - i, fz = gz - j;
        GeoSetting a = lattice.get(i, 0, j), b = lattice.get(i + 1, 0, j), c = lattice.get(i, 0, j + 1), d = lattice.get(i + 1, 0, j + 1);
        // the province: from the field grid around the column when all four corners agree and are well clear of a
        // contact; near one, the column's own (frayed) lookup
        int pi = (int) Math.floor(x / FIELD_STEP), pj = (int) Math.floor(z / FIELD_STEP);
        TectonicTerrain.ProvinceHit pa = provinceGrid.get(pi, 0, pj), pb = provinceGrid.get(pi + 1, 0, pj);
        TectonicTerrain.ProvinceHit pc = provinceGrid.get(pi, 0, pj + 1), pd = provinceGrid.get(pi + 1, 0, pj + 1);
        TectonicTerrain.Region region = pa.region();
        long key = TectonicTerrain.provinceKey(region);
        boolean clear = TectonicTerrain.provinceKey(pb.region()) == key && TectonicTerrain.provinceKey(pc.region()) == key
                && TectonicTerrain.provinceKey(pd.region()) == key
                && Math.min(Math.min(pa.margin(), pb.margin()), Math.min(pc.margin(), pd.margin())) > PROVINCE_SAFE_MARGIN;
        if (!clear) region = terrain.provinceRegionAt(x, z);
        ProvinceRef province = new ProvinceRef(TectonicTerrain.provinceKey(region), region.type());
        // within reach of a contact, the nearby province cells (for what lies under the column)
        double nearest = Math.min(Math.min(pa.margin(), pb.margin()), Math.min(pc.margin(), pd.margin()));
        TectonicTerrain.ProvinceCandidates near = null;
        if (!clear || nearest < CONTACT_REACH + FIELD_STEP) {
            // the warped lookup point is smooth: interpolate it from the grid instead of warping again
            double fx4 = x / FIELD_STEP - pi, fz4 = z / FIELD_STEP - pj;
            WorldShape.Vec w = new WorldShape.Vec(
                    bilerp(fx4, fz4, pa.point().x(), pb.point().x(), pc.point().x(), pd.point().x()),
                    bilerp(fx4, fz4, pa.point().y(), pb.point().y(), pc.point().y(), pd.point().y()),
                    bilerp(fx4, fz4, pa.point().z(), pb.point().z(), pc.point().z(), pd.point().z()));
            near = terrain.provinceCandidates(w, 2 * CONTACT_REACH);
        }
        return new Setting(province, region, near,
                bilerp(fx, fz, a.datum(), b.datum(), c.datum(), d.datum()),
                bilerp(fx, fz, a.collision(), b.collision(), c.collision(), d.collision()),
                bilerp(fx, fz, a.arc(), b.arc(), c.arc(), d.arc()),
                bilerp(fx, fz, a.rift(), b.rift(), c.rift(), d.rift()),
                bilerp(fx, fz, a.ridge(), b.ridge(), c.ridge(), d.ridge()),
                bilerp(fx, fz, a.transform(), b.transform(), c.transform(), d.transform()),
                bilerp(fx, fz, a.wedge(), b.wedge(), c.wedge(), d.wedge()),
                bilerp(fx, fz, a.hotspot(), b.hotspot(), c.hotspot(), d.hotspot()),
                f[F_GRADE]);
    }

    // ---------------------------------------------------------------- provinces

    enum Sequence {
        MARINE(new RockType[]{LIMESTONE, CHALK, DOLOMITE, SHALE, CHERT}, new double[]{0.35, 0.15, 0.15, 0.25, 0.1}),
        CLASTIC(new RockType[]{SANDSTONE, SHALE, CLAYSTONE, CONGLOMERATE}, new double[]{0.38, 0.27, 0.23, 0.12}),
        MIXED(new RockType[]{SHALE, SANDSTONE, LIMESTONE, CLAYSTONE, DOLOMITE}, new double[]{0.3, 0.25, 0.25, 0.1, 0.1});

        final RockType[] pool;
        final double[] weights;

        Sequence(RockType[] pool, double[] weights) {
            this.pool = pool;
            this.weights = weights;
        }
    }

    /**
     * One province's rock sequence.
     *
     * @param cover     sedimentary units, top first
     * @param thickness each unit's thickness at vertical scale 1, in blocks
     */
    record Province(Sequence sequence, boolean shield, RockType[] cover, double[] thickness, RockType basement,
                    boolean coal, boolean salt, boolean dioriteArc, boolean chalkSea, double dikeAngle) {
    }

    Province province(ProvinceRef ref) {
        return provinces.get((int) (ref.key() >>> 32), ref.region().ordinal(), (int) ref.key());
    }

    private Province computeProvince(long key, RegionType region) {
        Sequence sequence;
        double roll = roll(key, 2);
        if (region == RegionType.SHALLOW) sequence = roll < 0.7 ? Sequence.MARINE : Sequence.MIXED;
        else sequence = roll < 0.35 ? Sequence.MARINE : roll < 0.7 ? Sequence.CLASTIC : Sequence.MIXED;
        int units = 3 + (int) (roll(key, 3) * 3);
        RockType[] cover = new RockType[units];
        double[] thickness = new double[units];
        for (int u = 0; u < units; u++) {
            RockType rock = weighted(sequence.pool, sequence.weights, roll(key, 10 + u));
            if (u > 0 && rock == cover[u - 1]) rock = sequence.pool[(indexOf(sequence.pool, rock) + 1) % sequence.pool.length];
            cover[u] = rock;
            thickness[u] = 10 + 32 * roll(key, 20 + u);
        }
        RockType basement = weighted(new RockType[]{GNEISS, GRANITE, SCHIST, DIORITE}, new double[]{0.4, 0.3, 0.2, 0.1}, roll(key, 4));
        boolean shield = region == RegionType.CONTINENTAL && roll(key, 1) < 0.16;
        return new Province(sequence, shield, cover, thickness, basement,
                sequence != Sequence.MARINE && roll(key, 5) < 0.3, roll(key, 6) < 0.15, roll(key, 7) < 0.5,
                roll(key, 9) < 0.45, roll(key, 8) * Math.PI);
    }

    // ---------------------------------------------------------------- columns

    /** The rock layers of the column at (x, z), whose top solid block is at {@code height}. */
    public Strata column(double x, double z, int height) {
        double[] f = fields(x, z);
        Setting s = setting(x, z, f);
        Strata own = stack(x, z, f, height, s);
        TectonicTerrain.ProvinceCandidates near = s.near();
        if (near == null) return own;
        // which province each depth belongs to: the nearest, with every province's distance growing with depth in
        // proportion to its rank. Two provinces then meet along a surface dipping under the higher-ranked one; walking
        // down, the column passes to ever lower-ranked neighbours where their surfaces cross it
        double slope = 2 * CONTACT_SLOPE * (1 + 0.3 * f[F_FOLD]);
        TectonicTerrain.Region current = s.region();
        double currentDistance = near.distance(current), currentRank = rank(s.province().key());
        TectonicTerrain.Region[] bodies = new TectonicTerrain.Region[near.regions().length];
        double[] tops = new double[bodies.length];
        int count = 0;
        double depth = 0;
        while (count < bodies.length) {
            TectonicTerrain.Region next = null;
            double nextDepth = SPLICE_DEPTH;
            for (int k = 0; k < near.regions().length; k++) {
                TectonicTerrain.Region other = near.regions()[k];
                double r = rank(TectonicTerrain.provinceKey(other));
                if (r >= currentRank) continue;
                double crossing = (near.distances()[k] - currentDistance) / (slope * (currentRank - r));
                if (crossing < nextDepth) {
                    next = other;
                    nextDepth = crossing;
                }
            }
            if (next == null) break;
            depth = Math.max(depth, nextDepth);
            bodies[count] = next;
            tops[count++] = depth;
            current = next;
            currentDistance = near.distance(next);
            currentRank = rank(TectonicTerrain.provinceKey(next));
        }
        if (count == 0) return own;
        Strata column = stack(x, z, f, height, s.withRegion(bodies[count - 1]));
        for (int k = count - 1; k >= 0; k--) {
            Strata above = k == 0 ? own : stack(x, z, f, height, s.withRegion(bodies[k - 1]));
            column = Strata.splice(above, column, (int) Math.floor(height - tops[k]) + 1);
        }
        return column;
    }

    /** The column's rocks as if its whole depth belonged to {@code s}'s province. */
    private Strata stack(double x, double z, double[] f, int height, Setting s) {
        Province prov = province(s.province());
        if (s.province().region() == RegionType.DEEP_SEA) return oceanic(x, z, f, height, s, prov);
        double side = f[F_FAULT_SIDE];
        double offset = faultOffset(f, s);
        Strata own = continental(x, z, f, height, s, prov, offset);
        // the hanging wall (the raised side of a reverse fault, the dropped side of a normal one) lies over the
        // other side's sequence below a plane dipping under it from the fault line
        // faults are reverse unless the crust is clearly being pulled apart; where the sense changes along a fault the
        // plane steepens to vertical, so the switch leaves no seam
        double sense = s.collision() + s.transform() - s.rift() + 0.15;
        boolean reverse = sense >= 0;
        double steepness = Math.min(1, Math.abs(sense) / 0.1);
        if ((side > 0) == reverse && Math.abs(side) < 0.15 && steepness > 0) {
            double gx = fields(x + 2, z)[F_FAULT_SIDE] - fields(x - 2, z)[F_FAULT_SIDE];
            double gz = fields(x, z + 2)[F_FAULT_SIDE] - fields(x, z - 2)[F_FAULT_SIDE];
            double gradient = Math.sqrt(gx * gx + gz * gz) / 4;
            double depth = gradient > 0 ? Math.abs(side) / gradient * FAULT_TAN / steepness : Double.MAX_VALUE;
            if (depth < SPLICE_DEPTH) return Strata.splice(own, continental(x, z, f, height, s, prov, -offset), (int) Math.floor(height - depth) + 1);
        }
        return own;
    }

    private Strata continental(double x, double z, double[] f, int height, Setting s, Province prov, double faultOffset) {
        // fold-and-thrust belts: in ranges the whole sequence is folded at the scale of the ridges, so every unit
        // crops out in belts along the range, with the basement in the cores of the big anticlines
        double fold = f[F_FOLD] * (4 * thick + (60 * s.collision() + 25 * s.wedge()) * vertical);
        double uplift = (s.collision() * 70 + s.arc() * 20 + s.wedge() * 25) * vertical;
        double top = s.datum() + uplift + fold + faultOffset;
        Strata.Builder b = new Strata.Builder();
        double cursor = top;

        // volcanic and basin fills on top of the province's own cover
        if (s.arc() > 0.12) cursor = unit(b, volcanicRock(s, prov), s.arc() * 60 * thick, cursor, top, s);
        if (s.hotspot() > 0.2) cursor = unit(b, BASALT, s.hotspot() * 45 * thick, cursor, top, s);
        if (s.rift() > 0.15) {
            if (s.rift() > 0.45) cursor = unit(b, BASALT, 12 * thick, cursor, top, s);
            cursor = unit(b, CONGLOMERATE, s.rift() * 25 * thick, cursor, top, s);
            cursor = unit(b, SANDSTONE, s.rift() * 25 * thick, cursor, top, s);
        }
        // foreland basins either side of a range: gravels and sands shed off the mountains
        double foreland = s.collision() > 0.06 && s.collision() < 0.6 ? Math.sin(Math.PI * (s.collision() - 0.06) / 0.54) : 0;
        if (foreland > 0.2) {
            cursor = unit(b, CONGLOMERATE, foreland * 30 * thick, cursor, top, s);
            cursor = unit(b, SANDSTONE, foreland * 22 * thick, cursor, top, s);
        }
        if (s.wedge() > 0.25) cursor = melange(b, s, cursor, top);

        // the province's cover (thin on shields, gone at the ridge axis)
        double scale = prov.shield() ? 0.06 : 1;
        double saltTop = Double.NaN, saltBottom = Double.NaN;
        double[] seams = new double[4];
        int seamCount = 0;
        for (int u = 0; u < prov.cover().length; u++) {
            double t = prov.thickness()[u] * thick * scale;
            RockType rock = prov.cover()[u];
            if (prov.coal() && t > 10 && seamCount < seams.length - 1 && (rock == SHALE || rock == SANDSTONE || rock == CLAYSTONE)) {
                seams[seamCount++] = cursor - t * 0.3;
                seams[seamCount++] = cursor - t * 0.72;
            }
            cursor = unit(b, rock, t, cursor, top, s);
            if (prov.salt() && u == prov.cover().length - 2 && grade(s, top - cursor) <= 1) {
                saltTop = cursor;
                cursor = unit(b, ROCK_SALT, 9 * thick, cursor, top, s);
                saltBottom = cursor;
            }
        }
        double basementTop = cursor;
        RockType basement = s.collision() > 0.7 ? GNEISS : prov.basement();
        b.rest(basement.metamorphosed(grade(s, 400 * thick)));

        // features painted over the layers, shallowest last
        for (int k = 0; k < seamCount; k++) {
            int seam = (int) Math.floor(seams[k]);
            if (grade(s, top - seam) <= 1) b.paint(seam - (int) Math.round(1.5 * thick) + 1, seam, COAL);
        }
        if (!Double.isNaN(saltTop)) {
            // salt rises in domes through the layers above it
            double q = f[F_DOME];
            if (q > 0.3) {
                double rise = (q - 0.3) / 0.4;
                double domeTop = Math.min(saltTop + rise * (top - saltTop), top - 3 * thick);
                b.paint((int) Math.floor(saltBottom), (int) Math.floor(domeTop), ROCK_SALT);
            }
        }
        if (s.rift() + s.hotspot() > 0.25 && f[F_SILL] > 0.05) {
            int sill = (int) Math.floor(TerrainNoise.lerp(0.45, top, basementTop));
            b.paint(sill - (int) Math.round(3 * thick) + 1, sill, BASALT);
        }
        pluton(b, f, s, prov, basementTop, top, false);
        dikes(b, x, z, f, s, prov, height, top);
        plugs(b, x, z, s, height, false);
        return b.build();
    }

    private Strata oceanic(double x, double z, double[] f, int height, Setting s, Province prov) {
        // oceanic layers drape the sea floor
        double top = height;
        Strata.Builder b = new Strata.Builder();
        double cursor = top;
        if (s.arc() > 0.12) cursor = unit(b, s.arc() > 0.5 ? ANDESITE : BASALT, s.arc() * 50 * thick, cursor, top, s);
        if (s.wedge() > 0.25) cursor = melange(b, s, cursor, top);
        // pelagic sediment: none on young crust at the ridge, thickening away from it
        double sediment = (2 + 9 * (1 - Math.min(1, s.ridge()))) * thick * (1 - Math.clamp(s.ridge() * 1.3, 0, 1));
        boolean deep = s.datum() < seaLevel - 110 * vertical;
        RockType ooze = deep ? CHERT : prov.chalkSea() ? CHALK : LIMESTONE;
        if (s.datum() > seaLevel - 40 * vertical) ooze = prov.chalkSea() ? LIMESTONE : SHALE; // shelf muds near land
        cursor = unit(b, ooze, sediment, cursor, top, s);
        if (s.hotspot() > 0.2) cursor = unit(b, BASALT, s.hotspot() * 60 * thick, cursor, top, s);
        cursor = unit(b, BASALT, 28 * thick, cursor, top, s); // pillow lavas and sheeted dikes
        double gabbroTop = cursor;
        b.rest(GABBRO.metamorphosed(grade(s, 300 * thick)));
        pluton(b, f, s, prov, gabbroTop, top, true);
        plugs(b, x, z, s, height, true);
        return b.build();
    }

    /** Adds one unit of {@code thickness} below {@code cursor}, metamorphosed for its depth; returns its bottom. */
    private double unit(Strata.Builder b, RockType rock, double thickness, double cursor, double top, Setting s) {
        if (thickness < 0.5) return cursor;
        double bottom = cursor - thickness;
        b.down(rock.metamorphosed(grade(s, top - (cursor + bottom) / 2)), (int) Math.floor(bottom) + 1);
        return bottom;
    }

    /** Accretionary wedge: thin, tightly folded slices of mudstone, sandstone and chert. */
    private double melange(Strata.Builder b, Setting s, double cursor, double top) {
        RockType[] slices = {SHALE, CLAYSTONE, SANDSTONE, SHALE, CHERT, CLAYSTONE};
        int count = 2 + (int) Math.round(s.wedge() * 3);
        for (int k = 0; k < count; k++) cursor = unit(b, slices[k % slices.length], 7 * thick, cursor, top, s);
        return cursor;
    }

    /** Metamorphic grade (0-3) at {@code depth} below the top of the sequence. */
    private int grade(Setting s, double depth) {
        double g = s.collision() * 3.4 - 0.6 + depth / (300 * thick) + s.wedge() * 1.4 + s.gradeNoise();
        return (int) Math.clamp(Math.round(g), 0, 3);
    }

    private RockType volcanicRock(Setting s, Province prov) {
        if (s.arc() < 0.3) return RHYOLITE; // back-arc
        if (s.arc() > 0.6 && !prov.dioriteArc()) return DACITE;
        return ANDESITE;
    }

    /** The whole sequence is shifted up or down across sinuous fault lines. */
    private double faultOffset(double[] f, Setting s) {
        double side = f[F_FAULT_SIDE];
        double size = f[F_FAULT_SIZE];
        double throwBlocks = (6 + 26 * size + 50 * s.transform() + 30 * s.rift()) * thick;
        return side > 0 ? throwBlocks / 2 : -throwBlocks / 2;
    }

    /**
     * Plutons: domes of granite (collision), diorite or granite (arcs) or gabbro (rifts, hotspots, oceans) rising out
     * of the basement, strong ones through the cover, with a baked rim of marble/quartzite/hornfels on top.
     */
    private void pluton(Strata.Builder b, double[] f, Setting s, Province prov, double baseTop, double top, boolean oceanic) {
        double activity = Math.min(1, Math.max(s.arc(), s.collision()));
        double threshold = 0.74 - 0.16 * activity - 0.08 * Math.min(1, s.rift()) - 0.08 * Math.min(1, s.hotspot());
        double field = f[F_PLUTON];
        if (field <= threshold) return;
        // a dome: buried in the basement where weak, breaking through the cover only near its crest
        double strength = Math.min(1, (field - threshold) / 0.12);
        int dome = (int) Math.floor(baseTop - 40 * thick + strength * strength * (top - baseTop + 80 * thick));
        RockType rock;
        if (oceanic || s.rift() + s.hotspot() > Math.max(s.arc(), s.collision())) rock = GABBRO;
        else if (s.arc() > s.collision()) rock = prov.dioriteArc() ? DIORITE : GRANITE;
        else rock = GRANITE;
        int aureole = (int) Math.round(4 * thick);
        int host = b.rockAt(dome + aureole / 2 + 1);
        b.paint(dome + 1, dome + aureole, RockType.byIndex(host).metamorphosed(2));
        b.paint(Integer.MIN_VALUE, dome, rock);
    }

    /** Swarms of thin basalt dikes, parallel within a province; some reach the surface. */
    private void dikes(Strata.Builder b, double x, double z, double[] f, Setting s, Province prov, int height, double top) {
        double abundance = 0.12 + s.rift() + 0.8 * s.hotspot() + 0.3 * s.arc();
        // around a wrapping planet the swarm's east-west spacing is rounded so a whole number of lines fits, and line
        // numbers repeat with it
        double kx = Math.cos(prov.dikeAngle()) / DIKE_SPACING;
        long lines = 0;
        if (shape.wrapsX()) {
            lines = Math.round(shape.width() * kx);
            kx = lines / (double) shape.width();
        }
        double along = x * kx + z * Math.sin(prov.dikeAngle()) / DIKE_SPACING + 0.25 * f[F_DIKE_WOBBLE];
        long line = (long) Math.floor(along);
        long key = lines != 0 ? Math.floorMod(line, Math.abs(lines)) : line;
        long h = TerrainNoise.mix(key * 0x9E3779B97F4A7C15L ^ Double.doubleToLongBits(prov.dikeAngle()));
        if (TerrainNoise.unit(h) >= abundance * 0.35) return;
        double offset = Math.abs(along - line - 0.5) * DIKE_SPACING;
        double halfWidth = 0.5 + 0.8 * TerrainNoise.unit(TerrainNoise.mix(h + 1));
        if (offset > halfWidth) return;
        // dikes come in segments a few hundred blocks long, not endless lines
        if (f[F_DIKE_GATE] < 0.15) return;
        int dikeTop = TerrainNoise.unit(TerrainNoise.mix(h + 2)) < 0.3 ? height : (int) Math.floor(top - 20 * thick);
        b.paint(Integer.MIN_VALUE, dikeTop, s.arc() > 0.3 ? ANDESITE : BASALT);
    }

    /** Volcanic necks over arcs and hotspots: round plugs of lava rock that reach the surface. */
    private void plugs(Strata.Builder b, double x, double z, Setting s, int height, boolean oceanic) {
        double activity = Math.max(s.arc(), s.hotspot());
        if (activity < 0.3) return;
        double cellX = shape.periodicCell(PLUG_CELL);
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / PLUG_CELL);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                long h = noise.hash(shape.wrapCellX(cx + dx, cellX), 0, cz + dz, 77);
                if (TerrainNoise.unit(h) >= activity * 0.6) continue;
                double px = (cx + dx + TerrainNoise.unit(TerrainNoise.mix(h + 1))) * cellX;
                double pz = (cz + dz + TerrainNoise.unit(TerrainNoise.mix(h + 2))) * PLUG_CELL;
                double radius = 6 + 10 * TerrainNoise.unit(TerrainNoise.mix(h + 3));
                if ((x - px) * (x - px) + (z - pz) * (z - pz) > radius * radius) continue;
                RockType rock = s.hotspot() > s.arc() || oceanic ? BASALT : s.arc() > 0.6 ? DACITE : ANDESITE;
                b.paint(Integer.MIN_VALUE, height, rock);
                return;
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private static double roll(long key, int n) {
        return TerrainNoise.unit(TerrainNoise.mix(key + n * 0x9E3779B97F4A7C15L));
    }

    private static RockType weighted(RockType[] pool, double[] weights, double t) {
        double acc = 0;
        for (int i = 0; i < pool.length; i++) {
            acc += weights[i];
            if (t < acc) return pool[i];
        }
        return pool[pool.length - 1];
    }

    private static int indexOf(RockType[] pool, RockType rock) {
        for (int i = 0; i < pool.length; i++) if (pool[i] == rock) return i;
        return 0;
    }

    private static double bilerp(double fx, double fz, double v00, double v10, double v01, double v11) {
        return TerrainNoise.lerp(fz, TerrainNoise.lerp(fx, v00, v10), TerrainNoise.lerp(fx, v01, v11));
    }
}
