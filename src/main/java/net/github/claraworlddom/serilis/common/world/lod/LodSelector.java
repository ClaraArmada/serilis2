package net.github.claraworlddom.serilis.common.world.lod;

import java.util.function.LongConsumer;
import java.util.function.LongPredicate;

/**
 * Picks the tiles to show around a camera: a quadtree whose roots are the coarsest tiles in range, where a tile is
 * split into its four children while the camera is closer than {@code split} tile spans to it. Neighbouring tiles
 * then differ by at most a level or so, and every point in range is covered by exactly one tile. Pure Java.
 */
public final class LodSelector {
    /**
     * @param cameraX  camera position (blocks)
     * @param distance how far tiles are shown (blocks)
     * @param split    a tile is split while the camera is within this many of its spans (2 to 4 is sensible)
     * @param minLevel the finest level used
     */
    public record Params(double cameraX, double cameraZ, double distance, double split, int minLevel) {
        /** The coarsest level needed: the first whose tiles are at least the view distance across (capped). */
        public int topLevel() {
            int level = minLevel;
            while (level < LodTile.MAX_LEVEL && LodTile.span(level) < distance) level++;
            return level;
        }
    }

    private LodSelector() {
    }

    /**
     * Reports every tile to show as a key ({@link LodTile#key}). {@code skip} can prune a tile and everything inside
     * it (e.g. where the game's own chunks are drawn).
     */
    public static void select(Params p, LongPredicate skip, LongConsumer leaves) {
        int top = p.topLevel();
        int span = LodTile.span(top);
        int x0 = (int) Math.floor((p.cameraX() - p.distance()) / span), x1 = (int) Math.floor((p.cameraX() + p.distance()) / span);
        int z0 = (int) Math.floor((p.cameraZ() - p.distance()) / span), z1 = (int) Math.floor((p.cameraZ() + p.distance()) / span);
        for (int tz = z0; tz <= z1; tz++) {
            for (int tx = x0; tx <= x1; tx++) visit(p, top, tx, tz, skip, leaves);
        }
    }

    private static void visit(Params p, int level, int tx, int tz, LongPredicate skip, LongConsumer leaves) {
        double distance = distance(p, level, tx, tz);
        if (distance >= p.distance()) return;
        long key = LodTile.key(level, tx, tz);
        if (skip.test(key)) return;
        if (level > p.minLevel() && distance < p.split() * LodTile.span(level)) {
            for (int dz = 0; dz < 2; dz++) {
                for (int dx = 0; dx < 2; dx++) visit(p, level - 1, tx * 2 + dx, tz * 2 + dz, skip, leaves);
            }
            return;
        }
        leaves.accept(key);
    }

    /** Horizontal distance from the camera to the nearest point of the tile. */
    public static double distance(Params p, int level, int tx, int tz) {
        int span = LodTile.span(level);
        double minX = (double) tx * span, minZ = (double) tz * span;
        double dx = Math.max(0, Math.max(minX - p.cameraX(), p.cameraX() - (minX + span)));
        double dz = Math.max(0, Math.max(minZ - p.cameraZ(), p.cameraZ() - (minZ + span)));
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** True if the tile's split rule would split it (it's shown as its four children). */
    public static boolean splits(Params p, int level, int tx, int tz) {
        return level > p.minLevel() && distance(p, level, tx, tz) < p.split() * LodTile.span(level);
    }
}
