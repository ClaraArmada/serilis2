package net.github.claraworlddom.serilis.common.world.cubic;

import org.junit.jupiter.api.Test;
import java.util.BitSet;
import static org.junit.jupiter.api.Assertions.*;

class CubeSubscriptionsTest {
    @Test void ordersNearestAndRetainsOnlyCurrentWindow() {
        BitSet sent=new BitSet();
        for(int expected:new int[]{-3,-4,-2,-5,-1}) {
            assertEquals(expected,CubeSubscriptions.nextY(sent,-3,2,-127,126));
            sent.set(expected+127);
        }
        assertEquals(Integer.MIN_VALUE,CubeSubscriptions.nextY(sent,-3,2,-127,126));
        CubeSubscriptions.retain(sent,10,2,-127,126);
        assertTrue(sent.isEmpty());
        assertEquals(10,CubeSubscriptions.nextY(sent,10,2,-127,126));
    }
    @Test void clampsPlayersOutsideWorldAndResendsEvictedCubes() {
        BitSet sent=new BitSet();
        assertEquals(-127,CubeSubscriptions.nextY(sent,Integer.MIN_VALUE,4,-127,126));
        assertEquals(126,CubeSubscriptions.nextY(sent,Integer.MAX_VALUE,4,-127,126));
        sent.set(0,254);
        CubeSubscriptions.retain(sent,-127,4,-127,126);
        assertEquals(5,sent.cardinality());
        assertEquals(126,CubeSubscriptions.nextY(sent,126,4,-127,126));
    }
}
