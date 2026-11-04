package net.github.claraworlddom.serilis.common;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Gameplay settings, owned by the server and synced to clients. */
public final class SerilisConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue NATURAL_MOB_SPAWNING = BUILDER
            .comment("Whether mobs spawn on their own: natural and world generation spawns, phantoms, patrols,",
                    "wandering traders, cats. Spawn eggs, spawners, commands and breeding always work.")
            .define("naturalMobSpawning", false);

    public static final ModConfigSpec.BooleanValue WIND_EFFECT = BUILDER
            .comment("Whether players exposed to the sky get the Wind effect, which pushes them along the local wind.")
            .define("windEffect", true);

    public static final ModConfigSpec.BooleanValue BATCHED_CHUNK_SYNC = BUILDER
            .comment("Whether region files skip forcing every single chunk write to disk when vanilla's \"Sync Chunk Writes\"",
                    "(server: sync-chunk-writes) is on, which it is by default on Windows. Chunks still reach the operating",
                    "system straight away and the files are forced to disk whenever the world is flushed and closed, as on",
                    "Linux and macOS; only a power cut between saves could lose recent chunks. Forcing each write costs",
                    "~20 ms per chunk, which made saving and travelling in tall worlds slow.")
            .define("batchedChunkSync", true);

    public static final ModConfigSpec.BooleanValue SHARE_TERRAIN_WITH_CLIENTS = BUILDER
            .comment("Whether clients are told the terrain seed and settings, so they can draw distant terrain from the",
                    "terrain functions (far beyond the chunks they're sent). Turn off to keep the seed private; clients",
                    "then only show distant terrain from chunks they have seen.")
            .define("shareTerrainWithClients", true);

    public static final ModConfigSpec.IntValue VERTICAL_SIMULATION_DISTANCE = BUILDER
            .comment("Terran worlds: sections above/below a nearby player that simulate entities, random ticks and block entities.",
                    "0 keeps vanilla's whole-column simulation. Forced chunks and player vehicles remain active.")
            .defineInRange("verticalSimulationDistance", 16, 0, 128);

    public static final ModConfigSpec.BooleanValue CUBIC_DISK_STORAGE = BUILDER
            .comment("Experimental Terran disk backend: store section data in 3D cube region files and column metadata in",
                    "vanilla region files. Disabled by default. Requires this mod to read the saved manifests; disabling",
                    "rewrites subsequently saved columns to vanilla format. Append-only cube files need future compaction.",
                    "Enable experimentalCubeLoading separately for deferred block reads; bounded column metadata and lighting remain.")
            .define("experimentalCubicDiskStorage", false);

    public static final ModConfigSpec.BooleanValue CUBE_LOADING = BUILDER
            .comment("Experimental Terran section residency: defer mixed-cube generation until accessed and compress cold",
                    "decoded palettes. Real blocks are restored on demand; column tickets, entities and lighting remain vanilla.",
                    "Disabled by default while save/reload, travel and mod compatibility are qualified.")
            .define("experimentalCubeLoading", false);

    public static final ModConfigSpec.IntValue RESIDENT_CUBES = BUILDER
            .comment("Maximum evictable decoded cube palettes per Terran generator. Compressed snapshots, section headers,",
                    "lighting, temporary saves and palettes pinned by external mutable access are additional memory.")
            .defineInRange("residentCubeSections", 4096, 16, 262144);

    public static final ModConfigSpec.BooleanValue CUBE_STREAMING = BUILDER
            .comment("Experimental per-player vertical cube streaming, requires experimentalCubeLoading and a compatible client.",
                    "Column/light metadata still uses vanilla bounded-height formats. Keep off on existing servers during qualification.")
            .define("experimentalCubeStreaming", false);
    public static final ModConfigSpec.IntValue CUBE_STREAM_RADIUS = BUILDER
            .comment("Sections above/below each player to stream, including a movement margin. Restart after changing.")
            .defineInRange("cubeStreamRadius", 34, 4, 128);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private SerilisConfig() {
    }

    public static boolean naturalMobSpawning() {
        return SPEC.isLoaded() ? NATURAL_MOB_SPAWNING.getAsBoolean() : NATURAL_MOB_SPAWNING.getDefault();
    }

    public static boolean batchedChunkSync() {
        return SPEC.isLoaded() ? BATCHED_CHUNK_SYNC.getAsBoolean() : BATCHED_CHUNK_SYNC.getDefault();
    }

    public static boolean shareTerrainWithClients() {
        return SPEC.isLoaded() ? SHARE_TERRAIN_WITH_CLIENTS.getAsBoolean() : SHARE_TERRAIN_WITH_CLIENTS.getDefault();
    }

    public static boolean windEffect() {
        return SPEC.isLoaded() ? WIND_EFFECT.getAsBoolean() : WIND_EFFECT.getDefault();
    }

    public static int verticalSimulationDistance() {
        return SPEC.isLoaded() ? VERTICAL_SIMULATION_DISTANCE.getAsInt() : 16;
    }

    public static boolean cubicDiskStorage() { return SPEC.isLoaded() && CUBIC_DISK_STORAGE.getAsBoolean(); }
    public static boolean cubeLoading() { return SPEC.isLoaded() && CUBE_LOADING.getAsBoolean(); }
    public static int residentCubes() { return SPEC.isLoaded() ? RESIDENT_CUBES.getAsInt() : 4096; }
    public static boolean cubeStreaming() { return SPEC.isLoaded() && CUBE_STREAMING.getAsBoolean(); }
    public static int cubeStreamRadius() { return SPEC.isLoaded() ? CUBE_STREAM_RADIUS.getAsInt() : 34; }
}
