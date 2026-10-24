package net.github.claraworlddom.serilis.assetgen;

import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * Placeholder sprites for the tall prairie grasses, drawn in greys like the hand-made switchgrass (the game tints them
 * with the biome's grass colour): blades rising from the bottom of a 16x32 two-block canvas, with each species' seed
 * heads. Meant to be replaced by hand-drawn art; until then the blocks render instead of showing missing textures.
 */
final class GrassArt {
    private static final int W = 16, H = 32;

    enum Species {
        /** big bluestem: tall, with forked "turkey foot" seed heads */
        BLUESTEM(9, 27, 1, 0x7),
        /** blue grama: short, with one-sided "eyelash" seed flags */
        GRAMA(11, 15, 2, 0x5),
        /** fescue: fine, dense, low tufts */
        FESCUE(16, 12, 3, 0x3),
        /** generic prairie grass: medium, plumed tips */
        PRAIRIE_GRASS(10, 21, 4, 0x9);

        final int blades, height, seed, salt;

        Species(int blades, int height, int seed, int salt) {
            this.blades = blades;
            this.height = height;
            this.seed = seed;
            this.salt = salt;
        }
    }

    private GrassArt() {
    }

    /** {bottom, top} block textures. */
    static BufferedImage[] draw(Species species) {
        int[] canvas = new int[W * H]; // 0 = transparent, else a grey level
        Random random = new Random(species.seed * 7919L + species.salt);
        for (int b = 0; b < species.blades; b++) {
            double x = 2 + random.nextDouble() * 12;
            double lean = (random.nextDouble() - 0.5) * 0.5;
            int height = (int) (species.height * (0.6 + 0.4 * random.nextDouble()));
            int grey = 84 + random.nextInt(50);
            for (int t = 0; t < height; t++) {
                double bx = x + lean * t + 0.04 * lean * t * t;
                plot(canvas, (int) Math.round(bx), H - 1 - t, grey - (t * 18 / Math.max(1, height)));
            }
            double tipX = x + lean * height + 0.04 * lean * height * height;
            int tipY = H - 1 - height;
            switch (species) {
                case BLUESTEM -> {
                    // three short prongs splaying from the tip
                    for (int p = -1; p <= 1; p++) for (int k = 1; k <= 3; k++) plot(canvas, (int) Math.round(tipX + p * k * 0.7), tipY - k, 140);
                }
                case GRAMA -> {
                    // a flag of short combs on one side, bent near horizontal
                    for (int k = 0; k < 4; k++) {
                        plot(canvas, (int) Math.round(tipX) + k, tipY - k / 2, 130);
                        plot(canvas, (int) Math.round(tipX) + k, tipY - k / 2 + 1, 150);
                    }
                }
                case PRAIRIE_GRASS -> {
                    for (int k = 0; k < 3; k++) {
                        plot(canvas, (int) Math.round(tipX) - 1, tipY - k, 146);
                        plot(canvas, (int) Math.round(tipX) + 1, tipY - k, 146);
                    }
                }
                case FESCUE -> {
                    plot(canvas, (int) Math.round(tipX), tipY, 150);
                }
            }
        }
        BufferedImage top = new BufferedImage(W, W, BufferedImage.TYPE_INT_ARGB), bottom = new BufferedImage(W, W, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int g = canvas[y * W + x];
                int argb = g == 0 ? 0 : 0xFF000000 | g << 16 | g << 8 | g;
                (y < W ? top : bottom).setRGB(x, y % W, argb);
            }
        }
        return new BufferedImage[]{bottom, top};
    }

    private static void plot(int[] canvas, int x, int y, int grey) {
        if (x >= 0 && x < W && y >= 0 && y < H) canvas[y * W + x] = Math.clamp(grey, 60, 170);
    }
}
