package net.github.claraworlddom.serilis.assetgen;

import java.awt.image.BufferedImage;

/** Simple drawn sprites for debug blocks and tools (they only need to be recognisable). */
final class DebugArt {
    private static final int N = 16;

    /** 5x7 capital letters used on the panels. */
    private static final String[] A = {".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"};
    private static final String[] T = {"#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."};
    private static final String[] W = {"#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"};
    private static final String[] G = {".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".###."};
    private static final String[] C = {".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."};
    private static final String[] H = {"#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"};

    private DebugArt() {
    }

    /** A heat conductor at a colour step (0 cold blue .. 15 hot red, grey between): a plain tile with a faint grid. */
    static BufferedImage conductor(int step) {
        float t = step / 15f;
        int cold = 0x4A68C8, mid = 0x8E8E92, hot = 0xD0503C;
        int a = t < 0.5f ? cold : mid, b = t < 0.5f ? mid : hot;
        float f = t < 0.5f ? t * 2 : (t - 0.5f) * 2;
        int base = 0;
        for (int sh = 0; sh <= 16; sh += 8) {
            int ca = a >> sh & 255, cb = b >> sh & 255;
            base |= Math.round(ca + (cb - ca) * f) << sh;
        }
        BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
            boolean line = x == 0 || y == 0 || x == 8 || y == 8;
            img.setRGB(x, y, 0xFF000000 | TextureGen.shift(base, line ? -18 : 0));
        }
        return img;
    }

    /** A riveted dark frame around a coloured screen showing a letter. */
    static BufferedImage panel(char letter, int colour) {
        BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
            boolean frame = x < 2 || y < 2 || x > 13 || y > 13;
            int rgb = frame ? 0x3A3D42 : TextureGen.shift(colour, -40 + 4 * (y - 2) / 3.0);
            if (frame && (x == 0 || y == 0)) rgb = 0x55595F;   // lit edge
            if (frame && (x == 15 || y == 15)) rgb = 0x24262A; // shaded edge
            if ((x == 1 || x == 14) && (y == 1 || y == 14)) rgb = 0x8A8F96; // rivets
            img.setRGB(x, y, 0xFF000000 | rgb);
        }
        String[] glyph = switch (letter) {
            case 'A' -> A;
            case 'T' -> T;
            case 'W' -> W;
            case 'G' -> G;
            case 'H' -> H;
            default -> C;
        };
        for (int gy = 0; gy < glyph.length; gy++) {
            for (int gx = 0; gx < 5; gx++) {
                if (glyph[gy].charAt(gx) == '#') img.setRGB(5 + gx, 4 + gy, 0xFFF2F4F6);
            }
        }
        return img;
    }

    /** A handheld probe: a dark handle running down-left from a boxed head with a small green screen. */
    static BufferedImage geologyProbe() {
        BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
        // handle: a diagonal from (2,13) to (8,7), two pixels thick
        for (int i = 0; i <= 6; i++) {
            set(img, 2 + i, 13 - i, 0x4A3526);
            set(img, 3 + i, 13 - i, 0x6B4D36);
        }
        // head: a box from (8,2) to (14,8)
        for (int y = 2; y <= 8; y++) for (int x = 8; x <= 14; x++) {
            boolean edge = x == 8 || y == 2 || x == 14 || y == 8;
            set(img, x, y, edge ? 0x2E3136 : 0x6E747C);
        }
        for (int y = 3; y <= 5; y++) for (int x = 9; x <= 13; x++) set(img, x, y, y == 4 && x % 2 == 1 ? 0x9CF0A0 : 0x2F8F4A);
        set(img, 10, 7, 0xD04040);
        set(img, 12, 7, 0xE0C040);
        // sensor tip below the head
        set(img, 13, 9, 0x8A8F96);
        set(img, 14, 10, 0xB8BEC6);
        return img;
    }

    /** The heat probe: a thermometer with a red bulb and a scale, on a dark handle. */
    static BufferedImage heatProbe() {
        BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i <= 5; i++) {
            set(img, 2 + i, 13 - i, 0x3A3F46);
            set(img, 3 + i, 13 - i, 0x5A616A);
        }
        // the glass stem from (8,7) up to (13,2), with the red column inside
        for (int i = 0; i <= 5; i++) {
            set(img, 8 + i, 7 - i, 0xD8E4EC);
            set(img, 9 + i, 7 - i, 0xB0C0CC);
            if (i <= 3) set(img, 8 + i, 6 - i, 0xD03030);
        }
        // the bulb
        for (int y = 6; y <= 9; y++) for (int x = 6; x <= 9; x++) {
            if ((x == 6 || x == 9) && (y == 6 || y == 9)) continue;
            set(img, x, y, (x == 7 && y == 7) ? 0xFF8070 : 0xC02828);
        }
        // scale marks
        set(img, 12, 5, 0x303030);
        set(img, 14, 3, 0x303030);
        return img;
    }

    private static void set(BufferedImage img, int x, int y, int rgb) {
        img.setRGB(x, y, 0xFF000000 | rgb);
    }
}
