package net.github.claraworlddom.serilis.common.world.cubic;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.CRC32C;

/**
 * Versioned, append-only 16x16x16-cube region files. Column manifests commit immutable record references only after
 * flush: overwriting a cube cannot invalidate the previous saved manifest. Coordinates and CRCs are checked on read.
 * At most 16 files stay open. Reclaiming obsolete versions is a separate compaction task.
 */
public final class CubeRegionStore implements AutoCloseable {
    public static final int MAX_PAYLOAD = 1 << 20;
    private static final int MAGIC = 0x53434331, HEADER = 8, PREFIX = 20;
    public record Position(int x, int y, int z) {}
    public record Reference(long offset, int length, int checksum) {}
    private final Path folder;
    private final LinkedHashMap<Path, FileChannel> files = new LinkedHashMap<>(16, 0.75f, true);
    private final Set<Path> dirty = new HashSet<>();
    private boolean closed;

    public CubeRegionStore(Path folder) { this.folder = folder; }

    private Path path(Position p) {
        return folder.resolve("r." + Math.floorDiv(p.x, 16) + "." + Math.floorDiv(p.y, 16) + "." + Math.floorDiv(p.z, 16) + ".scc");
    }

    private FileChannel file(Path path, boolean create) throws IOException {
        if (closed) throw new IOException("cube store closed");
        FileChannel channel = files.get(path);
        if (channel != null) return channel;
        if (create) Files.createDirectories(folder);
        channel = create ? FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE)
                : FileChannel.open(path, StandardOpenOption.READ, StandardOpenOption.WRITE);
        try {
            if (channel.size() == 0 && create) write(channel, ByteBuffer.allocate(HEADER).putInt(MAGIC).putInt(1).flip(), 0);
            ByteBuffer header = ByteBuffer.allocate(HEADER);
            read(channel, header, 0); header.flip();
            if (header.getInt() != MAGIC || header.getInt() != 1) throw new IOException("unsupported cube region: " + path);
            // Read handles can subsequently receive a write: open writable handles for existing files as needed.
            files.put(path, channel);
            while (files.size() > 16) {
                var it = files.entrySet().iterator();
                var oldest = it.next();
                if (dirty.remove(oldest.getKey())) oldest.getValue().force(false);
                oldest.getValue().close(); it.remove();
            }
            return channel;
        } catch (IOException e) { channel.close(); throw e; }
    }

    public synchronized Reference append(Position pos, byte[] payload) throws IOException {
        if (payload.length == 0 || payload.length > MAX_PAYLOAD) throw new IOException("cube payload outside bounds");
        Path path = path(pos);
        FileChannel channel = file(path, true);
        long offset = channel.size();
        CRC32C crc = new CRC32C(); crc.update(payload);
        int checksum = (int) crc.getValue();
        ByteBuffer prefix = ByteBuffer.allocate(PREFIX).putInt(pos.x).putInt(pos.y).putInt(pos.z).putInt(payload.length).putInt(checksum).flip();
        write(channel, prefix, offset); write(channel, ByteBuffer.wrap(payload), offset + PREFIX);
        dirty.add(path);
        return new Reference(offset, payload.length, checksum);
    }

    /** Force all new records before committing a manifest that references them. */
    public synchronized void flush() throws IOException {
        for (Path path : dirty) files.get(path).force(false);
        dirty.clear();
    }

    public synchronized byte[] read(Position pos, Reference ref) throws IOException {
        if (ref.offset < HEADER || ref.length <= 0 || ref.length > MAX_PAYLOAD) throw new IOException("invalid cube reference");
        FileChannel channel = file(path(pos), false);
        if (ref.offset > channel.size() - PREFIX - ref.length) throw new IOException("truncated cube record");
        ByteBuffer prefix = ByteBuffer.allocate(PREFIX); read(channel, prefix, ref.offset); prefix.flip();
        if (prefix.getInt() != pos.x || prefix.getInt() != pos.y || prefix.getInt() != pos.z
                || prefix.getInt() != ref.length || prefix.getInt() != ref.checksum) throw new IOException("cube reference/coordinate mismatch");
        byte[] payload = new byte[ref.length]; read(channel, ByteBuffer.wrap(payload), ref.offset + PREFIX);
        CRC32C crc = new CRC32C(); crc.update(payload);
        if ((int) crc.getValue() != ref.checksum) throw new IOException("cube checksum mismatch");
        return payload;
    }

    public synchronized int openFiles() { return files.size(); }
    @Override public synchronized void close() throws IOException {
        flush();
        closed = true;
        IOException failure = null;
        for (FileChannel channel : files.values()) try { channel.close(); } catch (IOException e) { failure = e; }
        files.clear();
        if (failure != null) throw failure;
    }

    private static void write(FileChannel channel, ByteBuffer bytes, long offset) throws IOException {
        while (bytes.hasRemaining()) { int n = channel.write(bytes, offset); if (n <= 0) throw new IOException("incomplete cube write"); offset += n; }
    }
    private static void read(FileChannel channel, ByteBuffer bytes, long offset) throws IOException {
        while (bytes.hasRemaining()) { int n = channel.read(bytes, offset); if (n <= 0) throw new IOException("incomplete cube read"); offset += n; }
    }
}
