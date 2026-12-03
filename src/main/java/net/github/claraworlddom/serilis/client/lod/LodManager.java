package net.github.claraworlddom.serilis.client.lod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.TlsfAllocator;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.client.wrap.ClientWrap;
import net.github.claraworlddom.serilis.common.network.TerrainParamsPayload;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.lod.LodColumns;
import net.github.claraworlddom.serilis.common.world.lod.ByteBoundedQueue;
import net.github.claraworlddom.serilis.common.world.lod.LodSectionMask;
import net.github.claraworlddom.serilis.common.world.lod.LodMesh;
import net.github.claraworlddom.serilis.common.world.lod.LodMesher;
import net.github.claraworlddom.serilis.common.world.lod.LodSelector;
import net.github.claraworlddom.serilis.common.world.lod.LodTile;
import net.github.claraworlddom.serilis.common.world.lod.TerrainLodSampler;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Util;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CancellationException;

/**
 * Distant terrain (level of detail), client side. Each frame it picks the tiles around the camera
 * ({@link LodSelector}), has missing or outdated ones built on background threads (from chunks the player has seen,
 * {@link LodObserved}, and elsewhere from the terrain functions, {@link TerrainLodSampler}), uploads finished meshes a
 * few megabytes per frame, and draws them after native opaque terrain, before native transparency. Native pixels
 * take priority in ready columns; fallback remains at silhouettes and while sections are still being prepared.
 * While finer tiles are still being built their parent is drawn instead, preserving coarse coverage.
 * <p>
 * Tiles are built and stored by canonical position (on a wrapping planet, the copy within the map) and drawn at the
 * copy nearest the camera, so distant terrain carries on across the east-west seam.
 */
public final class LodManager {
    private static final int UPLOAD_BYTES_PER_FRAME = 12 << 20;
    private static final int EVICT_AFTER_FRAMES = 1200;
    private static final int MAX_TILES = 32768;
    private static final double SPLIT = 2.5;
    /** Tiles that may be pruned when the game's chunks cover them: up to this level (16 chunks across). */
    private static final int MASK_PRUNE_LEVEL = 3;

    private static @Nullable LodManager instance;
    private static final Map<Identifier, TerrainParamsPayload> PARAMS = new ConcurrentHashMap<>();

    /** One tile: its build state, and its mesh once built. */
    static final class Tile {
        final long key;
        final AtomicInteger version = new AtomicInteger();
        volatile int builtVersion = -1;
        volatile boolean building;
        volatile int completedVersion = -1;
        volatile int wantedFrame;
        int usedFrame;
        LodGpu.@Nullable Mesh mesh;

        Tile(long key) {
            this.key = key;
        }
    }

    private record Built(Tile tile, int version, LodMesh mesh) {
    }

    private final ClientLevel level;
    private final LodPalette palette = new LodPalette();
    private final LodObserved observed = new LodObserved(palette);
    private final boolean seafloor = SerilisClientConfig.lodSeafloor();
    private final LodMesher mesher = new LodMesher(palette::colour, seafloor);
    private final Map<Long, Tile> tiles = new ConcurrentHashMap<>();
    private final ByteBoundedQueue<Built> built = new ByteBoundedQueue<>(b -> b.mesh.bytes());
    private @Nullable Built waiting;
    private final Set<Long> scanQueue = ConcurrentHashMap.newKeySet();
    private final Map<Long, Long> scanDue = new ConcurrentHashMap<>();
    private volatile @Nullable TerrainLodSampler sampler;
    private boolean samplerRequested;
    private @Nullable ThreadPoolExecutor pool;
    private int poolThreads;
    private @Nullable LodGpu gpu;
    private volatile int frame;
    private volatile boolean closed;
    private final int blockDetail = SerilisClientConfig.lodBlockDetail();

    // per-frame GPU resources
    private @Nullable GpuBuffer uniforms, instances, commands;
    private @Nullable GpuTexture mask;
    private @Nullable GpuTextureView maskView;
    private @Nullable GpuTexture nativeDepth;
    private @Nullable GpuTextureView nativeDepthView;
    private int maskSize = -1;
    private byte[] maskData = new byte[0];
    private int maskOriginX, maskOriginZ;
    private int maskMinSectionY, maskLayers, maskFrame;

    private LodManager(ClientLevel level) {
        this.level = level;
    }

    // ---------------------------------------------------------------- lifecycle

