package net.github.claraworlddom.serilis.client.map;

import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Rendered debug map tiles kept on disk, so a world's map comes back instantly: {@code <root>/<world key>/z<level>/
 * <tx>_<tz>.tile}, each a small deflated file (pixels, heights, water levels). The world key is a hash of everything
 * that changes the terrain or the picture: the terrain seed, sea level, shape, vertical and erosion scales, generator
 * revision, period and the tile renderer's {@link MapTileRenderer#VERSION}; a change in any of them gives a new
 * folder. The total size is bounded: when it grows past the limit the least recently used tiles (by file time,
 * refreshed on every read) go first, whichever world they belong to. Thread-safe; IO failures just mean a miss.
 */
public final class MapTileCache {
    private static final int MAGIC = 0x534D5431; // "SMT1"

    private final Path dir;
    private final Path root;
    private final long maxBytes;
    private final AtomicLong bytes = new AtomicLong(-1);
    private final AtomicLong writesSinceTrim = new AtomicLong();

    /** @param root the cache's root folder (shared by all worlds); {@code maxBytes} bounds all of it */
    public MapTileCache(Path root, String worldKey, long maxBytes) {
        this.root = root;
        this.dir = root.resolve(worldKey);
        this.maxBytes = maxBytes;
    }

    /** The folder name for a terrain: a hash of every setting that changes it, plus the renderer version. */
    public static String worldKey(TectonicTerrain terrain) {
        var shape = terrain.shape();
        String settings = String.format(Locale.ROOT, "seed=%d sea=%d shape=%s/%d/%s vertical=%s erosion=%s revision=%d period=%s render=%d",
                terrain.seed(), terrain.seaLevel(), shape.projection(), shape.width(), Double.toString(shape.aspectRatio()),
                Double.toString(terrain.verticalScale()), Double.toString(terrain.erosionStrength()), terrain.generationRevision(),
                terrain.period().serializedName(), MapTileRenderer.VERSION);
        return hash(settings);
    }

    static String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    Path file(int level, int tx, int tz) {
        return dir.resolve("z" + level).resolve(tx + "_" + tz + ".tile");
    }

    public MapTileRenderer.@Nullable Tile read(int level, int tx, int tz) {
        Path file = file(level, tx, tz);
        try {
            if (!Files.isRegularFile(file)) return null;
            byte[] raw = Files.readAllBytes(file);
            Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis())); // recently used
            try (var in = new DataInputStream(new java.io.BufferedInputStream(new InflaterInputStream(new ByteArrayInputStream(raw)), 16384))) {
                if (in.readInt() != MAGIC || in.readInt() != MapTileRenderer.TILE) return null;
                int n = MapTileRenderer.TILE * MapTileRenderer.TILE;
                int[] argb = readInts(in, n), heights = readInts(in, n), water = readInts(in, n);
                return new MapTileRenderer.Tile(argb, heights, water);
            }
        } catch (IOException | RuntimeException e) {
            return null; // unreadable or half-written: render it again
        }
    }

    public void write(int level, int tx, int tz, MapTileRenderer.Tile tile) {
        Path file = file(level, tx, tz);
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream(8192);
            try (var out = new DataOutputStream(new java.io.BufferedOutputStream(new DeflaterOutputStream(buffer), 16384))) {
                out.writeInt(MAGIC);
                out.writeInt(MapTileRenderer.TILE);
                // each as differences from the previous pixel: small numbers, which deflate well
                writeInts(out, tile.argb());
                writeInts(out, tile.heights());
                writeInts(out, tile.water());
            }
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + "." + Thread.currentThread().threadId() + ".tmp");
            Files.write(temporary, buffer.toByteArray());
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            if (bytes.get() >= 0) bytes.addAndGet(buffer.size());
            if (writesSinceTrim.incrementAndGet() >= 64) {
                writesSinceTrim.set(0);
                trim();
            }
        } catch (IOException | RuntimeException e) {
            // a full disk or a read-only folder: the map still works, just without its cache
        }
    }

    /** Total bytes of all cached tiles under the root (all worlds). */
    public long size() {
        long known = bytes.get();
        if (known >= 0) return known;
        long total = 0;
        for (Entry e : entries()) total += e.size;
        bytes.set(total);
        return total;
    }

    /** Deletes the least recently used tiles (any world) until the cache is within 90% of its limit. */
    public synchronized void trim() {
        List<Entry> all = entries();
        long total = 0;
        for (Entry e : all) total += e.size;
        if (total > maxBytes) {
            all.sort((a, b) -> Long.compare(a.used, b.used));
            long target = maxBytes * 9 / 10;
            for (Entry e : all) {
                if (total <= target) break;
                try {
                    Files.deleteIfExists(e.path);
                    total -= e.size;
                } catch (IOException ignored) {
                }
            }
        }
        bytes.set(total);
    }

    private record Entry(Path path, long size, long used) {
    }

    private List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        if (!Files.isDirectory(root)) return out;
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(p -> p.getFileName().toString().endsWith(".tile")).forEach(p -> {
                try {
                    out.add(new Entry(p, Files.size(p), Files.getLastModifiedTime(p).toMillis()));
                } catch (IOException ignored) {
                }
            });
        } catch (IOException | RuntimeException ignored) {
        }
        return out;
    }

    private static void writeInts(DataOutputStream out, int[] values) throws IOException {
        int previous = 0;
        for (int v : values) {
            out.writeInt(v - previous);
            previous = v;
        }
    }

    private static int[] readInts(DataInputStream in, int n) throws IOException {
        int[] values = new int[n];
        int previous = 0;
        for (int i = 0; i < n; i++) values[i] = previous += in.readInt();
        return values;
    }
}
