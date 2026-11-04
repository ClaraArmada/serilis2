package net.github.claraworlddom.serilis.common.world.lod;

import java.util.Arrays;

/**
 * The quads of one LoD tile, packed four ints (16 bytes) per vertex and four vertices per quad:
 * <pre>
 *  int 0: x | z << 16          tile-local position in 1/{@value LodTile#UNITS} cells, from the tile's border corner
 *  int 1: reserved low 16 bits | shade << 16 | face << 24 | flags << 28
 *         shade 0..255 (smooth faces); face 0..5 = down, up,
 *         north, south, west, east, 6 = smooth (sloped polygon); flags bit 0 = the low 16 bits of int 2 are RGB565,
 *         bits 1-2 = which corner of its (axis-aligned) quad the vertex is, along the face's two axes, bit 3 = set
 *         when bits 1-2 are (the shader pushes such corners out by a fraction of a pixel, so faces meeting at
 *         T-junctions of the greedy merge leave no pinholes)
 *  int 2: material | block << 16 | sky << 20 | aux << 24
 *         material: palette index, or an RGB565 colour (flag); sky and block light 0..15; aux: water depth in blocks
 *  int 3: signed 32-bit y in 1/{@value #Y_UNITS} blocks
 * </pre>
 * Opaque ground and translucent water are kept apart (drawn by different pipelines).
 */
public final class LodMesh {
    public static final int INTS_PER_VERTEX = 4;
    public static final int BYTES_PER_VERTEX = INTS_PER_VERTEX * 4;
    public static final int Y_UNITS = 4;
    public static final int FACE_DOWN = 0, FACE_UP = 1, FACE_NORTH = 2, FACE_SOUTH = 3, FACE_WEST = 4, FACE_EAST = 5, FACE_SMOOTH = 6;
    public static final int FLAG_RGB = 1, FLAG_CORNER_A = 2, FLAG_CORNER_B = 4, FLAG_EXPAND = 8;

    public final int[] opaque;
    public final int[] water;
    /** Lowest and highest y (blocks) of anything in the mesh, for culling. */
    public final int minY, maxY;

    LodMesh(int[] opaque, int[] water, int minY, int maxY) {
        this.opaque = opaque;
        this.water = water;
        this.minY = minY;
        this.maxY = maxY;
    }

    public int opaqueQuads() {
        return opaque.length / (4 * INTS_PER_VERTEX);
    }

    public int waterQuads() {
        return water.length / (4 * INTS_PER_VERTEX);
    }

    public boolean isEmpty() {
        return opaque.length == 0 && water.length == 0;
    }

    public long bytes() { return ((long) opaque.length + water.length) * Integer.BYTES; }

    /** Packs an 8-bit-per-channel RGB colour into RGB565. */
    public static int rgb565(int rgb) {
        return ((rgb >> 8) & 0xF800) | ((rgb >> 5) & 0x07E0) | ((rgb >> 3) & 0x001F);
    }

    /** A growable list of packed vertices. */
    static final class Builder {
        int[] data = new int[3072];
        int size;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;

        void vertex(int x, int z, int yUnits, int shade, int face, int flags, int material, int light, int aux) {
            if (size + INTS_PER_VERTEX > data.length) data = Arrays.copyOf(data, data.length * 2);
            data[size++] = (x & 0xFFFF) | (z << 16);
            data[size++] = (shade & 0xFF) << 16 | (face & 0xF) << 24 | (flags & 0xF) << 28;
            data[size++] = (material & 0xFFFF) | (light & 0xFF) << 16 | (Math.min(aux, 255) & 0xFF) << 24;
            data[size++] = yUnits;
            minY = Math.min(minY, Math.floorDiv(yUnits, Y_UNITS));
            maxY = Math.max(maxY, Math.floorDiv(yUnits + Y_UNITS - 1, Y_UNITS));
        }

        int[] toArray() {
            return toArray(true);
        }

        int[] toArray(boolean expand) {
            if (expand) markCorners();
            return Arrays.copyOf(data, size);
        }

        /** Tags each vertex of an axis-aligned quad with its corner (relative to the quad's centre). */
        private void markCorners() {
            int stride = INTS_PER_VERTEX;
            for (int q = 0; q + 4 * stride <= size; q += 4 * stride) {
                int face = (data[q + 1] >>> 24) & 0xF;
                if (face > FACE_EAST) continue;
                long sumA = 0, sumB = 0;
                for (int k = 0; k < 4; k++) {
                    sumA += axis(q + k * stride, face, true);
                    sumB += axis(q + k * stride, face, false);
                }
                for (int k = 0; k < 4; k++) {
                    int v = q + k * stride;
                    int flags = FLAG_EXPAND | (axis(v, face, true) * 4L > sumA ? FLAG_CORNER_A : 0) | (axis(v, face, false) * 4L > sumB ? FLAG_CORNER_B : 0);
                    data[v + 1] |= flags << 28;
                }
            }
        }

        /** A vertex's coordinate along the face's first (x, or z on west/east faces) or second axis (z on tops, else y). */
        private int axis(int v, int face, boolean first) {
            int x = data[v] & 0xFFFF, z = data[v] >>> 16, y = data[v + 3];
            if (face <= FACE_UP) return first ? x : z;
            if (face <= FACE_SOUTH) return first ? x : y;
            return first ? z : y;
        }
    }
}
