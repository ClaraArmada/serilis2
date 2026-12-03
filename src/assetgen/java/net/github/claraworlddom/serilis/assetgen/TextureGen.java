package net.github.claraworlddom.serilis.assetgen;

import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.geology.SandType;
import net.github.claraworlddom.serilis.common.world.geology.SoilType;

import java.awt.image.BufferedImage;
import java.util.*;

/**
 * Procedural 16x16 textures for rocks, gravels, soils and sands, drawn from each material's petrology.
 * <ul>
 *     <li>Every pattern is periodic on the tile, so a texture tiles with itself.</li>
 *     <li>Each material gets a set of variants: a master texture, and variants that re-generate only the interior and
 *     blend back to the master across a dithered band at the edges. Any two variants side by side meet exactly as the
 *     master meets itself, so they can be mixed at random without seams. A set shares one palette.</li>
 *     <li>Repetition is fought at the source: the fine texture is high-passed (no blotch bigger than a few pixels
 *     becomes a landmark that repeats every 16 pixels), and salient features (crystals of rare minerals, specks,
 *     pebbles) are spread out with blue-noise placement instead of clumping by chance.</li>
 *     <li>Colours are quantised to a few shades, and small pixel clumps are lit from the top-left, like vanilla's.</li>
 * </ul>
 */
final class TextureGen {
    static final int N = 16;
    static final int VARIANTS = 4;
    /** Strength of the clump relief, in shade steps. */
    static final double RELIEF = 0.8;
    /** Most colours in one material's texture set (vanilla stones use 4-10). */
    static final int MAX_COLOURS = 8;
    /** How much of the fine texture's local mean is removed (0 = none, 1 = pure high-pass). */
    static final double HIGH_PASS = 0.75;
    /** Variants equal the master within this many pixels of an edge, then fade to their own detail over EDGE_FADE. */
    static final double EDGE_BAND = 0.5, EDGE_FADE = 2;

    private TextureGen() {
    }

    // ---------------------------------------------------------------- material descriptions

    enum Fabric {
        /** visible interlocking crystals (intrusive igneous, marble, quartzite, rock salt) */
        CRYSTALLINE,
        /** fine-grained groundmass, optional phenocrysts and vesicles (extrusive igneous, chert; tops of beds) */
        APHANITIC,
        /** horizontal beds / laminae (sedimentary) */
        BEDDED,
        /** wavy aligned bands or mica sheen (metamorphic, flow-banded lava) */
        FOLIATED,
        /** rounded pebbles in a matrix (conglomerate) */
        CLASTIC,
        /** loose, closely packed pebbles with dark gaps (gravel) */
        GRAVEL,
        /** broken, roughly fitted stones with dark joints (cobblestone) */
        COBBLE,
        /** loose fine grains (soil, sand) */
        GRANULAR
    }

    /** A mineral phase: colour and how much of the material it makes up. */
    record Phase(int rgb, double fraction) {
    }

    /**
     * @param grain    crystal / grain size in pixels (about 1 fine, 3+ coarse)
     * @param contrast shade step size (brightness of one step): the overall subtlety
     * @param layer    bed / band thickness in pixels (bedded, foliated)
     * @param wave     waviness of layers in pixels
     * @param specks   fraction of pixels that are phenocrysts / fossils / glints / vesicles / clasts
     * @param speckRgb their colour (pebbles: unused)
     * @param veins    strength of thin veins
     */
    record Recipe(Fabric fabric, List<Phase> phases, double grain, double contrast, double layer, double wave,
                  double specks, int speckRgb, double veins) {
        Recipe with(Fabric fabric, double contrastScale) {
            return new Recipe(fabric, phases, grain, contrast * contrastScale, layer, wave, specks, speckRgb, veins);
        }
    }

    static Phase ph(int rgb, double f) {
        return new Phase(rgb, f);
    }

    static Recipe recipe(Fabric fabric, double grain, double contrast, double layer, double wave, double specks,
                         int speckRgb, double veins, Phase... phases) {
        return new Recipe(fabric, List.of(phases), grain, contrast, layer, wave, specks, speckRgb, veins);
    }

