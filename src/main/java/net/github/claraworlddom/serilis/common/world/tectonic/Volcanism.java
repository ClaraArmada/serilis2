package net.github.claraworlddom.serilis.common.world.tectonic;

import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.Material;

import java.util.ArrayList;
import java.util.List;

/**
 * Volcanoes and the magma beneath them (generator revision 5+), placed where the plates make magma: volcanic arcs
 * over subduction zones, hotspots, continental rifts and mid-ocean ridges, plus rare intraplate cinder fields.
 * <ul>
 *     <li><b>Edifices</b> added to the terrain: steep concave stratovolcanoes with summit craters, broad shields
 *     with summit pits, large calderas (a ring of raised ignimbrite apron, a steep inner wall and a sunken floor, with a
 *     resurgent dome when still active), and fields of small cinder cones. Ridge vent fields build no edifice.</li>
 *     <li><b>Plumbing</b> below: a deep, wide reservoir of crystal mush; a shallower magma chamber (molten in active
 *     systems, mush in dormant ones) with a crystallising mush rim; sheet-like sills off the chamber; a narrow conduit
 *     up towards the crater; and, for some active shields and stratovolcanoes, a lava lake in the crater.</li>
 *     <li><b>Vent fields</b> (hydrothermal): fumaroles, hot springs and geysers on active and caldera systems, and
 *     black-smoker chimneys along ridges. Their surface shapes are made by {@link Underground}.</li>
 * </ul>
 * Everything is a closed-form function of the seed: sites live on a coarse cell grid, one volcano at most per cell,
 * cached. No eruptions or time evolution: these are present-day states.
 */
final class Volcanism {
    enum Kind { STRATO, SHIELD, CALDERA, CINDER_FIELD, RIDGE_VENTS }

    /** How a vent behaves where it reaches the surface (the final form depends on water and slope there). */
    enum VentRole { GAS, SPRING, GEYSER, SMOKER }

    record Vent(double x, double z, VentRole role, int size) {
    }

    record Sill(double x, double z, double y, double radius, double thickness) {
    }

    /**
     * A lens-shaped magma body (a chamber or reservoir): centre, radius across its short axis, half thickness, and
     * elongation {@code aspect} along {@code axis} (radians), built of {@code lobes} offset, irregular lenses.
     * Guided lenses take their roof and their tongues from the host rock's layer contacts. In an active system melt
     * fills a cap up to {@code meltCap} blocks thick under the roof, within {@code meltReach} of the radius; the rest
     * is crystal mush (real chambers are mostly crystals, with a melt-rich lens near the top).
     */
    record Lens(double x, double z, double y, double radius, double half, double aspect, double axis, double meltCap,
                double meltReach, int lobes, boolean guided, int salt) {
        /** Farthest horizontal reach from the centre (lobes, ragged edges, tongues). */
        double extent() {
            return radius * aspect * 1.75 + (guided ? TONGUE : 0) + 8;
        }
    }

    /** What a pipe is filled with. */
    static final int FILL_MUSH = 0, FILL_MELT = 1, FILL_ROCK = 2;

    /**
     * A round pipe from one point to another, tapering from radius {@code r0} to {@code r1}: plume stems, the necks
     * joining a reservoir to the chamber above it, deep feeders, and the dikes under cinder cones.
     */
    record Pipe(double x0, double z0, double y0, double x1, double z1, double y1, double r0, double r1, int fill, int salt) {
    }

    /** A hot pocket: a lumpy, tall blob of mush beside a plume. */
    record Pocket(double x, double z, double y, double radius, double half, int salt) {
    }

    /** A rift zone: a sheet of dikes running out from a shield's summit along {@code angle}, bending as it goes. */
    record Rift(double angle, double length, double halfWidth, double bottom, int salt) {
    }

    /** The bodies under a volcano. {@code chamberY} is the main (shallowest large) chamber's centre, or NaN. */
    record Plumbing(Lens[] lenses, Pipe[] pipes, Pocket[] pockets, Rift[] rifts, Sill[] sills, double chamberY,
                    double conduitRadius, double conduitBottom, double conduitTop, double lavaLake) {
    }

    /** One volcano and its plumbing. Lengths in blocks, heights absolute or in blocks as named. */
    static final class Volcano {
        final long id;
        final double x, z;
        final Kind kind;
        final MagmaComposition composition;
        final boolean active;
        /** Whether a mantle plume feeds it (hotspots): a tilted, crooked stem of hot mush from the world's floor. */
        final boolean plume;
        /** Radius and height of the edifice (caldera: radius of the rim, height of the rim). */
        final double radius, height;
        /** Summit crater (or caldera floor) radius as a fraction of the radius, and its depth in blocks. */
        final double craterFraction, craterDepth;
        /** Pre-volcanic ground at the axis. */
        final double base;
        /** Cinder cones: {x, z, radius, height} each. */
        final double[][] cones;
        final Plumbing plumbing;
        final double chamberY;
        /** Lava lake surface in the crater, or NaN. */
        final double lavaLake;
        final Vent[] vents;
        /** How far from the axis anything of this volcano reaches (edifice, apron, plumbing, vents). */
        final double reach;

        Volcano(long id, double x, double z, Kind kind, MagmaComposition composition, boolean active, boolean plume, double radius,
                double height, double craterFraction, double craterDepth, double base, double[][] cones, Plumbing plumbing, Vent[] vents) {
            this.id = id;
            this.x = x;
            this.z = z;
            this.kind = kind;
            this.composition = composition;
            this.active = active;
            this.plume = plume;
            this.radius = radius;
            this.height = height;
            this.craterFraction = craterFraction;
            this.craterDepth = craterDepth;
            this.base = base;
            this.cones = cones;
            this.plumbing = plumbing;
            this.chamberY = plumbing.chamberY();
            this.lavaLake = plumbing.lavaLake();
            this.vents = vents;
            // the burial blend fades out to ~1.15 outer radii, and lobes stretch outlines by up to ~14%
            double r = kind == Kind.CINDER_FIELD ? radius + 100 : (kind == Kind.CALDERA ? radius * APRON : radius) * 1.33;
            for (Lens l : plumbing.lenses()) r = Math.max(r, Math.hypot(l.x() - x, l.z() - z) + l.extent());
            for (Pipe p : plumbing.pipes()) {
                r = Math.max(r, Math.max(Math.hypot(p.x0() - x, p.z0() - z), Math.hypot(p.x1() - x, p.z1() - z)) + Math.max(p.r0(), p.r1()) * 1.35 + 2);
            }
            for (Pocket p : plumbing.pockets()) r = Math.max(r, Math.hypot(p.x() - x, p.z() - z) + p.radius() * 1.4);
            for (Rift rift : plumbing.rifts()) r = Math.max(r, rift.length() * 1.25 + 40);
            for (Sill s : plumbing.sills()) r = Math.max(r, Math.hypot(s.x() - x, s.z() - z) + s.radius() * 1.6);
            for (Vent v : vents) r = Math.max(r, Math.hypot(v.x() - x, v.z() - z) + 12);
            this.reach = r;
        }

        /** Crater or caldera floor radius in blocks. */
        double craterRadius() {
            return radius * craterFraction;
        }
    }

