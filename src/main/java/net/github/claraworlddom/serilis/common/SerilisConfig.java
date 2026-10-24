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
}
