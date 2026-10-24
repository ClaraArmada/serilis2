package net.github.claraworlddom.serilis.common.world.wrap;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * East-west wrapping of a level whose map is a planet ({@link net.github.claraworlddom.serilis.common.world.tectonic.WorldShape#wrapsX()}):
 * going east past x = width/2 comes back in at x = -width/2.
 * <p>
 * The server keeps everything in <b>canonical</b> coordinates, x in [-width/2, width/2): there is one copy of every
 * chunk, block and entity. Each client lives in its own continuous <b>frame</b> instead, which simply carries on past
 * the seam (after a lap, its x is a width further on), so crossing the seam changes nothing on the client and nothing
 * has to be reloaded or shifted:
 * <ul>
 *     <li>the server remembers each player's frame offset, a whole number of widths ({@link WrapFrame}), and maps
 *     positions coming from the client into canonical ones, and its own teleports into the client's frame;</li>
 *     <li>chunk loading and chunk tracking are periodic, so a player near the seam loads, sees and is sent the chunks
 *     across it;</li>
 *     <li>everything else the server sends is canonical, and the client places it at the copy nearest to itself.</li>
 * </ul>
 * Entities (players included) that step over the seam are moved by one width on the server; clients just see them
 * carry on.
 */
public final class WorldWrap {
    private WorldWrap() {
    }

    /** East-west period of a level in blocks, or 0 if it doesn't wrap. Always 0 on client levels. */
    public static int width(Level level) {
        return ((WrappingLevel) level).serilis$wrapWidth();
    }

    public static boolean outside(int x, int width) {
        return WrapMath.outside(x, width);
    }

    public static boolean outside(double x, int width) {
        return WrapMath.outside(x, width);
    }

    /** The canonical copy of a block x. */
    public static int wrap(int x, int width) {
        return WrapMath.wrap(x, width);
    }

    /** The canonical copy of an x position. */
    public static double wrap(double x, int width) {
        return WrapMath.wrap(x, width);
    }

    /** The canonical copy of a block position (the same object when it already is canonical). */
    public static BlockPos wrap(BlockPos pos, int width) {
        int x = pos.getX();
        return width == 0 || !outside(x, width) ? pos : new BlockPos(wrap(x, width), pos.getY(), pos.getZ());
    }

    /** The canonical copy of a chunk x (the chunk period is width / 16). */
    public static int wrapChunk(int chunkX, int width) {
        return WrapMath.wrapChunk(chunkX, width);
    }

    /** The copy of {@code x} nearest to {@code reference}. */
    public static double nearest(double x, double reference, int width) {
        return WrapMath.nearest(x, reference, width);
    }

    /** The copy of block x {@code x} nearest to {@code reference}. */
    public static int nearest(int x, double reference, int width) {
        return WrapMath.nearest(x, reference, width);
    }

    /** The copy of chunk x {@code chunkX} nearest to chunk x {@code referenceChunk}. */
    public static int nearestChunk(int chunkX, int referenceChunk, int width) {
        return WrapMath.nearestChunk(chunkX, referenceChunk, width);
    }

    /** Shortest east-west offset from {@code from} to {@code to}, across the seam if that is shorter. */
    public static double delta(double from, double to, int width) {
        return WrapMath.delta(from, to, width);
    }
}
