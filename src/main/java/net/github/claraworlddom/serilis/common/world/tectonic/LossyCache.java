package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * A fixed-size cache keyed by 3D cell coordinates, direct-mapped by default and optionally set-associative.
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
    private final int ways;
    private final AtomicIntegerArray replacements;

    LossyCache(int sizePowerOfTwo, Factory<T> factory) {
        this(sizePowerOfTwo, factory, 1);
    }

    /** Optional set associativity for large, spatial preview working sets; capacity remains exactly bounded. */
    LossyCache(int sizePowerOfTwo, Factory<T> factory, int ways) {
        if (sizePowerOfTwo <= 0 || Integer.bitCount(sizePowerOfTwo) != 1) throw new IllegalArgumentException("size must be a power of two");
        if (ways <= 0 || Integer.bitCount(ways) != 1 || ways > sizePowerOfTwo) throw new IllegalArgumentException("invalid ways");
        this.entries = new AtomicReferenceArray<>(sizePowerOfTwo);
        this.factory = factory;
        this.ways = ways;
        this.replacements = ways == 1 ? null : new AtomicIntegerArray(sizePowerOfTwo / ways);
    }

    /** The value for a cell; may be null if the factory returns null (which is cached too). */
    @SuppressWarnings("unchecked")
    T get(int x, int y, int z) {
        long key = TerrainNoise.mix(x * 0x9E3779B97F4A7C15L ^ TerrainNoise.mix(y * 0xD1B54A32D192ED03L ^ z));
        if (ways == 1) {
            int index = (int) (key & (entries.length() - 1));
            Entry entry = entries.get(index);
            if (entry != null && entry.x == x && entry.y == y && entry.z == z) return (T) entry.value;
            T value = factory.create(x, y, z);
            entries.set(index, new Entry(x, y, z, value));
            return value;
        }
        int set = (int) (key & (entries.length() / ways - 1)), index = set * ways;
        for (int way = 0; way < ways; way++) {
            Entry entry = entries.get(index + way);
            if (entry != null && entry.x == x && entry.y == y && entry.z == z) return (T) entry.value;
        }
        T value = factory.create(x, y, z);
        if (ways > 1) index += replacements.getAndIncrement(set) & (ways - 1);
        entries.set(index, new Entry(x, y, z, value));
        return value;
    }
}
