package net.github.claraworlddom.serilis.common.world.lod;

import java.util.LinkedHashMap;
import java.util.function.ToLongFunction;

/** An access-ordered cache with independent entry and retained-byte limits. Values must be immutable after insertion. */
public final class ByteBoundedCache<K, V> {
    private final LinkedHashMap<K, V> entries = new LinkedHashMap<>(16, 0.75f, true);
    private final ToLongFunction<V> weight;
    private long bytes;
    private boolean closed;

    public ByteBoundedCache(ToLongFunction<V> weight) { this.weight = weight; }

    public synchronized V get(K key) { return entries.get(key); }
    public synchronized boolean contains(K key) { return entries.containsKey(key); }
    public synchronized int size() { return entries.size(); }
    public synchronized long bytes() { return bytes; }

    public synchronized void put(K key, V value, int countLimit, long byteLimit) {
        if (closed) return;
        V old = entries.remove(key);
        if (old != null) bytes -= weight.applyAsLong(old);
        long size = weight.applyAsLong(value);
        if (size < 0) throw new IllegalArgumentException("negative cache weight");
        if (countLimit > 0 && size <= byteLimit) {
            entries.put(key, value);
            bytes += size;
        }
        trim(countLimit, byteLimit);
    }

    public synchronized void trim(int countLimit, long byteLimit) {
        var it = entries.values().iterator();
        while (it.hasNext() && (entries.size() > Math.max(0, countLimit) || bytes > Math.max(0, byteLimit))) {
            bytes -= weight.applyAsLong(it.next());
            it.remove();
        }
    }

    public synchronized void clear() { entries.clear(); bytes = 0; }
    public synchronized void close() { closed = true; clear(); }
}
