package net.github.claraworlddom.serilis.client.lod;

import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

/** The distant terrain settings, as options in the game's Video Settings (stored in serilis-client.toml). */
public final class LodOptions {
    private LodOptions() {
    }

    public static OptionInstance<?>[] create() {
        int cores = Runtime.getRuntime().availableProcessors();
        return new OptionInstance<?>[]{
                OptionInstance.createBoolean("options.serilis.lod",
                        OptionInstance.cachedConstantTooltip(Component.translatable("options.serilis.lod.tooltip")),
                        SerilisClientConfig.lodEnabled(), v -> set(SerilisClientConfig.LOD_ENABLED, v)),
                chunks("options.serilis.lod_distance", 2, 64, SerilisClientConfig.lodDistanceChunks(), SerilisClientConfig.LOD_DISTANCE),
                new OptionInstance<>("options.serilis.lod_block_detail",
                        OptionInstance.cachedConstantTooltip(Component.translatable("options.serilis.lod_block_detail.tooltip")),
                        Options::genericValueLabel, new OptionInstance.IntRange(0, 4, false), SerilisClientConfig.lodBlockDetail(),
                        v -> set(SerilisClientConfig.LOD_BLOCK_DETAIL, v)),
                chunks("options.serilis.lod_texture_distance", 0, 16, SerilisClientConfig.lodTextureDistanceChunks(), SerilisClientConfig.LOD_TEXTURE_DISTANCE),
                new OptionInstance<>("options.serilis.lod_threads",
                        OptionInstance.cachedConstantTooltip(Component.translatable("options.serilis.lod_threads.tooltip")),
                        (caption, v) -> v == 0 ? Options.genericValueLabel(caption, Component.translatable("options.serilis.lod_threads.auto"))
                                : Options.genericValueLabel(caption, v),
                        new OptionInstance.IntRange(0, Math.max(1, cores), false),
                        SerilisClientConfig.LOD_THREADS.get(), v -> set(SerilisClientConfig.LOD_THREADS, v)),
        };
    }

    /** A slider in steps of 16 chunks. */
    private static OptionInstance<Integer> chunks(String key, int min16, int max16, int initial, ModConfigSpec.IntValue value) {
        return new OptionInstance<>(key, OptionInstance.noTooltip(),
                (caption, v) -> Options.genericValueLabel(caption, Component.translatable("options.chunks", v)),
                new OptionInstance.IntRange(min16, max16, false).xmap(v -> v * 16, v -> v / 16, true),
                Math.clamp(initial, min16 * 16, max16 * 16), v -> set(value, v));
    }

    private static <T> void set(ModConfigSpec.ConfigValue<T> value, T v) {
        value.set(v);
        value.save();
        // settings that change what's built: start over (cheap: tiles rebuild in the background)
        LodManager.reset();
    }
}
