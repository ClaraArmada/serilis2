package net.github.claraworlddom.serilis.client.lod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.StagingBuffer;
import com.mojang.blaze3d.vertex.TlsfAllocator;
import com.mojang.blaze3d.vertex.UberGpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.device.GpuDevice;
import net.github.claraworlddom.serilis.common.world.lod.LodMesh;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * Distant terrain meshes on the GPU: two pooled vertex buffers (opaque and water, 64 MB heaps carved up by a TLSF
 * allocator) filled through a staging buffer, so a tile is one allocation and every tile in a heap can be drawn by one
 * indirect multi-draw. Render thread only.
 */
final class LodGpu implements AutoCloseable {
    private static final int HEAP = 64 << 20, STAGING = 32 << 20;

    /** One tile's allocations (the key into the pools), with what's needed to draw and cull it. */
    static final class Mesh {
        final int opaqueQuads, waterQuads, minY, maxY;
        boolean opaqueUploaded, waterUploaded;

        Mesh(LodMesh mesh) {
            this.opaqueQuads = mesh.opaqueQuads();
            this.waterQuads = mesh.waterQuads();
            this.minY = mesh.minY;
            this.maxY = mesh.maxY;
        }
    }

    private final StagingBuffer staging;
    private final UberGpuBuffer<Mesh> opaque, water;

    LodGpu() {
        GpuDevice device = RenderSystem.getDevice();
        staging = StagingBuffer.create("Serilis LoD", device, STAGING);
        opaque = new UberGpuBuffer<>("Serilis LoD opaque", GpuBuffer.USAGE_VERTEX, HEAP, LodMesh.BYTES_PER_VERTEX, staging);
        water = new UberGpuBuffer<>("Serilis LoD water", GpuBuffer.USAGE_VERTEX, HEAP, LodMesh.BYTES_PER_VERTEX, staging);
    }

    /** Stages a mesh for upload; null if the staging buffer is full this frame (try again next frame). */
    @Nullable Mesh stage(LodMesh mesh) {
        Mesh m = new Mesh(mesh);
        if (mesh.opaque.length > 0 && !add(opaque, m, mesh.opaque, true)) return null;
        if (mesh.water.length > 0 && !add(water, m, mesh.water, false)) {
            if (mesh.opaque.length > 0) opaque.removeAllocation(m);
            return null;
        }
        return m;
    }

    private static boolean add(UberGpuBuffer<Mesh> pool, Mesh m, int[] data, boolean isOpaque) {
        ByteBuffer bytes = MemoryUtil.memAlloc(data.length * 4);
        try {
            bytes.asIntBuffer().put(data);
            return pool.addAllocation(m, key -> {
                if (isOpaque) key.opaqueUploaded = true;
                else key.waterUploaded = true;
            }, bytes);
        } finally {
            MemoryUtil.memFree(bytes);
        }
    }

    /** Copies everything staged into the pools. */
    void flush() {
        GpuDevice device = RenderSystem.getDevice();
        try (StagingBuffer.Uploader uploader = staging.startUploading(device.createCommandEncoder())) {
            opaque.uploadStagedAllocations(device, uploader);
            water.uploadStagedAllocations(device, uploader);
        }
    }

    void free(Mesh m) {
        opaque.removeAllocation(m);
        water.removeAllocation(m);
    }

    TlsfAllocator.@Nullable Allocation opaqueAllocation(Mesh m) {
        return opaque.getAllocation(m);
    }

    TlsfAllocator.@Nullable Allocation waterAllocation(Mesh m) {
        return water.getAllocation(m);
    }

    GpuBuffer opaqueBuffer(TlsfAllocator.Allocation a) {
        return opaque.getGpuBuffer(a);
    }

    GpuBuffer waterBuffer(TlsfAllocator.Allocation a) {
        return water.getGpuBuffer(a);
    }

    @Override
    public void close() {
        opaque.close();
        water.close();
        staging.close();
    }
}
