import net.github.claraworlddom.serilis.common.world.cubic.SectionWindow;
import net.github.claraworlddom.serilis.common.world.lod.ByteBoundedCache;
import net.github.claraworlddom.serilis.common.world.lod.ByteBoundedQueue;
import java.nio.file.*;
import java.util.*;

/** Identical window moves through the old full scan and current entering-slab traversal; CPU harness, not frame time. */
public class EnginePerformanceStudy {
    static long sink;
    static double run(boolean slabs,int moves) {
        long start=System.nanoTime();
        for(int i=0;i<moves;i++) {
            var old=new SectionWindow(i-32,-33,-32,65,67,65);
            var next=new SectionWindow(i-31,-33,-32,65,67,65);
            if(slabs)next.entering(old,(x,y,z)->sink+=x+y+z);
            else next.entering(null,(x,y,z)->{if(!old.contains(x,y,z))sink+=x+y+z;});
        }
        return(System.nanoTime()-start)/1e6;
    }
    public static void main(String[] args)throws Exception {
        for(int i=0;i<4;i++){run(false,30);run(true,30);}
        double[] old=new double[7],now=new double[7];
        for(int i=0;i<7;i++){if(i%2==0){old[i]=run(false,100);now[i]=run(true,100);}else{now[i]=run(true,100);old[i]=run(false,100);}}
        Arrays.sort(old);Arrays.sort(now);
        var queue=new ByteBoundedQueue<byte[]>(a->a.length);
        var cache=new ByteBoundedCache<Integer,byte[]>(a->a.length);
        int accepted=0;
        for(int i=0;i<10000;i++){if(queue.offer(new byte[4096],128,65536))accepted++;cache.put(i,new byte[4096],1000,1<<20);}
        String json=String.format(Locale.ROOT,"{\"movesPerTrial\":100,\"trials\":7,\"oldVisitedPerMove\":%d,\"newVisitedPerMove\":%d,\"oldMedianMs\":%.3f,\"newMedianMs\":%.3f,\"completedQueueBytes\":%d,\"acceptedJobs\":%d,\"rememberedBytes\":%d,\"rememberedEntries\":%d,\"checksum\":%d}",
                65*67*65,65*67,old[3],now[3],queue.bytes(),accepted,cache.bytes(),cache.size(),sink);
        Path out=Path.of(args[0]);Files.createDirectories(out.getParent());Files.writeString(out,json);System.out.println(json);
    }
}
