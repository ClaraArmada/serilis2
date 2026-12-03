package net.github.claraworlddom.serilis.client.organisms;

/** How organisms look: colours from their lineage hue, translucency and recent diet (pure maths, no game classes). */
public final class OrganismPalette {
    private OrganismPalette() {
    }

    /**
     * The muted colours of early soft-bodied animals, around the hue circle: the whole genetic hue range maps onto this
     * ring (nothing clamped), so lineages stay as distinguishable as their hues, only quieter. Mostly whitish, beige,
     * pale pink and brown; narrow stretches of orange-red (carotenoids) and olive (algal symbionts).
     */
    private static final float[][] PALETTE = {
            // position on the ring, r, g, b
            {0.00f, 0.90f, 0.88f, 0.82f}, // whitish
            {0.17f, 0.83f, 0.76f, 0.63f}, // beige
            {0.33f, 0.62f, 0.50f, 0.39f}, // brownish
            {0.42f, 0.70f, 0.47f, 0.36f}, // reddish brown
            {0.47f, 0.78f, 0.46f, 0.33f}, // orange-red (narrow)
            {0.54f, 0.82f, 0.62f, 0.56f}, // salmon
            {0.65f, 0.89f, 0.75f, 0.73f}, // pale pink
            {0.78f, 0.86f, 0.80f, 0.74f}, // pinkish cream
            {0.86f, 0.62f, 0.62f, 0.45f}, // olive (narrow)
            {0.92f, 0.78f, 0.77f, 0.64f}, // greyish beige
            {1.00f, 0.90f, 0.88f, 0.82f}, // back to whitish
    };

    /**
     * RGBA8 (little-endian bytes r, g, b, a) of an organism: its lineage hue on the muted ring, a little tinted by recent
     * food (greener on algae, more orange on carotenoid-rich food), with its translucency as transparency. Corpses
     * are grey-brown and duller.
     */
    static int colour(float hue, float translucency, float diet, boolean dead) {
        float h = hue - (float) Math.floor(hue);
        int k = 0;
        while (k < PALETTE.length - 2 && PALETTE[k + 1][0] <= h) k++;
        float[] a = PALETTE[k], b = PALETTE[k + 1];
        float t = (h - a[0]) / (b[0] - a[0]);
        t = t * t * (3 - 2 * t); // smooth between anchors
        float r = a[1] + (b[1] - a[1]) * t, g = a[2] + (b[2] - a[2]) * t, bl = a[3] + (b[3] - a[3]) * t;
        // diet pigment on top of the genetic colour
        float tint = Math.min(Math.abs(diet), 1) * 0.35f;
        if (diet > 0) {
            r += (0.82f - r) * tint;
            g += (0.48f - g) * tint;
            bl += (0.28f - bl) * tint;
        } else if (diet < 0) {
            r += (0.50f - r) * tint;
            g += (0.58f - g) * tint;
            bl += (0.32f - bl) * tint;
        }
        float alpha = 1 - 0.75f * translucency;
        if (dead) {
            float grey = (r + g + bl) / 3;
            r = grey * 0.55f + 0.42f * 0.45f;
            g = grey * 0.5f + 0.36f * 0.45f;
            bl = grey * 0.45f + 0.30f * 0.45f;
            alpha = Math.max(alpha, 0.7f);
        }
        return rgba(r, g, bl, alpha);
    }

    /**
     * As {@link #colour(float, float, float, boolean)}, for any kind of life ({@code look}: the snapshot's look byte, the
     * lineage in the low 4 bits and the pigment gene in the high 4): animals and clusters (lineage 0) as before; the
     * kinds of life in their own colours ({@link #kindColour}). {@code part}: which part (a thallus's holdfast, part 0,
     * is darker); -1 for a one-part body.
     */
    static int colour(float hue, float translucency, float diet, boolean dead, int look, int part) {
        int lineage = look & 15;
        if (lineage == 0) return colour(hue, translucency, diet, dead);
        float[] rgb = kindColour(lineage, ((look >> 4) & 15) / 15f, hue - (float) Math.floor(hue));
        if (part == 0 && lineage <= 3) {
            rgb[0] *= 0.7f;
            rgb[1] *= 0.7f;
            rgb[2] *= 0.7f;
        }
        float alpha = 1 - 0.75f * translucency;
        if (dead) {
            float grey = (rgb[0] + rgb[1] + rgb[2]) / 3;
            return rgba(grey * 0.55f + 0.19f, grey * 0.5f + 0.16f, grey * 0.45f + 0.13f, Math.max(alpha, 0.7f));
        }
        return rgba(rgb[0], rgb[1], rgb[2], alpha);
    }

