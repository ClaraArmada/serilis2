package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * A fixed-size, direct-mapped cache keyed by 3D cell coordinates, for values that are cheap to recompute.
 * Thread-safe without locking: a collision or a race just means the value is computed again. Never grows.
 */
final class LossyCache<T> {
    @FunctionalInterface
    interface Factory<T> {
        T create(int x, int y, int z);
    }

    private record Entry(int x, int y, int z, Object value) {
    }

    private final AtomicReferenceArray<Entry> entries;
    private final Factory<T> factory;

    LossyCache(int sizePowerOfTwo, Factory<T> factory) {
        if (Integer.bitCount(sizePowerOfTwo) != 1) throw new IllegalArgumentException("size must be a power of two");
        this.entries = new AtomicReferenceArray<>(sizePowerOfTwo);
        this.factory = factory;
    }

    /** The value for a cell; may be null if the factory returns null (which is cached too). */
    @SuppressWarnings("unchecked")
    T get(int x, int y, int z) {
        long key = TerrainNoise.mix(x * 0x9E3779B97F4A7C15L ^ TerrainNoise.mix(y * 0xD1B54A32D192ED03L ^ z));
        int index = (int) (key & (entries.length() - 1));
        Entry entry = entries.get(index);
        if (entry != null && entry.x == x && entry.y == y && entry.z == z) return (T) entry.value;
        T value = factory.create(x, y, z);
        entries.set(index, new Entry(x, y, z, value));
        return value;
    }
}