    /** Side texture recipe of each rock. The switch is exhaustive: a new rock type won't compile without one. */
    static Recipe rock(RockType rock) {
        return switch (rock) {
            // sedimentary: horizontal beds, fine grains
            case LIMESTONE -> recipe(Fabric.BEDDED, 1, 7, 5, 0.6, 0.02, 0xBDB59E, 0, ph(0xA9A495, 1));
            case CHALK -> recipe(Fabric.BEDDED, 1, 5.5, 8, 0.5, 0, 0, 0, ph(0xE2DFD4, 0.8), ph(0xD9D5C9, 0.2));
            case DOLOMITE -> recipe(Fabric.BEDDED, 1.5, 7, 6, 0.5, 0, 0, 0, ph(0xC2AE9A, 0.8), ph(0xB09C8A, 0.2));
            case SANDSTONE -> recipe(Fabric.BEDDED, 1, 9, 4, 1.2, 0, 0, 0, ph(0xC9A574, 0.75), ph(0xB88F5E, 0.25));
            case SHALE -> recipe(Fabric.BEDDED, 1, 8, 2, 0.3, 0, 0, 0, ph(0x5E5D5A, 0.6), ph(0x6E6B64, 0.4));
            case CLAYSTONE -> recipe(Fabric.BEDDED, 1.5, 7, 7, 0.8, 0.015, 0x9C8A74, 0, ph(0x8C7563, 0.55), ph(0x7E6B5C, 0.3), ph(0x94806A, 0.15));
            case CHERT -> recipe(Fabric.APHANITIC, 3, 8, 0, 0, 0, 0, 0, ph(0x7A6F64, 0.6), ph(0x8A7F70, 0.4));
            case CONGLOMERATE -> recipe(Fabric.CLASTIC, 1, 6, 0, 0, 0.5, 0, 0, ph(0x9A8C76, 1));
            case ROCK_SALT -> recipe(Fabric.CRYSTALLINE, 3, 6, 0, 0, 0, 0, 0, ph(0xE2CFC6, 0.6), ph(0xD6C2B9, 0.3), ph(0xEADDD6, 0.1));
            case COAL -> recipe(Fabric.BEDDED, 1, 8, 3, 0.2, 0.025, 0x4C4C55, 0, ph(0x26252C, 1));
            case ANTHRACITE -> recipe(Fabric.FOLIATED, 1, 6, 2, 0.4, 0.08, 0x666876, 0, ph(0x202229, 1));
            case GRAPHITE -> recipe(Fabric.FOLIATED, 1, 7, 2, 0.6, 0.12, 0x777B82, 0, ph(0x3D4148, 1));
            case AMPHIBOLITE -> recipe(Fabric.FOLIATED, 1, 7, 3, 1.2, 0.04, 0x858D82, 0,
                    ph(0x37473F, 0.65), ph(0x566159, 0.35));
            // metamorphic: foliation or recrystallised grains
            case SLATE -> recipe(Fabric.FOLIATED, 1, 6, 2, 0.4, 0, 0, 0, ph(0x4E545C, 0.7), ph(0x464B53, 0.3));
            case PHYLLITE -> recipe(Fabric.FOLIATED, 1, 7, 2, 1.2, 0.06, 0x8C9294, 0, ph(0x6A6F68, 0.7), ph(0x5D625C, 0.3));
            case SCHIST -> recipe(Fabric.FOLIATED, 1, 8, 3, 1.8, 0.1, 0xB4B3A8, 0, ph(0x7A746A, 0.5), ph(0x635E57, 0.3), ph(0x938C80, 0.2));
            case GNEISS -> recipe(Fabric.FOLIATED, 2, 5, 2.67, 1.6, 0, 0, 0, ph(0xB0A69B, 0.5), ph(0x857E77, 0.3), ph(0xB89A8C, 0.2));
            case MARBLE -> recipe(Fabric.CRYSTALLINE, 1.5, 5, 0, 0, 0, 0, 0.5, ph(0xE6E3DE, 0.85), ph(0xD8D4CE, 0.15));
            case QUARTZITE -> recipe(Fabric.CRYSTALLINE, 1.5, 6, 0, 0, 0, 0, 0.2, ph(0xD9CEC2, 0.7), ph(0xC9BBAE, 0.3));
            // intrusive igneous: visible crystals (feldspar first: the big ones)
            case GRANITE -> recipe(Fabric.CRYSTALLINE, 1.7, 4.5, 0, 0, 0, 0, 0, ph(0xBFA092, 0.45), ph(0xADA8A2, 0.3), ph(0x857C76, 0.13), ph(0xCFC5BD, 0.12));
            case DIORITE -> recipe(Fabric.CRYSTALLINE, 1.7, 4, 0, 0, 0, 0, 0, ph(0xC9C5BE, 0.55), ph(0x8A8680, 0.28), ph(0xA19D97, 0.17));
            case GABBRO -> recipe(Fabric.CRYSTALLINE, 1.8, 5, 0, 0, 0, 0, 0, ph(0x3E4244, 0.55), ph(0x585C5E, 0.33), ph(0x38443C, 0.12));
            // extrusive igneous: fine groundmass
            case BASALT -> recipe(Fabric.APHANITIC, 1, 6, 0, 0, 0.012, 0x2E2F33, 0, ph(0x45474A, 1));
            case ANDESITE -> recipe(Fabric.APHANITIC, 1, 7, 0, 0, 0.03, 0x9C9A94, 0, ph(0x7C7B78, 1));
            case DACITE -> recipe(Fabric.APHANITIC, 1, 7, 0, 0, 0.05, 0xBDB8AF, 0, ph(0x9E9A94, 1));
            case RHYOLITE -> recipe(Fabric.FOLIATED, 1, 6, 3, 2.5, 0.03, 0xDDD2C6, 0, ph(0xBFA095, 0.6), ph(0xB09086, 0.4));
            case PORPHYRY_COPPER -> recipe(Fabric.CRYSTALLINE, 2, 7, 0, 0, 0.12, 0x699785, 0.6,
                    ph(0xA89381, 0.65), ph(0xAC7449, 0.2), ph(0x657D68, 0.15));
            case BANDED_IRON -> recipe(Fabric.BEDDED, 1, 11, 2, 0.35, 0.03, 0xAAA29B, 0,
                    ph(0x914F3E, 0.55), ph(0x49494B, 0.45));
            // blue-green serpentinised groundmass full of rounded fragments (olivine, garnet, mantle xenoliths)
            case KIMBERLITE -> recipe(Fabric.CLASTIC, 1, 7, 0, 0, 0.35, 0, 0, ph(0x4E6A66, 0.7), ph(0x3C5552, 0.3));
            // giant crystals: pink feldspar, milky quartz, books of mica, the odd green beryl
            case PEGMATITE -> recipe(Fabric.CRYSTALLINE, 3.5, 6, 0, 0, 0.04, 0x5FA58A, 0,
                    ph(0xD9A08E, 0.45), ph(0xE6E2DC, 0.35), ph(0x5A534C, 0.12), ph(0xC7B9A6, 0.08));
            // garnet (red-brown) and pyroxene (green) with patches of magnetite
            case SKARN -> recipe(Fabric.CRYSTALLINE, 2, 8, 0, 0, 0.1, 0x2A2A2E, 0.3,
                    ph(0x8C4A3A, 0.4), ph(0x5D7350, 0.4), ph(0xB0A48C, 0.2));
            // brassy pyrite and dull grey-black sulfides
            case MASSIVE_SULFIDE -> recipe(Fabric.CRYSTALLINE, 1.5, 9, 0, 0, 0.2, 0xD8C060, 0,
                    ph(0x5A564E, 0.6), ph(0x8A7A4A, 0.25), ph(0x3A3836, 0.15));
        };
    }

