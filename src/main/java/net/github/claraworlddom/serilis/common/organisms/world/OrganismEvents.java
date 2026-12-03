package net.github.claraworlddom.serilis.common.organisms.world;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.network.OrganismFlags;
import net.github.claraworlddom.serilis.common.network.OrganismsPayload;
import net.github.claraworlddom.serilis.common.organisms.BodyState;
import net.github.claraworlddom.serilis.common.organisms.Genome;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Ticks each dimension's organisms with it, and sends players the ones near them a few times a second. */
@EventBusSubscriber(modid = Serilis.MODID)
public final class OrganismEvents {
    /** Ticks between snapshots (the client interpolates across them). */
    public static final int SYNC_INTERVAL = 4;
    /** Players last sent a non-empty snapshot (they get one empty one when theirs empties, to clear it). */
    private static final Set<UUID> SHOWING = new HashSet<>();

    private OrganismEvents() {
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        OrganismWorld world = OrganismWorld.of(level);
        world.tick(level);
        if (level.getGameTime() % SYNC_INTERVAL == 0) sync(level, world.population());
    }

    private static void sync(ServerLevel level, Population p) {
        int range = SerilisConfig.organismSyncRange();
        for (ServerPlayer player : level.players()) {
            int ox = player.getBlockX(), oy = player.getBlockY(), oz = player.getBlockZ();
            OrganismsPayload payload = encode(p, ox, oy, oz, range);
            int n = payload.count();
            boolean showing = SHOWING.contains(player.getUUID());
            if (n == 0 && !showing) continue;
            if (n == 0) SHOWING.remove(player.getUUID());
            else SHOWING.add(player.getUUID());
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    /** The snapshot of the organisms within {@code range} of an origin block. */
    public static OrganismsPayload encode(Population p, int ox, int oy, int oz, int range) {
        {
            int n = 0, b = 0;
            byte[] data = new byte[Math.min(p.count(), 65535) * OrganismsPayload.BYTES];
            float[] offsets = new float[64 * 3], orientations = new float[64 * 4];
            OrganismFlags.Tracker fedTracker = FED.computeIfAbsent(p, k -> new OrganismFlags.Tracker());
            for (int i = 0; i < p.count() && n < 65535; i++) {
                double dx = p.x(i) - ox, dy = p.y(i) - oy, dz = p.z(i) - oz;
                if (Math.abs(dx) > range || Math.abs(dz) > range || Math.abs(dy) > range) continue;
                BodyState body = p.body(i);
                var form = p.genome(i).body().phenotype(p.maxParts());
                // (a one-part organism of repeated units is sent as one part, so its units can be drawn)
                boolean unitBlob = body == null && form.units(0) > 1;
                int parts = body == null ? unitBlob ? 1 : 0 : body.body().parts();
                int need = b + OrganismsPayload.BYTES + parts * OrganismsPayload.PART_BYTES;
                if (need > data.length) data = java.util.Arrays.copyOf(data, Math.max(need, data.length * 2));
                n++;
                int id = (int) p.id(i);
                data[b] = (byte) (id >>> 24);
                data[b + 1] = (byte) (id >>> 16);
                data[b + 2] = (byte) (id >>> 8);
                data[b + 3] = (byte) id;
                putShort(data, b + 4, (int) Math.round(dx * 16));
                putShort(data, b + 6, (int) Math.round(dy * 16));
                putShort(data, b + 8, (int) Math.round(dz * 16));
                data[b + 10] = (byte) Math.clamp(Math.round(p.displaySize(i) * 200), 1, 255);
                data[b + 11] = (byte) Math.round(p.genome(i).trait(Genome.Trait.HUE) * 255);
                data[b + 12] = OrganismFlags.of(p, i, form, fedTracker);
                data[b + 13] = (byte) Math.round(p.genome(i).trait(Genome.Trait.TRANSLUCENCY) * 255);
                data[b + 14] = (byte) Math.round(Math.clamp(p.diet(i), -1f, 1f) * 127);
                data[b + 15] = (byte) parts;
                double[] stomach = p.stomachAt(i);
                if (stomach != null) {
                    data[b + 16] = (byte) Math.max(1, Math.round(p.eversion(i) * 255));
                    data[b + 17] = (byte) Math.clamp(Math.round((stomach[0] - p.x(i)) * 64), -127, 127);
                    data[b + 18] = (byte) Math.clamp(Math.round((stomach[1] - p.y(i)) * 64), -127, 127);
                    data[b + 19] = (byte) Math.clamp(Math.round((stomach[2] - p.z(i)) * 64), -127, 127);
                }
                // (protocol 12) the kind of life and its pigment, for its colours
                var cellProfile = p.genome(i).profile();
                data[b + 20] = OrganismsPayload.look(cellProfile.lineage().ordinal(), (float) p.genome(i).trait(Genome.Trait.PIGMENT));
                b += OrganismsPayload.BYTES;
                float s = p.size(i);
                var ph = form;
                if (body != null) body.parts(s, offsets, orientations);
                else if (unitBlob) {
                    // facing its heading (turned about the vertical)
                    double yaw = Math.atan2(-p.heading(i)[2], p.heading(i)[0]);
                    offsets[0] = offsets[1] = offsets[2] = 0;
                    orientations[0] = (float) Math.cos(yaw / 2);
                    orientations[1] = 0;
                    orientations[2] = (float) Math.sin(yaw / 2);
                    orientations[3] = 0;
                }
                for (int k = 0; k < parts; k++) {
                    putShort(data, b, Math.round(offsets[k * 3] * 256));
                    putShort(data, b + 2, Math.round(offsets[k * 3 + 1] * 256));
                    putShort(data, b + 4, Math.round(offsets[k * 3 + 2] * 256));
                    // its shape now: developed, its units grown, stretched or shortened, swollen with fat
                    float volume = body == null ? ph.volume(k) : body.volume(k, 1);
                    float swell = (float) Math.cbrt(1 + p.fatShare(i, k) / Math.max(1e-6f, volume));
                    for (int a = 0; a < 3; a++) {
                        float extent = body == null ? ph.half(k, a) * 2 * s : body.extent(k, a, s);
                        data[b + 6 + a] = (byte) Math.clamp(Math.round(extent * swell * 128), 1, 255);
                    }
                    for (int a = 0; a < 4; a++) data[b + 9 + a] = (byte) Math.round(Math.clamp(orientations[k * 4 + a], -1f, 1f) * 127);
                    data[b + 13] = (byte) Math.clamp(Math.round(ph.hue(k) * 1500), -127, 127);
                    data[b + 14] = (byte) Math.clamp(Math.round(ph.clear(k) * 500), -127, 127);
                    data[b + 15] = (byte) Math.clamp(body == null ? ph.units(k) : body.unitsNow(k), 1, 255);
                    // the units' glide offset (share of a unit)
                    data[b + 16] = (byte) Math.round(ph.unitGlide(k) * 2 * 127);
                    b += OrganismsPayload.PART_BYTES;
                }
            }
            return new OrganismsPayload(ox, oy, oz, n, java.util.Arrays.copyOf(data, b));
        }
    }

    /** What each population's organisms last swallowed and how hard their muscles worked (for the flags). */
    private static final java.util.Map<Population, OrganismFlags.Tracker> FED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static void putShort(byte[] data, int at, int v) {
        v = Math.clamp(v, Short.MIN_VALUE, Short.MAX_VALUE);
        data[at] = (byte) (v >>> 8);
        data[at + 1] = (byte) v;
    }
}
