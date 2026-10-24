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
            .comment("Threads building distant terrain (0 = automatic: a quarter of the processor's threads).")
            .defineInRange("lod.threads", 0, 0, 64);

    public static final ModConfigSpec.IntValue LOD_REMEMBERED_CHUNKS = BUILDER
            .comment("How many chunks you have seen are remembered for distant terrain (their builds, trees and caves),",
                    "about 4 KB each; the least recently seen are forgotten first.")
            .defineInRange("lod.rememberedChunks", 20000, 0, 500000);

    public static final ModConfigSpec SPEC = BUILDER.build();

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
        return configured > 0 ? configured : Math.max(1, Runtime.getRuntime().availableProcessors() / 4);
    }

    public static int lodRememberedChunks() {
        return SPEC.isLoaded() ? LOD_REMEMBERED_CHUNKS.getAsInt() : LOD_REMEMBERED_CHUNKS.getDefault();
    }

    /** Vertical view distance in sections for the given horizontal render distance. */
    public static int verticalViewDistance(int renderDistance) {
        int configured = SPEC.isLoaded() ? VERTICAL_VIEW_DISTANCE.getAsInt() : 0;
        return configured == 0 ? renderDistance : configured;
    }
}
