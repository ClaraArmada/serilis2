package net.github.claraworlddom.serilis.assetgen;

import net.github.claraworlddom.serilis.common.world.geology.Deposit;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;

import java.awt.image.BufferedImage;

/**
 * Procedural textures for volcanic blocks: animated molten rock, crystal mush, hydrothermal deposits and vents.
 * <p>
 * Molten rock is drawn in shades of grey and tinted in the world with the colour of its heat (see
 * {@code MoltenRockClient}): darker crust plates with bright, glowing cracks and upwellings between them. Plates are
 * cells of a tileable Voronoi pattern whose sites drift on small closed loops, so the animation repeats seamlessly;
 * the flowing texture also slides one full tile along its length per loop. Silica-rich melt has more crust: larger,
 * darker plates and thinner cracks.
 */
final class VolcanicArt {
    /** Animation frames per loop. */
    static final int FRAMES = 32;

    private VolcanicArt() {
    }

    // ---------------------------------------------------------------- molten rock

    /**
     * How much of the shared molten rock texture a crust covers. One texture serves every composition (the world tints
     * it by composition and heat, and the tint already dims crust-forming melt), so it sits between runny basalt and
     * stiff rhyolite.
     */
    static final double SHARED_CRUST = 0.5;

    /** Still molten rock: 16x16 frames stacked vertically. */
    static BufferedImage moltenStill() {
        return molten(SHARED_CRUST, 16, false);
    }

    /** Flowing molten rock: 32x32 frames, sliding downwards one tile per loop. */
    static BufferedImage moltenFlow() {
        return molten(SHARED_CRUST, 32, true);
    }