    static int colour(float hue, float translucency, float diet, boolean dead, int look) {
        return colour(hue, translucency, diet, dead, look, -1);
    }

    /**
     * The colour of a kind of life ({@code Lineage} ordinal 1-7), by its pigment gene (0..1) and its lineage hue:
     * <ul>
     *     <li>macroalgae (1-3) along the real pigment series, chlorophyll green (sea lettuce) through fucoxanthin olive
     *     brown (kelp) to phycoerythrin red (red algae), pulled towards their own group's colour;</li>
     *     <li>sponges (4) in the yellows, oranges, tans and purples real sponges come in, by hue;</li>
     *     <li>choanoflagellate colonies (5) pale and whitish; slime moulds (6) Physarum yellow to Fuligo cream;</li>
     *     <li>lichens (7) grey-green, turning orange with sunscreen pigment (Xanthoria's parietin).</li>
     * </ul>
     */
    static float[] kindColour(int lineage, float pigment, float hue) {
        return switch (lineage) {
            case 1, 2, 3 -> {
                float[] series = pigment < 0.5f ? mix(new float[]{0.30f, 0.58f, 0.22f}, new float[]{0.45f, 0.36f, 0.14f}, pigment * 2)
                        : mix(new float[]{0.45f, 0.36f, 0.14f}, new float[]{0.56f, 0.14f, 0.20f}, (pigment - 0.5f) * 2);
                float[] own = lineage == 1 ? new float[]{0.30f, 0.60f, 0.22f} : lineage == 2 ? new float[]{0.42f, 0.33f, 0.13f} : new float[]{0.55f, 0.16f, 0.22f};
                yield mix(series, own, 0.4f);
            }
            case 4 -> {
                float[][] ring = {{0.88f, 0.72f, 0.25f}, {0.86f, 0.46f, 0.20f}, {0.74f, 0.62f, 0.46f}, {0.52f, 0.32f, 0.48f}, {0.88f, 0.72f, 0.25f}};
                float h = hue * 4;
                int k = Math.min(3, (int) h);
                yield mix(ring[k], ring[k + 1], h - k);
            }
            case 5 -> new float[]{0.90f, 0.88f, 0.80f};
            case 6 -> mix(new float[]{0.95f, 0.80f, 0.18f}, new float[]{0.92f, 0.88f, 0.70f}, hue);
            case 7 -> mix(new float[]{0.60f, 0.66f, 0.52f}, new float[]{0.90f, 0.55f, 0.15f}, pigment);
            default -> new float[]{0.8f, 0.8f, 0.8f};
        };
    }

    private static float[] mix(float[] a, float[] b, float t) {
        t = Math.clamp(t, 0, 1);
        return new float[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    /** The lineage debug view: the hue as a vivid colour, opaque; corpses grey-brown. */
    static int lineageColour(float hue, boolean dead) {
        if (dead) return rgba(0.42f, 0.36f, 0.30f, 1);
        float h = hue * 6, s = 0.55f, v = 0.9f, c = v * s, x = c * (1 - Math.abs(h % 2 - 1)), m = v - c;
        float[] rgb = switch ((int) h % 6) {
            case 0 -> new float[]{c, x, 0};
            case 1 -> new float[]{x, c, 0};
            case 2 -> new float[]{0, c, x};
            case 3 -> new float[]{0, x, c};
            case 4 -> new float[]{x, 0, c};
            default -> new float[]{c, 0, x};
        };
        return rgba(rgb[0] + m, rgb[1] + m, rgb[2] + m, 1);
    }

    static int rgba(float r, float g, float b, float a) {
        int ri = Math.round(Math.clamp(r, 0, 1) * 255), gi = Math.round(Math.clamp(g, 0, 1) * 255), bi = Math.round(Math.clamp(b, 0, 1) * 255),
                ai = Math.round(Math.clamp(a, 0, 1) * 255);
        return Integer.reverseBytes(ri << 24 | gi << 16 | bi << 8 | ai);
    }
}
