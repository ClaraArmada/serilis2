package net.github.claraworlddom.serilis.common.world.wrap;

/** The arithmetic of {@link WorldWrap}, free of game classes (so it can be unit tested on its own). */
public final class WrapMath {
    private WrapMath() {
    }

    public static boolean outside(int x, int width) {
        return x < -(width >> 1) || x >= width - (width >> 1);
    }

    public static boolean outside(double x, int width) {
        return x < -(width >> 1) || x >= width - (width >> 1);
    }

    /** The canonical copy of a block x. */
    public static int wrap(int x, int width) {
        return Math.floorMod(x + (width >> 1), width) - (width >> 1);
    }

    /** The canonical copy of an x position. */
    public static double wrap(double x, int width) {
        return x - width * Math.floor((x + (width >> 1)) / width);
    }

    /** The canonical copy of a chunk x (the chunk period is width / 16). */
    public static int wrapChunk(int chunkX, int width) {
        return wrap(chunkX, width >> 4);
    }

    /** The copy of {@code x} nearest to {@code reference}. */
    public static double nearest(double x, double reference, int width) {
        return x + width * Math.round((reference - x) / width);
    }

    /** The copy of block x {@code x} nearest to {@code reference}. */
    public static int nearest(int x, double reference, int width) {
        return x + width * (int) Math.round((reference - x) / width);
    }

    /** The copy of chunk x {@code chunkX} nearest to chunk x {@code referenceChunk}. */
    public static int nearestChunk(int chunkX, int referenceChunk, int width) {
        int period = width >> 4;
        return chunkX + period * (int) Math.round((referenceChunk - chunkX) / (double) period);
    }

    /** Shortest east-west offset from {@code from} to {@code to}, across the seam if that is shorter. */
    public static double delta(double from, double to, int width) {
        return width == 0 ? to - from : nearest(to, from, width) - from;
    }
}