    private static BufferedImage molten(double crust, int size, boolean flowing) {
        long seed = 0x6D6F6C74656EL + 7919L + (flowing ? 1 : 0);
        java.util.Random rnd = new java.util.Random(seed);
        // more crust: fewer, larger plates
        int plates = (int) Math.round((flowing ? 2 : 1) * (5 + 8 * (1 - crust)));
        double[][] sites = new double[plates][];
        for (int k = 0; k < plates; k++) {
            sites[k] = new double[]{rnd.nextDouble(), rnd.nextDouble(), 0.03 + 0.05 * rnd.nextDouble(), rnd.nextDouble() * Math.PI * 2,
                    rnd.nextBoolean() ? 1 : -1};
        }
        double crackWidth = 0.028 + 0.03 * (1 - crust);
        double crustTone = 0.42 - 0.18 * crust;
        BufferedImage img = new BufferedImage(size, size * FRAMES, BufferedImage.TYPE_INT_ARGB);
        for (int f = 0; f < FRAMES; f++) {
            double phase = f / (double) FRAMES * Math.PI * 2;
            double slide = flowing ? f / (double) FRAMES : 0;
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    double u0 = (x + 0.5) / size, v0 = ((y + 0.5) / size - slide + 1) % 1;
                    // warp the plates so their edges wander instead of running in straight lines
                    double u = (u0 + 0.16 * (TextureGen.fbm(seed, u0 * 16, v0 * 16, 2, 2, 7) - 0.5) + 1) % 1;
                    double v = (v0 + 0.16 * (TextureGen.fbm(seed, u0 * 16, v0 * 16, 2, 2, 8) - 0.5) + 1) % 1;
                    double f1 = 9, f2 = 9;
                    int nearest = 0;
                    for (int k = 0; k < sites.length; k++) {
                        double[] s = sites[k];
                        double sx = s[0] + s[2] * Math.cos(phase * s[4] + s[3]), sy = s[1] + s[2] * Math.sin(phase * s[4] + s[3]);
                        double d = torus(u, v, sx, sy);
                        if (d < f1) {
                            f2 = f1;
                            f1 = d;
                            nearest = k;
                        } else if (d < f2) {
                            f2 = d;
                        }
                    }
                    double edge = Math.sqrt(f2) - Math.sqrt(f1);
                    double crack = Math.exp(-edge / crackWidth);
                    // texture within plates: wrinkled crust, brighter where thin
                    double wrinkle = TextureGen.fbm(seed, u * 16, v * 16, 4, 3, 1);
                    double tone = crustTone * (0.75 + 0.5 * wrinkle);
                    // occasional hot upwellings in plate centres, pulsing slowly
                    double pulse = 0.5 + 0.5 * Math.sin(phase + sites[nearest][3] * 1.7);
                    double upwell = Math.exp(-Math.sqrt(f1) / 0.05) * (1 - crust) * pulse;
                    double value = Math.min(1, tone + (1 - tone) * Math.min(1, crack * 1.1 + upwell));
                    int g = (int) Math.round(255 * value);
                    img.setRGB(x, f * size + y, 0xFF000000 | g << 16 | g << 8 | g);
                }
            }
        }
        return img;
    }

    private static double torus(double ax, double ay, double bx, double by) {
        double dx = Math.abs(ax - bx), dy = Math.abs(ay - by);
        dx = Math.min(dx, 1 - dx);
        dy = Math.min(dy, 1 - dy);
        return dx * dx + dy * dy;
    }

    /** The melt seen in a bucket's mouth (an item layer over vanilla's empty bucket), grey: tinted by what it holds. */
    static BufferedImage bucketFluid() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int x = 4; x <= 11; x++) {
            for (int y = 3; y <= 4; y++) {
                double shade = 0.75 + 0.25 * TextureGen.unit(0, x, y, 9);
                img.setRGB(x, y, 0xFF000000 | scale(0xFFFFFF, shade));
            }
        }
        return img;
    }

    // ---------------------------------------------------------------- crystal mush

    /** Crystal mush: interlocking crystals of the composition's minerals with glowing melt in the gaps. */
    static int[] mush(MagmaComposition c) {
        long seed = 0x6D757368L + c.ordinal();
        int[][] crystals = switch (c) {
            case BASALTIC -> new int[][]{{0x3c3f3a}, {0x55584f}, {0x7a7c70}, {0x2c3028}};      // pyroxene, plagioclase
            case ANDESITIC -> new int[][]{{0x6d6a64}, {0x8e8a80}, {0x4a4844}, {0xa29e92}};
            case DACITIC -> new int[][]{{0x9a9288}, {0xb8b0a2}, {0x6e6860}, {0xc9c0b0}};
            case RHYOLITIC -> new int[][]{{0xc4a49a}, {0xdcc8bc}, {0x9e8076}, {0xe8dcd2}};  // feldspar, quartz
        };
        int melt = c.colour(1);
        java.util.Random rnd = new java.util.Random(seed);
        int n = 9;
        double[][] sites = new double[n][];
        for (int k = 0; k < n; k++) sites[k] = new double[]{rnd.nextDouble(), rnd.nextDouble(), rnd.nextInt(crystals.length)};
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double u = (x + 0.5) / 16, v = (y + 0.5) / 16, f1 = 9, f2 = 9;
                int nearest = 0;
                for (int k = 0; k < n; k++) {
                    double d = torus(u, v, sites[k][0], sites[k][1]);
                    if (d < f1) {
                        f2 = f1;
                        f1 = d;
                        nearest = k;
                    } else if (d < f2) {
                        f2 = d;
                    }
                }
                double edge = Math.sqrt(f2) - Math.sqrt(f1);
                int crystal = crystals[(int) sites[nearest][2]][0];
                double grain = 0.88 + 0.24 * TextureGen.unit(seed, x, y, 1);
                int p = scale(crystal, grain);
                if (edge < 0.035) p = blend(melt, p, edge / 0.035 * 0.6);
                px[y * 16 + x] = p;
            }
        }
        return px;
    }

    /**
     * Glassy basalt (tachylite): quenched mafic melt, black volcanic glass with a faint brownish cast, curved
     * (conchoidal) fracture sheen and a few tiny crystals.
     */
    static int[] glassyBasalt() {
        long seed = 0x7461636CL;
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double n = TextureGen.unit(seed, x, y, 1), fine = TextureGen.unit(seed, x, y, 2);
                int p = blend(0x141210, 0x2a2622, n * 0.6);
                // conchoidal ripples: concentric arcs about two centres
                double a = Math.hypot(x - 4.5, y - 11.5), b = Math.hypot(x - 12.5, y - 3.5);
                double ripple = Math.max(Math.cos(a * 1.4), Math.cos(b * 1.3));
                if (ripple > 0.92) p = blend(p, 0x5a5650, (ripple - 0.92) / 0.08 * 0.7);
                if (fine > 0.97) p = 0x6a6a5e; // microlites
                px[y * 16 + x] = p;
            }
        }
        return px;
    }

    /**
     * Pillow basalt: melt quenched under water into rounded pillows, each with a glassy black rim, a greyer
     * crystalline core and radial cracks.
     */
    static int[] pillowBasalt() {
        long seed = 0x70696C6CL;
        double[][] pillows = {{0.25, 0.3, 0.3}, {0.75, 0.22, 0.27}, {0.55, 0.72, 0.33}, {0.05, 0.8, 0.26}};
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double u = (x + 0.5) / 16, v = (y + 0.5) / 16, best = 9, radius = 1;
                for (double[] p : pillows) {
                    double d = Math.sqrt(torus(u, v, p[0], p[1])) / p[2];
                    if (d < best) {
                        best = d;
                        radius = p[2];
                    }
                }
                double grain = 0.9 + 0.2 * TextureGen.unit(seed, x, y, 1);
                int p;
                if (best > 1) p = blend(0x18140f, 0x3a3226, TextureGen.unit(seed, x, y, 3) * 0.6); // glassy rind between pillows
                else if (best > 0.78) p = scale(0x1c1a18, grain);                                    // the pillow's glassy rim
                else p = scale(blend(0x4a4a46, 0x5e5d56, best), grain);                               // its crystalline core
                double angle = Math.atan2(v - 0.5, u - 0.5);
                if (best < 0.75 && best > 0.2 && Math.abs(Math.sin(angle * 5 + radius * 20)) < 0.08) p = scale(p, 0.6); // radial cracks
                px[y * 16 + x] = p;
            }
        }
        return px;
    }

    /**
     * Hyaloclastite: melt shattered as it was chilled in water: angular black glass shards and granules, jigsaw-fit,
     * a few with a glassy sheen on one edge, in a gritty grey matrix of finer glass, with the odd fleck of yellow-brown
     * palagonite (the glass's first alteration).
     */
    static int[] hyaloclastite() {
        long seed = 0x6879616CL;
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                // shards: the nearest jittered point on a 5-pixel grid by Chebyshev distance (angular cells), wrapping
                double best = 9, second = 9;
                int cell = 0;
                for (int gy = -1; gy <= 4; gy++) for (int gx = -1; gx <= 4; gx++) {
                    int cx = Math.floorMod(gx, 4), cy = Math.floorMod(gy, 4);
                    double ox = gx * 4 + 0.5 + 3 * TextureGen.unit(seed, cx, cy, 7), oy = gy * 4 + 0.5 + 3 * TextureGen.unit(seed, cx, cy, 8);
                    // each shard's own tilted square metric: angular, unevenly oriented facets
                    double angle = TextureGen.unit(seed, cx, cy, 9) * Math.PI / 2, ca = Math.cos(angle), sa = Math.sin(angle);
                    double rx = x + 0.5 - ox, ry = y + 0.5 - oy;
                    double dx = Math.abs(rx * ca + ry * sa), dy = Math.abs(-rx * sa + ry * ca);
                    double d = Math.max(dx, dy) + 0.25 * Math.min(dx, dy);
                    if (d < best) {
                        second = best;
                        best = d;
                        cell = cy * 4 + cx;
                    } else if (d < second) second = d;
                }
                double fine = TextureGen.unit(seed, x, y, 2), tone = TextureGen.unit(seed, cell, 0, 3);
                int p = blend(0x121211, 0x302e29, tone * 0.8 + 0.2 * fine);
                double edge = second - best;
                if (edge < 0.45) {
                    p = blend(0x45423b, 0x5c584f, fine);                                  // gritty matrix between shards
                    if (fine > 0.96) p = blend(p, 0x8a6a34, 0.4);                         // palagonite flecks
                } else if (edge < 1.0 && tone > 0.65) p = blend(p, 0x707068, 0.45);      // a sheen on a shard's edge
                px[y * 16 + x] = p;
            }
        }
        return px;
    }

    // ---------------------------------------------------------------- deposits and vents

    /** Side (or only) texture of a deposit or vent block. */
    static int[] deposit(Deposit d) {
        long seed = 0x6465706FL + d.ordinal() * 131L;
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double u = x / 16.0, v = y / 16.0;
                double n = TextureGen.fbm(seed, u * 16, v * 16, 4, 3, 1);
                double fine = TextureGen.unit(seed, x, y, 2);
                int p = switch (d) {
                    case SINTER -> {
                        // opaline laminae with a few pores
                        double band = 0.5 + 0.5 * Math.sin((v * 7 + 0.35 * n) * Math.PI * 2);
                        int c = blend(0xeeece4, 0xbab6aa, band * 0.6 + 0.2 * fine);
                        yield fine > 0.93 ? scale(c, 0.7) : c;
                    }
                    case TRAVERTINE -> {
                        double band = 0.5 + 0.5 * Math.sin((v * 5 + 0.5 * n) * Math.PI * 2);
                        int c = blend(0xeee0be, 0xc8a878, band * 0.55 + 0.25 * n);
                        yield fine > 0.9 ? scale(c, 0.72) : c;
                    }
                    case SULFUR -> {
                        double facet = TextureGen.unit(seed, x / 3, y / 3, 4);
                        yield blend(0xf2dc48, 0xc89a1e, facet * 0.6 + 0.3 * fine);
                    }
                    case SULFIDE -> {
                        int c = blend(0x2e2a26, 0x4a4038, n);
                        if (fine > 0.9) c = 0xc8a850;                // brassy pyrite/chalcopyrite grains
                        else if (n > 0.72) c = blend(c, 0x8a4a1e, 0.6); // rusty oxidation
                        yield c;
                    }
                    case GOSSAN -> {
                        // boxwork of rusty limonite and hematite, with leached cavities
                        double box = Math.abs(Math.sin(u * 13 + 2 * n)) * Math.abs(Math.sin(v * 11 - 2 * n));
                        int c = blend(0xb8622a, 0x6a2c14, n * 0.7 + 0.3 * fine);
                        if (box < 0.12) c = blend(c, 0x3a1a10, 0.6);
                        else if (fine > 0.92) c = 0xd8a040;
                        yield c;
                    }
                    case THROMBOLITE -> blend(0xb9ae88, 0x645540, n * 0.5 + 0.5);
                    case STROMATOLITE, FOSSIL_STROMATOLITE -> {
                        // fine wavy laminae arched over the growth axis
                        double arch = Math.pow(Math.abs(u - 0.5) * 2, 2) * 0.35;
                        double lam = 0.5 + 0.5 * Math.sin((v + arch + 0.06 * n) * Math.PI * 2 * 7);
                        int light = d == Deposit.STROMATOLITE ? 0xa8a284 : 0xd6c8ac, dark = d == Deposit.STROMATOLITE ? 0x6a6448 : 0xa08a6c;
                        yield blend(light, dark, lam * 0.75 + 0.25 * fine);
                    }
                    case POLYMETALLIC_NODULE -> {
                        // knobbly black-brown manganese oxide with concentric growth rings showing in places
                        double ring = 0.5 + 0.5 * Math.sin(Math.hypot(u - 0.5, v - 0.5) * 40 + 3 * n);
                        int c = blend(0x2c2420, 0x5a4434, n * 0.6 + 0.4 * fine);
                        yield ring > 0.85 ? blend(c, 0x7a6048, 0.5) : c;
                    }
                    case OCHRE_MAT -> blend(0xe07a28, 0x8c3c14, n * 0.8 + 0.2 * fine);
                    case ALGAL_MAT -> blend(0x8a9440, 0x4c5420, n * 0.8 + 0.2 * fine);
                    case ALTERED_CLAY -> {
                        int c = blend(0xe0d4bc, 0xb4a488, n * 0.7 + 0.3 * fine);
                        if (n > 0.78) c = blend(c, 0xd8b048, 0.45);    // jarosite/sulfur staining
                        else if (n < 0.2) c = blend(c, 0xb86a48, 0.35);
                        yield c;
                    }
                };
                px[y * 16 + x] = p;
            }
        }
        return px;
    }

    // ---------------------------------------------------------------- colour

    static int blend(int a, int b, double t) {
        t = Math.clamp(t, 0, 1);
        int r = (int) Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = (int) Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    static int scale(int c, double f) {
        int r = (int) Math.clamp(Math.round((c >> 16 & 255) * f), 0, 255);
        int g = (int) Math.clamp(Math.round((c >> 8 & 255) * f), 0, 255);
        int b = (int) Math.clamp(Math.round((c & 255) * f), 0, 255);
        return r << 16 | g << 8 | b;
    }
}
