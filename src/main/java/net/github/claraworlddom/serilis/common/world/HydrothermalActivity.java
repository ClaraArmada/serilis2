package net.github.claraworlddom.serilis.common.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections;
import net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.VentSite;
import net.github.claraworlddom.serilis.common.world.tectonic.VentKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Hydrothermal vents in the running world. A vent is not a block: generation leaves a throat (a rubble pipe, or a
 * water-filled tube or flue) and remembers only where the vent's heat and water come in at its foot
 * ({@link VentSite}, recomputed from the seed, nothing saved). Every few ticks, near players, the steam or hot water
 * climbs from there through the blocks that are actually in the world:
 * <ul>
 *     <li>straight up through anything permeable ({@code #serilis:hydrothermal_permeable}: soil, sand, gravel,
 *     cobblestone, sinter...) and through water;</li>
 *     <li>where something tight blocks the way up, sideways through a permeable neighbour (always the same one, so
 *     the path is predictable), a limited number of times;</li>
 *     <li>out at the first open space it reaches: the vent's mouth, a hole someone dug, a cave, a hillside.</li>
 * </ul>
 * So digging out a fumarole's rubble moves its mouth down the hole, capping it with stone pushes the steam out
 * sideways through the soil or shuts it off, and a pipe of gravel leads it somewhere else. What comes out depends on
 * the vent and on what it came through: steam, a geyser that erupts on a fixed rhythm, a steaming hot pool, bubbles,
 * or black smoke from a sea-floor chimney. No temperature is simulated.
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class HydrothermalActivity {
    public static final TagKey<Block> PERMEABLE = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Serilis.MODID, "hydrothermal_permeable"));
    /** Ticks between emissions. */
    private static final int INTERVAL = 4;
    /** Ticks a traced path is reused before it is traced again (so changes show within a couple of seconds). */
    private static final int RETRACE = 40;
    /** Chunks around each player whose vents are active. */
    private static final int RANGE = 3;
    private static final int MAX_STEPS = 160, MAX_SIDEWAYS = 12;
    /** Water deeper than this over a vent hides it from the air: it only bubbles (or smokes) into the water. */
    static final int DEEP_WATER = 12;

    /** Where a vent's path comes out. */
    public enum Exit { AIR, SUBMERGED, BLOCKED }

    /**
     * A traced path's outlet: {@code pos} is the first open block (air) for AIR, or the first open water for SUBMERGED;
     * {@code water} is how much water the path climbed through just before it (a pool, a geyser tube, a lake).
     */
    public record Outlet(Exit exit, BlockPos pos, int water, long traced) {
    }

    private static final class LevelVents {
        final Long2ObjectOpenHashMap<List<VentSite>> sites = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<Outlet> outlets = new Long2ObjectOpenHashMap<>();
    }

    private static final Map<ServerLevel, LevelVents> LEVELS = new WeakHashMap<>();

    private HydrothermalActivity() {
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % INTERVAL != 0) return;
        if (level.players().isEmpty() || !(level.getChunkSource().getGenerator() instanceof SLChunkGenerator generator)) return;
        TerrainSections sections = generator.terrainSections(level.getChunkSource().randomState());
        if (!sections.terrain().hasVolcanism()) return;
        LevelVents vents = LEVELS.computeIfAbsent(level, l -> new LevelVents());
        if (vents.sites.size() > 8192) vents.sites.clear();
        if (vents.outlets.size() > 4096) vents.outlets.clear();
        Set<Long> seen = new HashSet<>();
        long time = level.getGameTime();
        for (ServerPlayer player : level.players()) {
            int pcx = player.blockPosition().getX() >> 4, pcz = player.blockPosition().getZ() >> 4;
            for (int cz = pcz - RANGE; cz <= pcz + RANGE; cz++) {
                for (int cx = pcx - RANGE; cx <= pcx + RANGE; cx++) {
                    if (!level.hasChunk(cx, cz)) continue;
                    long key = (long) cx << 32 | (cz & 0xFFFFFFFFL);
                    List<VentSite> sites = vents.sites.get(key);
                    if (sites == null) vents.sites.put(key, sites = sections.ventSites(cx, cz));
                    for (VentSite site : sites) {
                        long id = BlockPos.asLong(site.x(), site.sourceY(), site.z());
                        if (!seen.add(id)) continue;
                        Outlet outlet = vents.outlets.get(id);
                        if (outlet == null || time - outlet.traced() >= RETRACE) vents.outlets.put(id, outlet = trace(level, site, time));
                        emit(level, site, outlet, time, level.getRandom());
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- the path

    private enum Medium { OPEN, WATER, PERMEABLE, TIGHT }

    private static Medium medium(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) return fluid.is(FluidTags.WATER) ? Medium.WATER : Medium.TIGHT; // melt, lava: no way through
        if (state.isAir()) return Medium.OPEN;
        if (state.is(PERMEABLE)) return Medium.PERMEABLE;
        // plants, torches, snow layers and other blocks that are not a full block let it out
        return state.isCollisionShapeFullBlock(level, pos) ? Medium.TIGHT : Medium.OPEN;
    }

    /** Follows the vent's steam or water up from its source through the blocks in the world (see the class notes). */
    public static Outlet trace(ServerLevel level, VentSite site, long time) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(site.x(), site.sourceY(), site.z());
        Set<Long> visited = new HashSet<>();
        int sideways = 0, water = 0;
        BlockPos firstOpenWater = null;
        for (int step = 0; step < MAX_STEPS; step++) {
            visited.add(pos.asLong());
            BlockPos up = pos.above();
            Medium m = medium(level, up);
            if (m == Medium.OPEN) return new Outlet(Exit.AIR, up.immutable(), water, time);
            if (m == Medium.WATER) {
                water++;
                if (firstOpenWater == null && openWater(level, up)) firstOpenWater = up.immutable();
                if (water > DEEP_WATER && firstOpenWater != null) return new Outlet(Exit.SUBMERGED, firstOpenWater, water, time);
                pos.set(up);
                continue;
            }
            if (m == Medium.PERMEABLE) {
                water = 0;
                firstOpenWater = null;
                pos.set(up);
                continue;
            }
            // blocked above: try the sides, in an order fixed by the position (the same way every time)
            if (sideways >= MAX_SIDEWAYS) break;
            boolean moved = false;
            int start = Math.floorMod((int) (BlockPos.asLong(pos.getX(), pos.getY(), pos.getZ()) * 0x9E3779B9L >>> 7), 4);
            for (int k = 0; k < 4 && !moved; k++) {
                BlockPos side = pos.relative(Direction.from2DDataValue((start + k) & 3));
                if (visited.contains(side.asLong())) continue;
                Medium sm = medium(level, side);
                if (sm == Medium.OPEN) return new Outlet(Exit.AIR, side.immutable(), 0, time);
                if (sm == Medium.TIGHT) continue;
                pos.set(side);
                sideways++;
                moved = true;
            }
            if (!moved) break;
        }
        return new Outlet(Exit.BLOCKED, pos.immutable(), 0, time);
    }

    /** Water that is open sideways, outside a chimney's flue or a tube. */
    private static boolean openWater(ServerLevel level, BlockPos pos) {
        int open = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getFluidState(pos.relative(d)).is(FluidTags.WATER)) open++;
        return open >= 2;
    }

    // ---------------------------------------------------------------- what comes out

    /** A geyser's rhythm, fixed by its position: {period, eruption length, offset} in ticks. */
    static int[] geyserRhythm(VentSite site) {
        long h = BlockPos.asLong(site.x(), 0, site.z()) * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        int period = 1200 + (int) Math.floorMod(h, 2400);              // one to three minutes
        int length = 80 + 40 * site.size() + (int) Math.floorMod(h >>> 20, 60);
        return new int[]{period, length, (int) Math.floorMod(h >>> 40, period)};
    }

    private static void emit(ServerLevel level, VentSite site, Outlet outlet, long time, RandomSource random) {
        if (outlet.exit() == Exit.BLOCKED) return;
        BlockPos o = outlet.pos();
        double x = o.getX() + 0.5, y = o.getY(), z = o.getZ() + 0.5;
        if (outlet.exit() == Exit.SUBMERGED) {
            if (site.kind() == VentKind.BLACK_SMOKER) {
                for (int k = 0; k < 2 + site.size(); k++) puff(level, ParticleTypes.SQUID_INK, x, y + 0.2, z, 0.15, 0.08 + 0.04 * random.nextDouble());
            }
            for (int k = 0; k < 2; k++) puff(level, ParticleTypes.BUBBLE, x, y + 0.2, z, 0.25, 0.15);
            return;
        }
        // the path came up through water: it bubbles there and steams over the surface
        if (outlet.water() > 0) {
            for (int k = 0; k < 1 + site.size(); k++) {
                level.sendParticles(ParticleTypes.BUBBLE_POP, x, y + 0.05, z, 1, 0.6 + 0.4 * site.size(), 0, 0.6 + 0.4 * site.size(), 0);
            }
        }
        switch (site.kind()) {
            case GEYSER -> geyser(level, site, o, outlet, time, random);
            case HOT_SPRING, LAKE_VENT -> {
                double spread = outlet.water() > 0 ? 0.6 + 0.5 * site.size() : 0.2;
                for (int k = 0; k < 1 + site.size(); k++) puff(level, ParticleTypes.CLOUD, x, y + 0.1, z, spread, 0.03);
                if (random.nextInt(10) == 0) sound(level, o, 0.15F);
            }
            default -> {
                // fumarole (and any vent drained of its water): a steady hiss of steam and gas, scalding at the mouth
                for (int k = 0; k < 2 + site.size(); k++) puff(level, ParticleTypes.CLOUD, x, y + 0.05, z, 0.15, 0.07 + 0.03 * random.nextDouble());
                if (random.nextInt(4) == 0) puff(level, ParticleTypes.WHITE_SMOKE, x, y + 0.05, z, 0.1, 0.05);
                if (random.nextInt(6) == 0) sound(level, o, 0.25F);
                if (time % 20 == 0) scald(level, new AABB(o).expandTowards(0, 2, 0), 1.0F, 0);
            }
        }
    }

    /**
     * A geyser: quiet steam, then a minute or so before an eruption its pool starts to boil; then a column of boiling
     * water and steam several blocks high, throwing up and scalding whatever stands in it.
     */
    private static void geyser(ServerLevel level, VentSite site, BlockPos o, Outlet outlet, long time, RandomSource random) {
        int[] rhythm = geyserRhythm(site);
        long phase = Math.floorMod(time + rhythm[2], rhythm[0]);
        double x = o.getX() + 0.5, y = o.getY(), z = o.getZ() + 0.5;
        // a geyser needs its water: dug out or drained, it only steams
        boolean charged = outlet.water() >= 3;
        if (charged && phase < rhythm[1]) {
            double rise = Math.min(1, phase / 20.0) * Math.min(1, (rhythm[1] - phase) / 30.0);
            int height = (int) Math.round((7 + 5 * site.size()) * rise);
            for (int k = 0; k < 4 + 2 * site.size(); k++) {
                double h = random.nextDouble() * height;
                level.sendParticles(ParticleTypes.SPLASH, x, y + h, z, 6, 0.25, 0.3, 0.25, 0.25);
                puff(level, ParticleTypes.CLOUD, x, y + h, z, 0.35, 0.12);
            }
            level.sendParticles(ParticleTypes.FALLING_WATER, x, y + height * 0.8, z, 6, 0.9, 0.4, 0.9, 0);
            if (phase % 8 == 0) level.playSound(null, o, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.BLOCKS, 1.5F, 0.6F);
            if (phase % 20 == 0) level.playSound(null, o, SoundEvents.GENERIC_EXTINGUISH_FIRE, SoundSource.BLOCKS, 1.0F, 0.5F);
            scald(level, new AABB(o).inflate(0.6, 0, 0.6).expandTowards(0, Math.max(1, height), 0), time % 20 == 0 ? 2.0F : 0, 0.55);
        } else if (charged && phase > rhythm[0] - 1200) {
            // boiling up before the eruption, more and more
            double build = (phase - (rhythm[0] - 1200)) / 1200.0;
            int bursts = (int) Math.round(1 + 4 * build);
            level.sendParticles(ParticleTypes.BUBBLE_POP, x, y + 0.05, z, bursts, 0.4, 0, 0.4, 0);
            puff(level, ParticleTypes.CLOUD, x, y + 0.1, z, 0.3, 0.04 + 0.06 * build);
            if (random.nextInt(8) == 0) level.playSound(null, o, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.6F, 0.7F);
        } else {
            puff(level, ParticleTypes.CLOUD, x, y + 0.1, z, 0.2, 0.04);
        }
    }

    /** One particle moving up at {@code rise}, scattered within {@code spread} of the point. */
    private static void puff(ServerLevel level, ParticleOptions particle, double x, double y, double z, double spread, double rise) {
        RandomSource r = level.getRandom();
        level.sendParticles(particle, x + (r.nextDouble() - 0.5) * 2 * spread, y, z + (r.nextDouble() - 0.5) * 2 * spread, 0,
                (r.nextDouble() - 0.5) * 0.02, 1, (r.nextDouble() - 0.5) * 0.02, rise);
    }

    private static void sound(ServerLevel level, BlockPos pos, float volume) {
        RandomSource r = level.getRandom();
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, volume * (0.6F + 0.4F * r.nextFloat()), 0.5F + 0.3F * r.nextFloat());
    }

    /** Hurts living things in {@code box} (steam, boiling water), and throws them up at {@code lift} if positive. */
    private static void scald(ServerLevel level, AABB box, float damage, double lift) {
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (damage > 0) e.hurtServer(level, level.damageSources().hotFloor(), damage);
            if (lift > 0) {
                Vec3 v = e.getDeltaMovement();
                e.setDeltaMovement(v.x, Math.max(v.y, lift), v.z);
                e.needsSync = true;
                e.resetFallDistance();
            }
        }
    }

    /** Diagnostics: where each vent near a position currently comes out. */
    public static List<String> describe(ServerLevel level, TerrainSections sections, BlockPos around, int radiusChunks) {
        List<String> lines = new ArrayList<>();
        for (int cz = (around.getZ() >> 4) - radiusChunks; cz <= (around.getZ() >> 4) + radiusChunks; cz++) {
            for (int cx = (around.getX() >> 4) - radiusChunks; cx <= (around.getX() >> 4) + radiusChunks; cx++) {
                for (VentSite site : sections.ventSites(cx, cz)) {
                    Outlet o = trace(level, site, level.getGameTime());
                    lines.add(site.kind().id() + " fed at " + site.x() + " " + site.sourceY() + " " + site.z() + ": "
                            + (o.exit() == Exit.BLOCKED ? "blocked" : (o.exit() == Exit.AIR ? "out at " : "into the water at ")
                            + o.pos().getX() + " " + o.pos().getY() + " " + o.pos().getZ()));
                }
            }
        }
        return lines;
    }
}
