package net.github.claraworlddom.serilis.common.world.preview;

import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

class ProgressivePreviewTest {
    @Test void refinesOddAspectWithoutResamplingOrReadingUnpublishedPixels() {
        assertTimeoutPreemptively(Duration.ofSeconds(10),()->{
            for(boolean progressive:new boolean[]{false,true})try(var pool=Executors.newFixedThreadPool(2)) {
                int width=37,height=19;var counts=new AtomicIntegerArray(width*height);
                var job=new ProgressivePreview(width,height,2,pool,()->false,(x,z)->counts.incrementAndGet(z*width+x));
                job.start(progressive);int rows=0,coarse=0;
                while(!job.complete()) {
                    var row=job.poll();if(row==null){Thread.sleep(1);continue;}
                    for(int x=0;x<width;x+=row.step())assertEquals(1,counts.get(row.z()*width+x));
                    if(row.step()==8)coarse++;
                    rows++;
                }
                assertNull(job.failure());
                for(int i=0;i<width*height;i++)assertEquals(1,counts.get(i));
                assertEquals(progressive?3:0,coarse);
                assertEquals(progressive?3+19:19,rows);
            }
        });
    }
    @Test void cancellationReleasesWorkersEvenWhenTheConsumerStops() {
        assertTimeoutPreemptively(Duration.ofSeconds(5),()->{
            var pool=Executors.newFixedThreadPool(2);var cancel=new AtomicBoolean();
            var job=new ProgressivePreview(1024,1024,2,pool,cancel::get,(x,z)->{});job.start(true);
            while(job.queuedRows()<64)Thread.sleep(1);
            cancel.set(true);pool.shutdown();assertTrue(pool.awaitTermination(2,TimeUnit.SECONDS));
            assertTrue(job.queuedRows()<=64);
        });
    }
    @Test void sampleFailuresAreReportedAndDoNotScheduleRefinement() {
        assertTimeoutPreemptively(Duration.ofSeconds(5),()->{
            try(var pool=Executors.newFixedThreadPool(2)) {
                var job=new ProgressivePreview(64,64,2,pool,()->false,(x,z)->{throw new IllegalStateException("sample failed");});
                job.start(true);while(job.failure()==null)Thread.sleep(1);
                assertEquals("sample failed",job.failure().getMessage());assertFalse(job.complete());
            }
        });
    }
}