    /**
     * The top of a layered rock: a bedding plane shows no beds, just the mottled grain (with its fossils or specks);
     * a foliation plane shows a faint lineation and more mica sheen.
     */
    static Recipe rockTop(RockType rock) {
        Recipe side = rock(rock);
        return switch (side.fabric) {
            case BEDDED -> new Recipe(Fabric.APHANITIC, side.phases, Math.max(1.5, side.grain), side.contrast * 0.85, 0, 0,
                    side.specks, side.speckRgb, 0);
            case FOLIATED -> new Recipe(Fabric.FOLIATED, side.phases, side.grain, side.contrast * 0.8, side.layer * 2.5,
                    side.wave * 1.5, side.specks * 1.6, side.speckRgb, 0);
            default -> side;
        };
    }

    /** Gravel of a rock: pebbles of that rock (and a few strays), packed with dark gaps. */
    static Recipe gravel(RockType rock) {
        Recipe r = rock(rock);
        return new Recipe(Fabric.GRAVEL, r.phases, 1, Math.max(r.contrast, 6) * 1.6, 0, 0, 0.6, 0, 0);
    }

    /** Cobblestone of a rock (for rocks too light for vanilla's tinted cobblestone): broken stones with dark joints. */
    static Recipe cobble(RockType rock) {
        Recipe r = rock(rock);
        return new Recipe(Fabric.COBBLE, r.phases, 1, Math.max(r.contrast, 6) * 1.5, 0, 0, 0, 0, 0);
    }

    static Recipe sand(SandType sand) {
        return switch (sand) {
            case YELLOW -> recipe(Fabric.GRANULAR, 1, 7, 0, 0, 0.05, 0xB8AE80, 0, ph(0xD9CFA0, 1));
            case RED -> recipe(Fabric.GRANULAR, 1, 7, 0, 0, 0.05, 0x9E5524, 0, ph(0xBA6A2E, 1));
            case WHITE -> recipe(Fabric.GRANULAR, 1, 5, 0, 0, 0.04, 0xA9A49A, 0, ph(0xE4DFD2, 1));
            case BROWN -> recipe(Fabric.GRANULAR, 1, 7, 0, 0, 0.06, 0x6E5C46, 0, ph(0xA88C67, 1));
            case BLACK -> recipe(Fabric.GRANULAR, 1, 6, 0, 0, 0.05, 0x7A786F, 0, ph(0x3E3D40, 1));
            case PINK -> recipe(Fabric.GRANULAR, 1, 6, 0, 0, 0.06, 0x8E8682, 0, ph(0xD6B0A4, 1));
            case GREEN -> recipe(Fabric.GRANULAR, 1, 6, 0, 0, 0.06, 0x4F5544, 0, ph(0x878C72, 1));
            case GREY -> recipe(Fabric.GRANULAR, 1, 6, 0, 0, 0.05, 0x6A6862, 0, ph(0x9E9C95, 1));
        };
    }

    /** Soils: fine, low-contrast grains like the hand-made soil textures, with a feature for some. */
    static Recipe soil(SoilType soil) {
        return switch (soil) {
            case CLAY -> recipe(Fabric.GRANULAR, 1, 4, 0, 0, 0, 0, 0, ph(0xA4A8B2, 1));
            case RED_CLAY -> recipe(Fabric.GRANULAR, 1, 4, 0, 0, 0, 0, 0, ph(0x8E6A62, 1));
            case SANDY_CLAY -> recipe(Fabric.GRANULAR, 1, 6, 0, 0, 0.04, 0xA59A7C, 0, ph(0x8A8268, 1));
            case SANDY_CLAY_LOAM -> recipe(Fabric.GRANULAR, 1, 5, 0, 0, 0.04, 0x8C7C66, 0, ph(0x645648, 1));
            case SANDY_LOAM -> recipe(Fabric.GRANULAR, 1, 4, 0, 0, 0.04, 0x6E6252, 0, ph(0x4A423A, 1));
            case LOAMY_SAND -> recipe(Fabric.GRANULAR, 1, 6, 0, 0, 0.05, 0xA08060, 0, ph(0x7E6048, 1));
            case SILT -> recipe(Fabric.GRANULAR, 1, 5, 0, 0, 0, 0, 0, ph(0x858078, 1));
            case SILTY_LOAM -> recipe(Fabric.GRANULAR, 1, 5, 0, 0, 0, 0, 0, ph(0x7A665E, 1));
            case SILTY_CLAY_LOAM -> recipe(Fabric.GRANULAR, 1, 4.5, 0, 0, 0, 0, 0, ph(0x787266, 1));
            case SILTY_CLAY -> recipe(Fabric.GRANULAR, 1, 4.5, 0, 0, 0, 0, 0, ph(0x8A7E80, 1));
            case CLAY_LOAM -> recipe(Fabric.GRANULAR, 1, 3.5, 0, 0, 0, 0, 0, ph(0x6E6C6A, 1));
            case LOAM -> recipe(Fabric.GRANULAR, 1, 4, 0, 0, 0, 0, 0, ph(0x2C2622, 1));
            // frozen ground: grey-brown with needles of ground ice
            case PERMAFROST -> recipe(Fabric.GRANULAR, 1, 4.5, 0, 0, 0.05, 0xB4C6D0, 0, ph(0x6B6157, 0.7), ph(0x5E564E, 0.3));
            // pale, with lumps of chalk
            case CHALKY_SOIL -> recipe(Fabric.GRANULAR, 1, 5, 0, 0, 0.07, 0xE0DCCE, 0, ph(0xB3AA96, 0.7), ph(0xA59C88, 0.3));
            case PEAT -> recipe(Fabric.GRANULAR, 1, 3.5, 0, 0, 0.03, 0x3A2E22, 0, ph(0x1E1A16, 1));
            case VOLCANIC_SOIL -> recipe(Fabric.GRANULAR, 1, 3, 0, 0, 0.03, 0x4A403A, 0, ph(0x2A2420, 1));
        };
    }

