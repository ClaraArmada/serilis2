package net.github.claraworlddom.serilis.client.map;

import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;

import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.IntUnaryOperator;

/**
 * Renders debug map tiles from the terrain functions (no client classes, so tests and benchmarks can call it).
 * <p>
 * Colours like the world preview: hillshaded surface materials, deeper water darker. Costs are kept down by sampling
 * at the zoom's resolution, never per block:
 * <ul>
 *     <li>heights: the cheap base height when zoomed out (16+ blocks a pixel, where erosion and rivers are below a
 *     pixel anyway) with the sea from the hydrology's ocean map, else exact columns on a 2-4 pixel lattice, filled in
 *     bilinearly;</li>
 *     <li>surface materials (the costly part: geology and climate, up to a millisecond each at far-apart points) only
 *     on a sparse lattice, their colours blended between: smooth fields instead of point-sampled speckle, with the
 *     hillshade still giving every pixel its relief.</li>
 * </ul>
 * A {@link Quality#DRAFT} tile uses much sparser lattices (about a tenth of the work) so the screen fills quickly; the
 * full tile replaces it.
 */
public final class MapTileRenderer {
    public static final int TILE = 64;
    /** Bumped whenever the picture a tile renders to changes, so cached tiles from older versions are not reused. */
    public static final int VERSION = 2;

    public enum Quality { DRAFT, FULL }

    /** A rendered tile: ARGB pixels, ground heights ({@link Integer#MIN_VALUE} off the map) and water levels. */
    public record Tile(int[] argb, int[] heights, int[] water) {
    }

    private MapTileRenderer() {
    }

    public static Tile render(TerrainSections sections, int lvl, int tx, int tz, IntUnaryOperator materialColour) {
        return render(sections, lvl, tx, tz, materialColour, Quality.FULL, () -> false);
    }

    /** The tile at zoom level {@code lvl} (2^lvl blocks a pixel), or null if {@code cancelled} turned true meanwhile. */
    public static @Nullable Tile render(TerrainSections sections, int lvl, int tx, int tz, IntUnaryOperator materialColour,
                                        Quality quality, BooleanSupplier cancelled) {
        double bpp = (double) (1L << lvl);
        Area area = renderArea(sections, bpp, tx * TILE * bpp, tz * TILE * bpp, materialColour, quality, cancelled);
        return area == null ? null : area.tile();
    }

    /**
     * A rendered area with the surface materials it was coloured from: {@code materials} on a lattice every
     * {@code stride} pixels ({@code side} across), lattice point (i, j) at pixel (i * stride, j * stride); -1 off the
     * map. (For the world creation preview: its legend and what lies under the cursor.)
     */
    public record Area(Tile tile, int[] materials, int stride, int side) {
        /** The material nearest a pixel of the tile (at the map's edge, the nearest lattice point still on it; -1 if none). */
        public int material(int px, int pz) {
            int i = Math.min(side - 1, (px + stride / 2) / stride), j = Math.min(side - 1, (pz + stride / 2) / stride);
            int m = materials[j * side + i];
            if (m >= 0) return m;
            int i0 = Math.min(side - 1, px / stride), j0 = Math.min(side - 1, pz / stride);
            for (int dj = 0; dj <= 1; dj++) for (int di = 0; di <= 1; di++) {
                m = materials[Math.min(side - 1, j0 + dj) * side + Math.min(side - 1, i0 + di)];
                if (m >= 0) return m;
            }
            return -1;
        }
    }

