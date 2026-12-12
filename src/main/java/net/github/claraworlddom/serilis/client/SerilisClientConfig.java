package net.github.claraworlddom.serilis.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings (config/serilis-client.toml). */
public final class SerilisClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue VERTICAL_VIEW_DISTANCE = BUILDER
            .comment("How many sections (16 blocks) above and below the camera are rendered.",
                    "0 = same as the render distance (vanilla's cubic view volume).",
                    "Lower saves rendering work; higher than the render distance lets you see deep valleys and tall",
                    "mountains from far above in tall worlds.")
            .defineInRange("verticalViewDistance", 0, 0, 128);

    public static final ModConfigSpec.BooleanValue SHOW_TEST_WORLD_BUTTON = BUILDER
            .comment("Show vanilla's development-only \"TW\" (test world) button next to Singleplayer on the title screen.")
            .define("showTestWorldButton", false);

    public static final ModConfigSpec.BooleanValue LOD_ENABLED = BUILDER
            .comment("Distant terrain: simplified terrain drawn beyond the render distance, from the terrain functions and",
                    "from chunks you have seen.")
            .define("lod.enabled", true);

    public static final ModConfigSpec.IntValue LOD_DISTANCE = BUILDER
            .comment("How far distant terrain reaches, in chunks.")
            .defineInRange("lod.distance", 256, 32, 1024);

    public static final ModConfigSpec.IntValue LOD_BLOCK_DETAIL = BUILDER
            .comment("How many detail levels are drawn as blocks before switching to smooth polygons (0-4): each level",
                    "doubles the block size. Higher looks more like the real world further out but costs more memory;",
                    "from 2 on, 4-block cells read as squares at a distance (default 1 since 4 December 2026).")
            .defineInRange("lod.blockDetail", 1, 0, 4);

    public static final ModConfigSpec.IntValue LOD_TEXTURE_DISTANCE = BUILDER
            .comment("Up to how far (chunks) distant terrain is textured; beyond it, it's drawn in each block's colour.")
            .defineInRange("lod.textureDistance", 48, 0, 256);

    public static final ModConfigSpec.IntValue LOD_THREADS = BUILDER
            .comment("Threads building distant terrain (0 = automatic: a quarter of the processor's threads, capped at four).")
            .defineInRange("lod.threads", 0, 0, 64);

    public static final ModConfigSpec.IntValue LOD_REMEMBERED_CHUNKS = BUILDER
            .comment("How many chunks you have seen are remembered for distant terrain (their builds, trees and caves),",
                    "about 4 KB each; the least recently seen are forgotten first.")
            .defineInRange("lod.rememberedChunks", 20000, 0, 500000);

    public static final ModConfigSpec.IntValue LOD_REMEMBERED_MIB = BUILDER
            .comment("Maximum retained bytes of remembered chunk arrays, in MiB (includes a conservative object allowance).")
            .defineInRange("lod.rememberedMiB", 128, 1, 2048);
    public static final ModConfigSpec.IntValue LOD_COMPLETED_MIB = BUILDER
            .comment("Maximum completed CPU mesh bytes awaiting upload, in MiB. Full queues pause new tile requests.")
            .defineInRange("lod.completedMiB", 64, 8, 512);
    public static final ModConfigSpec.IntValue LOD_GPU_MIB = BUILDER
            .comment("Maximum actual GPU vertex-pool allocation in MiB, including unused arena space. Other rendering buffers are separate.")
            .defineInRange("lod.gpuMiB", 256, 32, 2048);
    public static final ModConfigSpec.IntValue LOD_QUEUED_JOBS = BUILDER
            .comment("Maximum queued distant-terrain build/scan jobs. Active jobs are limited by lod.threads.")
            .defineInRange("lod.queuedJobs", 128, 8, 2048);

    public static final ModConfigSpec.IntValue PREVIEW_RESOLUTION = BUILDER
            .comment("Longest side of the world-creation map. Lower values finish faster; final samples use the same terrain rules.")
            .defineInRange("preview.resolution", 256, 64, 1024);
    public static final ModConfigSpec.BooleanValue PREVIEW_PROGRESSIVE = BUILDER
            .comment("Show a quick draft of the whole map first, then the full picture (the debug map's tiles at the preview's scale).")
            .define("preview.progressive", true);
    public static final ModConfigSpec.IntValue PREVIEW_THREADS = BUILDER
            .comment("Background workers for the world-creation map (0 = automatic: half the processor's threads, 2 to 6).",
                    "Does not change generation quality.")
            .defineInRange("preview.threads", 0, 0, 16);
    public static final ModConfigSpec.IntValue PREVIEW_PAINT_MILLIS = BUILDER
            .comment("Time budget per tick for painting completed preview rows; includes at least one row to make progress.")
            .defineInRange("preview.paintMillis", 4, 1, 16);
    public static final ModConfigSpec.BooleanValue PREVIEW_CLIMATE_CACHE = BUILDER
            .comment("Reuse a larger, fixed-capacity climate working set in world-creation previews. Climate values are unchanged.")
            .define("preview.climateCache", true);
    public static final ModConfigSpec.IntValue PREVIEW_CLIMATE_CELLS = BUILDER
            .comment("Capacity of each preview climate cache (humidity and wind), rounded down to a power of two.",
                    "65536 cells per cache uses a few MiB; very large planets still retain only this bounded working set.")
            .defineInRange("preview.climateCacheCells", 65536, 4096, 262144);
    public static final ModConfigSpec.IntValue PREVIEW_CAVE_REGIONS = BUILDER
            .comment("Cached cave regions for the creation preview, rounded down to a power of two. Avoids rebuilding",
                    "the same conduit graph while refining the map. 0 keeps the ordinary 128-entry cache.",
                    "4096 entries retain at most ten short passages each, plus cache metadata (a few MiB at most).")
            .defineInRange("preview.caveCacheRegions", 4096, 0, 16384);

    public static final ModConfigSpec.BooleanValue LOD_DEPTH_HANDOVER = BUILDER
            .comment("Only hide opaque distant terrain where native terrain actually filled the screen's depth buffer.",
                    "Keeps fallback coverage at silhouettes, chunk fades and holes in partially compiled sections.")
            .define("lod.depthHandover", true);
    public static final ModConfigSpec.BooleanValue LOD_TEXTURED_WATER = BUILDER
            .comment("Experimental fluid texturing for distant water. Off avoids repeating patterns and minification artifacts.")
            .define("lod.texturedWater", false);
    public static final ModConfigSpec.BooleanValue LOD_WATER_ABSORPTION = BUILDER
            .comment("Experimental extra scene-depth absorption for distant water. Off matches native transparency;",
                    "enabling this can reveal a colour boundary because native water does not use this extra optical model.")
            .define("lod.waterAbsorption", false);
    public static final ModConfigSpec.DoubleValue LOD_WATER_CLARITY = BUILDER
            .comment("Water path length in blocks for one absorption length. Higher makes distant water clearer.")
            .defineInRange("lod.waterClarity", 48.0, 1.0, 512.0);
    public static final ModConfigSpec.DoubleValue LOD_WATER_OPACITY = BUILDER
            .comment("Multiplier for distant water opacity, after depth absorption. 1 uses the normal opacity.")
            .defineInRange("lod.waterOpacity", 1.0, 0.0, 1.0);
    public static final ModConfigSpec.BooleanValue LOD_SEAFLOOR = BUILDER
            .comment("Retain distant seabed geometry for transparent water and underwater views. Uses existing mesh budgets.")
            .define("lod.seafloor", true);
    public static final ModConfigSpec.BooleanValue LOD_DITHER_TRANSITIONS = BUILDER
            .comment("Experimental overlapping block/smooth dithering. Off uses exclusive tiles with skirts, avoiding",
                    "holes where the two approximations have different silhouettes and overlapping water sheets.")
            .define("lod.ditherTransitions", false);

    public static final ModConfigSpec.BooleanValue MAP_DISK_CACHE = BUILDER
            .comment("Keep rendered debug map tiles on disk (<game folder>/serilis/mapcache), so a world's map comes back",
                    "instantly. Tiles are kept per terrain (seed and generator settings), so they never show an outdated map.")
            .define("map.diskCache", true);
    public static final ModConfigSpec.IntValue MAP_DISK_CACHE_MIB = BUILDER
            .comment("Most disk space the debug map's tile cache may use, in MiB (all worlds together); the least",
                    "recently used tiles are deleted first. A tile takes about 10 KiB.")
            .defineInRange("map.diskCacheMiB", 256, 8, 16384);
    public static final ModConfigSpec.IntValue MAP_THREADS = BUILDER
            .comment("Threads rendering debug map tiles (0 = automatic: half the processor's threads, 2 to 6).")
            .defineInRange("map.threads", 0, 0, 16);

    public static final ModConfigSpec.BooleanValue ORGANISM_SOUNDS = BUILDER
            .comment("Sounds from the organisms themselves: cilia, strokes, feeding, crawling, bubbles, plops. Their loudness",
                    "also follows the Friendly Creatures volume.")
            .define("organismSounds.enabled", true);
    public static final ModConfigSpec.DoubleValue ORGANISM_SOUNDS_VOLUME = BUILDER
            .comment("Organism sounds' volume (1 = the subtle default; 2 = twice as loud).")
            .defineInRange("organismSounds.volume", 1.0, 0.0, 2.0);
    public static final ModConfigSpec.IntValue ORGANISM_SOUNDS_LISTENED = BUILDER
            .comment("How many of the nearest organisms are listened to (the rest are silent).")
            .defineInRange("organismSounds.nearest", 24, 1, 64);
    public static final ModConfigSpec.IntValue ORGANISM_SOUNDS_PLAYING = BUILDER
            .comment("Most organism sounds playing at once.")
            .defineInRange("organismSounds.maxPlaying", 8, 1, 32);

    // planetary weather's clouds: see client/weather/SerilisClouds
    public static final ModConfigSpec.BooleanValue CLOUDS_ENABLED = BUILDER
            .comment("Serilis worlds: draw the planetary weather's clouds (vanilla's cloud layer is never drawn there).")
            .define("clouds.enabled", true);
    public static final ModConfigSpec.IntValue CLOUDS_DISTANCE = BUILDER
            .comment("How far clouds are drawn (blocks).")
            .defineInRange("clouds.distance", 3000, 256, 12000);
    public static final ModConfigSpec.IntValue CLOUDS_STEPS = BUILDER
            .comment("Samples along each pixel's ray through the cloud layer (more: smoother, slower).")
            .defineInRange("clouds.steps", 24, 6, 64);

    public static final ModConfigSpec.BooleanValue WATER_FX = BUILDER
            .comment("Procedural water surface: waves that follow the wind (direction, roughness, whitecaps) instead of",
                    "vanilla's water animation. Off restores vanilla water.")
            .define("waterFx.enabled", true);
    public static final ModConfigSpec.IntValue WATER_FX_RESOLUTION = BUILDER
            .comment("Procedural water pixels per block: 32 (sharp) or 16 (a quarter of the cost, vanilla's texel size).")
            .defineInRange("waterFx.resolution", 32, 16, 32);
    public static final ModConfigSpec.DoubleValue WATER_FX_STRENGTH = BUILDER
            .comment("Contrast of the procedural water's waves and highlights (1 = as measured on real water).")
            .defineInRange("waterFx.strength", 1.0, 0.0, 2.0);

    // wind (see docs/wind.md)
    public static final ModConfigSpec.BooleanValue WIND_PARTICLES = BUILDER
            .comment("Wind: all particles drift with the local wind (sheltered by walls, roofs and hills).")
            .define("wind.particles", true);
    public enum BlownSand { OFF, LOW, HIGH }
    public static final ModConfigSpec.EnumValue<BlownSand> WIND_BLOWN_SAND = BUILDER
            .comment("Wind: sand hopping and dust haze lifted by strong wind from dry, exposed sand, silt and loam.",
                    "OFF, LOW (up to ~150 grains and puffs at once) or HIGH (up to ~600).")
            .defineEnum("wind.blownSand", BlownSand.HIGH);

    /** The look-at panel (4 December 2026): off, on, or on with debug detail. */
    public enum LookAt { OFF, ON, DEBUG }
    public static final ModConfigSpec.EnumValue<LookAt> LOOK_AT = BUILDER
            .comment("Look-at panel at the top of the screen: what the crosshair targets (block, fluid, organism, entity).",
                    "OFF, ON, or DEBUG (adds the air, wind, weather, light, period, generator revision and coordinates;",
                    "the server's debug lines need cheats). The look-at key cycles it and saves the choice here.")
            .defineEnum("lookAt.mode", LookAt.ON);
    public static final ModConfigSpec.IntValue LOOK_AT_RANGE = BUILDER
            .comment("How far the look-at panel reaches, in blocks (0 = the player's block reach).")
            .defineInRange("lookAt.range", 24, 0, 64);

    public static final ModConfigSpec SPEC = BUILDER.build();
    public static LookAt lookAt() { return SPEC.isLoaded() ? LOOK_AT.get() : LookAt.ON; }
    public static int lookAtRange() { return SPEC.isLoaded() ? LOOK_AT_RANGE.getAsInt() : 24; }
    public static boolean cloudsEnabled() { return !SPEC.isLoaded() || CLOUDS_ENABLED.getAsBoolean(); }
    public static int cloudsDistance() { return SPEC.isLoaded() ? CLOUDS_DISTANCE.getAsInt() : 3000; }
    public static int cloudsSteps() { return SPEC.isLoaded() ? CLOUDS_STEPS.getAsInt() : 24; }
    public static boolean waterFx() { return !SPEC.isLoaded() || WATER_FX.getAsBoolean(); }
    public static int waterFxResolution() { return SPEC.isLoaded() && WATER_FX_RESOLUTION.getAsInt() < 24 ? 16 : 32; }
    public static double waterFxStrength() { return SPEC.isLoaded() ? WATER_FX_STRENGTH.getAsDouble() : 1.0; }

    public static boolean windParticles() { return !SPEC.isLoaded() || WIND_PARTICLES.getAsBoolean(); }
    public static BlownSand windBlownSand() { return SPEC.isLoaded() ? WIND_BLOWN_SAND.get() : BlownSand.HIGH; }
    public static boolean organismSounds() { return !SPEC.isLoaded() || ORGANISM_SOUNDS.getAsBoolean(); }
    public static float organismSoundsVolume() { return SPEC.isLoaded() ? (float) ORGANISM_SOUNDS_VOLUME.getAsDouble() : 1f; }
    public static int organismSoundsListened() { return SPEC.isLoaded() ? ORGANISM_SOUNDS_LISTENED.getAsInt() : 24; }
    public static int organismSoundsPlaying() { return SPEC.isLoaded() ? ORGANISM_SOUNDS_PLAYING.getAsInt() : 8; }
    public static boolean mapDiskCache() { return !SPEC.isLoaded() || MAP_DISK_CACHE.getAsBoolean(); }
    public static long mapDiskCacheBytes() { return (SPEC.isLoaded() ? MAP_DISK_CACHE_MIB.getAsInt() : 256) * 1024L * 1024L; }
    public static int mapThreads() {
        int threads = SPEC.isLoaded() ? MAP_THREADS.getAsInt() : 0;
        return threads > 0 ? threads : Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 2, 6);
    }
    public static boolean lodDepthHandover() { return !SPEC.isLoaded() || LOD_DEPTH_HANDOVER.getAsBoolean(); }
    public static boolean lodTexturedWater() { return SPEC.isLoaded() && LOD_TEXTURED_WATER.getAsBoolean(); }
    public static boolean lodWaterAbsorption() { return SPEC.isLoaded() && LOD_WATER_ABSORPTION.getAsBoolean(); }
    public static float lodWaterClarity() { return SPEC.isLoaded() ? LOD_WATER_CLARITY.get().floatValue() : 48; }
    public static float lodWaterOpacity() { return SPEC.isLoaded() ? LOD_WATER_OPACITY.get().floatValue() : 1; }
    public static boolean lodSeafloor() { return !SPEC.isLoaded() || LOD_SEAFLOOR.getAsBoolean(); }
    public static boolean lodDitherTransitions() { return SPEC.isLoaded() && LOD_DITHER_TRANSITIONS.getAsBoolean(); }

    public static int previewResolution() { return SPEC.isLoaded() ? PREVIEW_RESOLUTION.getAsInt() : 256; }
    public static boolean previewProgressive() { return !SPEC.isLoaded() || PREVIEW_PROGRESSIVE.getAsBoolean(); }
    public static int previewThreads() {
        int threads = SPEC.isLoaded() ? PREVIEW_THREADS.getAsInt() : 0;
        return threads > 0 ? threads : Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 2, 6);
    }
    public static int previewPaintMillis() { return SPEC.isLoaded() ? PREVIEW_PAINT_MILLIS.getAsInt() : 4; }
    public static boolean previewClimateCache() { return !SPEC.isLoaded() || PREVIEW_CLIMATE_CACHE.getAsBoolean(); }
    public static int previewClimateCells() { return Integer.highestOneBit(SPEC.isLoaded() ? PREVIEW_CLIMATE_CELLS.getAsInt() : 65536); }
    public static int previewCaveRegions() {
        int cells = SPEC.isLoaded() ? PREVIEW_CAVE_REGIONS.getAsInt() : 4096;
        return cells == 0 ? 0 : Math.max(4, Integer.highestOneBit(cells));
    }

    private SerilisClientConfig() {
    }

    public static boolean lodEnabled() {
        return SPEC.isLoaded() ? LOD_ENABLED.getAsBoolean() : LOD_ENABLED.getDefault();
    }

    public static int lodDistanceChunks() {
        return SPEC.isLoaded() ? LOD_DISTANCE.getAsInt() : LOD_DISTANCE.getDefault();
    }

    public static int lodBlockDetail() {
        return SPEC.isLoaded() ? LOD_BLOCK_DETAIL.getAsInt() : LOD_BLOCK_DETAIL.getDefault();
    }

    public static int lodTextureDistanceChunks() {
        return SPEC.isLoaded() ? LOD_TEXTURE_DISTANCE.getAsInt() : LOD_TEXTURE_DISTANCE.getDefault();
    }

    public static int lodThreads() {
        int configured = SPEC.isLoaded() ? LOD_THREADS.getAsInt() : 0;
        return configured > 0 ? configured : Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 4);
    }

    public static int lodRememberedChunks() {
        return SPEC.isLoaded() ? LOD_REMEMBERED_CHUNKS.getAsInt() : LOD_REMEMBERED_CHUNKS.getDefault();
    }

    public static long lodRememberedBytes() { return (long) (SPEC.isLoaded() ? LOD_REMEMBERED_MIB.getAsInt() : 128) << 20; }
    public static long lodCompletedBytes() { return (long) (SPEC.isLoaded() ? LOD_COMPLETED_MIB.getAsInt() : 64) << 20; }
    public static long lodGpuBytes() { return (long) (SPEC.isLoaded() ? LOD_GPU_MIB.getAsInt() : 256) << 20; }
    public static int lodQueuedJobs() { return SPEC.isLoaded() ? LOD_QUEUED_JOBS.getAsInt() : 128; }

    /** Vertical view distance in sections for the given horizontal render distance. */
    public static int verticalViewDistance(int renderDistance) {
        int configured = SPEC.isLoaded() ? VERTICAL_VIEW_DISTANCE.getAsInt() : 0;
        return configured == 0 ? renderDistance : configured;
    }
}
