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
                    "doubles the block size. Higher looks more like the real world further out but costs more memory.")
            .defineInRange("lod.blockDetail", 2, 0, 4);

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
            .comment("Show the whole map at coarse resolution first, then refine to the selected resolution, reusing samples.")
            .define("preview.progressive", true);
    public static final ModConfigSpec.IntValue PREVIEW_THREADS = BUILDER
            .comment("Background workers for the world-creation map. Does not change generation quality.")
            .defineInRange("preview.threads", 2, 1, 4);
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

    public static final ModConfigSpec SPEC = BUILDER.build();
    public static boolean lodDepthHandover() { return !SPEC.isLoaded() || LOD_DEPTH_HANDOVER.getAsBoolean(); }
    public static boolean lodTexturedWater() { return SPEC.isLoaded() && LOD_TEXTURED_WATER.getAsBoolean(); }
    public static boolean lodWaterAbsorption() { return SPEC.isLoaded() && LOD_WATER_ABSORPTION.getAsBoolean(); }
    public static float lodWaterClarity() { return SPEC.isLoaded() ? LOD_WATER_CLARITY.get().floatValue() : 48; }
    public static float lodWaterOpacity() { return SPEC.isLoaded() ? LOD_WATER_OPACITY.get().floatValue() : 1; }
    public static boolean lodSeafloor() { return !SPEC.isLoaded() || LOD_SEAFLOOR.getAsBoolean(); }
    public static boolean lodDitherTransitions() { return SPEC.isLoaded() && LOD_DITHER_TRANSITIONS.getAsBoolean(); }

    public static int previewResolution() { return SPEC.isLoaded() ? PREVIEW_RESOLUTION.getAsInt() : 256; }
    public static boolean previewProgressive() { return !SPEC.isLoaded() || PREVIEW_PROGRESSIVE.getAsBoolean(); }
    public static int previewThreads() { return SPEC.isLoaded() ? PREVIEW_THREADS.getAsInt() : 2; }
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
