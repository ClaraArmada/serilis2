package net.github.claraworlddom.serilis.client.map;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.MaterialColours;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.client.lod.LodManager;
import net.github.claraworlddom.serilis.common.network.DebugTeleportPayload;
import net.github.claraworlddom.serilis.common.world.tectonic.ClimateModel;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permissions;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A debug map for players allowed to use cheats: the terrain drawn from the terrain functions, in 64-pixel tiles
 * rendered on demand where the view is, at the current zoom (1 block a pixel up to the whole planet across the
 * screen). Drag to pan, scroll to zoom around the cursor, arrows or WASD to pan, +/- to zoom, R to come back to the
 * player; click to teleport (the server checks the permission again and picks the height).
 * <p>
 * Tiles: a bounded pool of worker threads takes the nearest wanted tiles first, a quick draft of every visible tile
 * before any full one; work for tiles that scrolled out of view is dropped (also mid-tile). While a tile is missing,
 * the same ground is drawn from a coarser (or finer) tile already in memory. Finished tiles go to a disk cache
 * ({@link MapTileCache}) so they come back instantly.
 */
public class DebugMapScreen extends Screen {
    private static final int TILE = MapTileRenderer.TILE, CACHE = 512;
    private static final int THREADS = SerilisClientConfig.mapThreads();
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(THREADS, r -> {
        Thread t = new Thread(r, "Serilis debug map");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final AtomicInteger TEXTURES = new AtomicInteger();
    /** Where the map was left, so it reopens there (until the player moves far away). */
    private static double savedX = Double.NaN, savedZ = Double.NaN;
    private static int savedLevel = 2;
    /** The map's own sections for the last terrain: a larger climate cache, and the world's own caches left alone. */
    private static @Nullable TectonicTerrain mapSectionsFor;
    private static @Nullable TerrainSections mapSections;

    /** A tile in memory: its texture and its heights (for the readout); {@code full} once the full render replaced the draft. */
    private static final class Tile {
        final Identifier id;
        final DynamicTexture texture;
        int[] heights, water;
        boolean full;

        Tile(Identifier id, DynamicTexture texture) {
            this.id = id;
            this.texture = texture;
        }
    }

    private record Job(int level, int tx, int tz, MapTileRenderer.Quality quality) {
        long key() {
            return DebugMapScreen.key(level, tx, tz);
        }
    }

    private record Result(Job job, MapTileRenderer.Tile tile, boolean full) {
    }

    private final TerrainSections terrain;
    private final WorldShape shape;
    private final @Nullable MapTileCache cache;
    private final Map<Long, Tile> tiles = new LinkedHashMap<>(256, 0.75f, true);
    /** Jobs waiting, best first; replaced whenever the view changes (guarded by itself). */
    private final ArrayDeque<Job> pending = new ArrayDeque<>();
    private final Set<Job> running = ConcurrentHashMap.newKeySet();
    private final AtomicInteger workers = new AtomicInteger();
    private final ConcurrentLinkedQueue<Result> finished = new ConcurrentLinkedQueue<>();
    /** Tile keys still worth rendering (on screen); anything else is cancelled. */
    private volatile Set<Long> wanted = Set.of();
    private volatile boolean closed;
    private @Nullable MapView view;
    private int[] scheduledFor = new int[0];
    private boolean dirty = true;
    private boolean pressed, dragged;
    private double pressX, pressY, scroll;
    private long lastFrame;

    public DebugMapScreen(TerrainSections terrain) {
        super(Component.literal("Debug map"));
        this.terrain = mapSections(terrain);
        this.shape = terrain.terrain().shape();
        this.cache = SerilisClientConfig.mapDiskCache() ? new MapTileCache(
                net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("serilis").resolve("mapcache"),
                MapTileCache.worldKey(terrain.terrain()), SerilisClientConfig.mapDiskCacheBytes()) : null;
        if (cache != null) WORKERS.execute(cache::trim); // drop what grew past the limit (another world's tiles, say)
    }

    private static synchronized TerrainSections mapSections(TerrainSections world) {
        TectonicTerrain t = world.terrain();
        if (mapSectionsFor != t || mapSections == null) {
            mapSectionsFor = t;
            // the same climate values; a larger set-associative cache, since map samples are far apart
            mapSections = new TerrainSections(t, new ClimateModel(t, t.seaLevel(), 1 << 16), t.seaLevel());
        }
        return mapSections;
    }

    /** Opens the map if the player may use it; else says why not. */
    public static void open() {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) return;
        if (!minecraft.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            minecraft.player.sendOverlayMessage(Component.literal("The debug map needs cheats (operator permission)."));
            return;
        }
        TerrainSections terrain = LodManager.clientTerrain(minecraft.level);
        if (terrain == null) {
            minecraft.player.sendOverlayMessage(Component.literal("The debug map needs a Terran world whose server shares its terrain settings."));
            return;
        }
        minecraft.gui.setScreen(new DebugMapScreen(terrain));
    }

    @Override
    protected void init() {
        var player = minecraft.player;
        if (view == null) {
            if (player != null && (Double.isNaN(savedX) || Math.hypot(savedX - player.getX(), savedZ - player.getZ()) > 4096)) {
                savedX = player.getX();
                savedZ = player.getZ();
            }
            if (Double.isNaN(savedX)) savedX = savedZ = 0;
            view = new MapView(shape, savedX, savedZ, savedLevel, width);
        }
        view.resize(width, height);
        dirty = true;
    }

    static long key(int level, int tx, int tz) {
        return (long) level << 58 | ((long) tx & 0x1FFFFFFFL) << 29 | ((long) tz & 0x1FFFFFFFL);
    }

    // ---------------------------------------------------------------- scheduling

    /** Replaces the waiting jobs with what the view needs now: drafts of missing tiles, then full tiles, nearest first. */
    private void schedule(int[] range) {
        int level = view.level();
        int cx = (range[0] + range[2]) / 2, cz = (range[1] + range[3]) / 2;
        List<long[]> order = new ArrayList<>(); // {distance, tx, tz}
        Set<Long> keys = new HashSet<>();
        for (int tz = range[1]; tz <= range[3]; tz++) {
            for (int tx = range[0]; tx <= range[2]; tx++) {
                keys.add(key(level, tx, tz));
                long dx = tx - cx, dz = tz - cz;
                order.add(new long[]{dx * dx + dz * dz, tx, tz});
            }
        }
        order.sort((a, b) -> Long.compare(a[0], b[0]));
        List<Job> drafts = new ArrayList<>(), fulls = new ArrayList<>();
        for (long[] o : order) {
            int tx = (int) o[1], tz = (int) o[2];
            Tile tile = tiles.get(key(level, tx, tz));
            if (tile != null && tile.full) continue;
            Job full = new Job(level, tx, tz, MapTileRenderer.Quality.FULL);
            if (!running.contains(full)) fulls.add(full);
            if (tile == null) {
                Job draft = new Job(level, tx, tz, MapTileRenderer.Quality.DRAFT);
                if (!running.contains(draft)) drafts.add(draft);
            }
        }
        wanted = keys;
        synchronized (pending) {
            pending.clear();
            pending.addAll(drafts);
            pending.addAll(fulls);
        }
        startWorkers();
    }

    private void startWorkers() {
        while (true) {
            int n = workers.get();
            synchronized (pending) {
                if (pending.isEmpty()) return;
            }
            if (n >= THREADS) return;
            if (workers.compareAndSet(n, n + 1)) WORKERS.execute(this::work);
        }
    }

    private void work() {
        try {
            while (!closed) {
                Job job;
                synchronized (pending) {
                    job = pending.poll();
                }
                if (job == null) break;
                if (!running.add(job)) continue;
                try {
                    process(job);
                } catch (RuntimeException e) {
                    Serilis.LOGGER.warn("Debug map tile failed", e);
                } finally {
                    running.remove(job);
                }
            }
        } finally {
            workers.decrementAndGet();
        }
        if (!closed) startWorkers(); // a job may have been queued while this one was leaving
    }

    private void process(Job job) {
        long key = job.key();
        if (!wanted.contains(key)) return;
        if (cache != null) {
            MapTileRenderer.Tile stored = cache.read(job.level(), job.tx(), job.tz());
            if (stored != null) {
                finished.add(new Result(job, stored, true));
                return;
            }
        }
        MapTileRenderer.Tile tile = MapTileRenderer.render(terrain, job.level(), job.tx(), job.tz(), MaterialColours::material,
                job.quality(), () -> closed || !wanted.contains(key));
        if (tile == null) return; // scrolled away meanwhile
        boolean full = job.quality() == MapTileRenderer.Quality.FULL;
        if (full && cache != null) cache.write(job.level(), job.tx(), job.tz(), tile);
        finished.add(new Result(job, tile, full));
    }

    /** Uploads finished tiles (within a few milliseconds a frame) and drops the least recently seen beyond the cache. */
    private void collect() {
        long deadline = System.nanoTime() + 4_000_000;
        Result r;
        while (System.nanoTime() < deadline && (r = finished.poll()) != null) {
            long key = r.job().key();
            Tile tile = tiles.get(key);
            if (tile != null && tile.full) continue; // a late draft
            if (tile == null) {
                DynamicTexture texture = new DynamicTexture(() -> "Serilis debug map tile", TILE, TILE, false);
                Identifier id = Identifier.fromNamespaceAndPath(Serilis.MODID, "dynamic/debug_map/" + TEXTURES.incrementAndGet());
                minecraft.getTextureManager().register(id, texture);
                tiles.put(key, tile = new Tile(id, texture));
            }
            NativeImage pixels = tile.texture.getPixels();
            int[] argb = r.tile().argb();
            for (int k = 0; k < TILE * TILE; k++) pixels.setPixel(k % TILE, k / TILE, argb[k]);
            tile.texture.upload();
            tile.heights = r.tile().heights();
            tile.water = r.tile().water();
            tile.full = r.full();
            dirty = true;
        }
        while (tiles.size() > CACHE) {
            var eldest = tiles.entrySet().iterator().next();
            minecraft.getTextureManager().release(eldest.getValue().id);
            tiles.remove(eldest.getKey());
        }
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        keyPan();
        collect();
        int[] range = view.visibleTiles();
        int level = view.level();
        int[] now = {range[0], range[1], range[2], range[3], level};
        if (dirty || !java.util.Arrays.equals(now, scheduledFor)) {
            schedule(range);
            scheduledFor = now;
            dirty = false;
        }
        graphics.fill(0, 0, width, height, 0xFF101418);
        for (int tz = range[1]; tz <= range[3]; tz++) {
            for (int tx = range[0]; tx <= range[2]; tx++) {
                int sx = view.tileScreenX(tx), sy = view.tileScreenY(tz);
                Tile tile = tiles.get(key(level, tx, tz));
                if (tile != null) {
                    graphics.blit(RenderPipelines.GUI_TEXTURED, tile.id, sx, sy, 0, 0, TILE, TILE, TILE, TILE, TILE, TILE);
                } else if (!placeholder(graphics, level, tx, tz, sx, sy)) {
                    graphics.fill(sx, sy, sx + TILE, sy + TILE, 0xFF1C2228);
                }
            }
        }
        // organisms (O cycles the overlay) and observation stations
        CoverageOverlay.request(view, width, height);
        CoverageOverlay.draw(graphics, font, view, width, height);
        // the planetary weather (C cycles it)
        WeatherOverlay.request();
        WeatherOverlay.draw(graphics, font, view, width, height);
        // the player, at the copy of them nearest the view on a wrapping planet
        var player = minecraft.player;
        if (player != null) {
            double x = player.getX();
            if (shape.wrapsX()) x += Math.round((view.centerX() - x) / shape.width()) * (double) shape.width();
            int px = (int) Math.floor(view.screenX(x)), pz = (int) Math.floor(view.screenY(player.getZ()));
            graphics.fill(px - 3, pz, px + 4, pz + 1, 0xFFFFFFFF);
            graphics.fill(px, pz - 3, px + 1, pz + 4, 0xFFFFFFFF);
        }
        // readout
        double bx = view.blockX(mouseX + 0.5), bz = view.blockZ(mouseY + 0.5);
        int hx = (int) Math.floor(bx), hz = (int) Math.floor(bz);
        String under = describe(bx, bz) + CoverageOverlay.describe(bx, bz) + WeatherOverlay.describe(bx, bz);
        int queued;
        synchronized (pending) {
            queued = pending.size();
        }
        graphics.fill(0, 0, width, 22, 0xA0000000);
        String work = queued + running.size() > 0 ? String.format(Locale.ROOT, "%d tiles rendering, %d queued", running.size(), queued) : "all tiles drawn";
        graphics.text(font, String.format(Locale.ROOT, "%s blocks/pixel  |  %d, %d%s  |  %s", blocksPerPixel(), shape.canonicalX(hx), hz, under, work), 6, 3, 0xFFFFFFFF);
        graphics.text(font, "drag/arrows/WASD: pan   scroll/+/-: zoom   R: back to you   click: teleport   O: organisms (" + CoverageOverlay.mode().label + ")   C: weather ("
                + WeatherOverlay.mode().label + ")   V: species divergence", 6, 12, 0xFFA0A0A0);
    }

    private String blocksPerPixel() {
        long bpp = 1L << view.level();
        return bpp >= 1024 ? String.format(Locale.ROOT, "%,d", bpp) : Long.toString(bpp);
    }

    /**
     * Draws a missing tile from one already in memory: a coarser one (up to 4 levels up) enlarged, else the four finer
     * ones shrunk. Returns whether anything was drawn.
     */
    private boolean placeholder(GuiGraphicsExtractor graphics, int level, int tx, int tz, int sx, int sy) {
        for (int up = 1; up <= 4 && level + up <= view.maxLevel(); up++) {
            Tile parent = tiles.get(key(level + up, tx >> up, tz >> up));
            if (parent == null) continue;
            int part = TILE >> up;
            float u = (tx & ((1 << up) - 1)) * part, v = (tz & ((1 << up) - 1)) * part;
            graphics.blit(RenderPipelines.GUI_TEXTURED, parent.id, sx, sy, u, v, TILE, TILE, part, part, TILE, TILE);
            return true;
        }
        if (level > MapView.MIN_LEVEL) {
            boolean any = false;
            for (int j = 0; j < 2; j++) for (int i = 0; i < 2; i++) {
                Tile child = tiles.get(key(level - 1, tx * 2 + i, tz * 2 + j));
                if (child == null) continue;
                graphics.blit(RenderPipelines.GUI_TEXTURED, child.id, sx + i * TILE / 2, sy + j * TILE / 2, 0, 0, TILE / 2, TILE / 2, TILE, TILE, TILE, TILE);
                any = true;
            }
            return any;
        }
        return false;
    }

    /** Height and water under the cursor, from the tile drawn there. */
    private String describe(double x, double z) {
        double span = view.tileSpan(), bpp = view.blocksPerPixel();
        int tx = (int) Math.floor(x / span), tz = (int) Math.floor(z / span);
        Tile tile = tiles.get(key(view.level(), tx, tz));
        if (tile == null || tile.heights == null) return "";
        int i = (int) Math.floor((x - tx * span) / bpp), j = (int) Math.floor((z - tz * span) / bpp);
        int k = Math.clamp(j, 0, TILE - 1) * TILE + Math.clamp(i, 0, TILE - 1);
        int h = tile.heights[k], w = tile.water[k];
        if (h == Integer.MIN_VALUE) return "  (off the map)";
        return w > h ? String.format(Locale.ROOT, "  ground %d, water %d", h, w) : String.format(Locale.ROOT, "  ground %d", h);
    }

    // ---------------------------------------------------------------- input
    // (in 26.3 the left mouse button is 1, not 0: InputConstants.MOUSE_BUTTON_LEFT)

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            pressed = true;
            dragged = false;
            pressX = event.x();
            pressY = event.y();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || !pressed) return super.mouseDragged(event, dx, dy);
        if (!dragged && Math.hypot(event.x() - pressX, event.y() - pressY) > 3) dragged = true;
        if (dragged) view.drag(dx, dy);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && pressed) {
            pressed = false;
            if (!dragged) {
                int[] target = view.teleportTarget(event.x(), event.y());
                ClientPacketDistributor.sendToServer(new DebugTeleportPayload(target[0], target[1]));
                onClose();
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        // touchpads send many small steps: a level per whole notch
        scroll += scrollY;
        int steps = (int) scroll;
        if (steps != 0) {
            scroll -= steps;
            view.zoomAt(x, y, -steps);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_R && minecraft.player != null) {
            view.centreOn(minecraft.player.getX(), minecraft.player.getZ());
            return true;
        }
        // + and - zoom around the middle of the screen (= is + without shift; 86 is the keypad's minus: SDL scancodes, KEY_ADD is 87)
        if (key == InputConstants.KEY_EQUALS || key == InputConstants.KEY_ADD) {
            view.zoomAt(width / 2.0, height / 2.0, -1);
            return true;
        }
        if (key == InputConstants.KEY_MINUS || key == 86) {
            view.zoomAt(width / 2.0, height / 2.0, 1);
            return true;
        }
        if (key == InputConstants.KEY_O) {
            CoverageOverlay.cycle();
            return true;
        }
        if (key == InputConstants.KEY_C) {
            WeatherOverlay.cycle();
            return true;
        }
        if (key == InputConstants.KEY_V) {
            // the species divergence view (opens when the server answers)
            net.github.claraworlddom.serilis.client.organisms.DivergenceScreen.request();
            return true;
        }
        if (isPanKey(key)) return true; // held keys pan smoothly, frame by frame (keyPan)
        return super.keyPressed(event);
    }

    private static boolean isPanKey(int key) {
        return key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN
                || key == InputConstants.KEY_A || key == InputConstants.KEY_D || key == InputConstants.KEY_W || key == InputConstants.KEY_S;
    }

    /** Pans while arrow or WASD keys are held: half a screen a second, twice as fast with shift. */
    private void keyPan() {
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0 : Math.min(0.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        int dx = 0, dz = 0;
        if (InputConstants.isKeyDown(InputConstants.KEY_LEFT) || InputConstants.isKeyDown(InputConstants.KEY_A)) dx--;
        if (InputConstants.isKeyDown(InputConstants.KEY_RIGHT) || InputConstants.isKeyDown(InputConstants.KEY_D)) dx++;
        if (InputConstants.isKeyDown(InputConstants.KEY_UP) || InputConstants.isKeyDown(InputConstants.KEY_W)) dz--;
        if (InputConstants.isKeyDown(InputConstants.KEY_DOWN) || InputConstants.isKeyDown(InputConstants.KEY_S)) dz++;
        if ((dx == 0 && dz == 0) || dt == 0) return;
        double speed = Math.max(width, height) * 0.5 * dt * (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) ? 2 : 1);
        view.drag(-dx * speed, -dz * speed);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        closed = true;
        if (view != null) {
            savedX = view.centerX();
            savedZ = view.centerZ();
            savedLevel = view.level();
        }
        wanted = Set.of();
        synchronized (pending) {
            pending.clear();
        }
        for (Tile tile : tiles.values()) minecraft.getTextureManager().release(tile.id);
        tiles.clear();
        super.removed();
    }
}
