package net.github.claraworlddom.serilis.common.world.lod;

import java.util.ArrayDeque;
import java.util.function.ToLongFunction;

/** Completed work uses actual array bytes; producers never block while holding terrain or palette state. */
public final class ByteBoundedQueue<T> {
    private final ArrayDeque<T> entries = new ArrayDeque<>();
    private final ToLongFunction<T> weight;
    private long bytes;
    private boolean closed;

    public ByteBoundedQueue(ToLongFunction<T> weight) { this.weight = weight; }
    public synchronized long bytes() { return bytes; }
    public synchronized int size() { return entries.size(); }

    public synchronized boolean offer(T value, int countLimit, long byteLimit) {
        long size = weight.applyAsLong(value);
        if (size < 0) throw new IllegalArgumentException("negative queue weight");
        if (closed || entries.size() >= countLimit || size > byteLimit - bytes) return false;
        entries.addLast(value); bytes += size;
        return true;
    }

    public synchronized T poll() {
        T value = entries.pollFirst();
        if (value != null) bytes -= weight.applyAsLong(value);
        return value;
    }

    public synchronized void close() { closed = true; entries.clear(); bytes = 0; }
}
