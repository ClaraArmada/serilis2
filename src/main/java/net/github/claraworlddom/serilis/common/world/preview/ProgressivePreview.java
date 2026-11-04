package net.github.claraworlddom.serilis.common.world.preview;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** Refines the same pixel lattice without resampling pixels. Publication is bounded; consumers own drawing. */
public final class ProgressivePreview {
    @FunctionalInterface public interface Sampler { void sample(int x, int z); }
    public record Row(int z, int step) {}
    private final int width, height, workers;
    private final Executor executor;
    private final BooleanSupplier cancelled;
    private final Sampler sampler;
    private final ArrayBlockingQueue<Row> rows = new ArrayBlockingQueue<>(64);
    private volatile Throwable failure;
    private volatile boolean complete;

    public ProgressivePreview(int width, int height, int workers, Executor executor, BooleanSupplier cancelled, Sampler sampler) {
        if(width<1 || height<1 || workers<1)throw new IllegalArgumentException("empty preview");
        this.width=width;this.height=height;this.workers=workers;this.executor=executor;this.cancelled=cancelled;this.sampler=sampler;
    }
    public void start(boolean progressive) { pass(progressive ? 8 : 1, 0); }
    public Row poll() { return rows.poll(); }
    public boolean complete() { return complete && rows.isEmpty(); }
    public Throwable failure() { return failure; }
    public int queuedRows() { return rows.size(); }

    private void pass(int step, int previous) {
        AtomicInteger next=new AtomicInteger(), remaining=new AtomicInteger(workers);
        for(int worker=0;worker<workers;worker++)executor.execute(()->{
            try {
                for(int z;(z=next.getAndAdd(step))<height;) {
                    if(cancelled.getAsBoolean() || failure!=null)return;
                    for(int x=0;x<width;x+=step) {
                        if(cancelled.getAsBoolean() || failure!=null)return;
                        if(previous==0 || x%previous!=0 || z%previous!=0)sampler.sample(x,z);
                    }
                    Row row=new Row(z,step);
                    while(!rows.offer(row,50,TimeUnit.MILLISECONDS))if(cancelled.getAsBoolean() || failure!=null)return;
                }
            } catch(InterruptedException e) { Thread.currentThread().interrupt(); if(!cancelled.getAsBoolean())failure=e; }
            catch(Throwable t) { failure=t; }
            finally {
                if(remaining.decrementAndGet()==0 && !cancelled.getAsBoolean() && failure==null) {
                    if(step==1)complete=true;
                    else pass(1,step); // one linear refinement preserves spatial cache locality
                }
            }
        });
    }
}
