package net.github.claraworlddom.serilis.common.organisms.world;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.world.chunk.TicketController;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Observation stations of one dimension: each keeps the detailed simulation running within its radius (organisms
 * as individuals with full physics; the chunks loaded and ticking, so plants grow, detritus rots and currents carry)
 * with no player near, so a place can be studied over a long time. The first {@code organismMaxStations} placed are
 * active, the rest idle; the radius is set per station (using the block cycles it), up to {@code
 * organismStationMaxRadius}. Each station's tick cost is the organism simulation's cost shared out by the organisms
 * inside it.
 */
public final class ObservationStations {
    /** Chunk tickets for stations (registered on the mod bus). */
    public static final TicketController TICKETS = new TicketController(Identifier.fromNamespaceAndPath(Serilis.MODID, "observation_station"));
    static final int[] RADII = {8, 16, 24, 32, 48, 64, 96, 128, 192, 256};
    static final int DEFAULT_RADIUS = 32;

    /** Station positions (in placing order) and radii. */
    private final LinkedHashMap<BlockPos, Integer> stations = new LinkedHashMap<>();
    /** Chunks each station holds loaded (packed chunk positions). */
    private final Map<BlockPos, Set<Long>> forced = new LinkedHashMap<>();
    /** Per station: organisms inside at the last count, and its share of the tick cost (ns, smoothed). */
    private final Map<BlockPos, double[]> load = new LinkedHashMap<>();
    private boolean refreshed;

    /** What the debug screen shows (the server's view, for the integrated server's F3). */
    public static volatile String debugLine = "";

    public Map<BlockPos, Integer> all() {
        return stations;
    }

    public boolean isEmpty() {
        return stations.isEmpty();
    }

    /** Whether the station at this position is among the active ones. */
    public boolean active(BlockPos pos) {
        int index = 0, max = SerilisConfig.organismMaxStations();
        for (BlockPos p : stations.keySet()) {
            if (p.equals(pos)) return index < max;
            index++;
        }
        return false;
    }

    /** Active stations and their radii. */
    public List<Map.Entry<BlockPos, Integer>> activeStations() {
        List<Map.Entry<BlockPos, Integer>> out = new ArrayList<>();
        int max = SerilisConfig.organismMaxStations(), cap = SerilisConfig.organismStationMaxRadius();
        for (var e : stations.entrySet()) {
            if (out.size() >= max) break;
            out.add(Map.entry(e.getKey(), Math.min(e.getValue(), cap)));
        }
        return out;
    }

    /** Whether a point lies within an active station's radius (horizontally: the whole water column). */
    public boolean covers(double x, double z) {
        if (stations.isEmpty()) return false;
        for (var e : activeStations()) {
            double dx = x - (e.getKey().getX() + 0.5), dz = z - (e.getKey().getZ() + 0.5);
            if (dx * dx + dz * dz <= (double) e.getValue() * e.getValue()) return true;
        }
        return false;
    }

    public void add(ServerLevel level, BlockPos pos) {
        stations.putIfAbsent(pos.immutable(), Math.min(DEFAULT_RADIUS, SerilisConfig.organismStationMaxRadius()));
        refresh(level);
    }

    public void remove(ServerLevel level, BlockPos pos) {
        if (stations.remove(pos) == null) return;
        release(level, pos);
        load.remove(pos);
        refresh(level);
    }

    /** The next radius for a station (cycling round, up to the configured largest); returns it. */
    public int cycle(ServerLevel level, BlockPos pos) {
        Integer now = stations.get(pos);
        if (now == null) return 0;
        int cap = SerilisConfig.organismStationMaxRadius(), next = RADII[0];
        for (int r : RADII) {
            if (r > now && r <= cap) {
                next = r;
                break;
            }
        }
        stations.put(pos, next);
        refresh(level);
        return next;
    }