    /**
     * A {@link #TILE}-square area at any scale and origin: pixel (i, j) shows the block at {@code x0 + (i + 0.5) bpp,
     * z0 + (j + 0.5) bpp} (the map's tiles are the power-of-two scales on the tile grid; the world creation preview
     * uses its own scale, centred on the origin). Null if {@code cancelled} turned true meanwhile.
     */
    public static @Nullable Area renderArea(TerrainSections sections, double bpp, double x0, double z0, IntUnaryOperator materialColour,
                                            Quality quality, BooleanSupplier cancelled) {
        var terrain = sections.terrain();
        var shape = terrain.shape();
        var hydrology = terrain.hydrology();
        int sea = terrain.seaLevel();
        double vertical = terrain.verticalScale();
        boolean coarse = bpp >= 16, draft = quality == Quality.DRAFT;
        // (at 4096+ blocks a pixel the base height's features span several pixels: every other one is enough)
        int heightStride = draft ? (coarse ? 4 : 8) : coarse ? (bpp >= 4096 ? 2 : 1) : bpp >= 4 ? 4 : 2;
        int colourStride = draft ? 16 : bpp >= 64 ? 8 : bpp >= 4 ? 4 : 2;
        // relief is exaggerated as the map zooms out, or mountain ranges would vanish into flat colour
        double relief = Math.max(1, Math.sqrt(bpp / 8));
        int n = TILE + 1;
        double[] heights = new double[n * n], water = new double[n * n];
        boolean[] off = new boolean[n * n];
        java.util.Arrays.fill(water, Double.NEGATIVE_INFINITY);
        for (int j = 0; j < n; j += heightStride) {
            if (cancelled.getAsBoolean()) return null;
            for (int i = 0; i < n; i += heightStride) {
                double bx = x0 + (i - 0.5) * bpp, bz = z0 + (j - 0.5) * bpp;
                int cx = shape.canonicalX((int) Math.floor(bx)), cz = (int) Math.floor(bz);
                if (!shape.contains(cx, cz)) {
                    off[j * n + i] = true;
                    continue;
                }
                if (coarse) {
                    // as Hydrology.column: only low ground on the sea side of the shoreline floods (the ocean map is
                    // coarse: a cell on Earth-sized worlds spans ~150 km, and it holds islands and coastal hills too)
                    double h = terrain.baseHeight(cx, cz);
                    double ocean = hydrology != null ? hydrology.oceanWeight(cx, cz) : h < sea - 1 ? 1 : 0;
                    boolean wet = h < sea - 1 && ocean >= 0.5;
                    if (!wet && h < sea - 1 && ocean > 0) h = h + (sea - h) * smooth(ocean / 0.5); // the shore rises to a beach
                    heights[j * n + i] = h;
                    if (wet) water[j * n + i] = sea - 1;
                } else {
                    int[] column = bpp <= 2 ? terrain.lodColumnAt(cx, cz) : terrain.sampleColumn(cx, cz);
                    heights[j * n + i] = column[0];
                    if (column[1] > column[0]) water[j * n + i] = column[1];
                }
            }
        }
        if (heightStride > 1) fill(heights, water, off, n, heightStride);
        int cn = TILE / colourStride + 2;
        int[] colours = new int[cn * cn], materials = new int[cn * cn];
        java.util.Arrays.fill(materials, -1);
        for (int j = 0; j < cn; j++) {
            if (cancelled.getAsBoolean()) return null;
            for (int i = 0; i < cn; i++) {
                double bx = x0 + (i * colourStride + 0.5) * bpp, bz = z0 + (j * colourStride + 0.5) * bpp;
                int cx = shape.canonicalX((int) Math.floor(bx)), cz = (int) Math.floor(bz);
                if (!shape.contains(cx, cz)) continue;
                int li = Math.min(n - 1, i * colourStride + 1), lj = Math.min(n - 1, j * colourStride + 1);
                int h = (int) Math.floor(heights[lj * n + li]);
                double w = water[lj * n + li];
                java.util.function.DoubleBinaryOperator tileHeight = (qx, qz) -> {
                    int ti = Math.clamp((int) Math.round((qx - x0) / bpp + 0.5), 0, n - 1), tj = Math.clamp((int) Math.round((qz - z0) / bpp + 0.5), 0, n - 1);
                    return heights[tj * n + ti];
                };
                int material = sections.mapSurface(cx, cz, h, Double.isInfinite(w) ? Integer.MIN_VALUE : (int) w, tileHeight, Math.max(1, bpp));
                materials[j * cn + i] = material;
                colours[j * cn + i] = materialColour.applyAsInt(material);
            }
        }
        int waterColour = materialColour.applyAsInt(TerrainSections.Material.WATER.id());
        int[] argb = new int[TILE * TILE], tileHeights = new int[TILE * TILE], tileWater = new int[TILE * TILE];
        for (int j = 1; j < n; j++) {
            for (int i = 1; i < n; i++) {
                int k = (j - 1) * TILE + i - 1;
                if (off[j * n + i]) {
                    tileHeights[k] = Integer.MIN_VALUE;
                    continue;
                }
                double h = heights[j * n + i], w = water[j * n + i];
                boolean wet = !Double.isInfinite(w) && w > h;
                tileHeights[k] = (int) Math.floor(h);
                tileWater[k] = wet ? (int) Math.floor(w) : Integer.MIN_VALUE;
                float brightness;
                int base;
                if (!wet) {
                    double gx = (i - 1) / (double) colourStride, gz = (j - 1) / (double) colourStride;
                    int ix = (int) gx, iz = (int) gz;
                    double fx = gx - ix, fz = gz - iz;
                    base = bilinear(colours[iz * cn + ix], colours[iz * cn + ix + 1], colours[(iz + 1) * cn + ix], colours[(iz + 1) * cn + ix + 1], fx, fz);
                    double nw = off[(j - 1) * n + i - 1] ? h : heights[(j - 1) * n + i - 1];
                    double slope = (h - nw) / bpp / Math.sqrt(vertical) * relief;
                    double elevation = Math.clamp((h - sea) / (160 * vertical), 0, 1);
                    brightness = (float) (Math.clamp(1 + slope * 0.8, 0.6, 1.25) * (0.85 + 0.3 * elevation));
                } else {
                    base = waterColour;
                    brightness = (float) (1.05 - 0.5 * Math.clamp((w - h) / (80 * vertical), 0, 1));
                }
                argb[k] = scaleRGB(base, Math.clamp(brightness, 0.3F, 1.4F)) | 0xFF000000;
            }
        }
        return new Area(new Tile(argb, tileHeights, tileWater), materials, colourStride, cn);
    }

