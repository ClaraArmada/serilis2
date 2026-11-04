import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;

/** Region-file-like writes (a 4 KB chunk sector, then the 8 KB header) with and without DSYNC: DsyncBench dir */
public class DsyncBench {
    public static void main(String[] a) throws Exception {
        Path dir = Path.of(a[0]);
        for (boolean dsync : new boolean[]{true, false, true, false}) {
            Path file = dir.resolve("bench_" + dsync + ".mca");
            Files.deleteIfExists(file);
            FileChannel ch = dsync
                    ? FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE, StandardOpenOption.DSYNC)
                    : FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
            ByteBuffer header = ByteBuffer.allocate(8192), data = ByteBuffer.allocate(4096);
            int n = 300;
            long t = System.nanoTime();
            for (int i = 0; i < n; i++) {
                data.clear();
                ch.write(data, (2 + i) * 4096L);
                header.clear();
                ch.write(header, 0);
            }
            long writes = System.nanoTime() - t;
            ch.force(true);
            ch.close();
            System.out.printf("dsync=%s: %.2f ms per chunk write (%d writes), final force+close %.1f ms%n", dsync,
                    writes / 1e6 / n, n, (System.nanoTime() - t - writes) / 1e6);
            Files.delete(file);
        }
    }
}
