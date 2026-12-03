package net.github.claraworlddom.serilis.client.organisms;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.github.claraworlddom.serilis.common.network.OrganismsPayload;

/**
 * The organisms the server last told this client about: two snapshots (previous and latest) in flat arrays, so each
 * frame can interpolate every organism's position between them in one pass.
 */
public final class ClientOrganisms {
    /**
     * Floats per part: offset x, y, z; size x, y, z; orientation w, x, y, z; hue offset; translucency offset; repeated
     * units; their glide offset.
     */
    static final int PART_FLOATS = 14;
    /** Most boxes a part's units are drawn as (more units are drawn in groups). */
    static final int MAX_DRAWN_UNITS = 24;
    private static Snapshot previous = Snapshot.EMPTY, latest = Snapshot.EMPTY;
    private static long receivedAt;
    /** Snapshots received so far (the organisms' sounds act once per snapshot). */
    private static int sequence;

    /** One snapshot: absolute positions (doubles), sizes, hues, flags, translucency, diet pigment; and where each id sits. */
    record Snapshot(int count, int[] ids, double[] xyz, float[] size, float[] hue, byte[] flags, float[] translucency, float[] diet,
                    int[] partStart, int[] partCount, float[] parts, float[] stomach, Int2IntOpenHashMap index, byte[] look) {
        static final Snapshot EMPTY = new Snapshot(0, new int[0], new double[0], new float[0], new float[0], new byte[0], new float[0], new float[0],
                new int[0], new int[0], new float[0], new float[0], new Int2IntOpenHashMap(), new byte[0]);

        /** Total instances to draw: parts (a one-part organism counts one; repeated units their boxes), plus everted stomachs. */
        int instances() {
            int total = 0;
            for (int i = 0; i < count; i++) {
                total += stomach[i * 4] > 0 ? 1 : 0;
                if (partCount[i] == 0) total++;
                for (int k = 0; k < partCount[i]; k++) total += boxes(parts, (partStart[i] + k) * PART_FLOATS);
            }
            return total;
        }
    }

    private ClientOrganisms() {
    }

    /** Boxes a part is drawn as: one, or one per unit (grouped past {@link #MAX_DRAWN_UNITS}), two per unit with glide. */
    static int boxes(float[] parts, int o) {
        int units = Math.min(MAX_DRAWN_UNITS, Math.max(1, (int) parts[o + 12]));
        return units == 1 ? 1 : parts[o + 13] > 0 ? 2 * units : units;
    }

    public static void receive(OrganismsPayload payload) {
        int n = payload.count();
        byte[] d = payload.data();
        int[] ids = new int[n];
        double[] xyz = new double[n * 3];
        float[] size = new float[n], hue = new float[n], translucency = new float[n], diet = new float[n];
        byte[] flags = new byte[n], look = new byte[n];
        int[] partStart = new int[n], partCount = new int[n];
        float[] stomach = new float[n * 4];
        float[] parts = new float[Math.max(0, (d.length - n * OrganismsPayload.BYTES) / OrganismsPayload.PART_BYTES) * PART_FLOATS];
        int b = 0, pk = 0;
        Int2IntOpenHashMap index = new Int2IntOpenHashMap(n);
        for (int i = 0; i < n; i++) {
            ids[i] = (d[b] & 255) << 24 | (d[b + 1] & 255) << 16 | (d[b + 2] & 255) << 8 | d[b + 3] & 255;
            xyz[i * 3] = payload.originX() + (short) ((d[b + 4] & 255) << 8 | d[b + 5] & 255) / 16.0;
            xyz[i * 3 + 1] = payload.originY() + (short) ((d[b + 6] & 255) << 8 | d[b + 7] & 255) / 16.0;
            xyz[i * 3 + 2] = payload.originZ() + (short) ((d[b + 8] & 255) << 8 | d[b + 9] & 255) / 16.0;
            size[i] = (d[b + 10] & 255) / 200f;
            hue[i] = (d[b + 11] & 255) / 256f;
            flags[i] = d[b + 12];
            translucency[i] = (d[b + 13] & 255) / 255f;
            diet[i] = d[b + 14] / 127f;
            int pc = d[b + 15] & 255;
            stomach[i * 4] = (d[b + 16] & 255) / 255f;
            for (int a = 0; a < 3; a++) stomach[i * 4 + 1 + a] = d[b + 17 + a] / 64f;
            look[i] = d[b + 20];
            partStart[i] = pk;
            partCount[i] = pc;
            b += OrganismsPayload.BYTES;
            for (int k = 0; k < pc && b + OrganismsPayload.PART_BYTES <= d.length; k++, pk++, b += OrganismsPayload.PART_BYTES) {
                int o = pk * PART_FLOATS;
                parts[o] = (short) ((d[b] & 255) << 8 | d[b + 1] & 255) / 256f;
                parts[o + 1] = (short) ((d[b + 2] & 255) << 8 | d[b + 3] & 255) / 256f;
                parts[o + 2] = (short) ((d[b + 4] & 255) << 8 | d[b + 5] & 255) / 256f;
                for (int a = 0; a < 3; a++) parts[o + 3 + a] = (d[b + 6 + a] & 255) / 128f;
                for (int a = 0; a < 4; a++) parts[o + 6 + a] = d[b + 9 + a] / 127f;
                parts[o + 10] = d[b + 13] / 1500f;
                parts[o + 11] = d[b + 14] / 500f;
                parts[o + 12] = d[b + 15] & 255;
                parts[o + 13] = d[b + 16] / 254f;
            }
            index.put(ids[i], i);
        }
        previous = latest;
        latest = new Snapshot(n, ids, xyz, size, hue, flags, translucency, diet, partStart, partCount, parts, stomach, index, look);
        receivedAt = System.nanoTime();
        sequence++;
    }

    static int sequence() {
        return sequence;
    }

    public static void clear() {
        previous = latest = Snapshot.EMPTY;
    }

    static Snapshot previous() {
        return previous;
    }

    static Snapshot latest() {
        return latest;
    }

    /** How far (0..1) the frame is from the previous snapshot towards the latest. */
    static float blend(int syncTicks) {
        return Math.clamp((System.nanoTime() - receivedAt) / (syncTicks * 50e6f), 0f, 1f);
    }
}
