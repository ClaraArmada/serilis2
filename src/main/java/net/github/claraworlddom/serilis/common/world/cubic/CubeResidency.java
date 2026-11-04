package net.github.claraworlddom.serilis.common.world.cubic;

import java.util.LinkedHashMap;

/** Owns evictable, decoded cube palettes. Cold cubes retain an immutable compressed snapshot, not 4096 states.
 * All section operations use this monitor, including save snapshots taken on the server and encoded on IO threads.
 * A caller requesting a mutable palette pins that cube: an escaped palette must never become a stale copy. */
public final class CubeResidency {
    private final int limit;
    private final LinkedHashMap<CubeSection, Boolean> decoded = new LinkedHashMap<>(16, 0.75f, true);
    private long generated, restored, evicted;
    private CubeChunkStorage storage;

    public CubeResidency(int limit) {
        if (limit < 1) throw new IllegalArgumentException("cube residency limit must be positive");
        this.limit = limit;
    }

    synchronized void storage(CubeChunkStorage storage) { this.storage=storage; }
    public synchronized net.minecraft.nbt.CompoundTag proceduralRecord(CubeRegionStore.Position pos) {
        return storage==null?null:storage.proceduralRecord(pos);
    }

    void accessed(CubeSection section, boolean generated) {
        if (generated) this.generated++; else restored++;
        decoded.put(section, Boolean.TRUE);
        trim(section);
    }

    void touched(CubeSection section) {
        if (decoded.containsKey(section)) decoded.get(section);
    }

    void pin(CubeSection section) { decoded.remove(section); }

    void trim(CubeSection current) {
        var it = decoded.keySet().iterator();
        while (decoded.size() > limit && it.hasNext()) {
            CubeSection section = it.next();
            if (section == current || section.leased()) continue;
            section.freeze();
            it.remove();
            evicted++;
        }
    }

    public synchronized Stats stats() { return new Stats(decoded.size(), generated, restored, evicted); }
    public record Stats(int decoded, long generated, long restored, long evicted) {}
}
