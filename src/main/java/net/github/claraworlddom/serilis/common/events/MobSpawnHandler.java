package net.github.claraworlddom.serilis.common.events;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.minecraft.world.entity.EntitySpawnReason;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;

import java.util.EnumSet;
import java.util.Set;

/**
 * Stops mobs from spawning on their own when {@link SerilisConfig#NATURAL_MOB_SPAWNING} is off. Biome-driven spawning
 * in terran worlds is already skipped by the chunk generator; this catches the remaining spawners in every dimension.
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class MobSpawnHandler {
    // reasons used by the world spawning mobs by itself (phantoms and cats are NATURAL, wandering traders EVENT)
    private static final Set<EntitySpawnReason> AUTOMATIC = EnumSet.of(
            EntitySpawnReason.NATURAL, EntitySpawnReason.CHUNK_GENERATION, EntitySpawnReason.PATROL, EntitySpawnReason.EVENT);

    private MobSpawnHandler() {
    }

    @SubscribeEvent
    public static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (!SerilisConfig.naturalMobSpawning() && AUTOMATIC.contains(event.getSpawnType())) {
            event.setSpawnCancelled(true);
        }
    }
}