    // ---------------------------------------------------------------- public entry points

    static int[][] rockSides(RockType rock) {
        return generateSet(rock(rock), "rock/" + rock.id());
    }

    static int[][] rockTops(RockType rock) {
        return generateSet(rockTop(rock), "top/" + rock.id());
    }

    static int[][] gravelSet(RockType rock) {
        return generateSet(gravel(rock), "gravel/" + rock.id());
    }

    static int[][] cobbleSet(RockType rock) {
        return generateSet(cobble(rock), "cobble/" + rock.id());
    }

    static int[][] sandSet(SandType sand) {
        return generateSet(sand(sand), "sand/" + sand.id());
    }

    static int[][] soilSet(SoilType soil) {
        return generateSet(soil(soil), "soil/" + soil.id());
    }

    /**
     * A loose-rock item sprite: the hand-drawn template's shape and shading, recoloured with the rock's palette by
     * matching brightness ranks (the template's darkest pixels get the rock's darkest colours, and so on).
     */
    static BufferedImage rockItem(BufferedImage template, int[] rockPixels) {
        int w = template.getWidth(), h = template.getHeight();
        List<Integer> opaque = new ArrayList<>();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if ((template.getRGB(x, y) >>> 24) > 0) opaque.add(y * w + x);
        Integer[] byTemplate = opaque.toArray(new Integer[0]);
        Arrays.sort(byTemplate, Comparator.comparingDouble(i -> lum(template.getRGB(i % w, i / w))));
        int[] palette = rockPixels.clone();
        Integer[] sorted = Arrays.stream(palette).boxed().sorted(Comparator.comparingDouble(TextureGen::lum)).toArray(Integer[]::new);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int k = 0; k < byTemplate.length; k++) {
            int i = byTemplate[k];
            // keep the template's outline darker than any rock colour, as drawn
            double q = byTemplate.length > 1 ? k / (double) (byTemplate.length - 1) : 0.5;
            int colour = sorted[(int) Math.round(q * (sorted.length - 1))];
            int alpha = template.getRGB(i % w, i / w) >>> 24;
            out.setRGB(i % w, i / w, (alpha << 24) | colour);
        }
        return out;
    }

    // ---------------------------------------------------------------- periodic noise on the tile

    static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    static double unit(long seed, int x, int y, int salt) {
        return (mix(seed ^ mix(x * 0x9E3779B97F4A7C15L ^ mix(y * 0xD1B54A32D192ED03L + salt))) >>> 11) * 0x1.0p-53;
    }

    /** Smooth value noise with lattice period {@code cells} across the tile (cells divides 16): tiles seamlessly. */
    static double noise(long seed, double x, double y, int cells, int salt) {
        double s = cells / (double) N;
        double gx = x * s, gy = y * s;
        int x0 = (int) Math.floor(gx), y0 = (int) Math.floor(gy);
        double fx = gx - x0, fy = gy - y0;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        double a = unit(seed, Math.floorMod(x0, cells), Math.floorMod(y0, cells), salt);
        double b = unit(seed, Math.floorMod(x0 + 1, cells), Math.floorMod(y0, cells), salt);
        double c = unit(seed, Math.floorMod(x0, cells), Math.floorMod(y0 + 1, cells), salt);
        double d = unit(seed, Math.floorMod(x0 + 1, cells), Math.floorMod(y0 + 1, cells), salt);
        return lerp(fy, lerp(fx, a, b), lerp(fx, c, d));
    }

    static double fbm(long seed, double x, double y, int cells, int octaves, int salt) {
        double sum = 0, norm = 0, amp = 1;
        for (int i = 0; i < octaves && cells <= N; i++) {
            sum += amp * noise(seed, x, y, cells, salt + i * 31);
            norm += amp;
            amp *= 0.5;
            cells *= 2;
        }
        return sum / norm;
    }

    static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }

    static double torusDist2(double ax, double ay, double bx, double by) {
        double dx = Math.abs(ax - bx), dy = Math.abs(ay - by);
        dx = Math.min(dx, N - dx);
        dy = Math.min(dy, N - dy);
        return dx * dx + dy * dy;
    }

    static double wrapDist(double d) {
        d = ((d % N) + N) % N;
        return d > N / 2.0 ? d - N : d;
    }

    /**
     * Blue-noise points on the tile (best-candidate sampling): each new point is the candidate farthest from all
     * points so far, so features never clump into a memorable cluster.
     */
    static List<double[]> blueNoise(Random rnd, int count) {
        List<double[]> points = new ArrayList<>();
        for (int k = 0; k < count; k++) {
            double[] best = null;
            double bestD = -1;
            for (int c = 0; c < 12; c++) {
                double[] p = {rnd.nextDouble() * N, rnd.nextDouble() * N};
                double d = 1e9;
                for (double[] q : points) d = Math.min(d, torusDist2(p[0], p[1], q[0], q[1]));
                if (d > bestD) {
                    bestD = d;
                    best = p;
                }
            }
            points.add(best);
        }
        return points;
    }

    // ---------------------------------------------------------------- generation

    /**
     * Every variant of a material, with one palette shared by the whole set. Variant 0 is the master texture; the
     * others re-generate only the interior and blend back to the master across a dithered band near the edges.
     */
    static int[][] generateSet(Recipe r, String key) {
        long structure = mix(key.hashCode() * 0x9E3779B97F4A7C15L);
        int[] master = generate(r, structure, structure);
        int[][] raw = new int[VARIANTS][];
        raw[0] = master;
        for (int v = 1; v < VARIANTS; v++) {
            int[] own = generate(r, structure, mix(structure + 0x632BE59BD9B4E019L * (v + 1)));
            raw[v] = new int[N * N];
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                int edge = Math.min(Math.min(x, N - 1 - x), Math.min(y, N - 1 - y));
                double t = Math.clamp((edge - EDGE_BAND + 0.5) / EDGE_FADE, 0, 1);
                boolean interior = unit(structure + v, x, y, 90) < t;
                raw[v][y * N + x] = interior ? own[y * N + x] : master[y * N + x];
            }
        }
        return reducePalette(raw, MAX_COLOURS);
    }

    /**
     * One texture. {@code structure} seeds what must line up across neighbouring blocks (beds, bands, veins);
     * {@code seed} seeds everything else.
     */
    static int[] generate(Recipe r, long structure, long seed) {
        int[] phase = new int[N * N];
        double[] fine = new double[N * N];      // fine texture, high-passed
        double[] layered = new double[N * N];   // bed / band tone, kept as is
        int[] special = new int[N * N];         // 0 none, 1 speck, 2 glint, 3 shadow, 10+ pebble colour
        int[] pebbleColour = null;

        switch (r.fabric) {
            case CRYSTALLINE -> crystals(r, seed, phase, fine);
            case APHANITIC -> {
                for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                    double v = fbm(seed, x, y, (int) Math.max(2, 16 / Math.max(1, r.grain * 2)), 3, 1);
                    // mineral choice at grain scale: tile-sized blobs would be the landmark that repeats
                    phase[y * N + x] = pick(r, 0.6 * fbm(seed, x, y, 8, 2, 2) + 0.4 * unit(seed, x, y, 4));
                    fine[y * N + x] = (v - 0.5) * 2.4 + (unit(seed, x, y, 3) - 0.5) * 1.2;
                }
                specks(r, seed, special, 1);
            }
            case BEDDED -> {
                // a whole number of beds per tile, so they continue into the next block
                int beds = (int) Math.max(1, Math.round(N / r.layer));
                double layer = N / (double) beds;
                for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                    double wave = r.wave * (noise(structure, x, 0, 4, 5) - 0.5) * 2;
                    double bedPos = (y + wave) / layer;
                    int bed = (int) Math.floor(bedPos);
                    double bedTone = unit(structure, 0, Math.floorMod(bed, beds), 6) - 0.5;
                    double parting = bedPos - bed < 1 / layer ? -0.8 : 0;
                    phase[y * N + x] = pick(r, unit(seed, x / 2, y, 8) * 0.6 + (bedTone + 0.5) * 0.4);
                    layered[y * N + x] = bedTone * 1.6 + parting;
                    fine[y * N + x] = (unit(seed, x, y, 7) - 0.5) * (r.grain > 1 ? 1.4 : 1.0) + (fbm(seed, x, y, 8, 2, 9) - 0.5) * 1.2;
                }
                specks(r, seed, special, 1);
            }
            case FOLIATED -> {
                int bands = (int) Math.max(1, Math.round(N / r.layer));
                double layer = N / (double) bands;
                for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                    // periodic waviness: mostly along x, a little along y
                    double wave = r.wave * ((fbm(structure, x, 0, 4, 2, 10) - 0.5) * 2 + (noise(structure, x, y, 2, 16) - 0.5) * 0.6);
                    double pos = (y + wave) / layer;
                    int band = (int) Math.floor(pos);
                    double t = unit(structure, 0, Math.floorMod(band, bands), 11);
                    // band edges are ragged: grains of one band poke into the next
                    double ragged = (noise(structure, x * 0.5, y * 2, 8, 12) - 0.5) * 0.3 + (unit(seed, x, y, 13) - 0.5) * 0.12;
                    phase[y * N + x] = pick(r, Math.clamp(t * 0.8 + 0.1 + ragged, 0, 0.999));
                    // elongated grains along the foliation
                    fine[y * N + x] = (noise(seed, x * 0.5, y * 2, 8, 14) - 0.5) * 1.6 + (unit(seed, x, y, 15) - 0.5) * 0.8;
                }
                specks(r, seed, special, 2); // mica glints
            }
            case CLASTIC -> pebbleColour = clasts(r, seed, fine, special, false);
            case GRAVEL -> pebbleColour = pebbles(r, seed, fine, special);
            case COBBLE -> pebbleColour = cobbles(r, seed, fine, special);
            case GRANULAR -> {
                for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                    phase[y * N + x] = pick(r, unit(seed, x, y, 80));
                    fine[y * N + x] = (unit(seed, x, y, 81) - 0.5) * 2.2;
                }
                specks(r, seed, special, 1);
            }
        }
        if (r.veins > 0) veins(r, structure, special);

        // relief: small clumps lit from the top-left, the signature of vanilla textures
        double relief = r.fabric == Fabric.GRANULAR ? RELIEF * 0.6 : r.fabric == Fabric.GRAVEL || r.fabric == Fabric.COBBLE ? 0 : RELIEF;
        if (relief > 0) {
            double[] height = new double[N * N];
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                height[y * N + x] = fbm(seed, x, y, 8, 2, 70) + 0.35 * unit(seed, x, y, 71);
            }
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                double upLeft = height[Math.floorMod(y - 1, N) * N + Math.floorMod(x - 1, N)];
                fine[y * N + x] += Math.clamp((height[y * N + x] - upLeft) * 6, -1.2, 1.2) * relief;
            }
        }
        if (r.fabric != Fabric.GRAVEL && r.fabric != Fabric.CLASTIC && r.fabric != Fabric.COBBLE) highPass(fine);

        int[] out = new int[N * N];
        for (int i = 0; i < N * N; i++) {
            int base = r.phases.get(phase[i]).rgb;
            int step = (int) Math.round(Math.clamp(fine[i] + layered[i], -2, 2));
            int rgb = shift(base, step * r.contrast);
            if (special[i] == 1) {
                // loose grains are faint: a speck in sand or soil is one grain among many
                int speck = r.fabric == Fabric.GRANULAR ? blend(r.speckRgb, base, 0.5) : r.speckRgb;
                rgb = shift(speck, (unit(seed, i, 0, 20) - 0.5) * r.contrast);
            }
            if (special[i] == 2) rgb = shift(base, 2.2 * r.contrast);
            if (special[i] == 3) rgb = shift(base, -2 * r.contrast);
            if (special[i] == 4) rgb = shift(r.phases.get(0).rgb, -2.2 * r.contrast); // gravel gaps
            if (special[i] >= 10) rgb = shift(pebbleColour[special[i] - 10], Math.round(Math.clamp(fine[i], -1, 1)) * r.contrast
                    * (r.fabric == Fabric.GRAVEL ? 0.55 : r.fabric == Fabric.COBBLE ? 1.0 : 0.7));
            out[i] = rgb;
        }
        return out;
    }

    /** Removes most of each pixel's 5x5 neighbourhood mean (periodic), leaving clumps but no blotches. */
    static void highPass(double[] v) {
        double[] mean = new double[N * N];
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
            double sum = 0;
            for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
                sum += v[Math.floorMod(y + dy, N) * N + Math.floorMod(x + dx, N)];
            }
            mean[y * N + x] = sum / 25;
        }
        for (int i = 0; i < N * N; i++) v[i] -= HIGH_PASS * mean[i];
    }

    static int pick(Recipe r, double t) {
        double acc = 0;
        for (int i = 0; i < r.phases.size(); i++) {
            acc += r.phases.get(i).fraction;
            if (t < acc) return i;
        }
        return r.phases.size() - 1;
    }

    /**
     * Crystals: a power diagram over blue-noise sites, so crystal sizes vary (the most common mineral, listed first,
     * grows the largest crystals, as feldspar does in granite) and no grid shows. Minerals are dealt out in exact
     * proportions, rarest first, each crystal of a rare mineral placed as far as possible from the others of its
     * kind: dark mica is evenly sprinkled instead of forming a cluster the eye catches every 16 pixels.
     */
    static void crystals(Recipe r, long seed, int[] phase, double[] fine) {
        Random rnd = new Random(seed);
        int count = Math.max(4, (int) Math.round(N * N / (r.grain * r.grain)));
        List<double[]> sites = blueNoise(rnd, count);
        int[] mineral = new int[count];
        Arrays.fill(mineral, -1);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < r.phases.size(); i++) order.add(i);
        order.sort(Comparator.comparingDouble(i -> r.phases.get(i).fraction));
        for (int oi = 0; oi < order.size() - 1; oi++) {
            int m = order.get(oi);
            int want = (int) Math.round(r.phases.get(m).fraction * count);
            List<Integer> chosen = new ArrayList<>();
            for (int k = 0; k < want; k++) {
                int best = -1;
                double bestD = -1;
                for (int c = 0; c < count; c++) {
                    if (mineral[c] >= 0) continue;
                    double d = 1e3;
                    for (int q : chosen) d = Math.min(d, torusDist2(sites.get(c)[0], sites.get(c)[1], sites.get(q)[0], sites.get(q)[1]));
                    d += rnd.nextDouble() * r.grain * r.grain * 2.5; // jitter, so it isn't a perfect lattice
                    if (d > bestD) {
                        bestD = d;
                        best = c;
                    }
                }
                if (best < 0) break;
                mineral[best] = m;
                chosen.add(best);
            }
        }
        for (int c = 0; c < count; c++) if (mineral[c] < 0) mineral[c] = order.get(order.size() - 1);
        double[] weight = new double[count];
        for (int c = 0; c < count; c++) {
            double size = mineral[c] == 0 ? 1.4 : 0.8;
            weight[c] = rnd.nextDouble() * 0.6 * r.grain * r.grain * size;
        }
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
            double best = 1e9, second = 1e9;
            int bc = 0;
            for (int c = 0; c < count; c++) {
                double d = torusDist2(x + 0.5, y + 0.5, sites.get(c)[0], sites.get(c)[1]) - weight[c];
                if (d < best) {
                    second = best;
                    best = d;
                    bc = c;
                } else if (d < second) second = d;
            }
            phase[y * N + x] = mineral[bc];
            double crystalTone = unit(seed, bc, 0, 33) - 0.5;
            double edge = second - best < 1.0 ? -0.5 : 0;
            fine[y * N + x] = crystalTone * 1.6 + edge + (unit(seed, x, y, 34) - 0.5) * 0.4;
        }
    }

    /** Specks at blue-noise positions; some two pixels long (along the layering for glints). */
    static void specks(Recipe r, long seed, int[] special, int kind) {
        if (r.specks <= 0) return;
        Random rnd = new Random(seed ^ kind);
        int count = (int) Math.round(r.specks * N * N * (kind == 2 ? 1 : 0.6));
        for (double[] p : blueNoise(rnd, count)) {
            int x = (int) p[0], y = (int) p[1];
            special[y * N + x] = kind;
            if (r.fabric != Fabric.GRANULAR && rnd.nextDouble() < 0.35) special[y * N + Math.floorMod(x + 1, N)] = kind;
        }
    }

    /** Thin wandering veins (a level line of periodic noise); structural, so they continue across variants. */
    static void veins(Recipe r, long structure, int[] special) {
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
            double v = fbm(structure, x, y, 2, 3, 50);
            if (Math.abs(v - 0.5) < 0.035 * r.veins * 2 && special[y * N + x] == 0) special[y * N + x] = 3;
        }
    }

    /**
     * Gravel the way vanilla's reads: many small pebbles (2-4 pixels) packed edge to edge, a power diagram over
     * blue-noise sites, each pebble its own shade of the rock (light and dark ones side by side, which is what makes
     * gravel look like gravel), lit on its top-left and shaded on its lower right, with thin dark gaps where pebbles
     * meet and a few pebbles of other rocks.
     *
     * @return the colour of each pebble index used in {@code special}
     */
    static int[] pebbles(Recipe r, long seed, double[] fine, int[] special) {
        return stones(r, seed, fine, special, 44, 2.2, 0.9, Math.max(3.4 * r.contrast, 34), 0.1, 0.9);
    }

    /**
     * Cobblestone the way vanilla's reads: a dozen broken stones of the rock, 3-7 pixels across, fitted together with
     * dark joints, each lit on its upper left; their shades vary less than gravel's (one rock, freshly broken).
     */
    static int[] cobbles(Recipe r, long seed, double[] fine, int[] special) {
        return stones(r, seed, fine, special, 15, 5, 2.2, Math.max(2.4 * r.contrast, 24), 0, 1.0);
    }

    /**
     * Stones packed edge to edge: a power diagram over blue-noise sites, each stone its own shade, lit on its top-left
     * and shaded on its lower right, with dark joints where they meet.
     *
     * @param count  number of stones on the tile
     * @param weight largest extra size (power-diagram weight, pixels squared)
     * @param gap    joint width (difference of squared distances)
     * @param spread brightness spread between stones
     * @param strays fraction of stones from other rocks
     * @param edge   how far from a stone's centre (pixels, along the light direction) its lit and shaded rims start
     */
    static int[] stones(Recipe r, long seed, double[] fine, int[] special, int count, double weight, double gap, double spread,
                        double strays, double edge) {
        Random rnd = new Random(seed);
        List<double[]> sites = blueNoise(rnd, count);
        double[] weights = new double[count];
        int[] colours = new int[count];
        for (int k = 0; k < count; k++) {
            weights[k] = rnd.nextDouble() * weight;
            colours[k] = rnd.nextDouble() < strays ? blend(STRAY_COLOURS[rnd.nextInt(STRAY_COLOURS.length)], r.phases.get(0).rgb, 0.55)
                    : shift(r.phases.get(pick(r, rnd.nextDouble())).rgb, (rnd.nextDouble() - 0.5) * spread);
        }
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
            double best = 1e9, second = 1e9;
            int bc = 0;
            for (int c = 0; c < count; c++) {
                double d = torusDist2(x + 0.5, y + 0.5, sites.get(c)[0], sites.get(c)[1]) - weights[c];
                if (d < best) {
                    second = best;
                    best = d;
                    bc = c;
                } else if (d < second) second = d;
            }
            int i = y * N + x;
            // gravel's gaps are broken (loose pebbles touch); cobblestone's joints run all round each stone
            if (second - best < gap && (r.fabric == Fabric.COBBLE || unit(seed, x, y, 61) < 0.75)) {
                special[i] = 4; // gap
                continue;
            }
            special[i] = 10 + bc;
            double dx = wrapDist(x + 0.5 - sites.get(bc)[0]), dy = wrapDist(y + 0.5 - sites.get(bc)[1]);
            double grain = (unit(seed, x, y, 62) - 0.5) * 0.9;
            fine[i] = (dx + dy < -edge ? 1 : dx + dy > edge ? -1 : 0) + (r.fabric == Fabric.COBBLE ? grain : 0);
        }
        return colours;
    }

    /** Stray pebble colours from other rocks, in conglomerate and gravel. */
    static final int[] STRAY_COLOURS = {0x8E8A84, 0xB5A792, 0x6B6660, 0xA88A74, 0xC9C2B6, 0x5E625E, 0x9C7E6A};

    /**
     * Rounded pebbles at blue-noise positions, lit from the top-left with a soft shadow on the lower right.
     * Conglomerate: mostly small pebbles in a sandy matrix, their colours pulled towards the matrix so they don't
     * shout. Gravel: packed pebbles of the parent rock (and a few strays) with dark gaps between them.
     *
     * @return the colour of each pebble index used in {@code special}
     */
    static int[] clasts(Recipe r, long seed, double[] fine, int[] special, boolean gravel) {
        Random rnd = new Random(seed);
        int matrix = r.phases.get(0).rgb;
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
            fine[y * N + x] = (unit(seed, x, y, 60) - 0.5) * 1.4;
            if (gravel) special[y * N + x] = 4;
        }
        int count = gravel ? 30 : (int) Math.round(r.specks * N * N / 5);
        List<double[]> centres = blueNoise(rnd, count);
        int[] colours = new int[count];
        for (int k = 0; k < count; k++) {
            double[] c = centres.get(k);
            double rad = gravel ? 1.3 + rnd.nextDouble() * 0.9
                    : (rnd.nextDouble() < 0.2 ? 1.5 + rnd.nextDouble() * 0.7 : 0.7 + rnd.nextDouble() * 0.6);
            int own;
            if (gravel) {
                own = rnd.nextDouble() < 0.12 ? blend(STRAY_COLOURS[rnd.nextInt(STRAY_COLOURS.length)], r.phases.get(0).rgb, 0.5)
                        : shift(r.phases.get(pick(r, rnd.nextDouble())).rgb, (rnd.nextDouble() - 0.5) * 2 * r.contrast * 0.6);
            } else {
                own = blend(STRAY_COLOURS[rnd.nextInt(STRAY_COLOURS.length)], matrix, 0.55);
            }
            colours[k] = own;
            for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                double dx = wrapDist(x + 0.5 - c[0]), dy = wrapDist(y + 0.5 - c[1]);
                double d2 = dx * dx + dy * dy;
                if (d2 < rad * rad) {
                    if (special[y * N + x] >= 10) continue; // first pebble keeps its pixels
                    special[y * N + x] = 10 + k;
                    fine[y * N + x] = dx + dy < -rad * 0.5 ? 1 : dx + dy > rad * 0.6 ? -1 : 0;
                } else if (!gravel && d2 < (rad + 1) * (rad + 1) && dx + dy > rad * 0.7 && special[y * N + x] == 0) {
                    fine[y * N + x] -= 1; // shadow just outside, lower right
                }
            }
        }
        return colours;
    }

    /** k-means down to {@code k} colours over all variants together, so they share one palette. */
    static int[][] reducePalette(int[][] sets, int k) {
        Map<Integer, Integer> counts = new HashMap<>();
        for (int[] px : sets) for (int p : px) counts.merge(p, 1, Integer::sum);
        if (counts.size() <= k) return sets;
        List<Integer> byCount = new ArrayList<>(counts.keySet());
        byCount.sort((a, b) -> counts.get(b) - counts.get(a) != 0 ? counts.get(b) - counts.get(a) : Integer.compare(a, b));
        double[][] centres = new double[k][];
        centres[0] = rgb(byCount.get(0));
        for (int c = 1; c < k; c++) {
            int best = byCount.get(0);
            double bestD = -1;
            for (int p : byCount) {
                double d = 1e18;
                for (int j = 0; j < c; j++) d = Math.min(d, dist(rgb(p), centres[j]));
                d *= Math.sqrt(counts.get(p));
                if (d > bestD) {
                    bestD = d;
                    best = p;
                }
            }
            centres[c] = rgb(best);
        }
        for (int iter = 0; iter < 12; iter++) {
            double[][] sum = new double[k][3];
            int[] n = new int[k];
            for (int[] px : sets) for (int p : px) {
                double[] c = rgb(p);
                int best = nearest(c, centres);
                n[best]++;
                for (int d = 0; d < 3; d++) sum[best][d] += c[d];
            }
            for (int j = 0; j < k; j++) if (n[j] > 0) for (int d = 0; d < 3; d++) centres[j][d] = sum[j][d] / n[j];
        }
        int[][] out = new int[sets.length][];
        for (int s = 0; s < sets.length; s++) {
            out[s] = new int[sets[s].length];
            for (int i = 0; i < sets[s].length; i++) {
                double[] c = centres[nearest(rgb(sets[s][i]), centres)];
                out[s][i] = ((int) Math.round(c[0]) << 16) | ((int) Math.round(c[1]) << 8) | (int) Math.round(c[2]);
            }
        }
        return out;
    }

    static int nearest(double[] c, double[][] centres) {
        int best = 0;
        for (int j = 1; j < centres.length; j++) if (dist(c, centres[j]) < dist(c, centres[best])) best = j;
        return best;
    }

    static double[] rgb(int p) {
        return new double[]{(p >> 16) & 255, (p >> 8) & 255, p & 255};
    }

    static double dist(double[] a, double[] b) {
        double dr = a[0] - b[0], dg = a[1] - b[1], db = a[2] - b[2];
        return dr * dr + dg * dg + db * db;
    }

    static int blend(int a, int b, double t) {
        int r = (int) Math.round(lerp(t, (a >> 16) & 255, (b >> 16) & 255));
        int g = (int) Math.round(lerp(t, (a >> 8) & 255, (b >> 8) & 255));
        int bl = (int) Math.round(lerp(t, a & 255, b & 255));
        return (r << 16) | (g << 8) | bl;
    }

    static int shift(int rgb, double amount) {
        int r = Math.clamp((int) Math.round(((rgb >> 16) & 255) + amount), 0, 255);
        int g = Math.clamp((int) Math.round(((rgb >> 8) & 255) + amount), 0, 255);
        int b = Math.clamp((int) Math.round((rgb & 255) + amount * 0.95), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    static double lum(int p) {
        return 0.3 * ((p >> 16) & 255) + 0.59 * ((p >> 8) & 255) + 0.11 * (p & 255);
    }

    static BufferedImage image(int[] px) {
        BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < N * N; i++) img.setRGB(i % N, i / N, px[i]);
        return img;
    }
}
