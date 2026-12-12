package net.github.claraworlddom.serilis.assetgen;

import net.github.claraworlddom.serilis.common.world.geology.Organism;

/** Procedural 16x16 textures of the organisms (ARGB; transparent pixels for cut-out fronds and floating mats). */
final class LifeArt {
    private LifeArt() {
    }

    static int[] texture(Organism o) {
        long seed = 0x4C494645L + o.ordinal() * 977L;
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double u = x / 16.0, v = y / 16.0;
                double n = TextureGen.fbm(seed, u * 16, v * 16, 3, 3, 1), fine = TextureGen.unit(seed, x, y, 2);
                int c = switch (o) {
                    case MICROBIAL_CRUST -> {
                        // dark cyanobacterial crust, cracked into polygons, with pale grains showing through
                        double crack = Math.abs(Math.sin((u + 0.2 * n) * 11) * Math.sin((v - 0.2 * n) * 9));
                        int base = VolcanicArt.blend(0x3a3428, 0x5e5240, n * 0.7 + 0.3 * fine);
                        yield crack < 0.08 ? 0x8a7a5e : fine > 0.93 ? 0xa89878 : base;
                    }
                    case SEA_LETTUCE -> {
                        // translucent green sheets with ruffled edges
                        double sheet = Math.abs(u - 0.5) * 2 + 0.25 * Math.sin(v * 20 + n * 4);
                        yield sheet < 0.85 && v > 0.05 ? alpha(VolcanicArt.blend(0x7cd05a, 0x3f8a32, n * 0.8 + 0.2 * fine), 230) : 0;
                    }
                    case KELP -> {
                        // a brown stipe with blades either side and gas bladders
                        double stipe = Math.abs(u - 0.5);
                        double blade = Math.abs(u - 0.5 - 0.25 * Math.sin(v * 8 + n * 2));
                        boolean bladder = Math.hypot(u - 0.5, (v % 0.5) - 0.25) < 0.08;
                        if (bladder) yield 0xff8a7a30;
                        if (stipe < 0.05) yield 0xff4a3a18;
                        yield blade < 0.18 ? alpha(VolcanicArt.blend(0x7a6a2a, 0x4e4218, n * 0.8 + 0.2 * fine), 255) : 0;
                    }
                    case RED_SEAWEED -> {
                        // finely branching red fronds
                        double branch = Math.abs(Math.sin(u * 22 + Math.sin(v * 9) * 2 + n * 3));
                        yield branch < 0.35 && v > 0.1 ? alpha(VolcanicArt.blend(0xc04050, 0x6a1a26, n * 0.7 + 0.3 * fine), 255) : 0;
                    }
                    case SEAGRASS -> {
                        // long thin blades, slightly curved
                        double blade = (u * 5 + 0.3 * Math.sin(v * 3 + x)) % 1;
                        yield blade < 0.28 && v > 0.15 * fine ? alpha(VolcanicArt.blend(0x5aa848, 0x2e6a26, v * 0.6 + 0.4 * fine), 255) : 0;
                    }
                    case SEA_SPONGE -> {
                        // porous, ochre-yellow, with oscula (dark openings)
                        boolean pore = fine > 0.8;
                        boolean osculum = Math.hypot(u - 0.5, v - 0.3) < 0.1;
                        int base = VolcanicArt.blend(0xe8b840, 0xb07a1e, n * 0.8 + 0.2 * fine);
                        yield osculum ? 0xff3a2a10 : pore ? 0xff000000 | VolcanicArt.scale(base, 0.7) : 0xff000000 | base;
                    }
                    case MOSS -> 0xff000000 | VolcanicArt.blend(0x6a9a3a, 0x2e4e1a, n * 0.7 + 0.3 * fine);
                    case SARGASSUM -> {
                        // a tangle of golden-brown branches and round floats on open water
                        double branch = Math.abs(Math.sin(u * 14 + Math.cos(v * 11) * 2 + n * 4));
                        boolean floatBall = TextureGen.unit(seed, x / 2, y / 2, 5) > 0.85;
                        if (floatBall) yield 0xffc8a038;
                        yield branch < 0.45 ? alpha(VolcanicArt.blend(0xb08a2a, 0x6a4e14, n * 0.7 + 0.3 * fine), 255) : 0;
                    }
                    case GREEN_BLOOM -> n + 0.2 * fine > 0.42 ? alpha(VolcanicArt.blend(0x6ac85a, 0x2e8a3a, n), 200) : 0;
                    case RED_TIDE -> n + 0.2 * fine > 0.45 ? alpha(VolcanicArt.blend(0xc85a3a, 0x7a2a1a, n), 190) : 0;
                };
                px[y * 16 + x] = o.form == Organism.Form.CARPET && (c >>> 24) == 0 ? 0xff000000 | c : c;
            }
        }
        return px;
    }

    static int[] thrombolite(boolean top) {
        int[] pixels = new int[256];
        long seed = top ? 0x5448524fL : 0x434c4f54L;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            double clump = TextureGen.fbm(seed, x, y, 4, 2, 1);
            double grain = TextureGen.unit(seed, x, y, 7);
            int colour = VolcanicArt.blend(0x514b35, 0xd7c9a0, Math.clamp(2.6*clump-0.8, 0, 1));
            if (top || y < 3) colour = VolcanicArt.blend(colour, 0x465831, 0.2+0.45*grain);
            pixels[y*16+x] = VolcanicArt.blend(colour, 0xede0c2, grain*0.17);
        }
        return pixels;
    }

    /**
     * The side of a living stromatolite: fine laminae arched up over the growth axis (each one a former mat surface),
     * about seven to a block, each a pale carbonate-cemented layer shading into a slightly darker, warmer film of
     * organic-rich sediment. Low contrast on purpose: in real heads the laminae are seen as a faint banding, not as
     * dark lines (Shark Bay's are only weakly laminated). A few trapped grains.
     */
    static int[] stromatoliteSide() {
        long seed = 0x5354524CL;
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double u = (x + 0.5) / 16.0, v = (y + 0.5) / 16.0;
                double n = TextureGen.fbm(seed, x, y, 2, 2, 1), thick = TextureGen.fbm(seed, x, y, 4, 1, 5);
                double fine = TextureGen.unit(seed, x, y, 2);
                double c = 2 * u - 1;
                double arch = 0.08 * (1 - c * c); // convex up
                double phase = (v + arch + 0.05 * (n - 0.5)) * 7;
                double lam = phase - Math.floor(phase);
                double film = Math.pow(0.5 + 0.5 * Math.cos(2 * Math.PI * lam), 3) * (0.45 + 0.25 * thick);
                int pale = VolcanicArt.blend(0xd4c8a4, 0xc6b994, n);
                int col = VolcanicArt.blend(pale, 0xb0a07a, film);
                if (fine > 0.975) col = VolcanicArt.blend(col, 0xe4dcc4, 0.6); // ooids and quartz grains trapped by the mat
                px[y * 16 + x] = col;
            }
        }
        return px;
    }

    /**
     * The top of a living stromatolite: the mat itself, olive-green cyanobacteria over brown, bunched into small
     * rounded lobes (the "cauliflower" tops of Shark Bay heads) with dark crevices between, and a few pale oxygen
     * bubbles caught in the slime.
     */
    static int[] stromatoliteTop() {
        long seed = 0x4D415454L;
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                // lobes: nearest jittered point on a 4-pixel grid (wrapping, so the texture tiles)
                double best = 9, second = 9, bx = 0, by = 0;
                for (int gy = -1; gy <= 4; gy++) for (int gx = -1; gx <= 4; gx++) {
                    int cx = Math.floorMod(gx, 4), cy = Math.floorMod(gy, 4);
                    double px0 = gx * 4 + 0.5 + 3 * TextureGen.unit(seed, cx, cy, 7), py0 = gy * 4 + 0.5 + 3 * TextureGen.unit(seed, cx, cy, 8);
                    double dx = x + 0.5 - px0, dy = y + 0.5 - py0, d = Math.hypot(dx, dy);
                    if (d < best) {
                        second = best;
                        best = d;
                        bx = dx;
                        by = dy;
                    } else if (d < second) second = d;
                }
                double n = TextureGen.fbm(seed, x, y, 4, 2, 3), fine = TextureGen.unit(seed, x, y, 4);
                double dome = Math.clamp(1 - best / 3.2, 0, 1);
                // lit from the upper left: the near side of each lobe brighter
                double light = best < 0.3 ? 0.5 : 0.5 - 0.5 * (bx + by) / (best * 1.414);
                int col = VolcanicArt.blend(0x4a3e24, VolcanicArt.blend(0x587628, 0x96a84a, n), 0.3 + 0.7 * dome);
                col = VolcanicArt.scale(col, 0.8 + 0.4 * light);
                if (second - best < 0.5) col = VolcanicArt.blend(col, 0x26221a, 0.7);
                if (fine > 0.985 && dome > 0.4) col = 0xdce8d2; // a bubble
                px[y * 16 + x] = col;
            }
        }
        return px;
    }

    /**
     * The side of a fossil stromatolite (a dead head, or a cut face through a reef bed): the living side's laminae, the
     * same arch and spacing and still faint, but lithified: the carbonate recrystallised paler and greyer, the organic
     * films gone to a buff stain, and weathering etching the films a little deeper than the cemented layers (so the
     * banding reads slightly more on a weathered face) with a few small solution pits. No mat, no trapped green.
     */
    static int[] fossilStromatoliteSide() {
        long seed = 0x5354524CL; // the living side's seed: the same laminae
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double u = (x + 0.5) / 16.0, v = (y + 0.5) / 16.0;
                double n = TextureGen.fbm(seed, x, y, 2, 2, 1), thick = TextureGen.fbm(seed, x, y, 4, 1, 5);
                double fine = TextureGen.unit(seed, x, y, 2), pit = TextureGen.unit(seed ^ 0x464F53L, x, y, 3);
                double c = 2 * u - 1;
                double arch = 0.08 * (1 - c * c);
                double phase = (v + arch + 0.05 * (n - 0.5)) * 7;
                double lam = phase - Math.floor(phase);
                double film = Math.pow(0.5 + 0.5 * Math.cos(2 * Math.PI * lam), 3) * (0.5 + 0.25 * thick);
                int pale = VolcanicArt.blend(0xd8d2c2, 0xc8c0ac, n);
                int col = VolcanicArt.blend(pale, 0xa89c84, film);
                if (fine > 0.975) col = VolcanicArt.blend(col, 0xe8e4d8, 0.6); // grains
                if (pit > 0.965) col = VolcanicArt.blend(col, 0x8a8070, 0.55); // solution pits
                px[y * 16 + x] = col;
            }
        }
        return px;
    }

    /**
     * The top of a fossil stromatolite head: no living mat, but the weathered crown of the head, its laminae cut by
     * erosion into faint concentric rings (as the eroded tops of fossil domes and columns show them), pale and pitted.
     */
    static int[] fossilStromatoliteTop() {
        long seed = 0x464F5354L;
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                double n = TextureGen.fbm(seed, x, y, 3, 2, 1), fine = TextureGen.unit(seed, x, y, 2);
                double r = Math.hypot(x + 0.5 - 8, y + 0.5 - 8) + 1.2 * (n - 0.5);
                double ring = Math.pow(0.5 + 0.5 * Math.cos(2 * Math.PI * r / 2.3), 3);
                int pale = VolcanicArt.blend(0xdcd6c6, 0xc6beaa, n);
                int col = VolcanicArt.blend(pale, 0xaca088, 0.45 * ring);
                if (fine > 0.96) col = VolcanicArt.blend(col, 0x8a8070, 0.5); // pits
                else if (fine < 0.02) col = VolcanicArt.blend(col, 0xeeeae0, 0.6);
                px[y * 16 + x] = col;
            }
        }
        return px;
    }

    private static int alpha(int rgb, int a) {
        return a << 24 | (rgb & 0xFFFFFF);
    }
}