    /** Volcano cell size (reference-world blocks, scaled with the planet). */
    static final double CELL = 1700;
    /** Odds that a continental interior cell holds a hotspot plume (a few per planet). */
    static final double CONTINENTAL_PLUME = 0.08;
    /** A caldera's ignimbrite apron reaches this many rim radii. */
    static final double APRON = 1.7;
    private static final int SALT = 0x766F6C63;

    private final TectonicTerrain terrain;
    private final WorldShape shape;
    private final TerrainNoise noise;
    private final double cell, cellX, mountain, vertical;
    private final int seaLevel, minY;
    // Set-associative: a direct-mapped slot shared by two nearby sites would rebuild both on alternate lookups.
    private final LossyCache<Volcano> sites = new LossyCache<>(1 << 10, (x, unused, z) -> computeVolcano(x, z), 8);

    Volcanism(TectonicTerrain terrain, int seaLevel) {
        this.terrain = terrain;
        this.shape = terrain.shape();
        this.noise = new TerrainNoise(terrain.seed() ^ 0x564F4C43414E4F45L);
        this.cell = terrain.scales().planet(CELL);
        this.cellX = shape.periodicCell(cell);
        this.mountain = terrain.scales().mountainFactor();
        this.vertical = terrain.verticalScale();
        this.seaLevel = seaLevel;
        this.minY = terrain.deepBasement() ? -2032 : -1024;
    }

    // ---------------------------------------------------------------- sites

    /** The volcano in a cell, or null. */
    Volcano volcano(int cx, int cz) {
        return sites.get(shape.wrapCellX(cx, cellX), 0, cz);
    }