    /** Keeps each active station's chunks loaded and ticking (and lets go of idle ones'). */
    public void refresh(ServerLevel level) {
        refreshed = true;
        Set<BlockPos> active = new HashSet<>();
        for (var e : activeStations()) active.add(e.getKey());
        for (BlockPos pos : new ArrayList<>(forced.keySet())) if (!active.contains(pos)) release(level, pos);
        for (var e : activeStations()) {
            BlockPos pos = e.getKey();
            int r = e.getValue();
            Set<Long> want = new HashSet<>();
            int cx0 = (pos.getX() - r) >> 4, cx1 = (pos.getX() + r) >> 4, cz0 = (pos.getZ() - r) >> 4, cz1 = (pos.getZ() + r) >> 4;
            for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) want.add((long) cx << 32 | (cz & 0xFFFFFFFFL));
            Set<Long> have = forced.computeIfAbsent(pos, k -> new HashSet<>());
            for (long c : have) if (!want.contains(c)) TICKETS.forceChunk(level, pos, (int) (c >> 32), (int) c, false, true);
            for (long c : want) if (!have.contains(c)) TICKETS.forceChunk(level, pos, (int) (c >> 32), (int) c, true, true);
            have.clear();
            have.addAll(want);
        }
    }

    private void release(ServerLevel level, BlockPos pos) {
        Set<Long> have = forced.remove(pos);
        if (have == null) return;
        for (long c : have) TICKETS.forceChunk(level, pos, (int) (c >> 32), (int) c, false, true);
    }

    /** After loading: tickets for the saved stations (once). */
    void ensure(ServerLevel level) {
        if (!refreshed && !stations.isEmpty()) refresh(level);
    }

    /**
     * Shares out the last organism tick ({@code spent} ns) by the organisms inside each active station, and updates
     * the debug line.
     */
    void account(Population p, long spent, long time) {
        if (stations.isEmpty()) {
            debugLine = "";
            return;
        }
        if (time % 20 != 0) return;
        List<Map.Entry<BlockPos, Integer>> active = activeStations();
        int[] inside = new int[active.size()];
        int living = 0;
        for (int i = 0; i < p.count(); i++) {
            if (p.dead(i)) continue;
            living++;
            for (int k = 0; k < active.size(); k++) {
                BlockPos s = active.get(k).getKey();
                double dx = p.x(i) - (s.getX() + 0.5), dz = p.z(i) - (s.getZ() + 0.5), r = active.get(k).getValue();
                if (dx * dx + dz * dz <= r * r) inside[k]++;
            }
        }
        StringBuilder line = new StringBuilder(String.format(java.util.Locale.ROOT, "Observation stations: %d active of %d", active.size(), stations.size()));
        for (int k = 0; k < active.size(); k++) {
            double[] l = load.computeIfAbsent(active.get(k).getKey(), x -> new double[2]);
            l[0] = inside[k];
            double share = living == 0 ? 0 : spent * (inside[k] / (double) living);
            l[1] = l[1] == 0 ? share : l[1] * 0.8 + share * 0.2;
            BlockPos s = active.get(k).getKey();
            line.append(String.format(java.util.Locale.ROOT, "; (%d %d %d) r%d: %d organisms, %.3f ms/t", s.getX(), s.getY(), s.getZ(),
                    active.get(k).getValue(), inside[k], l[1] / 1e6));
        }
        debugLine = line.toString();
    }

    /** {organisms inside, tick cost ns} for a station (zeros if idle or not yet measured). */
    public double[] load(BlockPos pos) {
        double[] l = load.get(pos);
        return l == null ? new double[2] : l.clone();
    }

    // ---------------------------------------------------------------- saving

    int[] save() {
        int[] out = new int[stations.size() * 4];
        int k = 0;
        for (var e : stations.entrySet()) {
            out[k++] = e.getKey().getX();
            out[k++] = e.getKey().getY();
            out[k++] = e.getKey().getZ();
            out[k++] = e.getValue();
        }
        return out;
    }

    void load(int[] in) {
        stations.clear();
        for (int k = 0; k + 3 < in.length; k += 4) stations.put(new BlockPos(in[k], in[k + 1], in[k + 2]), in[k + 3]);
    }
}