    /** The manager for the current level, created on demand; null when distant terrain is off or there's no level. */
    static @Nullable LodManager get() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || !SerilisClientConfig.lodEnabled()) {
            reset();
            return null;
        }
        if (instance != null && (instance.level != level || instance.blockDetail != SerilisClientConfig.lodBlockDetail()
                || instance.seafloor != SerilisClientConfig.lodSeafloor())) reset();
        if (instance == null) instance = new LodManager(level);
        return instance;
    }

    static @Nullable LodManager current() {
        return instance;
    }

    public static void reset() {
        if (instance != null) {
            instance.close();
            instance = null;
        }
    }

    public static void onTerrainParams(TerrainParamsPayload params) {
        PARAMS.put(params.dimension(), params);
    }

    public static void onLogout() {
        reset();
        PARAMS.clear();
        synchronized (CLIENT_TERRAIN) {
            CLIENT_TERRAIN.clear();
        }
    }

    private void close() {
        closed = true;
        if (pool != null) pool.shutdownNow();
        built.close();
        waiting = null;
        observed.close();
        scanDue.clear(); scanQueue.clear();
        sampler = null;
        RenderSystem.assertOnRenderThread();
        if (gpu != null) gpu.close();
        palette.close();
        for (GpuBuffer b : new GpuBuffer[]{uniforms, instances, commands}) if (b != null) b.close();
        if (maskView != null) maskView.close();
        if (mask != null) mask.close();
        if (nativeDepthView != null) nativeDepthView.close();
        if (nativeDepth != null) nativeDepth.close();
        tiles.clear();
    }

    /** How far distant terrain reaches (blocks); 0 when it's off. */
    static double distanceBlocks() {
        if (instance == null || !SerilisClientConfig.lodEnabled()) return 0;
        double distance = SerilisClientConfig.lodDistanceChunks() * 16.0;
        int width = ClientWrap.width();
        // on a wrapping planet, no further than half way round
        return width > 0 ? Math.min(distance, width / 2.0) : distance;
    }

    /** Where the camera's far clipping plane needs to be for distant terrain (blocks); 0 when it's off. */
    public static double farPlane() {
        double distance = distanceBlocks();
        return distance <= 0 ? 0 : distance * 1.5 + 1024;
    }

    // ---------------------------------------------------------------- terrain

    private @Nullable TerrainLodSampler sampler() {
        TerrainLodSampler current = sampler;
        if (current != null || samplerRequested) return current;
        samplerRequested = true;
        Identifier dimension = level.dimension().identifier();
        // single player: the server's own terrain (no second copy in memory); else from the server's settings
        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) {
            ServerLevel serverLevel = server.getLevel(level.dimension());
            if (serverLevel != null && serverLevel.getChunkSource().getGenerator() instanceof SLChunkGenerator generator) {
                TerrainSections terrain = generator.terrainSections(serverLevel.getChunkSource().randomState());
                return sampler = new TerrainLodSampler(terrain, palette::terrainMaterial);
            }
        }
        TerrainParamsPayload params = PARAMS.get(dimension);
        if (params == null) {
            samplerRequested = false; // not (yet) told: distant terrain shows only seen chunks meanwhile
            return null;
        }
        TectonicTerrain terrain = new TectonicTerrain(params.terrainSeed(), params.seaLevel(), params.shape(), params.verticalScale(), params.erosionStrength(), 1, params.generationRevision(), params.period());
        TerrainSections sections = new TerrainSections(terrain, new ClimateModel(terrain, params.seaLevel()), params.seaLevel());
        return sampler = new TerrainLodSampler(sections, palette::terrainMaterial);
    }

    /**
     * The terrain of the dimension the client is in, for client-side tools (the debug map): the server's own in single
     * player, else built from the settings the server shared (null if it shares none).
     */
    public static @Nullable TerrainSections clientTerrain(net.minecraft.client.multiplayer.ClientLevel level) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) {
            ServerLevel serverLevel = server.getLevel(level.dimension());
            if (serverLevel != null && serverLevel.getChunkSource().getGenerator() instanceof SLChunkGenerator generator) {
                return generator.terrainSections(serverLevel.getChunkSource().randomState());
            }
            return null;
        }
        TerrainParamsPayload params = PARAMS.get(level.dimension().identifier());
        if (params == null) return null;
        // built once per set of settings (building the river routing takes seconds)
        synchronized (CLIENT_TERRAIN) {
            return CLIENT_TERRAIN.computeIfAbsent(params, p -> {
                TectonicTerrain terrain = new TectonicTerrain(p.terrainSeed(), p.seaLevel(), p.shape(), p.verticalScale(),
                        p.erosionStrength(), 1, p.generationRevision(), p.period());
                return new TerrainSections(terrain, new ClimateModel(terrain, p.seaLevel()), p.seaLevel());
            });
        }
    }

    private static final Map<TerrainParamsPayload, TerrainSections> CLIENT_TERRAIN = new java.util.HashMap<>();

    // ---------------------------------------------------------------- canonical positions

    /** The chunk x of the copy within the map (wrapping planets), else the chunk x itself. */
    static int canonicalChunk(int chunkX) {
        int width = ClientWrap.width();
        if (width <= 0) return chunkX;
        int chunks = width >> 4;
        return Math.floorMod(chunkX + chunks / 2, chunks) - chunks / 2;
    }

    /** The canonical key of a tile seen at frame position {@code key}. */
    private static long canonical(long key) {
        int width = ClientWrap.width();
        int level = LodTile.level(key), span = LodTile.span(level);
        if (width <= 0 || width % span != 0) return key;
        int n = width / span;
        int tx = Math.floorMod(LodTile.tileX(key) + n / 2, n) - n / 2;
        return LodTile.key(level, tx, LodTile.tileZ(key));
    }

    // ---------------------------------------------------------------- chunks seen

    /** A chunk arrived or changed: scan it (soon, batched; changes settle for a second first). */
    public static void onChunk(int chunkX, int chunkZ, boolean changed) {
        LodManager m = instance;
        if (m == null) return;
        if (m.closed || m.scanDue.size() >= 4096) return;
        long key = net.minecraft.world.level.ChunkPos.pack(chunkX, chunkZ);
        m.scanDue.merge(key, System.currentTimeMillis() + (changed ? 1000 : 0), Math::max);
    }

    private void scheduleScans() {
        if (scanDue.isEmpty()) return;
        long now = System.currentTimeMillis();
        int limit = SerilisClientConfig.lodRememberedChunks();
        if (limit == 0) {
            scanDue.clear();
            return;
        }
        for (var it = scanDue.entrySet().iterator(); it.hasNext(); ) {
            if (pool().getQueue().size() >= SerilisClientConfig.lodQueuedJobs()) break;
            var e = it.next();
            if (e.getValue() > now) continue;
            it.remove();
            long key = e.getKey();
            if (!scanQueue.add(key)) continue;
            pool().execute(new Job(-1, () -> {
                try {
                    if (closed || Thread.currentThread().isInterrupted()) return;
                    int cx = net.minecraft.world.level.ChunkPos.getX(key), cz = net.minecraft.world.level.ChunkPos.getZ(key);
                    LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                    if (chunk == null) return;
                    int canonicalX = canonicalChunk(cx);
                    observed.scan(level, chunk, canonicalX, limit);
                    if (!closed) dirty(canonicalX, cz);
                } catch (Throwable t) {
                    Serilis.LOGGER.debug("Distant terrain: couldn't scan a chunk", t);
                } finally {
                    scanQueue.remove(key);
                }
            }, null));
        }
    }

    /** Every built tile over this chunk is out of date. */
    private void dirty(int canonicalChunkX, int chunkZ) {
        int bx = canonicalChunkX << 4, bz = chunkZ << 4;
        for (int level = 0; level <= LodTile.MAX_LEVEL; level++) {
            int cell = LodTile.cellSize(level), span = LodTile.span(level);
            // A coarse cell only reads its centre chunk; unrelated edits must not repeatedly cancel a whole parent.
            int sampleX = Math.floorDiv(bx, cell) * cell + cell / 2, sampleZ = Math.floorDiv(bz, cell) * cell + cell / 2;
            if (cell > 16 && (sampleX < bx || sampleX >= bx + 16 || sampleZ < bz || sampleZ >= bz + 16)) continue;
            for (int tz = Math.floorDiv(bz - cell, span); tz <= Math.floorDiv(bz + 15 + cell, span); tz++) {
                for (int tx = Math.floorDiv(bx - cell, span); tx <= Math.floorDiv(bx + 15 + cell, span); tx++) {
                    Tile tile = tiles.get(canonical(LodTile.key(level, tx, tz)));
                    if (tile != null) tile.version.incrementAndGet();
                }
            }
        }
    }

    // ---------------------------------------------------------------- building

    /** A queued task: lower priority runs first (chunk scans at -1, then tiles nearest in span units). */
    private record Job(double priority, Runnable task, @Nullable Tile tile) implements Runnable, Comparable<Job> {
        @Override
        public void run() {
            task.run();
        }

        @Override
        public int compareTo(Job other) {
            return Double.compare(priority, other.priority);
        }
    }

    private ThreadPoolExecutor pool() {
        int threads = SerilisClientConfig.lodThreads();
        if (pool == null) {
            AtomicInteger count = new AtomicInteger();
            pool = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new PriorityBlockingQueue<>(), r -> {
                Thread t = new Thread(r, "Serilis distant terrain #" + count.incrementAndGet());
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
            pool.allowCoreThreadTimeOut(true);
            poolThreads = threads;
        } else if (poolThreads != threads) {
            // Keep one queue: retiring an executor used to retain all its obsolete work beside the new pool.
            if (threads > poolThreads) { pool.setMaximumPoolSize(threads); pool.setCorePoolSize(threads); }
            else { pool.setCorePoolSize(threads); pool.setMaximumPoolSize(threads); }
            poolThreads = threads;
        }
        return pool;
    }

    private void request(Tile tile, double priority) {
        tile.wantedFrame = frame;
        int version = tile.version.get();
        if (closed || tiles.get(tile.key) != tile || tile.building || tile.builtVersion == version || tile.completedVersion >= 0
                || built.bytes() >= SerilisClientConfig.lodCompletedBytes()) return;
        var queue = pool().getQueue();
        if (queue.size() >= SerilisClientConfig.lodQueuedJobs()) {
            // Coverage jobs may replace a queued refinement; a full queue must not leave another quadrant empty.
            Job worst = null;
            if (priority < 0) for (Runnable r : queue) {
                Job job = (Job) r;
                if (job.tile != null && job.priority > priority && (worst == null || job.priority > worst.priority)) worst = job;
            }
            if (worst == null || !queue.remove(worst)) return;
            worst.tile.building = false;
        }
        tile.building = true;
        pool().execute(new Job(priority, () -> build(tile, version), tile));
    }

    private void build(Tile tile, int version) {
        try {
            if (cancelled(tile, version)) return;
            int level = LodTile.level(tile.key);
            LodColumns columns = new LodColumns(level);
            if (!overlayObserved(columns, tile.key, true)) {
                TerrainLodSampler s = sampler;
                if (s == null && !anyObserved(tile.key)) return; // nothing to show yet
                if (s != null) s.fill(columns, LodTile.tileX(tile.key), LodTile.tileZ(tile.key), () -> cancelled(tile, version));
                overlayObserved(columns, tile.key, false);
            }
            if (cancelled(tile, version)) return;
            LodMesh mesh = mesher.mesh(columns, level <= blockDetail ? LodMesher.Style.BLOCKS : LodMesher.Style.SMOOTH);
            if (!cancelled(tile, version)) {
                tile.completedVersion = version;
                if (!built.offer(new Built(tile, version, mesh), SerilisClientConfig.lodQueuedJobs(), SerilisClientConfig.lodCompletedBytes()))
                    tile.completedVersion = -1;
            }
        } catch (CancellationException ignored) {
        } catch (Throwable t) {
            Serilis.LOGGER.warn("Distant terrain: couldn't build tile {}", LodTile.toString(tile.key), t);
        } finally {
            tile.building = false;
        }
    }

    private boolean cancelled(Tile tile, int version) {
        return closed || Thread.currentThread().isInterrupted() || tiles.get(tile.key) != tile
                || (tile.builtVersion >= 0 && tile.version.get() != version) || frame - tile.wantedFrame > 120;
    }

    /**
     * Copies seen chunks into the tile's cells. With {@code dryRun}, only reports whether every cell is covered
     * (then the terrain functions aren't needed at all).
     */
    /** The last blocky level cross-fades into the smooth level beyond it. */
    private static boolean crossFades(int level) {
        int blockDetail = SerilisClientConfig.lodBlockDetail();
        return level == blockDetail && blockDetail < LodTile.MAX_LEVEL;
    }

    /** Where a cross-fading level has handed over completely: where the selection moves to the next level up. */
    private static float handoverDistance(int level) {
        return (float) (SPLIT * LodTile.span(level + 1));
    }

    private boolean overlayObserved(LodColumns columns, long key, boolean dryRun) {
        if (observed.size() == 0) return false;
        int level = LodTile.level(key), cell = LodTile.cellSize(level), span = LodTile.span(level);
        int originX = LodTile.tileX(key) * span, originZ = LodTile.tileZ(key) * span;
        LodObserved.Chunk last = null;
        int lastX = Integer.MIN_VALUE, lastZ = 0;
        boolean all = true;
        for (int z = -LodTile.BORDER; z < LodTile.CELLS + LodTile.BORDER; z++) {
            for (int x = -LodTile.BORDER; x < LodTile.CELLS + LodTile.BORDER; x++) {
                int bx = originX + x * cell + cell / 2, bz = originZ + z * cell + cell / 2;
                int cx = canonicalChunk(bx >> 4), cz = bz >> 4;
                if (cx != lastX || cz != lastZ) {
                    last = observed.chunk(cx, cz);
                    lastX = cx;
                    lastZ = cz;
                }
                if (last == null) {
                    all = false;
                    if (dryRun) return false;
                    continue;
                }
                int observedColumn = (bz & 15) << 4 | (bx & 15);
                if (last.start[observedColumn] == last.start[observedColumn + 1]) {
                    all = false;
                    if (dryRun) return false; // a water-only observation still needs its procedural floor
                }
                if (!dryRun) LodObserved.copy(last, bx & 15, bz & 15, columns, LodColumns.cell(x, z));
            }
        }
        if (dryRun && all) {
            // covered: fill for real
            overlayObserved(columns, key, false);
        }
        return all;
    }

    private boolean anyObserved(long key) {
        int level = LodTile.level(key), span = LodTile.span(level);
        int x0 = (LodTile.tileX(key) * span) >> 4, z0 = (LodTile.tileZ(key) * span) >> 4, n = Math.max(1, span >> 4);
        int step = Math.max(1, n / 16);
        for (int z = 0; z < n; z += step) for (int x = 0; x < n; x += step) if (observed.has(canonicalChunk(x0 + x), z0 + z)) return true;
        return false;
    }

    private void uploadBuilt() {
        LodGpu g = gpu();
        int bytes = 0;
        Built b;
        while (bytes < UPLOAD_BYTES_PER_FRAME && ((b = waiting == null ? built.poll() : waiting) != null)) {
            waiting = null;
            if (b.tile.completedVersion == b.version) b.tile.completedVersion = -1;
            if (cancelled(b.tile, b.version)) continue;
            if (b.mesh.bytes() > SerilisClientConfig.lodGpuBytes()) continue;
            makeGpuRoom(b.mesh.bytes(), b.tile);
            LodGpu.Mesh mesh = b.mesh.isEmpty() ? null : g.stage(b.mesh);
            while (mesh == null && !b.mesh.isEmpty() && evictGpuTile(b.tile)) mesh = g.stage(b.mesh);
            if (mesh == null && !b.mesh.isEmpty() && b.tile.mesh != null) {
                g.free(b.tile.mesh); b.tile.mesh = null; b.tile.builtVersion = -1;
                mesh = g.stage(b.mesh);
            }
            if (mesh == null && !b.mesh.isEmpty()) {
                waiting = b; // one bounded retry outside the completed queue
                b.tile.completedVersion = b.version;
                break;
            }
            if (b.tile.mesh != null) g.free(b.tile.mesh);
            b.tile.mesh = mesh;
            b.tile.builtVersion = b.version;
            bytes += (b.mesh.opaque.length + b.mesh.water.length) * 4;
        }
        g.flush();
    }

    private void makeGpuRoom(long bytes, Tile replacing) {
        LodGpu g = gpu();
        long old = replacing.mesh == null ? 0 : replacing.mesh.bytes;
        if (g.bytes() + bytes - old <= SerilisClientConfig.lodGpuBytes()) return;
        List<Tile> candidates = new ArrayList<>(tiles.values());
        candidates.sort(java.util.Comparator.comparingInt(t -> t.usedFrame));
        for (Tile t : candidates) {
            if (t == replacing || t.mesh == null) continue;
            g.free(t.mesh); t.mesh = null; t.builtVersion = -1;
            if (g.bytes() + bytes - old <= SerilisClientConfig.lodGpuBytes()) break;
        }
    }

    private boolean evictGpuTile(Tile keep) {
        Tile oldest = null;
        for (Tile t : tiles.values()) {
            if (t == keep || t.mesh == null) continue;
            if (oldest == null || t.usedFrame < oldest.usedFrame
                    || (t.usedFrame == oldest.usedFrame && LodTile.level(t.key) < LodTile.level(oldest.key))) oldest = t;
        }
        if (oldest == null) return false;
        gpu().free(oldest.mesh); oldest.mesh = null; oldest.builtVersion = -1;
        return true;
    }

    private LodGpu gpu() {
        if (gpu == null) gpu = new LodGpu();
        return gpu;
    }

    // ---------------------------------------------------------------- frame

    /** Native opaque geometry and its terrain fog are ready; resume the caller's pass for native transparency. */
    public static RenderPass afterOpaque(RenderPass nativePass, RenderTarget target, CameraRenderState camera) {
        LodManager manager = get();
        if (manager == null) return nativePass;
        nativePass.close();
        manager.captureNativeDepth(target);
        manager.render(camera,camera.viewRotationMatrix,target);
        RenderPass resumed = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Native transparency after distant terrain",target.getColorTextureView(),Optional.empty(),
                target.getDepthTextureView(),OptionalDouble.empty());
        RenderSystem.bindDefaultUniforms(resumed);
        return resumed;
    }

    private void captureNativeDepth(RenderTarget target) {
        GpuTexture source = target.getDepthTexture();
        int width = source.getWidth(0), height = source.getHeight(0);
        if (nativeDepth == null || nativeDepth.getWidth(0) != width || nativeDepth.getHeight(0) != height
                || nativeDepth.getFormat() != source.getFormat()) {
            if (nativeDepthView != null) nativeDepthView.close();
            if (nativeDepth != null) nativeDepth.close();
            nativeDepth = RenderSystem.getDevice().createTexture("Serilis native opaque depth",
                    GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,source.getFormat(),width,height,1,1);
            nativeDepthView = RenderSystem.getDevice().createTextureView(nativeDepth);
        }
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(source,nativeDepth,0,0,0,0,0,width,height);
    }

    /**
     * Whether the camera is inside solid blocks (a spectator passing through rock) or below the ground. Native chunks
     * then leave pixels empty that are not gaps (their faces seen from behind are culled), and the depth handover would
     * fill them with distant terrain (cross-sections of the surface): the section mask decides instead.
     */
    private static boolean cameraBuried(CameraRenderState camera) {
        var level = Minecraft.getInstance().level;
        if (level == null) return false;
        net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(camera.pos);
        var state = level.getBlockState(at);
        if (!state.isAir() && state.getFluidState().isEmpty() && state.isSolidRender()) return true;
        int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
        return camera.pos.y < surface - 2;
    }

    /** Draws after native opaque geometry, before native water, using the current terrain/underwater fog. */
    private void render(CameraRenderState camera, Matrix4fc modelView, RenderTarget target) {
        frame++;
        observed.trim();
        scheduleScans();
        double distance = distanceBlocks();
        if (distance <= 0) return;
        Minecraft minecraft = Minecraft.getInstance();
        sampler();
        uploadBuilt();

        Vec3 cam = camera.pos;
        int renderDistance = minecraft.options.getEffectiveRenderDistance();
        updateMask(cam, renderDistance);
        int minLevel = 0;
        LodSelector.Params params = new LodSelector.Params(cam.x, cam.z, distance, SPLIT, minLevel);

        // pick tiles, ask for the missing ones, and decide what to draw (a parent where children aren't ready)
        List<long[]> draws = new ArrayList<>(); // {frame key, canonical key}
        int top = params.topLevel(), span = LodTile.span(top);
        int x0 = (int) Math.floor((cam.x - distance) / span), x1 = (int) Math.floor((cam.x + distance) / span);
        int z0 = (int) Math.floor((cam.z - distance) / span), z1 = (int) Math.floor((cam.z + distance) / span);
        // Establish complete coarse coverage before one root's recursive refinements fill the bounded queue.
        for (int tz = z0; tz <= z1; tz++) for (int tx = x0; tx <= x1; tx++) {
            if (LodSelector.distance(params, top, tx, tz) < distance) request(tile(canonical(LodTile.key(top, tx, tz))), -2);
        }
        Map<Long, Boolean> coverMemo = new HashMap<>();
        for (int tz = z0; tz <= z1; tz++) {
            for (int tx = x0; tx <= x1; tx++) visit(params, top, tx, tz, draws, coverMemo);
        }
        if (SerilisClientConfig.lodDitherTransitions()) crossFade(draws);

        Frustum frustum = camera.cullFrustum;
        LodGpu g = gpu();
        // instance data and indirect commands, grouped by pool heap (one multi-draw per heap)
        Map<GpuBuffer, List<int[]>> opaqueDraws = new HashMap<>(), waterDraws = new HashMap<>();
        List<int[]> instanceData = new ArrayList<>();
        int maxQuads = 0;
        int width = ClientWrap.width();
        for (long[] d : draws) {
            Tile tile = tiles.get(d[1]);
            if (tile == null || tile.mesh == null) continue;
            LodGpu.Mesh mesh = tile.mesh;
            int level = LodTile.level(d[0]), cell = LodTile.cellSize(level), tileSpan = LodTile.span(level);
            long originX = (long) LodTile.tileX(d[0]) * tileSpan, originZ = (long) LodTile.tileZ(d[0]) * tileSpan;
            if (frustum != null && !frustum.isVisible(new AABB(originX, mesh.minY, originZ, originX + tileSpan, mesh.maxY, originZ + tileSpan))) continue;
            tile.usedFrame = frame;
            int instance = instanceData.size();
            instanceData.add(new int[]{(int) originX - LodTile.BORDER * cell, (int) originZ - LodTile.BORDER * cell,
                    Float.floatToRawIntBits(cell / (float) LodTile.UNITS), d.length > 2 ? (int) d[2] : 0});
            TlsfAllocator.Allocation a = g.opaqueAllocation(mesh);
            if (a != null && mesh.opaqueQuads > 0 && mesh.opaqueUploaded) {
                opaqueDraws.computeIfAbsent(g.opaqueBuffer(a), k -> new ArrayList<>())
                        .add(new int[]{mesh.opaqueQuads * 6, (int) (a.getOffsetFromHeap() / LodMesh.BYTES_PER_VERTEX), instance});
                maxQuads = Math.max(maxQuads, mesh.opaqueQuads);
            }
            TlsfAllocator.Allocation w = g.waterAllocation(mesh);
            if (w != null && mesh.waterQuads > 0 && mesh.waterUploaded) {
                waterDraws.computeIfAbsent(g.waterBuffer(w), k -> new ArrayList<>())
                        .add(new int[]{mesh.waterQuads * 6, (int) (w.getOffsetFromHeap() / LodMesh.BYTES_PER_VERTEX), instance});
                maxQuads = Math.max(maxQuads, mesh.waterQuads);
            }
        }
        evict();
        if (instanceData.isEmpty()) return;
        draw(camera, modelView, distance, instanceData, opaqueDraws, waterDraws, maxQuads,target);
    }

    /**
     * Pairs every tile of the last blocky level with its smooth parent, drawn over it with the opposite cross-fade
     * (each pixel shows one or the other, by distance; see the fragment shader), when the parent is ready.
     * Draw entries become {frame key, canonical key, cross-fade float bits}.
     */
    private void crossFade(List<long[]> draws) {
        java.util.Set<Long> drawn = new java.util.HashSet<>();
        for (long[] d : draws) drawn.add(d[0]);
        java.util.Set<Long> parents = new java.util.HashSet<>();
        List<long[]> extra = new ArrayList<>();
        for (int i = 0; i < draws.size(); i++) {
            long[] d = draws.get(i);
            int level = LodTile.level(d[0]);
            if (!crossFades(level)) continue;
            long parent = LodTile.key(level + 1, LodTile.tileX(d[0]) >> 1, LodTile.tileZ(d[0]) >> 1);
            if (drawn.contains(parent)) continue;
            Tile p = tile(canonical(parent));
            request(p, 2.0); // after what's in view, before refinements far off
            if (p.mesh == null) continue;
            float end = handoverDistance(level);
            draws.set(i, new long[]{d[0], d[1], Float.floatToRawIntBits(end)});
            if (parents.add(parent)) extra.add(new long[]{parent, p.key, Float.floatToRawIntBits(-end)});
        }
        draws.addAll(extra);
    }

    /** Walks the quadtree like {@link LodSelector}, requesting builds and choosing what can be drawn now. */
    private void visit(LodSelector.Params p, int level, int tx, int tz, List<long[]> draws, Map<Long, Boolean> memo) {
        double d = LodSelector.distance(p, level, tx, tz);
        if (d >= p.distance()) return;
        long key = LodTile.key(level, tx, tz);
        if (!SerilisClientConfig.lodDepthHandover() && level <= MASK_PRUNE_LEVEL && maskCovers(key)) return;
        if (!LodSelector.splits(p, level, tx, tz)) {
            Tile tile = tile(canonical(key));
            request(tile, d / LodTile.span(level));
            if (tile.mesh != null || tile.builtVersion >= 0) draws.add(new long[]{key, tile.key});
            return;
        }
        // split: the children if they can cover this tile, else this tile itself (built for the purpose) as a stand-in
        if (covers(p, level, tx, tz, memo)) {
            for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) visit(p, level - 1, tx * 2 + dx, tz * 2 + dz, draws, memo);
            return;
        }
        Tile self = tile(canonical(key));
        request(self, -1.5 + Math.min(0.4, d / LodTile.span(level)));
        for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) requestSubtree(p, level - 1, tx * 2 + dx, tz * 2 + dz);
        if (self.builtVersion >= 0) {
            draws.add(new long[]{key, self.key});
        } else {
            for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) visit(p, level - 1, tx * 2 + dx, tz * 2 + dz, draws, memo);
        }
    }

    /** Asks for the leaves under a tile without drawing them. */
    private void requestSubtree(LodSelector.Params p, int level, int tx, int tz) {
        double d = LodSelector.distance(p, level, tx, tz);
        if (d >= p.distance()) return;
        long key = LodTile.key(level, tx, tz);
        if (!SerilisClientConfig.lodDepthHandover() && level <= MASK_PRUNE_LEVEL && maskCovers(key)) return;
        if (LodSelector.splits(p, level, tx, tz)) {
            for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) requestSubtree(p, level - 1, tx * 2 + dx, tz * 2 + dz);
        } else {
            request(tile(canonical(key)), d / LodTile.span(level));
        }
    }

    /** True if everything under the tile has a mesh to draw (or needs none). */
    private boolean covers(LodSelector.Params p, int level, int tx, int tz, Map<Long, Boolean> memo) {
        long key = LodTile.key(level, tx, tz);
        Boolean known = memo.get(key);
        if (known != null) return known;
        boolean result;
        if (LodSelector.distance(p, level, tx, tz) >= p.distance()
                || !SerilisClientConfig.lodDepthHandover() && level <= MASK_PRUNE_LEVEL && maskCovers(key)) {
            result = true;
        } else if (LodSelector.splits(p, level, tx, tz)) {
            result = true;
            for (int dz = 0; dz < 2 && result; dz++) {
                for (int dx = 0; dx < 2 && result; dx++) {
                    int cx = tx * 2 + dx, cz = tz * 2 + dz;
                    result = covers(p, level - 1, cx, cz, memo);
                    if (!result) {
                        Tile t = tiles.get(canonical(LodTile.key(level - 1, cx, cz)));
                        result = t != null && t.builtVersion >= 0;
                    }
                }
            }
        } else {
            Tile t = tiles.get(canonical(key));
            result = t != null && t.builtVersion >= 0;
        }
        memo.put(key, result);
        return result;
    }

    private Tile tile(long canonicalKey) {
        Tile existing = tiles.get(canonicalKey);
        if (existing != null) return existing;
        if (tiles.size() >= MAX_TILES) {
            List<Tile> cold = new ArrayList<>(tiles.values());
            cold.sort(java.util.Comparator.comparingInt(t -> Math.max(t.usedFrame, t.wantedFrame)));
            for (Tile t : cold) {
                if (t.building || t.wantedFrame == frame) continue;
                if (t.mesh != null && gpu != null) gpu.free(t.mesh);
                tiles.remove(t.key, t);
                if (tiles.size() <= MAX_TILES * 3 / 4) break;
            }
            if (tiles.size() >= MAX_TILES) return new Tile(canonicalKey); // uncached: request() will retry later
        }
        return tiles.computeIfAbsent(canonicalKey, Tile::new);
    }

    private void evict() {
        if (frame % 120 != 0) return;
        LodGpu g = gpu;
        for (var it = tiles.values().iterator(); it.hasNext(); ) {
            Tile t = it.next();
            if (frame - Math.max(t.usedFrame, t.wantedFrame) > EVICT_AFTER_FRAMES && !t.building) {
                if (t.mesh != null && g != null) g.free(t.mesh);
                it.remove();
            }
        }
    }

    // ---------------------------------------------------------------- the game's own chunks

    /**
     * A texture over the native section ring: bit 0 records individual fully compiled/faded sections; bit 7 in
     * layer zero records native column availability. Opaque ownership additionally requires actual screen depth.
     * Water yields section by section so native transparency, which draws later, owns each surface once.
     */
    private void updateMask(Vec3 cam, int renderDistance) {
        int size = 2 * renderDistance + 3;
        int ccx = (int) Math.floor(cam.x) >> 4, ccz = (int) Math.floor(cam.z) >> 4;
        int originX = ccx - size / 2, originZ = ccz - size / 2;
        int layers = Math.min(level.getSectionsCount(), 2 * SerilisClientConfig.verticalViewDistance(renderDistance) + 3);
        int minimum = Math.clamp(((int) Math.floor(cam.y) >> 4) - layers / 2,
                level.getMinSectionY(), level.getMinSectionY() + level.getSectionsCount() - layers);
        if (size == maskSize && layers == maskLayers && minimum == maskMinSectionY
                && originX == maskOriginX && originZ == maskOriginZ && frame == maskFrame) return;
        maskFrame = frame;
        byte[] data = new byte[size * size * layers];
        var chunks = level.getChunkSource();
        var renderer = Minecraft.getInstance().levelRenderer;
        var visible = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection,Boolean>());
        visible.addAll(renderer.visibleSections());
        var dispatcher = renderer.sectionRenderDispatcher();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int cx = originX + x, cz = originZ + z;
                // Native sections occupy a square ring, including corners outside a circular distance estimate.
                // Cutting this mask to a circle double-blended native and LoD water at those corners.
                LevelChunk chunk = chunks.getChunk(cx, cz, false);
                if (chunk == null) continue;
                boolean columnReady = false;
                for (int y = 0; y < layers; y++) {
                    int sy = minimum + y;
                    if (chunk.getSection(chunk.getSectionIndexFromSectionY(sy)).hasOnlyAir()) continue;
                    pos.set((cx << 4) + 8,(sy << 4) + 8,(cz << 4) + 8);
                    var section = renderer.viewArea() == null ? null : renderer.viewArea().getRenderSectionAt(pos);
                    if (section != null && visible.contains(section) && renderer.isSectionCompiledAndVisible(pos,0)
                            && section.getVisibility(Util.getMillis(),Util.toMillis(Minecraft.getInstance().options.chunkSectionFadeInTime().get())) >= 1) {
                        data[LodSectionMask.index(x, y, z, size, layers)] = LodSectionMask.SECTION;
                        columnReady = true;
                        var mesh = section.getSectionMesh();
                        var draw = mesh.getSectionDraw(ChunkSectionLayer.TRANSLUCENT);
                        var slice = dispatcher == null ? null : dispatcher.getRenderSectionSlice(mesh,ChunkSectionLayer.TRANSLUCENT);
                        // Match the native draw predicate, including pending sorted-index uploads. A compiled
                        // section can otherwise mask a whole water patch which Minecraft does not draw yet.
                        if (draw != null && slice != null && (!draw.hasCustomIndexBuffer() || slice.indexBuffer() != null))
                            data[LodSectionMask.index(x,y,z,size,layers)] |= LodSectionMask.WATER_SECTION;
                    }
                }
                // Actual native depth decides coverage per pixel. Requiring every surface section in a column
                // suppressed ownership under deep water and let a brighter coarse bed cover native geometry.
                if (columnReady) data[LodSectionMask.index(x,0,z,size,layers)] |= (byte)LodSectionMask.NATIVE_COLUMN;
            }
        }
        boolean resized = size != maskSize || layers != maskLayers;
        if (resized) {
            if (maskView != null) maskView.close();
            if (mask != null) mask.close();
            mask = RenderSystem.getDevice().createTexture("Serilis LoD mask", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                    GpuFormat.R8_UNORM, size, size * layers, 1, 1);
            maskView = RenderSystem.getDevice().createTextureView(mask);
            maskSize = size;
            maskLayers = layers;
        }
        if (resized || minimum != maskMinSectionY || originX != maskOriginX || originZ != maskOriginZ || !java.util.Arrays.equals(data, maskData)) {
            ByteBuffer bytes = MemoryUtil.memAlloc(data.length);
            try {
                bytes.put(data).flip();
                RenderSystem.getDevice().createCommandEncoder().writeToTexture(mask, bytes, 0, 0, 0, 0, size, size * layers);
            } finally {
                MemoryUtil.memFree(bytes);
            }
            maskData = data;
            maskOriginX = originX;
            maskOriginZ = originZ;
            maskMinSectionY = minimum;
        }
    }

    /** True if the game draws every chunk the tile covers. */
    private boolean maskCovers(long key) {
        int level = LodTile.level(key), span = LodTile.span(level);
        int cx0 = (LodTile.tileX(key) * span) >> 4, cz0 = (LodTile.tileZ(key) * span) >> 4, n = Math.max(1, span >> 4);
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int mx = cx0 + x - maskOriginX, mz = cz0 + z - maskOriginZ;
                if (!LodSectionMask.columnCovered(maskData, mx, mz, maskSize, maskLayers)) return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- drawing

    private void draw(CameraRenderState camera, Matrix4fc modelView, double distance, List<int[]> instanceData,
                      Map<GpuBuffer, List<int[]>> opaqueDraws, Map<GpuBuffer, List<int[]>> waterDraws, int maxQuads, RenderTarget target) {
        var device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();

        // per tile: origin (ivec3, y unused) and scale (vec2)
        ByteBuffer inst = MemoryUtil.memAlloc(instanceData.size() * LodPipelines.INSTANCE_BYTES);
        int commandCount = opaqueDraws.values().stream().mapToInt(List::size).sum() + waterDraws.values().stream().mapToInt(List::size).sum();
        ByteBuffer cmd = MemoryUtil.memAlloc(commandCount * RenderPass.INDIRECT_INDEXED_DRAW_SIZE);
        ByteBuffer ubo = MemoryUtil.memAlloc(112);
        try {
            for (int[] i : instanceData) inst.putInt(i[0]).putInt(0).putInt(i[1]).putFloat(Float.intBitsToFloat(i[2])).putFloat(Float.intBitsToFloat(i[3]));
            inst.flip();
            instances = ensure(instances, "Serilis LoD instances", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, inst.remaining());
            encoder.writeToBuffer(instances.slice(0, inst.remaining()), inst);

            List<Object[]> passes = new ArrayList<>(); // {heap buffer, first command, count, water?}
            int written = 0;
            for (int pass = 0; pass < 2; pass++) {
                for (var e : (pass == 0 ? opaqueDraws : waterDraws).entrySet()) {
                    passes.add(new Object[]{e.getKey(), written, e.getValue().size(), pass == 1});
                    for (int[] c : e.getValue()) {
                        // indexCount, instanceCount, firstIndex, baseVertex, firstInstance
                        cmd.putInt(c[0]).putInt(1).putInt(0).putInt(c[1]).putInt(c[2]);
                        written++;
                    }
                }
            }
            cmd.flip();
            commands = ensure(commands, "Serilis LoD draws", GpuBuffer.USAGE_INDIRECT_PARAMETERS | GpuBuffer.USAGE_COPY_DST, cmd.remaining());
            encoder.writeToBuffer(commands.slice(0, cmd.remaining()), cmd);

            int textureEnd = SerilisClientConfig.lodTextureDistanceChunks() * 16;
            float[] matrix = new float[16];
            modelView.get(matrix);
            for (float f : matrix) ubo.putFloat(f);
            ubo.putInt(maskOriginX).putInt(maskOriginZ).putInt(maskSize).putInt(maskMinSectionY);
            ubo.putFloat(textureEnd * 0.6f).putFloat(textureEnd).putFloat(SerilisClientConfig.lodWaterOpacity())
                    .putFloat(SerilisClientConfig.lodDepthHandover() && !cameraBuried(camera) ? 1 : 0);
            ubo.putFloat(SerilisClientConfig.lodTexturedWater() ? 1 : 0)
                    .putFloat(SerilisClientConfig.lodWaterAbsorption() ? SerilisClientConfig.lodWaterClarity() : 0)
                    .putFloat(palette.waterAlpha()).putFloat(0);
            ubo.flip();
            uniforms = ensure(uniforms, "Serilis LoD uniforms", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 112);
            encoder.writeToBuffer(uniforms.slice(0, 112), ubo);

            var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
            GpuBuffer indexBuffer = indices.getBuffer(maxQuads * 6);
            IndexType indexType = indices.type();
            GpuTextureView atlas = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
            GpuBuffer materials = palette.gpuBuffer();
            for (int stage=0;stage<2;stage++) {
                // Reuse the native-depth copy once opaque handover has finished: water now sees the complete bed.
                if (stage==1 && SerilisClientConfig.lodWaterAbsorption()) captureNativeDepth(target);
                try (RenderPass renderPass = encoder.createRenderPass(() -> "Serilis distant terrain", target.getColorTextureView(), Optional.empty(),
                    target.getDepthTextureView(), OptionalDouble.empty())) {
                    RenderSystem.bindDefaultUniforms(renderPass);
                    renderPass.setUniform("LodUniform", uniforms);
                    renderPass.setUniform("LodMask", maskView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                    renderPass.setUniform("NativeDepth",nativeDepthView,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                    renderPass.setUniform("LodMaterials", materials);
                    renderPass.setUniform("Sampler0", atlas, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                    renderPass.setUniform("Sampler2", Minecraft.getInstance().gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                    renderPass.setVertexBuffer(1, instances.slice());
                    renderPass.setIndexBuffer(indexBuffer, indexType);
                    renderPass.setPipeline(RenderSystem.getCompiledPipeline(stage==1 ? LodPipelines.WATER : LodPipelines.OPAQUE));
                    int maxDraws = device.getDeviceInfo().limits().maxDrawIndirectDrawCount();
                    for (Object[] p : passes) {
                        if ((Boolean)p[3] != (stage==1)) continue;
                        renderPass.setVertexBuffer(0, ((GpuBuffer) p[0]).slice());
                        int first = (Integer) p[1], count = (Integer) p[2];
                        while (count > 0) {
                            int n = Math.min(count, maxDraws);
                            renderPass.drawIndexedIndirect(commands.slice((long) first * RenderPass.INDIRECT_INDEXED_DRAW_SIZE,
                                    (long) n * RenderPass.INDIRECT_INDEXED_DRAW_SIZE), n);
                            first += n;
                            count -= n;
                        }
                    }
                }
            }
        } finally {
            MemoryUtil.memFree(inst);
            MemoryUtil.memFree(cmd);
            MemoryUtil.memFree(ubo);
        }
    }

    private static GpuBuffer ensure(@Nullable GpuBuffer buffer, String label, int usage, long size) {
        if (buffer != null && buffer.size() >= size) return buffer;
        if (buffer != null) buffer.close();
        long capacity = Math.max(4096, Long.highestOneBit(Math.max(1, size - 1)) << 1);
        return RenderSystem.getDevice().createBuffer(() -> label, usage, capacity);
    }

    /** For the debug screen: tiles known, built, queued; chunks remembered. */
    static String debugLine() {
        LodManager m = instance;
        if (m == null) return "Distant terrain: off";
        int built = 0;
        for (Tile t : m.tiles.values()) if (t.builtVersion >= 0) built++;
        ThreadPoolExecutor p = m.pool;
        return String.format("LoD: %d/%d tiles, %d queued; CPU %.1f MiB, seen %.1f MiB (%d), GPU %.1f MiB / heaps %.1f MiB",
                built, m.tiles.size(), p == null ? 0 : p.getQueue().size(),
                (m.built.bytes() + (m.waiting == null ? 0 : m.waiting.mesh.bytes())) / 1048576.0,
                m.observed.bytes() / 1048576.0, m.observed.size(),
                m.gpu == null ? 0 : m.gpu.bytes() / 1048576.0, m.gpu == null ? 0 : m.gpu.allocatedBytes() / 1048576.0);
    }
}