    private static double smooth(double t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void fill(double[] heights, double[] water, boolean[] off, int n, int stride) {
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                if (i % stride == 0 && j % stride == 0) continue;
                int i0 = i - i % stride, j0 = j - j % stride;
                int i1 = i0 + stride < n ? i0 + stride : i0, j1 = j0 + stride < n ? j0 + stride : j0;
                double fx = i1 == i0 ? 0 : (i - i0) / (double) (i1 - i0), fz = j1 == j0 ? 0 : (j - j0) / (double) (j1 - j0);
                double a = heights[j0 * n + i0], b = heights[j0 * n + i1], c = heights[j1 * n + i0], d = heights[j1 * n + i1];
                heights[j * n + i] = (a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + d * fx) * fz;
                int ni = fx < 0.5 ? i0 : i1, nj = fz < 0.5 ? j0 : j1;
                water[j * n + i] = water[nj * n + ni];
                off[j * n + i] = off[nj * n + ni];
            }
        }
    }

    private static int bilinear(int a, int b, int c, int d, double fx, double fz) {
        return lerp((float) fz, lerp((float) fx, a, b), lerp((float) fx, c, d));
    }

    /** Per-channel linear blend of two ARGB colours (as {@code ARGB.srgbLerp}, without client classes). */
    static int lerp(float t, int p0, int p1) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = p0 >>> shift & 0xFF, b = p1 >>> shift & 0xFF;
            out |= (a + (int) Math.floor(t * (b - a))) << shift;
        }
        return out;
    }

    /** RGB scaled by a factor, alpha kept (as {@code ARGB.scaleRGB}). */
    static int scaleRGB(int colour, float scale) {
        int r = Math.clamp((int) ((colour >> 16 & 0xFF) * scale), 0, 255), g = Math.clamp((int) ((colour >> 8 & 0xFF) * scale), 0, 255),
                b = Math.clamp((int) ((colour & 0xFF) * scale), 0, 255);
        return colour & 0xFF000000 | r << 16 | g << 8 | b;
    }
}
