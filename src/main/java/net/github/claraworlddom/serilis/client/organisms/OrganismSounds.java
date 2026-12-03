package net.github.claraworlddom.serilis.client.organisms;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.client.organisms.OrganismSoundRules.Budget;
import net.github.claraworlddom.serilis.client.organisms.OrganismSoundRules.Kind;
import net.github.claraworlddom.serilis.client.organisms.OrganismSoundRules.Nearest;
import net.github.claraworlddom.serilis.client.organisms.OrganismSoundRules.Voices;
import net.github.claraworlddom.serilis.common.ModSounds;
import net.github.claraworlddom.serilis.common.network.OrganismFlags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Sounds made by what the organisms near the player are doing, from the snapshots the server sends
 * ({@link ClientOrganisms}): once per snapshot (5 a second), only the nearest few organisms are listened to, each kind of
 * sound has a cooldown per organism, and only a few play at once ({@link OrganismSoundRules}). Played in the Friendly
 * Creatures category. A sound for a snapshot plays as that snapshot's motion starts to be drawn (the renderer
 * interpolates from the previous snapshot towards it), so strokes are heard with the motion seen.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class OrganismSounds {
    private static final int MAX_LISTENED = 64;
    private static final Nearest NEAREST = new Nearest(MAX_LISTENED);
    private static final Voices VOICES = new Voices(96);
    private static final Budget BUDGET = new Budget(32, 3);
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    private static final SoundEvent[] EVENTS = new SoundEvent[OrganismSoundRules.KINDS];
    /** Farthest anything is listened to (the biggest bodies' range). */
    private static final double MAX_RANGE = 14;
    private static int lastSequence;
    private static long tick;
    /** For the debug line: organisms listened to at the last snapshot, sounds started, and the time it took. */
    private static int listened;
    private static long started, nanos;

    private OrganismSounds() {
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        tick++;
        int sequence = ClientOrganisms.sequence();
        if (sequence == lastSequence) return;
        lastSequence = sequence;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Player player = mc.player;
        if (!SerilisClientConfig.organismSounds() || level == null || player == null || mc.isPaused()) {
            listened = 0;
            return;
        }
        long start = System.nanoTime();
        listen(level, player);
        nanos = System.nanoTime() - start;
    }

    private static void listen(ClientLevel level, Player player) {
        ClientOrganisms.Snapshot latest = ClientOrganisms.latest(), previous = ClientOrganisms.previous();
        Vec3 ear = player.getEyePosition();
        boolean earWet = player.isUnderWater();
        float setting = SerilisClientConfig.organismSoundsVolume();
        BUDGET.setCap(SerilisClientConfig.organismSoundsPlaying());
        RandomSource random = level.getRandom();
        int n = NEAREST.select(latest.xyz(), latest.count(), ear.x, ear.y, ear.z, MAX_RANGE, SerilisClientConfig.organismSoundsListened());
        listened = n;
        if (setting <= 0) return;

        // engulfed: alive in the last snapshot, gone now, with a bigger organism right there (the rarest sound, so first)
        for (int q = 0; q < previous.count(); q++) {
            double qx = previous.xyz()[q * 3], qy = previous.xyz()[q * 3 + 1], qz = previous.xyz()[q * 3 + 2];
            if (Math.abs(qx - ear.x) > MAX_RANGE || Math.abs(qz - ear.z) > MAX_RANGE || Math.abs(qy - ear.y) > MAX_RANGE) continue;
            if ((previous.flags()[q] & OrganismFlags.FLAG_DEAD) != 0 || latest.index().containsKey(previous.ids()[q])) continue;
            float prey = previous.size()[q];
            for (int r = 0; r < n; r++) {
                int i = NEAREST.index[r];
                float size = latest.size()[i];
                if (size <= prey || (latest.flags()[i] & OrganismFlags.FLAG_DEAD) != 0) continue;
                double dx = latest.xyz()[i * 3] - qx, dy = latest.xyz()[i * 3 + 1] - qy, dz = latest.xyz()[i * 3 + 2] - qz;
                double reach = (size + prey) * 0.8 + 0.3;
                if (dx * dx + dy * dy + dz * dz > reach * reach) continue;
                float distance = (float) Math.sqrt(NEAREST.distance2[r]);
                boolean wet = water(level, latest.xyz()[i * 3], latest.xyz()[i * 3 + 1], latest.xyz()[i * 3 + 2]);
                play(level, random, Kind.GULP, i, latest, size, distance, Math.clamp(prey / size * 2, 0.5f, 1.3f), 1, wet == earWet ? 1 : OrganismSoundRules.THROUGH_SURFACE, setting);
                break;
            }
        }

        for (int r = 0; r < n; r++) {
            int i = NEAREST.index[r];
            byte flags = latest.flags()[i];
            if ((flags & OrganismFlags.FLAG_DEAD) != 0) continue;
            float size = latest.size()[i], distance = (float) Math.sqrt(NEAREST.distance2[r]);
            if (distance >= OrganismSoundRules.range(size)) continue;
            double x = latest.xyz()[i * 3], y = latest.xyz()[i * 3 + 1], z = latest.xyz()[i * 3 + 2];
            int slot = VOICES.slot(latest.ids()[i], tick);
            boolean known = VOICES.known[slot];
            boolean wet = water(level, x, y, z);
            float through = wet == earWet ? 1 : OrganismSoundRules.THROUGH_SURFACE;
            boolean jelly = (flags & OrganismFlags.FLAG_JELLY) != 0, mineral = (flags & OrganismFlags.FLAG_MINERAL) != 0;
            float timbre = OrganismSoundRules.timbrePitch(jelly, mineral);
            int p = previous.index().getOrDefault(latest.ids()[i], -1);
            float vy = p >= 0 ? (float) (y - previous.xyz()[p * 3 + 1]) : 0;

            // the surface: crossing it, or rising to it and stopping just under it (heard both sides: it is at the surface)
            if (known && wet != VOICES.wet[slot]) {
                play(level, random, Kind.PLOP, i, latest, size, distance, 1, timbre, 1, setting);
                VOICES.cool(slot, Kind.PLOP, tick, Kind.PLOP.cooldown);
            } else if (known && wet && VOICES.vy[slot] > 0.01f && vy < 0.003f && atSurface(level, x, y, z, size)
                    && VOICES.ready(slot, Kind.PLOP, tick)) {
                play(level, random, Kind.PLOP, i, latest, size, distance, 0.5f, timbre * 1.1f, 1, setting);
                VOICES.cool(slot, Kind.PLOP, tick, 60);
            }

            if (wet) {
                // cilia: a fluttering hiss while they beat, now and then (as long as a clip, and a gap)
                int cilia = (flags & OrganismFlags.CILIA_MASK) >> OrganismFlags.CILIA_SHIFT;
                if (cilia > 0 && VOICES.ready(slot, Kind.CILIA, tick)) {
                    if (play(level, random, Kind.CILIA, i, latest, size, distance, 0.25f + 0.25f * cilia, timbre, through, setting)) {
                        VOICES.cool(slot, Kind.CILIA, tick, Kind.CILIA.cooldown + random.nextInt(60 - 12 * cilia));
                    }
                }

                // strokes: as a contraction starts (the server says when; the drawn motion of that snapshot is the stroke)
                int parts = latest.partCount()[i];
                boolean contracting = (flags & OrganismFlags.FLAG_CONTRACTING) != 0;
                if (VOICES.stroke(slot, contracting)) {
                    int units = 1;
                    for (int k = 0; k < parts; k++) units = Math.max(units, (int) latest.parts()[(latest.partStart()[i] + k) * ClientOrganisms.PART_FLOATS + 12]);
                    Kind kind = OrganismSoundRules.strokeKind(jelly, units);
                    float strength = OrganismSoundRules.strokeIntensity(parts);
                    if (VOICES.ready(slot, kind, tick) && play(level, random, kind, i, latest, size, distance, strength, timbre, through, setting)) {
                        VOICES.cool(slot, kind, tick, kind.cooldown);
                    }
                    if (OrganismSoundRules.clicks(mineral, jelly) && VOICES.ready(slot, Kind.CLICK, tick)
                            && play(level, random, Kind.CLICK, i, latest, size, distance, strength, 1, through, setting)) {
                        VOICES.cool(slot, Kind.CLICK, tick, Kind.CLICK.cooldown);
                    }
                }
                // crawling or stretching on the floor: muscles working while it lies there
                if (contracting && VOICES.ready(slot, Kind.SCRAPE, tick) && onFloor(level, latest, i, x, y, z)
                        && play(level, random, Kind.SCRAPE, i, latest, size, distance, 1, mineral ? 1.15f : timbre, through, setting)) {
                    VOICES.cool(slot, Kind.SCRAPE, tick, Kind.SCRAPE.cooldown + random.nextInt(30));
                }

                // food taken in, or a stomach pushed out
                float eversion = latest.stomach()[i * 4];
                boolean everting = known && eversion > 0 && VOICES.eversion[slot] <= 0;
                if (((flags & OrganismFlags.FLAG_FEEDING) != 0 || everting) && VOICES.ready(slot, Kind.SQUELCH, tick)
                        && play(level, random, Kind.SQUELCH, i, latest, size, distance, everting ? 0.8f : 1, everting ? timbre * 0.85f : timbre, through, setting)) {
                    VOICES.cool(slot, Kind.SQUELCH, tick, Kind.SQUELCH.cooldown + random.nextInt(60));
                }
                VOICES.eversion[slot] = eversion;

                // bubbles: a blind gut expelling, and now and then from an active body
                boolean expelling = (flags & OrganismFlags.FLAG_EXPELLING) != 0;
                boolean expelStarts = expelling && known && (VOICES.flags[slot] & OrganismFlags.FLAG_EXPELLING) == 0;
                float chance = 0.004f + 0.004f * cilia + ((flags & OrganismFlags.FLAG_FEEDING) != 0 ? 0.02f : 0);
                if ((expelStarts || random.nextFloat() < chance) && VOICES.ready(slot, Kind.BUBBLE, tick)
                        && play(level, random, Kind.BUBBLE, i, latest, size, distance, expelStarts ? 1 : 0.6f, 1, through, setting)) {
                    VOICES.cool(slot, Kind.BUBBLE, tick, Kind.BUBBLE.cooldown + random.nextInt(80));
                }
            }
            VOICES.flags[slot] = flags;
            VOICES.wet[slot] = wet;
            VOICES.vy[slot] = vy;
            VOICES.known[slot] = true;
        }
    }

    /** Plays a sound from organism {@code i} if it is loud enough and the budget allows; whether it did. */
    private static boolean play(ClientLevel level, RandomSource random, Kind kind, int i, ClientOrganisms.Snapshot latest, float size,
                                float distance, float intensity, float timbre, float through, float setting) {
        float volume = OrganismSoundRules.volume(kind, size, distance, intensity, setting) * through;
        if (volume < 0.004f || !BUDGET.tryStart(tick, kind.ticks)) return false;
        SoundEvent sound = event(kind);
        if (sound == null) return false;
        float pitch = Math.clamp(OrganismSoundRules.pitch(size) * timbre * (0.93f + 0.14f * random.nextFloat()), 0.5f, 2f);
        level.playLocalSound(latest.xyz()[i * 3], latest.xyz()[i * 3 + 1], latest.xyz()[i * 3 + 2], sound, SoundSource.NEUTRAL, volume, pitch, false);
        started++;
        return true;
    }

    private static SoundEvent event(Kind kind) {
        SoundEvent e = EVENTS[kind.ordinal()];
        if (e == null) {
            var holder = ModSounds.ORGANISM.get(kind.path);
            if (holder == null || !holder.isBound()) return null;
            e = EVENTS[kind.ordinal()] = holder.get();
        }
        return e;
    }

    private static boolean water(ClientLevel level, double x, double y, double z) {
        return level.getFluidState(POS.set(x, y, z)).is(FluidTags.WATER);
    }

    /** Just under the water's surface: no water in the block a little above. */
    private static boolean atSurface(ClientLevel level, double x, double y, double z, float size) {
        return !level.getFluidState(POS.set(x, y + Math.max(0.25, size), z)).is(FluidTags.WATER);
    }

    /** Whether the organism's lowest point is on something solid. */
    private static boolean onFloor(ClientLevel level, ClientOrganisms.Snapshot latest, int i, double x, double y, double z) {
        double bottom = y - latest.size()[i] * 0.4;
        int parts = latest.partCount()[i];
        for (int k = 0; k < parts; k++) {
            int o = (latest.partStart()[i] + k) * ClientOrganisms.PART_FLOATS;
            float half = 0.5f * Math.max(latest.parts()[o + 3], Math.max(latest.parts()[o + 4], latest.parts()[o + 5]));
            bottom = Math.min(bottom, y + latest.parts()[o + 1] - half);
        }
        return level.getBlockState(POS.set(x, bottom - 0.08, z)).isSolid();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        VOICES.clear();
        BUDGET.clear();
    }

    /** For the debug screen. */
    public static String debugLine() {
        if (!SerilisClientConfig.organismSounds()) return "Organism sounds: off";
        return String.format(java.util.Locale.ROOT, "Organism sounds: %d listened, %d playing, %d started, %.3f ms a snapshot", listened,
                BUDGET.playing(tick), started, nanos / 1e6);
    }
}