    /** Volcanoes whose reach may include (x, z): the 5x5 cells around it (a reach can exceed one cell). */
    List<Volcano> near(double x, double z) {
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / cell);
        List<Volcano> result = new ArrayList<>(2);
        for (int dz = -2; dz <= 2; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                Volcano v = volcano(cx + dx, cz + dz);
                if (v != null && Math.abs(dx(x, v.x)) < v.reach && Math.abs(z - v.z) < v.reach) result.add(v);
            }
        }
        return result;
    }

    /** Signed east-west offset from {@code from} to {@code x}, the short way round a wrapping planet. */
    double dx(double x, double from) {
        double d = x - from;
        if (shape.wrapsX()) d -= Math.rint(d / shape.width()) * shape.width();
        return d;
    }

    private Volcano computeVolcano(int cx, int cz) {
        long h = noise.hash(cx, 0, cz, SALT);
        double x = (cx + 0.2 + 0.6 * TerrainNoise.unit(h)) * cellX, z = (cz + 0.2 + 0.6 * TerrainNoise.unit(TerrainNoise.mix(h))) * cell;
        if (shape.wrapsX()) x = dx(x, 0);
        if (!shape.contains((int) Math.floor(x), (int) Math.floor(z))) return null;
        double[] setting = terrain.tectonicSetting(x, z); // collision, arc, rift, ridge, hotspot, oceanic
        double arc = setting[1], rift = setting[2], ridge = setting[3], hotspot = setting[4];
        boolean oceanic = setting[5] > 0.5;
        double intraplate = 0.025;
        double chance = Math.min(0.85, 1.1 * arc + 1.3 * hotspot + 0.8 * rift + 0.6 * ridge) + intraplate;
        // the terrain's hotspots are all oceanic; a few plumes also rise under the continents' interiors
        boolean continentalPlume = !oceanic && arc < 0.15 && ridge < 0.05 && hotspot < 0.05 && roll(h, 7001) < CONTINENTAL_PLUME;
        if (!continentalPlume && roll(h, 1) >= chance) return null;
        double base = terrain.preVolcanicHeight(x, z);

        // the setting that made it decides the volcano
        double pick = roll(h, 2) * (arc + hotspot + rift + ridge + intraplate);
        boolean plume = false;
        Kind kind;
        MagmaComposition c;
        double r = roll(h, 3);
        if (continentalPlume) {
            // a continental hotspot: mostly a great rhyolitic caldera over a plume (Yellowstone), else a basaltic field
            plume = true;
            double r0 = roll(h, 3);
            kind = r0 < 0.7 ? Kind.CALDERA : r0 < 0.85 ? Kind.SHIELD : Kind.CINDER_FIELD;
            c = kind == Kind.CALDERA ? MagmaComposition.RHYOLITIC : MagmaComposition.BASALTIC;
        } else if ((pick -= arc) < 0) {
            kind = r < 0.68 ? Kind.STRATO : r < 0.85 ? Kind.CALDERA : Kind.CINDER_FIELD;
            double m = roll(h, 4);
            c = kind == Kind.CALDERA ? (m < 0.5 ? MagmaComposition.DACITIC : MagmaComposition.RHYOLITIC)
                    : kind == Kind.CINDER_FIELD ? (m < 0.6 ? MagmaComposition.BASALTIC : MagmaComposition.ANDESITIC)
                    : m < 0.6 ? MagmaComposition.ANDESITIC : m < 0.85 ? MagmaComposition.DACITIC : MagmaComposition.BASALTIC;
        } else if ((pick -= hotspot) < 0) {
            plume = true;
            if (oceanic) {
                kind = r < 0.85 ? Kind.SHIELD : Kind.CINDER_FIELD;
                c = MagmaComposition.BASALTIC;
            } else {
                kind = r < 0.45 ? Kind.CALDERA : r < 0.8 ? Kind.SHIELD : Kind.CINDER_FIELD;
                c = kind == Kind.CALDERA ? MagmaComposition.RHYOLITIC : MagmaComposition.BASALTIC;
            }
        } else if ((pick -= rift) < 0) {
            kind = r < 0.35 ? Kind.SHIELD : r < 0.7 ? Kind.CINDER_FIELD : r < 0.85 ? Kind.CALDERA : Kind.STRATO;
            c = kind == Kind.CALDERA ? MagmaComposition.RHYOLITIC : kind == Kind.STRATO ? MagmaComposition.ANDESITIC : MagmaComposition.BASALTIC;
        } else if ((pick -= ridge) < 0 && base < seaLevel - 40) {
            kind = Kind.RIDGE_VENTS;
            c = MagmaComposition.BASALTIC;
        } else {
            kind = Kind.CINDER_FIELD;
            c = MagmaComposition.BASALTIC;
        }
        // cinder cones are built in the open air; under deep water they would be seamount fields, not modelled yet
        if (kind == Kind.CINDER_FIELD && base < seaLevel - 20) return null;
        boolean active = kind == Kind.RIDGE_VENTS || roll(h, 5) < 0.45;

        // the edifice (reference sizes, broadening with mountain scale; heights in elevation units)
        double radius, height, crater, depth;
        switch (kind) {
            case STRATO -> {
                radius = (450 + 300 * roll(h, 6)) * mountain;
                height = (55 + 40 * roll(h, 7)) * vertical;
                crater = 0.055 + 0.03 * roll(h, 8);
                depth = height * (0.1 + 0.06 * roll(h, 9));
            }
            case SHIELD -> {
                radius = (900 + 700 * roll(h, 6)) * mountain;
                height = (30 + 30 * roll(h, 7)) * vertical;
                crater = 0.07 + 0.04 * roll(h, 8);
                depth = height * (0.07 + 0.05 * roll(h, 9));
            }
            case CALDERA -> {
                // up to ~2 km across in blocks; the apron must stay within one cell of the site
                radius = (plume ? 700 + 270 * roll(h, 6) : 450 + 520 * roll(h, 6)) * mountain;
                height = (12 + 13 * roll(h, 7)) * vertical;
                crater = 0.88;
                depth = height + (16 + 20 * roll(h, 9)) * vertical; // floor sinks below the original ground
            }
            case CINDER_FIELD -> {
                radius = 520 * mountain;
                height = 0;
                crater = 0;
                depth = 0;
            }
            default -> {
                radius = 160 * mountain;
                height = 0;
                crater = 0;
                depth = 0;
            }
        }
        double[][] cones = new double[0][];
        if (kind == Kind.CINDER_FIELD) {
            int count = 5 + (int) (roll(h, 10) * 8);
            cones = new double[count][];
            for (int k = 0; k < count; k++) {
                double a = roll(h, 20 + k) * Math.PI * 2, d = Math.sqrt(roll(h, 40 + k)) * radius * 0.85;
                double coneRadius = (45 + 40 * roll(h, 60 + k)) * Math.sqrt(mountain);
                cones[k] = new double[]{x + Math.cos(a) * d, z + Math.sin(a) * d, coneRadius, coneRadius * (0.28 + 0.12 * roll(h, 80 + k))
                        * Math.sqrt(vertical) / 2};
            }
        }

        Plumbing plumbing = plumbing(h, x, z, kind, active, plume, radius, height, crater, depth, base, cones);

        // vent fields
        List<Vent> vents = new ArrayList<>();
        switch (kind) {
            case STRATO -> {
                if (active) {
                    int n = 3 + (int) (roll(h, 16) * 5);
                    for (int k = 0; k < n; k++) vents.add(vent(h, k, x, z, radius * (k < 2 ? crater * 1.6 : 0.3), VentRole.GAS));
                }
                if (active || roll(h, 17) < 0.4) vents.add(vent(h, 30, x, z, radius * 0.7, VentRole.SPRING));
                // a geyser basin on the lower flanks of some (hot water trapped under sinter, like El Tatio)
                if (roll(h, 18) < (active ? 0.45 : 0.2)) {
                    double a = roll(h, 19) * Math.PI * 2, d = radius * (0.55 + 0.3 * roll(h, 20));
                    double bx = x + Math.cos(a) * d, bz = z + Math.sin(a) * d;
                    int n = 2 + (int) (roll(h, 21) * 4);
                    for (int k = 0; k < n; k++) vents.add(vent(h, 40 + k, bx, bz, 60, roll(h, 50 + k) < 0.55 ? VentRole.GEYSER : VentRole.SPRING));
                }
            }
            case SHIELD -> {
                if (active) {
                    int n = 2 + (int) (roll(h, 16) * 4);
                    for (int k = 0; k < n; k++) vents.add(vent(h, k, x, z, radius * crater * 1.5, VentRole.GAS));
                    // hot springs and the odd geyser along the rift zones' flanks
                    int m = 2 + (int) (roll(h, 22) * 3);
                    for (int k = 0; k < m; k++) vents.add(vent(h, 60 + k, x, z, radius * 0.6, roll(h, 70 + k) < 0.3 ? VentRole.GEYSER : VentRole.SPRING));
                }
            }
            case CALDERA -> {
                // hydrothermal systems outlast eruptions: dormant calderas keep hot springs and geysers
                int n = (active ? 10 : 5) + (int) (roll(h, 16) * 9);
                for (int k = 0; k < n; k++) {
                    double q = roll(h, 200 + k);
                    VentRole role = q < 0.45 ? VentRole.SPRING : q < 0.65 ? VentRole.GEYSER : VentRole.GAS;
                    vents.add(vent(h, k, x, z, radius * crater * 0.8, role));
                }
            }
            case RIDGE_VENTS -> {
                double axis = roll(h, 16) * Math.PI;
                int n = 6 + (int) (roll(h, 17) * 9);
                for (int k = 0; k < n; k++) {
                    double along = (roll(h, 300 + k) - 0.5) * 300 * Math.sqrt(mountain), across = (roll(h, 330 + k) - 0.5) * 30;
                    vents.add(new Vent(x + Math.cos(axis) * along - Math.sin(axis) * across, z + Math.sin(axis) * along + Math.cos(axis) * across,
                            VentRole.SMOKER, 1 + (int) (roll(h, 360 + k) * 3)));
                }
            }
            default -> {
            }
        }
        return new Volcano(h, x, z, kind, c, active, plume, radius, height, crater, depth, base, cones, plumbing, vents.toArray(Vent[]::new));
    }

    /**
     * The bodies under a volcano, at the scale of the volcano above them. Volcanic systems are far larger below
     * ground than above: a caldera sits on an upper chamber wider than itself, joined by a neck of mush to a still
     * larger reservoir deep down, and a hotspot's plume rises to it from the deep as a tilted, crooked stem with hot
     * pockets beside it (Yellowstone). A hotspot shield has a small summit reservoir a few blocks of crust below its
     * crater, rift zones of dikes running out along its flanks, and a deep, wide complex of stacked sills off to one
     * side, fed by the plume and feeding the summit through a steep pipe (Hawaii). Arc stratovolcanoes stand on a
     * column of stacked mush lenses reaching down to a deep reservoir. Most of it is crystal mush; melt is a cap
     * under the roofs of active chambers, a summit reservoir, dikes and sills.
     */
    private Plumbing plumbing(long h, double x, double z, Kind kind, boolean active, boolean plume, double radius, double height,
                              double crater, double depth, double base, double[][] cones) {
        boolean deep = terrain.deepBasement();
        double floorY = minY + 24;
        double floorAtAxis = base + edificeProfile(kind, height, crater, depth, 0);
        int salt = (int) (h & 0xFFFF);
        double axis = roll(h, 40) * Math.PI;
        List<Lens> lenses = new ArrayList<>();
        List<Pipe> pipes = new ArrayList<>();
        List<Pocket> pockets = new ArrayList<>();
        List<Rift> rifts = new ArrayList<>();
        List<Sill> sills = new ArrayList<>();
        double chamberY = Double.NaN, chamberTop = Double.NaN;
        // where a plume delivers its melt (a reservoir or deep sill complex), set below
        double feedX = x, feedZ = z, feedY = Double.NaN;
        switch (kind) {
            case CALDERA -> {
                double aspect = 1.25 + 0.55 * roll(h, 41);
                double half = 55 + 35 * roll(h, 43);
                double roof = floorAtAxis - (110 + 60 * roll(h, 42));
                double resY = floorY + (deep ? 700 : 400), resHalf = deep ? 130 : 90;
                chamberY = Math.max(resY + resHalf + half + 60, roof - half);
                chamberTop = chamberY + half;
                double shift = (roll(h, 44) - 0.5) * 0.3 * radius;
                double cx = x + Math.cos(axis) * shift, cz = z + Math.sin(axis) * shift;
                // the upper chamber: wider than the caldera, mostly mush with a melt-rich cap under its roof
                lenses.add(new Lens(cx, cz, chamberY, radius * (0.75 + 0.2 * roll(h, 45)), half, aspect, axis,
                        active ? 10 + 8 * roll(h, 46) : 0, 0.65, LOBES, true, salt + 1));
                // the lower reservoir: larger still, deep, all mush; offset along the same trend
                double rx = x + Math.cos(axis) * radius * 0.35, rz = z + Math.sin(axis) * radius * 0.35;
                lenses.add(new Lens(rx, rz, resY, radius * (0.9 + 0.25 * roll(h, 47)), resHalf, aspect * 0.9, axis + 0.3 * (roll(h, 48) - 0.5),
                        0, 0, LOBES, false, salt + 2));
                // the neck between them
                crooked(pipes, h, rx, rz, resY, cx, cz, chamberY, 0.17 * radius, 0.12 * radius, FILL_MUSH, salt + 3, 4, 0.12 * radius);
                feedX = rx;
                feedZ = rz;
                feedY = resY;
            }
            case STRATO -> {
                double resY = floorY + (deep ? 520 : 260), resHalf = deep ? 140 : 100;
                lenses.add(new Lens(x, z, resY, radius * (0.5 + 0.15 * roll(h, 45)), resHalf, 1.2, axis, 0, 0, LOBES, false, salt + 2));
                // a column of stacked mush lenses up through the crust; the top one is the chamber
                double topY = Math.max(resY + resHalf + 120, Math.min(floorAtAxis - 300 - 60 * roll(h, 42), base - 220));
                double lowY = resY + resHalf + 60;
                int n = 3 + (int) (roll(h, 41) * 2.5);
                for (int k = 0; k < n; k++) {
                    double t = n == 1 ? 0 : k / (double) (n - 1);
                    double y = topY + (lowY - topY) * t + (k == 0 || k == n - 1 ? 0 : (roll(h, 55 + k) - 0.5) * 0.5 * (lowY - topY) / (n - 1));
                    double lensHalf = 18 + 10 * t + 8 * roll(h, 50 + k);
                    double jitter = k == 0 ? 0 : 0.08 * radius;
                    double lx = x + (roll(h, 60 + k) - 0.5) * 2 * jitter, lz = z + (roll(h, 70 + k) - 0.5) * 2 * jitter;
                    lenses.add(new Lens(lx, lz, y, radius * (0.15 + 0.08 * t) * (0.85 + 0.3 * roll(h, 80 + k)), lensHalf, 1.1 + 0.3 * roll(h, 90 + k),
                            axis + roll(h, 95 + k), active ? (k == 0 ? 2 * lensHalf : 4 + 4 * roll(h, 100 + k)) : 0, k == 0 ? 0.85 : 0.5,
                            3, true, salt + 10 + k));
                }
                chamberY = topY;
                chamberTop = topY + 20;
                crooked(pipes, h, x, z, resY + resHalf * 0.5, x, z, topY, 0.07 * radius, 0.05 * radius, FILL_MUSH, salt + 3, 5, 0.08 * radius);
                feedY = resY;
            }
            case SHIELD -> {
                // a small summit reservoir a few kilometres below the crater
                double half = 20 + 14 * roll(h, 43);
                chamberY = Math.max(floorY + 300, floorAtAxis - 80 - 50 * roll(h, 42) - half);
                chamberTop = chamberY + half;
                lenses.add(new Lens(x, z, chamberY, radius * (0.07 + 0.04 * roll(h, 45)), half, 1.3, axis,
                        active ? 2 * half : 0, 0.9, 3, true, salt + 1));
                // rift zones: dikes running out along the flanks, the first two roughly opposite
                int count = roll(h, 46) < 0.35 ? 3 : 2;
                for (int k = 0; k < count; k++) {
                    double angle = axis + (k == 0 ? 0 : k == 1 ? Math.PI + (roll(h, 47) - 0.5) * 0.9 : Math.PI * 0.5 + (roll(h, 48) - 0.5));
                    rifts.add(new Rift(angle, radius * (0.7 + 0.3 * roll(h, 110 + k)), 1.5 + 1.5 * roll(h, 120 + k), chamberY - 160, salt + 20 + k));
                }
                // the deep sill complex, off to one side of the summit, joined to it by a steep pipe
                double off = roll(h, 49) * Math.PI * 2;
                double sx = x + Math.cos(off) * radius * 0.35, sz = z + Math.sin(off) * radius * 0.35;
                double deepY = floorY + (deep ? 560 : 340);
                int n = 6 + (int) (roll(h, 130) * 5);
                for (int k = 0; k < n; k++) {
                    double a = roll(h, 140 + k) * Math.PI * 2, dd = Math.sqrt(roll(h, 150 + k)) * radius * 0.22;
                    sills.add(new Sill(sx + Math.cos(a) * dd, sz + Math.sin(a) * dd, deepY + (roll(h, 160 + k) - 0.5) * 150,
                            Math.min(380, radius * (0.1 + 0.18 * roll(h, 170 + k))), 4 + 5 * roll(h, 180 + k)));
                }
                crooked(pipes, h, sx, sz, deepY, x, z, chamberY, 10, 7, FILL_MUSH, salt + 3, 5, 40);
                feedX = sx;
                feedZ = sz;
                feedY = deepY - 70;
            }
            case CINDER_FIELD -> {
                double half = 12 + 8 * roll(h, 43);
                chamberY = Math.max(floorY + 100, base - 340);
                chamberTop = chamberY + half;
                lenses.add(new Lens(x, z, chamberY, 45 + 35 * roll(h, 45), half, 1.2, axis, active ? 2 * half : 0, 0.8, 3, true, salt + 1));
                // each cone sits on the dike that fed it, long since frozen
                for (int k = 0; k < cones.length; k++) {
                    double[] c = cones[k];
                    pipes.add(new Pipe(x, z, chamberY, c[0], c[1], base - 6, 1.8, 1.3, FILL_ROCK, salt + 30 + k));
                }
            }
            default -> {
                // mid-ocean ridge: a thin melt lens along the axis over a wider zone of mush
                double ridgeAxis = roll(h, 16) * Math.PI;
                chamberY = Math.max(floorY + 100, base - 110);
                chamberTop = chamberY + 5;
                lenses.add(new Lens(x, z, chamberY, 70 + 40 * roll(h, 45), 3 + 2 * roll(h, 43), 2.5, ridgeAxis, 12, 0.95, 2, false, salt + 1));
                lenses.add(new Lens(x, z, Math.max(floorY + 60, base - 260), 140 + 40 * roll(h, 47), 50, 2, ridgeAxis, 0, 0, 3, false, salt + 2));
            }
        }
        if (plume && !Double.isNaN(feedY)) {
            // a tilted, crooked stem from the world's floor up to where it delivers its melt, narrowing as it rises
            // leaning by up to about half its height, like imaged plumes
            double pa = roll(h, 190) * Math.PI * 2, tilt = (0.25 + 0.35 * roll(h, 191)) * (feedY - minY);
            // imaged plumes are wider than the calderas they feed; under a shield the stem is narrower than the island
            double pr = (deep ? 190 : 125) * (0.8 + 0.4 * roll(h, 192));
            if (kind == Kind.CALDERA) pr = Math.max(pr, (0.35 + 0.15 * roll(h, 189)) * radius);
            double[][] points = new double[4][];
            points[0] = new double[]{feedX + Math.cos(pa) * tilt, feedZ + Math.sin(pa) * tilt, minY - 8};
            points[3] = new double[]{feedX, feedZ, feedY};
            for (int k = 1; k <= 2; k++) {
                double t = k / 3.0, j = 0.3 * radius;
                points[k] = new double[]{points[0][0] + (points[3][0] - points[0][0]) * t + (roll(h, 193 + k) - 0.5) * j,
                        points[0][1] + (points[3][1] - points[0][1]) * t + (roll(h, 196 + k) - 0.5) * j, points[0][2] + (points[3][2] - points[0][2]) * t};
            }
            double[] radii = {pr, 0.9 * pr, 0.8 * pr, 0.65 * pr};
            for (int k = 0; k < 3; k++) {
                pipes.add(new Pipe(points[k][0], points[k][1], points[k][2], points[k + 1][0], points[k + 1][1], points[k + 1][2],
                        radii[k], radii[k + 1], FILL_MUSH, salt + 40 + k));
            }
            // hot pockets beside the stem
            int n = 3 + (int) (roll(h, 200) * 4);
            for (int k = 0; k < n; k++) {
                double t = roll(h, 210 + k);
                double a = roll(h, 220 + k) * Math.PI * 2, dd = pr * (1.2 + 1.6 * roll(h, 230 + k));
                double px = points[0][0] + (points[3][0] - points[0][0]) * t + Math.cos(a) * dd;
                double pz = points[0][1] + (points[3][1] - points[0][1]) * t + Math.sin(a) * dd;
                double py = minY + 60 + (feedY - minY - 120) * roll(h, 240 + k);
                pockets.add(new Pocket(px, pz, py, 35 + 60 * roll(h, 250 + k), 40 + 60 * roll(h, 260 + k), salt + 50 + k));
            }
        }
        // sills spreading off the chamber, between it and the surface
        int sillCount = switch (kind) {
            case STRATO, CALDERA -> 4 + (int) (roll(h, 13) * 5);
            case SHIELD, CINDER_FIELD -> 2 + (int) (roll(h, 13) * 3);
            default -> 0;
        };
        if (Double.isNaN(chamberTop)) sillCount = 0;
        for (int k = 0; k < sillCount; k++) {
            double a = roll(h, 100 + k) * Math.PI * 2, d = (0.2 + 0.8 * roll(h, 110 + k)) * Math.max(radius, 300) * 0.8;
            double y = chamberTop + (base - 70 - chamberTop) * (0.1 + 0.75 * roll(h, 120 + k));
            sills.add(new Sill(x + Math.cos(a) * d, z + Math.sin(a) * d, Math.min(y, base - 60), 50 + 150 * roll(h, 130 + k) + 0.05 * radius,
                    3 + 4 * roll(h, 140 + k)));
        }
        double conduitRadius = 0, conduitTop = Double.NaN, lava = Double.NaN;
        if (active && (kind == Kind.STRATO || kind == Kind.SHIELD)) {
            conduitRadius = 2.5 + 2 * roll(h, 14);
            boolean lake = roll(h, 15) < (kind == Kind.SHIELD ? 0.5 : 0.12);
            if (lake) lava = floorAtAxis + depth * 0.4;
            conduitTop = lake ? lava : floorAtAxis - 10;
        }
        return new Plumbing(lenses.toArray(Lens[]::new), pipes.toArray(Pipe[]::new), pockets.toArray(Pocket[]::new),
                rifts.toArray(Rift[]::new), sills.toArray(Sill[]::new), chamberY, conduitRadius, chamberY, conduitTop, lava);
    }

    private Vent vent(long h, int k, double x, double z, double within, VentRole role) {
        double a = roll(h, 400 + k) * Math.PI * 2, d = Math.sqrt(roll(h, 450 + k)) * within;
        return new Vent(x + Math.cos(a) * d, z + Math.sin(a) * d, role, 1 + (int) (roll(h, 500 + k) * 3));
    }

    private static double roll(long h, int salt) {
        return TerrainNoise.unit(TerrainNoise.mix(h + salt * 0x9E3779B97F4A7C15L));
    }

    // ---------------------------------------------------------------- edifices

    /**
     * Height (blocks) of an edifice above the pre-volcanic ground at fraction {@code t} of its radius from the axis.
     * Calderas go negative inside their rim.
     */
    static double edificeProfile(Kind kind, double height, double crater, double depth, double t) {
        switch (kind) {
            case STRATO -> {
                // steep, concave flanks steepening to the summit, and a bowl-shaped summit crater
                if (t >= 1) return 0;
                if (t >= crater) return height * Math.pow(1 - t, 1.7);
                double rim = height * Math.pow(1 - crater, 1.7), u = t / crater;
                return rim - depth * (1 - u * u) * (1 - u * u);
            }
            case SHIELD -> {
                // broad, gently convex, with a flat-floored summit pit
                if (t >= 1) return 0;
                double flank = height * Math.pow(1 - t * t, 1.5);
                if (t >= crater) return flank;
                double rim = height * Math.pow(1 - crater * crater, 1.5), u = t / crater;
                return rim - depth * (1 - Math.pow(u, 4));
            }
            case CALDERA -> {
                // ignimbrite apron outside, steep ring wall, sunken floor
                if (t >= APRON) return 0;
                if (t >= 1) return height * Math.pow(1 - (t - 1) / (APRON - 1), 1.6);
                double wall = smoothstep((1 - t) / (1 - crater));
                return TerrainNoise.lerp(wall, height, height - depth);
            }
            default -> {
                return 0;
            }
        }
    }

    /** Height of a cinder cone with a small crater, at fraction t of its radius. */
    private static double cone(double height, double t) {
        if (t >= 1) return 0;
        if (t >= 0.28) return height * Math.pow((1 - t) / 0.72, 1.15);
        double u = t / 0.28;
        return height - height * 0.45 * (1 - u * u);
    }

    /**
     * The volcanic surface of a volcano at a column: absolute height, and how strongly it replaces the older ground
     * there (0..1), or null outside it. Outlines are lobed (the radius varies with direction); craters stay round.
     */
    private double[] surface(Volcano v, double x, double z) {
        double ex = dx(x, v.x), ez = z - v.z, d = Math.hypot(ex, ez);
        double outer = v.kind == Kind.CALDERA ? APRON : 1;
        if (d > v.radius * outer * 1.3) return null;
        double lobes = 1 + 0.14 * noise.noise(ex / Math.max(d, 1e-6) * 1.6 + (v.id & 1023), ez / Math.max(d, 1e-6) * 1.6, (v.id >>> 10 & 1023), SALT + 1);
        double t = d / v.radius;
        if (t > v.craterFraction) t = v.craterFraction + (t - v.craterFraction) / lobes;
        double e = edificeProfile(v.kind, v.height, v.craterFraction, v.craterDepth, Math.min(t, outer));
        // an active caldera's floor is pushed up again over its refilling chamber (a resurgent dome)
        if (v.kind == Kind.CALDERA && v.active && t < 0.35) e += v.craterDepth * 0.4 * Math.pow(1 - (t / 0.35) * (t / 0.35), 1.5);
        // the pile buries the old ground fully on the cone and fades out past its foot
        double weight = 1 - smoothstep((t - 0.75 * outer) / (0.4 * outer));
        return new double[]{v.base + e, weight, t};
    }

    /**
     * The ground after volcanoes are built on {@code height}: each edifice buries lower ground up to its own surface
     * (older peaks rising above it stay), craters and caldera floors are cut into whatever lies there, and cinder
     * cones sit on top.
     */
    double apply(double x, double z, double height) {
        double result = height;
        for (Volcano v : near(x, z)) {
            if (v.kind == Kind.CINDER_FIELD) {
                double best = 0;
                for (double[] c : v.cones) {
                    double d = Math.hypot(dx(x, c[0]), z - c[1]);
                    if (d < c[2]) best = Math.max(best, cone(c[3], d / c[2]));
                }
                result += best;
                continue;
            }
            if (v.height <= 0) continue;
            double[] s = surface(v, x, z);
            if (s == null) continue;
            double target = s[0], weight = s[1], t = s[2];
            // inside craters and calderas the volcano cuts down as well as building up; the cutting fades in across
            // the rim, so higher older ground meets the rim without a step
            double cut = v.kind == Kind.CALDERA ? smoothstep((1 - t) / 0.1) : smoothstep((v.craterFraction * 1.4 - t) / (v.craterFraction * 0.5));
            double change = Math.max(0, target - result) + Math.min(0, target - result) * cut;
            result += change * weight;
        }
        return result;
    }

    /**
     * The volcanic pile at a column: {thickness in blocks, composition ordinal}. The edifice is built of its own lavas
     * and ash; a caldera floor is filled with collapse breccia and tuff.
     */
    double[] pile(double x, double z, int height) {
        double thickness = 0;
        int composition = -1;
        for (Volcano v : near(x, z)) {
            double t;
            if (v.kind == Kind.CINDER_FIELD) {
                t = 0;
                for (double[] c : v.cones) {
                    double d = Math.hypot(dx(x, c[0]), z - c[1]);
                    if (d < c[2]) t = Math.max(t, cone(c[3], d / c[2]) + 2);
                }
            } else if (v.kind == Kind.RIDGE_VENTS) {
                t = 0;
            } else {
                double[] s = surface(v, x, z);
                if (s == null) continue;
                // where the ground is the volcano's surface it is built of the volcano, down to its base and a little
                // more where it filled valleys; older peaks standing above the cone keep their own rock
                double built = s[0] - v.base;
                t = height <= s[0] + 3 && s[1] > 0.05 ? Math.max(4, built + 6) * Math.min(1, s[1] * 2) : 0;
                if (v.kind == Kind.CALDERA && s[2] < 1) t = 26 * Math.sqrt(vertical) / 2;
            }
            if (t > thickness) {
                thickness = t;
                composition = v.composition.ordinal();
            }
        }
        return new double[]{thickness, composition};
    }

    // ---------------------------------------------------------------- plumbing

    /**
     * Adds a pipe from one point to another as {@code segments} straight pieces whose joints are pushed up to
     * {@code jitter} blocks aside, each piece's radius varied: a pipe that wanders, pinches and swells instead of a
     * cylinder.
     */
    private static void crooked(List<Pipe> pipes, long h, double x0, double z0, double y0, double x1, double z1, double y1,
                                double r0, double r1, int fill, int salt, int segments, double jitter) {
        double px = x0, pz = z0, py = y0, pr = r0;
        for (int k = 1; k <= segments; k++) {
            double t = k / (double) segments;
            boolean end = k == segments;
            double nx = x0 + (x1 - x0) * t + (end ? 0 : (roll(h, 900 + salt + 3 * k) - 0.5) * 2 * jitter);
            double nz = z0 + (z1 - z0) * t + (end ? 0 : (roll(h, 901 + salt + 3 * k) - 0.5) * 2 * jitter);
            double ny = y0 + (y1 - y0) * t;
            double nr = (r0 + (r1 - r0) * t) * (end ? 1 : 0.7 + 0.6 * roll(h, 902 + salt + 3 * k));
            pipes.add(new Pipe(px, pz, py, nx, nz, ny, pr, nr, fill, salt + k));
            px = nx;
            pz = nz;
            py = ny;
            pr = nr;
        }
    }

    /**
     * Adds this column's magma bodies to {@code out} as {bottom, top, material} runs, earlier runs winning: lava lakes,
     * conduits, rift dikes, sills, chambers and reservoirs (melt caps, tongues, mush), pipes and hot pockets. The host
     * rock shapes the shallow ones: sills spread along its layer contacts (so they follow folds and step from one
     * contact to another), a chamber's roof spreads flat under the contact above it, and every outline is irregular
     * rather than a clean ellipse.
     *
     * @param strata the column's rock layers (before these bodies), whose contacts guide the intrusions
     */
    void column(double x, double z, int height, Strata strata, IntervalList out) {
        for (Volcano v : near(x, z)) {
            Plumbing p = v.plumbing;
            double ex = dx(x, v.x), ez = z - v.z, d = Math.hypot(ex, ez);
            int hot = Material.MOLTEN.with(v.composition.variant(MagmaComposition.HEAT_STEPS - 1));
            int warm = Material.MOLTEN.with(v.composition.variant(MagmaComposition.HEAT_STEPS - 2));
            int mush = Material.MUSH.with(v.composition.ordinal());
            int intrusive = Material.ROCK.with(v.composition.intrusive.ordinal());
            int salt = (int) (v.id & 0xFFFF);
            // lava lake in the crater: wherever the crater floor lies below the lake surface
            if (!Double.isNaN(v.lavaLake) && d < v.craterRadius() * 0.97 && height < v.lavaLake) {
                int top = (int) Math.floor(v.lavaLake);
                out.add(top, top, warm);              // crusting surface
                out.add(height + 1, top - 1, hot);
            }
            if (p.conduitRadius() > 0 && d < CONDUIT_WANDER + p.conduitRadius() * 1.6 + 1) conduit(v, ex, ez, height, hot, out);
            for (Rift r : p.rifts()) rift(v, r, ex, ez, height, warm, mush, intrusive, out);
            // sills: sheets intruded along layer contacts, thinning to fingered edges
            for (Sill s : p.sills()) {
                double sx = dx(x, s.x), sz = z - s.z, sd = Math.hypot(sx, sz);
                if (sd > s.radius * 1.6) continue;
                double edge = s.radius * (1 + 0.3 * fractal(sx / 45.0, sz / 45.0, s.y * 0.013, SALT + 5 + salt)
                        + 0.12 * noise.noise(sx / 9.0, sz / 9.0, s.y * 0.07, SALT + 9 + salt));
                if (sd >= edge) continue;
                double half = s.thickness / 2 * Math.sqrt(1 - (sd / edge) * (sd / edge)) * (0.75 + 0.5 * (0.5 + 0.5 * noise.noise(sx / 25.0, sz / 25.0, 3, SALT + 10 + salt)));
                if (half < 0.5) continue;
                double nominal = s.y + 6 * fractal(sx / 70.0, sz / 70.0, s.y * 0.01, SALT + 6 + salt);
                // spread along the nearest contact (the weak surface between two layers), just beneath it
                int contact = strata == null ? Integer.MIN_VALUE : strata.contactNear((int) Math.round(nominal), 22);
                double y = contact == Integer.MIN_VALUE ? nominal : contact - half - 0.5;
                int lo = (int) Math.round(y - half), hi = (int) Math.round(y + half);
                if (hi >= height - 8) continue;
                out.add(lo, hi, v.active ? (half > 1.5 ? warm : mush) : mush);
            }
            if (p.lenses().length > 0) {
                IntervalList cores = new IntervalList(), tongues = new IntervalList(), rims = new IntervalList();
                for (Lens l : p.lenses()) lens(v, l, x, z, strata, hot, warm, mush, intrusive, cores, tongues, rims);
                // melt caps win over every lobe's mush, so connected lobes share one molten interior
                for (IntervalList list : new IntervalList[]{cores, tongues, rims}) {
                    int[] packed = list.toArray();
                    if (packed != null) for (int r = 0; r < packed.length; r += 3) out.add(packed[r], packed[r + 1], packed[r + 2]);
                }
            }
            for (Pipe pipe : p.pipes()) pipe(pipe, x, z, height, pipe.fill() == FILL_ROCK ? intrusive : pipe.fill() == FILL_MELT && v.active ? warm : mush, out);
            for (Pocket pocket : p.pockets()) pocket(pocket, x, z, mush, out);
        }
    }

    /** How far (blocks) a conduit wanders from its volcano's axis. */
    static final double CONDUIT_WANDER = 18;
    /** Longest tongue (blocks) a chamber injects along a host contact beyond its edge. */
    static final double TONGUE = 90;
    /** Lobes making up a large chamber or reservoir. */
    static final int LOBES = 4;

    /**
     * The conduit: a pipe that wanders and pinches and swells on its way up from the chamber, rather than a straight
     * cylinder. Sampled every block of height and joined into runs.
     */
    private void conduit(Volcano v, double ex, double ez, int height, int hot, IntervalList out) {
        int bottom = (int) Math.floor(v.plumbing.conduitBottom()), top = (int) Math.floor(Math.min(v.plumbing.conduitTop(), height));
        int salt = (int) (v.id & 0xFFFF), runStart = Integer.MIN_VALUE;
        double radius = v.plumbing.conduitRadius();
        for (int y = bottom; y <= top + 1; y++) {
            boolean inside = false;
            if (y <= top) {
                // it wanders, with sharper dog-legs where it follows a fracture for a while
                double cx = CONDUIT_WANDER * 0.8 * fractal(y / 70.0, salt * 0.001, 1, SALT + 14),
                        cz = CONDUIT_WANDER * 0.8 * fractal(salt * 0.001, y / 70.0, 2, SALT + 15);
                double r = radius * (0.85 + 0.6 * (0.5 + 0.5 * noise.noise(y / 23.0, 4, salt * 0.01, SALT + 16)));
                inside = Math.hypot(ex - cx, ez - cz) < r;
            }
            if (inside && runStart == Integer.MIN_VALUE) runStart = y;
            if (!inside && runStart != Integer.MIN_VALUE) {
                out.add(runStart, y - 1, hot);
                runStart = Integer.MIN_VALUE;
            }
        }
    }

    /**
     * One lens: a cluster of overlapping, irregular lobes at slightly different depths (magma systems are
     * interconnected pods, not one smooth body), stretched along the lens's axis. A guided lobe's roof spreads flat
     * beneath the first layer contact above its middle, and at its edge magma runs on as thin tongues along nearby
     * contacts. Active: a melt cap under the roof inside a mush rim, mush below; dormant: largely crystallised.
     */
    private void lens(Volcano v, Lens l, double x, double z, Strata strata, int hot, int warm, int mush, int intrusive,
                      IntervalList cores, IntervalList tongues, IntervalList rims) {
        double ex = dx(x, l.x()), ez = z - l.z();
        if (Math.abs(ex) > l.extent() || Math.abs(ez) > l.extent()) return;
        double ca = Math.cos(l.axis()), sa = Math.sin(l.axis());
        // into the lens's frame, squeezing its long axis so the lobes below are round
        double u = (ex * ca + ez * sa) / l.aspect(), w = -ex * sa + ez * ca;
        boolean active = v.active && l.meltCap() > 0;
        double tongueLength = l.guided() ? TONGUE : 0;
        // raggedness at two scales: lobes of a fifth of the body, and edges a few tens of blocks across
        double broad = Math.max(40, l.radius() * 0.4);
        for (int k = 0; k < l.lobes(); k++) {
            double scale = k == 0 ? 1 : 0.45 + 0.35 * roll(l.salt(), 600 + k);
            double ox = k == 0 ? 0 : (roll(l.salt(), 610 + k) - 0.5) * l.radius() * 1.1;
            double oz = k == 0 ? 0 : (roll(l.salt(), 620 + k) - 0.5) * l.radius() * 1.1;
            double oy = k == 0 ? 0 : (roll(l.salt(), 630 + k) - 0.5) * l.half() * 2.4;
            double lu = u - ox, lw = w - oz, ld = Math.hypot(lu, lw);
            double radius = l.radius() * scale, half = l.half() * Math.sqrt(scale), cy = l.y() + oy;
            // the ragged edge stays within 1.4 radii: skip the noise far outside it
            if (ld > radius * 1.4 + tongueLength) continue;
            int lobeSalt = l.salt() + 31 * k;
            double cr = radius * (1 + 0.3 * fractal(lu / broad, lw / broad, cy * 0.01, SALT + 7 + lobeSalt)
                    + 0.1 * noise.noise(lu / 30.0, lw / 30.0, cy * 0.02, SALT + 22 + lobeSalt));
            if (ld >= cr + tongueLength) continue;
            int contact = !l.guided() || strata == null ? Integer.MIN_VALUE
                    : strata.contactNear((int) Math.round(cy + half * 0.55), (int) Math.round(Math.min(half * 0.8, 40)));
            if (ld >= cr) {
                // tongues injected along the roof contact, fingering out in a few directions
                if (contact == Integer.MIN_VALUE) continue;
                double angle = Math.atan2(lw, lu);
                double reach = TONGUE * Math.max(0, fractal(Math.cos(angle) * 1.7, Math.sin(angle) * 1.7, lobeSalt * 0.01, SALT + 20) * 1.6 - 0.2);
                if (ld - cr >= reach) continue;
                double thickness = 1 + 3 * (1 - (ld - cr) / Math.max(reach, 1e-6));
                int hi = contact - 1, lo = (int) Math.round(hi - thickness + 1);
                tongues.add(lo, hi, active ? warm : mush);
                continue;
            }
            double f = Math.sqrt(1 - (ld / cr) * (ld / cr));
            double top = cy + half * Math.pow(f, 0.5) * (0.85 + 0.3 * (0.5 + 0.5 * fractal(lu / 35.0, lw / 35.0, 21, SALT + 17 + lobeSalt)));
            double bottom = cy - half * f * (0.7 + 0.6 * (0.5 + 0.5 * fractal(lu / 40.0, lw / 40.0, 23, SALT + 18 + lobeSalt)));
            if (contact != Integer.MIN_VALUE && contact > cy && contact < top) top = contact - 1;
            if (top - bottom < 1) continue;
            if (active) {
                double rim = 3 + 3 * (0.5 + 0.5 * noise.noise(lu / 18.0, lw / 18.0, 5, SALT + 19 + lobeSalt));
                if (top - bottom > 2 * rim + 1 && ld < cr * l.meltReach() - rim) {
                    double meltTop = top - rim;
                    double meltBottom = Math.max(bottom + rim, meltTop - l.meltCap() * (0.6 + 0.4 * f));
                    if (meltTop - meltBottom >= 1) cores.add((int) Math.floor(meltBottom), (int) Math.floor(meltTop), hot);
                }
                rims.add((int) Math.floor(bottom), (int) Math.floor(top), mush);
            } else if (v.active) {
                rims.add((int) Math.floor(bottom), (int) Math.floor(top), mush);
            } else {
                rims.add((int) Math.floor(bottom), (int) Math.floor(top), ld < cr * 0.6 ? mush : intrusive);
            }
        }
    }

    /**
     * A pipe's run in this column: where the vertical line through the column passes within the pipe's radius of its
     * axis (a tilted cylinder, so steep pipes give long runs), between its two ends. The radius tapers and its edge
     * is lumpy.
     */
    private void pipe(Pipe p, double x, double z, int height, int fill, IntervalList out) {
        double ax = dx(x, p.x0()), az = z - p.z0();
        double hx = dx(p.x1(), p.x0()), hz = p.z1() - p.z0(), dy = p.y1() - p.y0();
        double hl2 = hx * hx + hz * hz;
        double t = hl2 < 1e-6 ? 0.5 : Math.clamp((ax * hx + az * hz) / hl2, 0, 1);
        double rMax = Math.max(p.r0(), p.r1()) * 1.3 + 1;
        double px = ax - t * hx, pz = az - t * hz;
        if (px * px + pz * pz > rMax * rMax) return;
        double r = (p.r0() + (p.r1() - p.r0()) * t) * (1 + 0.25 * fractal(ax / (0.6 * p.r0() + 12), az / (0.6 * p.r0() + 12), p.salt() * 0.01, SALT + 30));
        if (r < 0.5) return;
        double length = Math.sqrt(hl2 + dy * dy);
        // squared distance from (ax, s, az) to the axis, as a function of s = y - y0: A s^2 + B s + C - r^2 <= 0
        double a = (ax * hx + az * hz) / length, b = dy / length, c = ax * ax + az * az;
        double qa = 1 - b * b, qb = -2 * a * b, qc = c - a * a - r * r;
        double lo, hi;
        if (qa < 1e-9) {
            if (qc > 0) return;
            lo = Double.NEGATIVE_INFINITY;
            hi = Double.POSITIVE_INFINITY;
        } else {
            double disc = qb * qb - 4 * qa * qc;
            if (disc < 0) return;
            double root = Math.sqrt(disc);
            lo = (-qb - root) / (2 * qa);
            hi = (-qb + root) / (2 * qa);
        }
        // only between the two ends: position along the axis a + b s within [0, length]
        if (Math.abs(b) > 1e-9) {
            double s0 = (0 - a) / b, s1 = (length - a) / b;
            lo = Math.max(lo, Math.min(s0, s1));
            hi = Math.min(hi, Math.max(s0, s1));
        } else if (a < 0 || a > length) {
            return;
        }
        int bottom = (int) Math.floor(p.y0() + lo), top = (int) Math.floor(Math.min(p.y0() + hi, height - 4));
        if (top >= bottom) out.add(bottom, top, fill);
    }

    /** A hot pocket's run: a lumpy, tall ellipsoid. */
    private void pocket(Pocket p, double x, double z, int mush, IntervalList out) {
        double ex = dx(x, p.x()), ez = z - p.z(), d = Math.hypot(ex, ez);
        if (d > p.radius() * 1.4) return;
        double rr = p.radius() * (1 + 0.3 * fractal(ex / 40.0, ez / 40.0, p.salt() * 0.01, SALT + 31));
        if (d >= rr) return;
        double f = Math.sqrt(1 - (d / rr) * (d / rr));
        double top = p.y() + p.half() * Math.pow(f, 0.7) * (0.8 + 0.4 * (0.5 + 0.5 * fractal(ex / 30.0, ez / 30.0, 3, SALT + 32 + p.salt())));
        double bottom = p.y() - p.half() * Math.pow(f, 0.7) * (0.8 + 0.4 * (0.5 + 0.5 * fractal(ex / 30.0, ez / 30.0, 5, SALT + 33 + p.salt())));
        out.add((int) Math.floor(bottom), (int) Math.floor(top), mush);
    }

    /**
     * A rift zone's dikes in this column: a vertical sheet a few blocks wide along the rift, bending as it goes and
     * tapering towards its tip, from deep below the summit reservoir to a little under the surface. Active rifts
     * hold melt near the top of their inner part; the rest is mush (active) or frozen dike rock (dormant).
     */
    private void rift(Volcano v, Rift r, double ex, double ez, int height, int warm, int mush, int intrusive, IntervalList out) {
        double ca = Math.cos(r.angle()), sa = Math.sin(r.angle());
        double along = ex * ca + ez * sa;
        if (along < 0 || along > r.length() * 1.25) return;
        double reach = r.length() * (1 + 0.2 * fractal(r.salt() * 0.013, 5, 1, SALT + 41));
        if (along > reach) return;
        double across = -ex * sa + ez * ca - 25 * fractal(along / 180.0, r.salt() * 0.01, 3, SALT + 40);
        double taper = 1 - along / reach;
        double w = r.halfWidth() * (0.6 + 0.4 * taper) * (0.7 + 0.6 * (0.5 + 0.5 * noise.noise(along / 14.0, r.salt() * 0.01, 7, SALT + 42)));
        if (Math.abs(across) >= w) return;
        int top = (int) Math.floor(height - 10 - 30 * (along / reach)), bottom = (int) Math.floor(r.bottom());
        if (top <= bottom) return;
        if (v.active) {
            if (along < 0.7 * reach && w - Math.abs(across) > 1) out.add(Math.max(bottom, top - 35), top, warm);
            out.add(bottom, top, mush);
        } else {
            out.add(bottom, top, intrusive);
        }
    }

    /** Two octaves of noise, roughly -1..1. */
    private double fractal(double a, double b, double c, int salt) {
        return (noise.noise(a, b, c, salt) + 0.5 * noise.noise(a * 2.1, b * 2.1, c * 2.1, salt + 101)) / 1.5;
    }

    /** Volcanoes whose axis lies within {@code radius} blocks of a point, nearest first. */
    List<Volcano> around(double x, double z, double radius) {
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / cell);
        int rx = (int) Math.ceil(radius / cellX) + 1, rz = (int) Math.ceil(radius / cell) + 1;
        List<Volcano> result = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int dz = -rz; dz <= rz; dz++) {
            for (int dxc = -rx; dxc <= rx; dxc++) {
                Volcano v = volcano(cx + dxc, cz + dz);
                if (v != null && seen.add(v.id) && Math.hypot(dx(x, v.x), z - v.z) <= radius) result.add(v);
            }
        }
        result.sort(java.util.Comparator.comparingDouble(v -> Math.hypot(dx(x, v.x), z - v.z)));
        return result;
    }

    /** Vents of nearby volcanoes within {@code within} blocks of a column. */
    void vents(double x, double z, double within, List<Vent> out) {
        for (Volcano v : near(x, z)) {
            for (Vent vent : v.vents) {
                if (Math.abs(dx(x, vent.x())) < within && Math.abs(z - vent.z()) < within) out.add(vent);
            }
        }
    }

    /** Diagnostics: the volcano nearest a column within one cell, or null. */
    Volcano nearest(double x, double z) {
        Volcano best = null;
        double bestD = Double.MAX_VALUE;
        int cx = (int) Math.floor(x / cellX), cz = (int) Math.floor(z / cell);
        for (int dz = -1; dz <= 1; dz++) {
            for (int dxc = -1; dxc <= 1; dxc++) {
                Volcano v = volcano(cx + dxc, cz + dz);
                if (v == null) continue;
                double d = Math.hypot(dx(x, v.x), z - v.z);
                if (d < bestD) {
                    bestD = d;
                    best = v;
                }
            }
        }
        return best;
    }

    double cellSize() {
        return cell;
    }

    private static double smoothstep(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
