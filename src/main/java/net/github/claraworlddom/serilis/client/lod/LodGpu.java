package net.github.claraworlddom.serilis.client.lod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.TlsfAllocator;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.common.world.lod.LodMesh;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Render-thread vertex pools. The budget covers actual reserved heaps, including fragmentation and empty space. */
final class LodGpu implements AutoCloseable {
    private static final int HEAP = 16 << 20;

    static final class Mesh {
        final int opaqueQuads, waterQuads, minY, maxY;
        final long bytes;
        boolean opaqueUploaded, waterUploaded;
        TlsfAllocator.@Nullable Allocation opaque, water;
        Mesh(LodMesh mesh) {
            opaqueQuads=mesh.opaqueQuads(); waterQuads=mesh.waterQuads(); minY=mesh.minY; maxY=mesh.maxY; bytes=mesh.bytes();
        }
    }

    private static final class Heap extends TlsfAllocator.Heap {
        final GpuBuffer buffer;
        final TlsfAllocator allocator;
        final int bytes;
        Heap(int bytes, String label) {
            super(bytes);
            this.bytes=bytes;
            buffer=RenderSystem.getDevice().createBuffer(()->label,GpuBuffer.USAGE_VERTEX|GpuBuffer.USAGE_COPY_DST,bytes);
            allocator=new TlsfAllocator(this);
        }
    }

    private final List<Heap> opaque=new ArrayList<>(),water=new ArrayList<>();
    private long live, reserved;

    private TlsfAllocator.@Nullable Allocation allocate(List<Heap> pools,int bytes,String label) {
        if(bytes==0)return null;
        for(Heap heap:pools) {
            var allocation=heap.allocator.allocate(bytes,LodMesh.BYTES_PER_VERTEX);
            if(allocation!=null)return allocation;
        }
        int size=Math.max(bytes,(int)Math.min(HEAP,Math.max(0,SerilisClientConfig.lodGpuBytes()-reserved)));
        if(reserved+size>SerilisClientConfig.lodGpuBytes())return null;
        Heap heap=new Heap(size,label); pools.add(heap); reserved+=size;
        return heap.allocator.allocate(bytes,LodMesh.BYTES_PER_VERTEX);
    }

    /** Null means arena pressure; the manager evicts cold meshes before retrying. */
    @Nullable Mesh stage(LodMesh mesh) {
        Mesh result=new Mesh(mesh);
        result.opaque=allocate(opaque,mesh.opaque.length*4,"Serilis LoD opaque");
        if(mesh.opaque.length>0 && result.opaque==null)return null;
        result.water=allocate(water,mesh.water.length*4,"Serilis LoD water");
        if(mesh.water.length>0 && result.water==null) { release(result.opaque,opaque); return null; }
        try {
            upload(result.opaque,mesh.opaque); upload(result.water,mesh.water);
        } catch(RuntimeException e) { release(result.opaque,opaque); release(result.water,water); throw e; }
        result.opaqueUploaded=result.waterUploaded=true;
        live+=result.bytes;
        return result;
    }

    private static void upload(TlsfAllocator.@Nullable Allocation allocation,int[] data) {
        if(allocation==null)return;
        ByteBuffer bytes=MemoryUtil.memAlloc(data.length*4);
        try {
            bytes.asIntBuffer().put(data);
            Heap heap=(Heap)allocation.getHeap();
            // The renderer's command encoder owns transfer ordering; no permanently reserved private staging ring.
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(heap.buffer.slice(allocation.getOffsetFromHeap(),bytes.remaining()),bytes);
        } finally { MemoryUtil.memFree(bytes); }
    }

    private void release(TlsfAllocator.@Nullable Allocation allocation,List<Heap> pools) {
        if(allocation==null)return;
        Heap heap=(Heap)allocation.getHeap(); heap.allocator.free(allocation);
        if(heap.allocator.isCompletelyFree()) { pools.remove(heap); reserved-=heap.bytes; heap.buffer.close(); }
    }

    void flush() { }
    void free(Mesh mesh) { release(mesh.opaque,opaque); release(mesh.water,water); live-=mesh.bytes; }
    long bytes() { return live; }
    long allocatedBytes() { return reserved; }
    TlsfAllocator.@Nullable Allocation opaqueAllocation(Mesh mesh) { return mesh.opaque; }
    TlsfAllocator.@Nullable Allocation waterAllocation(Mesh mesh) { return mesh.water; }
    GpuBuffer opaqueBuffer(TlsfAllocator.Allocation allocation) { return ((Heap)allocation.getHeap()).buffer; }
    GpuBuffer waterBuffer(TlsfAllocator.Allocation allocation) { return ((Heap)allocation.getHeap()).buffer; }

    @Override public void close() {
        for(Heap heap:opaque)heap.buffer.close(); for(Heap heap:water)heap.buffer.close();
        opaque.clear();water.clear();live=reserved=0;
    }
}
