package net.github.claraworlddom.serilis.common.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Hierarchical stone regions: the world is split into root cells of {@code regionSize} blocks, each with a random type.
 * Every cell is then subdivided into quadrants down to {@link #MIN_CELL_SIZE}, and each quadrant either inherits its
 * parent's type or takes a neighbouring parent's type along the edges it borders.
 * <p>
 * Results depend only on (seed, cell), so this is safe to call from any worldgen thread.
 */
public final class StoneRegionUtil {
    /** Smallest cell size; a multiple of 16, so a whole chunk always shares one stone type. */
    public static final int MIN_CELL_SIZE = 16;

    private static final SimpleStoneType[] TYPES = SimpleStoneType.values();

    private StoneRegionUtil() {
    }

    public static SimpleStoneType getStoneType(int blockX, int blockZ, long seed, int regionSize) {
        if (regionSize < MIN_CELL_SIZE || Integer.bitCount(regionSize / MIN_CELL_SIZE) != 1 || regionSize % MIN_CELL_SIZE != 0) {
            throw new IllegalArgumentException("regionSize must be " + MIN_CELL_SIZE + " times a power of two, was " + regionSize);
        }
        int leafLevel = Integer.numberOfTrailingZeros(regionSize / MIN_CELL_SIZE);
        return new Resolver(seed).typeAt(leafLevel, Math.floorDiv(blockX, MIN_CELL_SIZE), Math.floorDiv(blockZ, MIN_CELL_SIZE));
    }

    // memo is per lookup: neighbour lookups revisit the same parent cells many times
    private record Resolver(long seed, Map<Long, SimpleStoneType> memo) {
        Resolver(long seed) {
            this(seed, new HashMap<>());
        }

        /** Level 0 is the root (cells of regionSize blocks); each level halves the cell size. */
        SimpleStoneType typeAt(int level, int cellX, int cellZ) {
            long key = ((long) level << 58) | ((cellX & 0x1FFFFFFFL) << 29) | (cellZ & 0x1FFFFFFFL);
            SimpleStoneType cached = memo.get(key);
            if (cached != null) return cached;

            Random rand = seededRandom(seed, level, cellX, cellZ);
            SimpleStoneType result;
            if (level == 0) {
                result = TYPES[rand.nextInt(TYPES.length)];
            } else {
                int parentX = Math.floorDiv(cellX, 2);
                int parentZ = Math.floorDiv(cellZ, 2);
                SimpleStoneType parentType = typeAt(level - 1, parentX, parentZ);

                List<SimpleStoneType> candidates = new ArrayList<>();
                int parentWeight = Math.max(1, (int) (inheritChance(level) * 10));
                for (int i = 0; i < parentWeight; i++) candidates.add(parentType);

                // quadrants on the west/north edge of their parent can take that neighbour's type
                if (Math.floorMod(cellX, 2) == 0) candidates.add(typeAt(level - 1, parentX - 1, parentZ));
                if (Math.floorMod(cellZ, 2) == 0) candidates.add(typeAt(level - 1, parentX, parentZ - 1));

                result = weightedPick(rand, candidates);
            }
            memo.put(key, result);
            return result;
        }
    }

    private static Random seededRandom(long seed, int level, int cellX, int cellZ) {
        return new Random(seed ^ (cellX * 341873128712L) ^ (cellZ * 132897987541L) ^ (level * 42317861L));
    }

    private static double inheritChance(int depth) {
        // deeper subdivisions have higher inheritance chance
        return 1.0 - 1.0 / (depth + 1);
    }

    private static SimpleStoneType weightedPick(Random rand, List<SimpleStoneType> candidates) {
        // each occurrence in the list counts as one unit of weight
        return candidates.get(rand.nextInt(candidates.size()));
    }
}
