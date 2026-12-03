package net.github.claraworlddom.serilis.client.water;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.ClientWind;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Procedural water surface: replaces vanilla's water animation with {@link WaterWaves}, driven by the wind at the
 * camera, by writing our own block-atlas sprites every client tick and pointing water's faces at them
 * ({@code FluidRendererWaterMixin}).
 * <ul>
 *   <li>{@code serilis:block/water_fx_still} (128 px, a 4×4-block tile, so the pattern repeats every four blocks, not
 *   every block): still water's top and bottom, each block taking its quarter by world position.</li>
 *   <li>{@code serilis:block/water_fx_still_sheltered}: the same surface in a quarter of the wind, for water the
 *   per-position {@link #windExposure} hook calls sheltered.</li>
 *   <li>{@code serilis:block/water_fx_flow} (64 px over two blocks, like vanilla's): flowing water and waterfalls, the
 *   surface running along the flow.</li>
 * </ul>
 * Off (client config {@code waterFx.enabled}) the faces keep vanilla's sprites; toggling rebuilds the chunk meshes.
 * The pixels are grey with alpha, so the biome's water colour still tints them.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class WaterSurfaceFx {
    /** Blocks across the still tile. */
    static final int TILE = 4;
    private static final int STILL_SIZE = 128, FLOW_SIZE = 64;
    /** Water with an exposure below this uses the sheltered sprite. */
    private static final float SHELTERED_BELOW = 0.5f;
    /** Wind over sheltered water, as a share of the open water's. */
    private static final double SHELTERED_WIND = 0.25;
    /** Flowing water's surface speed, m/s (a brisk stream). */
    private static final double FLOW_SPEED = 1.0;
    /** Per tick, how far the water's wind moves towards the wind reported (about a 2.5 s lag: waves build up). */
    private static final double WIND_RESPONSE = 0.02;

    static final Identifier STILL_ID = Identifier.fromNamespaceAndPath(Serilis.MODID, "block/water_fx_still");
    static final Identifier STILL_SHELTERED_ID = Identifier.fromNamespaceAndPath(Serilis.MODID, "block/water_fx_still_sheltered");
    static final Identifier FLOW_ID = Identifier.fromNamespaceAndPath(Serilis.MODID, "block/water_fx_flow");
    private static final Identifier VANILLA_STILL = Identifier.withDefaultNamespace("block/water_still");
    private static final Identifier VANILLA_FLOW = Identifier.withDefaultNamespace("block/water_flow");

    /** The sprites in the current block atlas, swapped as a whole when the atlas is restitched. */
    private record Sprites(TextureAtlas atlas, TextureAtlasSprite vanillaStill, TextureAtlasSprite vanillaFlow,
                           TextureAtlasSprite still, TextureAtlasSprite stillSheltered, TextureAtlasSprite flow) {
    }

    private static volatile Sprites sprites;
    /** Read by the chunk-meshing threads: remap water UVs. */
    private static volatile boolean active;
    private static Boolean lastEnabled;

    private static Target stillTarget, shelteredTarget, flowTarget;
    private static double waterWindX, waterWindZ;
    private static long ticks;
    private static long costNanos, costSamples;

    private WaterSurfaceFx() {
    }

    // ---- hook for wind shelter -------------------------------------------------------------------------------------

    /**
     * How exposed the water at a position is to the wind, 0 (fully sheltered: a pond in a hollow, water under trees
     * or in a cave) to 1 (open water). Called while meshing chunks (off the main thread) for each still-water face;
     * below {@value #SHELTERED_BELOW} the face shows the sheltered surface. The single place to plug in a wind-shelter
     * model; until then all water is open.
     */
    public static float windExposure(BlockAndTintGetter level, BlockPos pos) {
        return 1f;
    }

    // ---- meshing -----------------------------------------------------------------------------------------------------

    public static boolean active() {
        return active;
    }

    /**
     * Rewrites a water face's four UV pairs (u0, v0, ... u3, v3, in place) from vanilla's water sprites to ours. Still
     * water takes its block's quarter of the 4×4 tile; flowing water the same fraction of our flowing sprite. Anything
     * else (the overlay behind glass) is left alone.
     */
    public static void remapUv(BlockAndTintGetter level, BlockPos pos, float[] uv) {
        Sprites s = sprites;
        if (s == null) return;
        if (inside(s.vanillaStill, uv[0], uv[1])) {
            TextureAtlasSprite target = windExposure(level, pos) < SHELTERED_BELOW ? s.stillSheltered : s.still;
            int ix = Math.floorMod(pos.getX(), TILE), iz = Math.floorMod(pos.getZ(), TILE);
            TextureAtlasSprite from = s.vanillaStill;
            for (int i = 0; i < 8; i += 2) {
                float fu = Math.round(fraction(uv[i], from.getU0(), from.getU1()));
                float fv = Math.round(fraction(uv[i + 1], from.getV0(), from.getV1()));
                uv[i] = target.getU((fu + ix) / TILE);
                uv[i + 1] = target.getV((fv + iz) / TILE);
            }
        } else if (inside(s.vanillaFlow, uv[0], uv[1])) {
            TextureAtlasSprite from = s.vanillaFlow;
            for (int i = 0; i < 8; i += 2) {
                uv[i] = s.flow.getU(fraction(uv[i], from.getU0(), from.getU1()));
                uv[i + 1] = s.flow.getV(fraction(uv[i + 1], from.getV0(), from.getV1()));
            }
        }
    }

    private static boolean inside(TextureAtlasSprite sprite, float u, float v) {
        float eu = (sprite.getU1() - sprite.getU0()) * 1e-3f, ev = (sprite.getV1() - sprite.getV0()) * 1e-3f;
        return u >= sprite.getU0() - eu && u <= sprite.getU1() + eu && v >= sprite.getV0() - ev && v <= sprite.getV1() + ev;
    }

    private static float fraction(float value, float lo, float hi) {
        return Math.clamp((value - lo) / (hi - lo), 0f, 1f);
    }

    // ---- atlas -------------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onStitched(TextureAtlasStitchedEvent event) {
        TextureAtlas atlas = event.getAtlas();
        if (!atlas.location().equals(TextureAtlas.LOCATION_BLOCKS)) return;
        TextureAtlasSprite missing = atlas.missingSprite();
        TextureAtlasSprite still = atlas.getSprite(STILL_ID), sheltered = atlas.getSprite(STILL_SHELTERED_ID), flow = atlas.getSprite(FLOW_ID);
        if (still == missing || sheltered == missing || flow == missing) {
            Serilis.LOGGER.warn("Procedural water sprites missing from the block atlas; keeping vanilla water");
            sprites = null;
            return;
        }
        sprites = new Sprites(atlas, atlas.getSprite(VANILLA_STILL), atlas.getSprite(VANILLA_FLOW), still, sheltered, flow);
        // targets are rebuilt on the next tick (sizes, padding and mip levels may have changed)
        freeTargets();
    }

    /** One of our sprites in the atlas: its generator and upload buffers per mip level (padded, wrapped). */
    private static final class Target {
        final WaterWaves waves;
        final int spriteSize, scale, padding, levels, atlasX, atlasY;
        final int[] frame, level0;
        final ByteBuffer[] buffers;

        Target(TextureAtlasSprite sprite, GpuTexture texture, int spriteSize, int genSize, double tileMetres, int bands, int maxActive, long seed) {
            this.spriteSize = spriteSize;
            this.scale = spriteSize / genSize;
            this.waves = new WaterWaves(genSize, tileMetres, bands, maxActive, seed);
            // the stitcher leaves a margin round each sprite (for mipmaps); fill it with the wrapped tile
            this.padding = Math.max(0, Math.round(sprite.getU0() * texture.getWidth(0)) - sprite.getX());
            this.atlasX = sprite.getX();
            this.atlasY = sprite.getY();
            int usable = 1;
            while (usable < texture.getMipLevels() && (spriteSize >> usable) >= 1) usable++;
            this.levels = usable;
            this.frame = new int[genSize * genSize];
            this.level0 = new int[spriteSize * spriteSize];
            this.buffers = new ByteBuffer[usable];
            for (int l = 0; l < usable; l++) {
                int side = (spriteSize + 2 * padding) >> l;
                buffers[l] = MemoryUtil.memAlloc(side * side * 4).order(ByteOrder.LITTLE_ENDIAN);
            }
        }

        void upload(CommandEncoder encoder, GpuTexture texture) {
            int gen = waves.size();
            // level 0: the generated frame, scaled up if the configured resolution is lower
            for (int y = 0; y < spriteSize; y++)
                for (int x = 0; x < spriteSize; x++)
                    level0[y * spriteSize + x] = frame[(y / scale) * gen + x / scale];
            int[] current = level0;
            int size = spriteSize;
            for (int l = 0; l < levels; l++) {
                if (l > 0) {
                    current = downsample(current, size);
                    size >>= 1;
                }
                int pad = padding >> l;
                int side = size + 2 * pad;
                ByteBuffer buffer = buffers[l];
                buffer.clear();
                for (int y = 0; y < side; y++) {
                    int sy = Math.floorMod(y - pad, size) * size;
                    for (int x = 0; x < side; x++) {
                        // ARGB with R = G = B is the same int as little-endian RGBA bytes
                        buffer.putInt(current[sy + Math.floorMod(x - pad, size)]);
                    }
                }
                buffer.flip();
                encoder.writeToTexture(texture, buffer, l, 0, atlasX >> l, atlasY >> l, side, side);
            }
        }

        void free() {
            for (ByteBuffer b : buffers) MemoryUtil.memFree(b);
        }
    }

    /** Box filter to half size, wrapping (the tile repeats). */
    private static int[] downsample(int[] src, int size) {
        int half = Math.max(1, size >> 1);
        int[] out = new int[half * half];
        for (int y = 0; y < half; y++)
            for (int x = 0; x < half; x++) {
                int a = 0, g = 0;
                for (int dy = 0; dy < 2; dy++)
                    for (int dx = 0; dx < 2; dx++) {
                        int p = src[((2 * y + dy) % size) * size + (2 * x + dx) % size];
                        a += p >>> 24;
                        g += p & 0xFF;
                    }
                a >>= 2;
                g >>= 2;
                out[y * half + x] = a << 24 | g << 16 | g << 8 | g;
            }
        return out;
    }

    private static void freeTargets() {
        for (Target t : new Target[]{stillTarget, shelteredTarget, flowTarget}) if (t != null) t.free();
        stillTarget = shelteredTarget = flowTarget = null;
    }

    // ---- per tick ----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean enabled = SerilisClientConfig.waterFx() && sprites != null;
        if (lastEnabled == null || enabled != lastEnabled) {
            boolean first = lastEnabled == null;
            lastEnabled = enabled;
            active = enabled;
            // chunk meshes carry the UVs: rebuild them so water switches sprites
            if (!first && mc.level != null) mc.levelExtractor.allChanged();
            if (!enabled) freeTargets();
        }
        if (!enabled || mc.level == null || mc.isPaused()) return;
        Sprites s = sprites;
        GpuTexture texture = s.atlas.getTexture();
        if (texture == null) return;

        long start = System.nanoTime();
        int resolution = SerilisClientConfig.waterFxResolution();
        if (stillTarget == null || stillTarget.waves.size() != resolution * TILE) {
            freeTargets();
            int genStill = resolution * TILE, genFlow = resolution * 2;
            stillTarget = new Target(s.still, texture, STILL_SIZE, genStill, TILE, 7, 20, 0x5E2115L);
            shelteredTarget = new Target(s.stillSheltered, texture, STILL_SIZE, genStill, TILE, 7, 16, 0x5E2116L);
            flowTarget = new Target(s.flow, texture, FLOW_SIZE, genFlow, 2, 5, 14, 0x5E2117L);
        }

        updateWind(mc);
        double strength = SerilisClientConfig.waterFxStrength();
        double seconds = ticks++ / 20.0;
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

        stillTarget.waves.setWind(waterWindX, waterWindZ, strength);
        stillTarget.waves.render(seconds, stillTarget.frame);
        stillTarget.upload(encoder, texture);
        // the sheltered and flowing surfaces alternate ticks (10 updates a second, vanilla water's own rate)
        if ((ticks & 1) == 0) {
            shelteredTarget.waves.setWind(waterWindX * SHELTERED_WIND, waterWindZ * SHELTERED_WIND, strength);
            shelteredTarget.waves.render(seconds, shelteredTarget.frame);
            shelteredTarget.upload(encoder, texture);
        } else {
            flowTarget.waves.setFlowing(FLOW_SPEED, Math.hypot(waterWindX, waterWindZ), strength);
            flowTarget.waves.render(seconds, flowTarget.frame);
            flowTarget.upload(encoder, texture);
        }
        costNanos += System.nanoTime() - start;
        if (++costSamples == 1200) {
            Serilis.LOGGER.debug("Procedural water: {} us per tick", costNanos / 1000 / costSamples);
            costNanos = costSamples = 0;
        }
    }

    /**
     * The water's wind follows the wind at the camera with a lag (waves take time to build and calm). Under a roof the
     * server reports no wind at the player, which says nothing about the lake outside: keep the last open-air wind.
     * {@code -Dserilis.waterFxWind=x,z} forces a wind (m/s) for checks.
     */
    private static void updateWind(Minecraft mc) {
        double targetX, targetZ;
        String forced = System.getProperty("serilis.waterFxWind");
        if (forced != null) {
            String[] parts = forced.split(",");
            try {
                targetX = Double.parseDouble(parts[0].trim());
                targetZ = parts.length > 1 ? Double.parseDouble(parts[1].trim()) : 0;
            } catch (NumberFormatException e) {
                targetX = targetZ = 0;
            }
        } else {
            if (mc.player != null && !mc.level.canSeeSky(mc.player.blockPosition().above())) return;
            targetX = ClientWind.windX();
            targetZ = ClientWind.windZ();
        }
        waterWindX += (targetX - waterWindX) * WIND_RESPONSE;
        waterWindZ += (targetZ - waterWindZ) * WIND_RESPONSE;
    }
}
