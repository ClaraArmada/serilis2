package net.github.claraworlddom.serilis.common.world.cubic;

import java.util.BitSet;

/** Pure subscription ordering, shared by the server scheduler and boundary fixtures. */
public final class CubeSubscriptions {
    private CubeSubscriptions() {}
    public static void retain(BitSet sent, int centre, int radius, int min, int max) {
        int anchor=Math.clamp(centre,min,max);
        int low=(int)Math.max(min,(long)anchor-radius)-min;
        int high=(int)Math.min(max,(long)anchor+radius)-min+1;
        sent.clear(0,low);
        if(sent.length()>high)sent.clear(high,sent.length());
    }
    public static int nextY(BitSet sent, int centre, int radius, int min, int max) {
        // Players outside build height still receive the nearest edge of the world, never an invalid array index.
        int anchor=Math.clamp(centre,min,max);
        for(int distance=0;distance<=radius;distance++) {
            long low=(long)anchor-distance, high=(long)anchor+distance;
            if(low>=min && !sent.get((int)low-min))return (int)low;
            if(distance!=0 && high<=max && !sent.get((int)high-min))return (int)high;
        }
        return Integer.MIN_VALUE;
    }
}
