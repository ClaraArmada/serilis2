package net.github.claraworlddom.serilis.common.world.lod;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LodBudgetTest {
    @Test void byteAndCountLimitsEvictLeastRecentlyUsedWithoutSorting() {
        var cache = new ByteBoundedCache<Integer, byte[]>(a -> a.length);
        cache.put(1, new byte[4], 3, 10); cache.put(2, new byte[4], 3, 10);
        cache.get(1);
        cache.put(3, new byte[4], 3, 10);
        assertTrue(cache.contains(1)); assertFalse(cache.contains(2)); assertTrue(cache.contains(3));
        assertEquals(8, cache.bytes());
        cache.put(1, new byte[2], 3, 10); assertEquals(6, cache.bytes());
        cache.trim(1, 100); assertEquals(1, cache.size());
        cache.trim(5, 0); assertEquals(0, cache.bytes());
        cache.put(4, new byte[20], 5, 10); assertEquals(0, cache.size());
        cache.close(); cache.put(5,new byte[1],5,10); assertEquals(0,cache.size());
    }

    @Test void completedQueueAppliesBackpressureAndRejectsLatePublicationAfterClose() {
        var queue = new ByteBoundedQueue<byte[]>(a -> a.length);
        assertTrue(queue.offer(new byte[6], 2, 10));
        assertFalse(queue.offer(new byte[5], 2, 10));
        assertTrue(queue.offer(new byte[4], 2, 10));
        assertFalse(queue.offer(new byte[0], 2, 10));
        assertEquals(10, queue.bytes());
        assertEquals(6, queue.poll().length); assertEquals(4, queue.bytes());
        queue.close(); assertEquals(0,queue.bytes());
        assertFalse(queue.offer(new byte[1],2,10)); assertNull(queue.poll());
    }

    @Test void sectionMaskKeepsHigherMountainsVisibleAndHasUniqueTexels() {
        int side=5, layers=7;
        byte[] mask = new byte[side*side*layers];
        mask[LodSectionMask.index(2,3,2,side,layers)] = (byte)255;
        assertTrue(LodSectionMask.covered(mask,2,3,2,side,layers));
        assertFalse(LodSectionMask.covered(mask,2,4,2,side,layers));
        assertFalse(LodSectionMask.columnCovered(mask,2,2,side,layers));
        assertFalse(LodSectionMask.covered(mask,-1,3,2,side,layers));
        java.util.Set<Integer> indices = new java.util.HashSet<>();
        for(int z=0;z<side;z++) for(int y=0;y<layers;y++) for(int x=0;x<side;x++)
            assertTrue(indices.add(LodSectionMask.index(x,y,z,side,layers)));
        assertEquals(mask.length,indices.size());
    }
}
