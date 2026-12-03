package net.github.claraworlddom.serilis.common.world.wind;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;

/**
 * A level's recently computed wind exposures, per block and wind direction (16 sectors): a direct-mapped table that
 * forgets on collision, entries expiring after {@code ttl} ticks or as soon as a block that blocks the wind changes
 * within a region or two (32-block columns) of them. Thread-safe (organisms may ask from worker threads).
 */
public final class WindShelterCache {
    public static final int SECTORS = 16;
    /** Regions of 32×32 columns; a change dirties its region and the eight around it (shelter reaches ~60 blocks upwind, the expiry covers the rest). */
    private static final int REGION_SHIFT = 5;
    private static final int SIZE = 1 << 14;

    private final int[] xs = new int[SIZE], ys = new int[SIZE], zs = new int[SIZE];
    private final byte[] sectors = new byte[SIZE];
    private final float[] values = new float[SIZE];
    private final long[] stamps = new long[SIZE];
    /** The change count when each entry was computed; a region remembers the count of its last change. */
    private final long[] versions = new long[SIZE];
    private long version;
    private final Long2LongOpenHashMap changed = new Long2LongOpenHashMap();
    private final long ttl;
    /** Everything computed before this change count is stale (set when the change map overflows). */
    private long clearedAt = Long.MIN_VALUE;
    private long hits, misses;

    public WindShelterCache(long ttl) {
        this.ttl = ttl;
        java.util.Arrays.fill(stamps, Long.MIN_VALUE);
        changed.defaultReturnValue(Long.MIN_VALUE);
    }

    /** The cached value, or NaN. */
    public synchronized float get(int x, int y, int z, int sector, long now) {
        int i = index(x, y, z, sector);
        long stamp = stamps[i];
        if (stamp == Long.MIN_VALUE || xs[i] != x || ys[i] != y || zs[i] != z || sectors[i] != sector
                || now - stamp >= ttl || now < stamp || versions[i] < clearedAt
                || versions[i] < changed.get(region(x >> REGION_SHIFT, z >> REGION_SHIFT))) {
            misses++;
            return Float.NaN;
        }
        hits++;
        return values[i];
    }

    /** The change count now: take it before computing a value and pass it to {@link #put}. */
    public synchronized long version() {
        return version;
    }

    /** @param computedAt {@link #version()} when the computation started (a change during it leaves the entry stale) */
    public synchronized void put(int x, int y, int z, int sector, long now, long computedAt, float value) {
        int i = index(x, y, z, sector);
        xs[i] = x;
        ys[i] = y;
        zs[i] = z;
        sectors[i] = (byte) sector;
        values[i] = value;
        stamps[i] = now;
        versions[i] = computedAt;
    }

    /** A block that blocks the wind appeared or went at (x, z) at time {@code now}. */
    public synchronized void changed(int x, int z, long now) {
        version++;
        if (changed.size() > 4096) {
            changed.clear();
            clearedAt = version;
            return;
        }
        int rx = x >> REGION_SHIFT, rz = z >> REGION_SHIFT;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) changed.put(region(rx + dx, rz + dz), version);
        }
    }

    public synchronized long hits() {
        return hits;
    }

    public synchronized long misses() {
        return misses;
    }

    /** The sector (0..15) of a wind direction, and its central direction. */
    public static int sector(double windX, double windZ) {
        return (int) Math.round(Math.atan2(windZ, windX) / (2 * Math.PI / SECTORS)) & (SECTORS - 1);
    }

    public static double sectorX(int sector) {
        return Math.cos(sector * 2 * Math.PI / SECTORS);
    }

    public static double sectorZ(int sector) {
        return Math.sin(sector * 2 * Math.PI / SECTORS);
    }

    private static long region(int rx, int rz) {
        return (long) rx << 32 | rz & 0xFFFFFFFFL;
    }

    private static int index(int x, int y, int z, int sector) {
        int h = x * 0x9E3779B1 ^ y * 0x85EBCA77 ^ z * 0xC2B2AE3D ^ sector * 0x27D4EB2F;
        h ^= h >>> 15;
        return h & (SIZE - 1);
    }
}
