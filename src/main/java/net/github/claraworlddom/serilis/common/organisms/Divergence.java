package net.github.claraworlddom.serilis.common.organisms;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A bounded summary of the species book for the divergence view (3 December 2026): the census times of the last
 * {@value SpeciesBook#HISTORY} censuses gathered into at most {@value #MAX_BUCKETS} buckets, and for the most populous
 * living species, their ancestors, recent extinct ones and the largest incipient varieties, their numbers per bucket,
 * parent, when they began and were confirmed, and their genome distance from their parent. A few tens of kilobytes at
 * most.
 *
 * @param threshold the compatibility threshold (the species line)
 * @param times     each bucket's first census time
 * @param bands     species, then varieties
 */
public record Divergence(float threshold, long[] times, List<Band> bands) {
    public static final int MAX_BUCKETS = 90, MAX_SPECIES = 96, MAX_VARIETIES = 48, MAX_LIVING = 64;
    private static final int FORMAT = 1;

    /**
     * One species or incipient variety.
     *
     * @param id          species ID, or variety ID
     * @param parent      parent species (a variety: the species it is counted in; 0: none)
     * @param genus       genus ID (species only: names are {@link SpeciesBook#name})
     * @param profile     cell profile key
     * @param variety     an incipient variety
     * @param firstSeen   when it began (a confirmed species: when its variety began to diverge)
     * @param confirmedAt when it was counted as a species (-1: from the start, or not yet)
     * @param extinct     when it died out (-1: living)
     * @param distance    genome distance from its parent species' representative
     * @param start       first bucket with numbers
     * @param values      living (detailed + abstract) per bucket from {@code start}
     * @param generations a variety's generations so far (species: 0)
     */
    public record Band(int id, int parent, int genus, int profile, boolean variety, long firstSeen, long confirmedAt, long extinct, float distance,
                       int start, float[] values, float generations) {
        public String name() {
            return variety ? "var. " + id + " of #" + parent : "#" + id + " " + SpeciesBook.name(genus, id);
        }

        /** Numbers in bucket {@code b} (0 outside its span). */
        public float at(int b) {
            int k = b - start;
            return k >= 0 && k < values.length ? values[k] : 0;
        }

        public float max() {
            float m = 0;
            for (float v : values) m = Math.max(m, v);
            return m;
        }
    }

    /** The summary of a book's history. */
    public static Divergence build(SpeciesBook book) {
        SeriesRing clock = book.kindHistory(0);
        int n = Math.min(clock.size(), SpeciesBook.HISTORY);
        int buckets = Math.min(n, MAX_BUCKETS);
        long[] times = new long[buckets];
        for (int b = 0; b < buckets; b++) times[b] = clock.time(clock.size() - n + (int) ((long) b * n / buckets));
        // which species: the most populous living, their ancestors, then extinct ones seen in the window
        Set<Integer> chosen = new LinkedHashSet<>();
        List<SpeciesBook.Species> living = book.living();
        for (int k = 0; k < Math.min(MAX_LIVING, living.size()); k++) {
            for (SpeciesBook.Species a = living.get(k); a != null && chosen.size() < MAX_SPECIES && chosen.add(a.id()); a = book.get(a.parent())) {
            }
        }
        List<SpeciesBook.Species> gone = new ArrayList<>();
        long from = buckets > 0 ? times[0] : Long.MAX_VALUE;
        for (SpeciesBook.Species s : book.all()) if (!s.alive() && s.lastSeen() >= from && !chosen.contains(s.id())) gone.add(s);
        gone.sort(Comparator.comparingInt(SpeciesBook.Species::peak).reversed());
        for (SpeciesBook.Species s : gone) if (chosen.size() < MAX_SPECIES) chosen.add(s.id());
        List<Band> bands = new ArrayList<>();
        Set<Integer> ids = new HashSet<>(chosen);
        for (int id : chosen) {
            SpeciesBook.Species s = book.get(id);
            float[] series = series(s.history(), times, true);
            int[] span = span(series);
            bands.add(new Band(s.id(), ids.contains(s.parent()) || book.get(s.parent()) != null ? s.parent() : 0, s.genus(), s.profile().key(), false,
                    s.firstSeen(), s.confirmedAt(), s.extinct(), s.divergence(), span[0], java.util.Arrays.copyOfRange(series, span[0], span[1]), 0));
        }
        int v = 0;
        for (SpeciesBook.Variety var : book.varieties()) {
            if (v >= MAX_VARIETIES) break;
            if (!ids.contains(var.species())) continue;
            float[] series = series(var.history(), times, true);
            int[] span = span(series);
            bands.add(new Band(var.id(), var.species(), 0, var.representative().profile().key(), true, var.firstSeen(), -1, -1, var.distance(),
                    span[0], java.util.Arrays.copyOfRange(series, span[0], span[1]), var.generations()));
            v++;
        }
        return new Divergence(book.threshold(), times, bands);
    }

    /** Mean living (detailed + abstract: columns 0 and 1) per bucket. */
    static float[] series(SeriesRing h, long[] times, boolean withAbstract) {
        int buckets = times.length;
        float[] sum = new float[buckets];
        int[] count = new int[buckets];
        int b = 0;
        for (int k = 0; k < h.size(); k++) {
            long t = h.time(k);
            if (buckets == 0 || t < times[0]) continue;
            while (b + 1 < buckets && t >= times[b + 1]) b++;
            while (b > 0 && t < times[b]) b--;
            sum[b] += h.value(k, 0) + (withAbstract && h.columns() > 1 ? h.value(k, 1) : 0);
            count[b]++;
        }
        for (int k = 0; k < buckets; k++) if (count[k] > 0) sum[k] /= count[k];
        return sum;
    }

    /** {first, end} of the non-zero span (an empty span at 0 when all zero). */
    private static int[] span(float[] v) {
        int a = 0, e = v.length;
        while (a < e && v[a] <= 0) a++;
        while (e > a && v[e - 1] <= 0) e--;
        return a == e ? new int[]{0, 0} : new int[]{a, e};
    }

    // ---------------------------------------------------------------- the wire

    public byte[] encode() {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(FORMAT);
            out.writeFloat(threshold);
            out.writeShort(times.length);
            long last = 0;
            for (long t : times) {
                writeVar(out, t - last);
                last = t;
            }
            out.writeShort(bands.size());
            for (Band b : bands) {
                writeVar(out, b.id);
                writeVar(out, b.parent);
                writeVar(out, b.genus);
                writeVar(out, b.profile);
                out.writeBoolean(b.variety);
                out.writeLong(b.firstSeen);
                out.writeLong(b.confirmedAt);
                out.writeLong(b.extinct);
                out.writeFloat(b.distance);
                out.writeFloat(b.generations);
                writeVar(out, b.start);
                writeVar(out, b.values.length);
                // living, rounded (anything present counts at least one)
                for (float f : b.values) writeVar(out, f <= 0 ? 0 : Math.max(1, Math.round(f)));
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Reads {@link #encode}; null if malformed. */
    public static Divergence decode(byte[] data) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            if (in.readByte() != FORMAT) return null;
            float threshold = in.readFloat();
            int n = in.readShort();
            if (n < 0 || n > MAX_BUCKETS) return null;
            long[] times = new long[n];
            long last = 0;
            for (int k = 0; k < n; k++) times[k] = last += readVar(in);
            int count = in.readShort();
            if (count < 0 || count > MAX_SPECIES + MAX_VARIETIES) return null;
            List<Band> bands = new ArrayList<>();
            for (int k = 0; k < count; k++) {
                int id = (int) readVar(in), parent = (int) readVar(in), genus = (int) readVar(in), profile = (int) readVar(in);
                boolean variety = in.readBoolean();
                long first = in.readLong(), confirmed = in.readLong(), extinct = in.readLong();
                float distance = in.readFloat(), generations = in.readFloat();
                int start = (int) readVar(in), len = (int) readVar(in);
                if (len < 0 || len > n || start < 0 || start > n) return null;
                float[] values = new float[len];
                for (int j = 0; j < len; j++) values[j] = readVar(in);
                bands.add(new Band(id, parent, genus, profile, variety, first, confirmed, extinct, distance, start, values, generations));
            }
            return new Divergence(threshold, times, bands);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void writeVar(DataOutputStream out, long v) throws IOException {
        long z = v << 1 ^ v >> 63;
        while ((z & ~0x7FL) != 0) {
            out.writeByte((int) (z & 0x7F | 0x80));
            z >>>= 7;
        }
        out.writeByte((int) z);
    }

    private static long readVar(DataInputStream in) throws IOException {
        long z = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            int b = in.readByte();
            z |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return z >>> 1 ^ -(z & 1);
        }
        throw new IOException("varint too long");
    }
}
