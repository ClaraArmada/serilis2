package net.github.claraworlddom.serilis.common.world.cubic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class CubicTest {
    @TempDir Path folder;

    @Test void enteringSlabsMatchExhaustiveDifferenceIncludingTeleportsAndNegativeCoordinates() {
        Random r = new Random(19);
        for (int trial = 0; trial < 200; trial++) {
            SectionWindow old = new SectionWindow(r.nextInt(20) - 10, r.nextInt(20) - 10, r.nextInt(20) - 10, 7, 5, 7);
            SectionWindow next = new SectionWindow(old.x() + r.nextInt(23) - 11, old.y() + r.nextInt(13) - 6,
                    old.z() + r.nextInt(23) - 11, 7, 5, 7);
            Set<String> actual = new HashSet<>(), expected = new HashSet<>();
            next.entering(old, (x,y,z) -> assertTrue(actual.add(x + "," + y + "," + z), "duplicate slab corner"));
            next.entering(null, (x,y,z) -> { if (!old.contains(x,y,z)) expected.add(x + "," + y + "," + z); });
            assertEquals(expected, actual);
        }
    }

    @Test void ordinaryMovementVisitsOnlyOneSlabAndNoMovementVisitsNothing() {
        SectionWindow old = new SectionWindow(-32, -33, -32, 65, 67, 65);
        int[] count = {0};
        new SectionWindow(-31, -33, -32, 65, 67, 65).entering(old, (x,y,z) -> count[0]++);
        assertEquals(65 * 67, count[0]);
        old.entering(old, (x,y,z) -> fail("unchanged window"));
    }

    @Test void cubeVersionsSurviveReopenAndNeverOverwriteEarlierManifestReferences() throws Exception {
        var position = new CubeRegionStore.Position(-17, -65, 32);
        CubeRegionStore.Reference first, second;
        try (var store = new CubeRegionStore(folder)) {
            first = store.append(position, new byte[]{1,2,3});
            second = store.append(position, new byte[]{4,5});
            store.flush();
            assertArrayEquals(new byte[]{1,2,3}, store.read(position, first));
        }
        try (var store = new CubeRegionStore(folder)) {
            assertArrayEquals(new byte[]{1,2,3}, store.read(position, first));
            assertArrayEquals(new byte[]{4,5}, store.read(position, second));
            assertThrows(IOException.class, () -> store.read(new CubeRegionStore.Position(-18,-65,32), first));
            assertThrows(IOException.class, () -> store.read(position, new CubeRegionStore.Reference(Long.MAX_VALUE, 9, 0)));
        }
    }

    @Test void corruptionAndTruncationFailInsteadOfReturningAir() throws Exception {
        var pos = new CubeRegionStore.Position(0,0,0);
        CubeRegionStore.Reference ref;
        try (var store = new CubeRegionStore(folder)) { ref = store.append(pos, new byte[]{1,2,3}); }
        Path path = folder.resolve("r.0.0.0.scc");
        byte[] bytes = Files.readAllBytes(path); bytes[bytes.length-1] ^= 1; Files.write(path, bytes);
        try (var store = new CubeRegionStore(folder)) { assertThrows(IOException.class, () -> store.read(pos, ref)); }
        Files.write(path, Arrays.copyOf(bytes, bytes.length-2));
        try (var store = new CubeRegionStore(folder)) { assertThrows(IOException.class, () -> store.read(pos, ref)); }
    }

    @Test void fileHandlesStayBoundedAndClosedStoresRejectWork() throws Exception {
        var store = new CubeRegionStore(folder);
        for (int i=0;i<40;i++) {
            var pos = new CubeRegionStore.Position(i*16, i*16, -i*16);
            var ref = store.append(pos, new byte[]{(byte)i});
            assertArrayEquals(new byte[]{(byte)i}, store.read(pos, ref));
            assertTrue(store.openFiles() <= 16);
        }
        store.close();
        assertEquals(0, store.openFiles());
        assertThrows(IOException.class, () -> store.append(new CubeRegionStore.Position(0,0,0), new byte[]{1}));
    }
}
