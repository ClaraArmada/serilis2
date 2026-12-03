package net.github.claraworlddom.serilis.client.map;

import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;

/**
 * Where the debug map looks and how screen positions map to blocks: pure maths, kept apart from the screen so it can be
 * tested. One map pixel is one GUI unit; a zoom level {@code L} shows {@code 2^L} blocks per pixel. All positions are
 * doubles (block coordinates reach tens of millions on Earth-sized worlds, beyond float precision).
 */
public final class MapView {
    /** Smallest blocks-per-pixel level (1 block a pixel). */
    public static final int MIN_LEVEL = 0;
    /** Hard ceiling on the zoom level (tile keys hold 6 bits). */
    public static final int LEVEL_CEILING = 20;

    private final WorldShape shape;
    private final int maxLevel;
    private double centerX, centerZ;
    private int level;
    private double width = 1, height = 1;

    public MapView(WorldShape shape, double centerX, double centerZ, int level, double screenWidth) {
        this.shape = shape;
        this.maxLevel = maxLevel(shape, screenWidth);
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.level = Math.clamp(level, MIN_LEVEL, maxLevel);
        wrap();
    }

    /**
     * The coarsest useful level: the whole map fits across the screen (at least 1024 blocks a pixel, for unbounded
     * worlds and small maps alike).
     */
    public static int maxLevel(WorldShape shape, double screenWidth) {
        int level = 10;
        if (shape.bounded()) {
            while (level < LEVEL_CEILING && shape.width() / (double) (1L << level) > Math.max(64, screenWidth)) level++;
        }
        return level;
    }

    public void resize(double screenWidth, double screenHeight) {
        this.width = Math.max(1, screenWidth);
        this.height = Math.max(1, screenHeight);
    }

    public double centerX() { return centerX; }

    public double centerZ() { return centerZ; }

    public int level() { return level; }

    public int maxLevel() { return maxLevel; }

    public double blocksPerPixel() {
        return (double) (1L << level);
    }

    /** Block x at the left edge of the screen. */
    public double left() {
        return centerX - width / 2 * blocksPerPixel();
    }

    /** Block z at the top edge of the screen. */
    public double top() {
        return centerZ - height / 2 * blocksPerPixel();
    }

    public double blockX(double screenX) {
        return left() + screenX * blocksPerPixel();
    }

    public double blockZ(double screenY) {
        return top() + screenY * blocksPerPixel();
    }

    public double screenX(double blockX) {
        return (blockX - left()) / blocksPerPixel();
    }

    public double screenY(double blockZ) {
        return (blockZ - top()) / blocksPerPixel();
    }

    /** Moves the view by a drag of (dx, dy) GUI units: the ground follows the cursor. */
    public void drag(double dx, double dy) {
        centerX -= dx * blocksPerPixel();
        centerZ -= dy * blocksPerPixel();
        clampZ();
        wrap();
    }

    public void centreOn(double x, double z) {
        centerX = x;
        centerZ = z;
        clampZ();
        wrap();
    }

    /**
     * Zooms by {@code steps} levels (positive: out) keeping the block under (screenX, screenY) under the cursor.
     * Returns whether the level changed.
     */
    public boolean zoomAt(double screenX, double screenY, int steps) {
        int next = Math.clamp(level + steps, MIN_LEVEL, maxLevel);
        if (next == level) return false;
        double bx = blockX(screenX), bz = blockZ(screenY);
        level = next;
        double bpp = blocksPerPixel();
        centerX = bx - (screenX - width / 2) * bpp;
        centerZ = bz - (screenY - height / 2) * bpp;
        clampZ();
        wrap();
        return true;
    }

    /** Tile span in blocks at the current level. */
    public double tileSpan() {
        return MapTileRenderer.TILE * blocksPerPixel();
    }

    /** First and last tile indices covering the screen: {tx0, tz0, tx1, tz1}. */
    public int[] visibleTiles() {
        double span = tileSpan(), left = left(), top = top();
        return new int[]{(int) Math.floor(left / span), (int) Math.floor(top / span),
                (int) Math.floor((left + width * blocksPerPixel() - 1e-9) / span), (int) Math.floor((top + height * blocksPerPixel() - 1e-9) / span)};
    }

    /**
     * Where a tile's north-west corner lands on screen. Computed from the tile index relative to the left edge, so
     * neighbouring tiles always meet exactly (no gaps or overlaps from rounding at huge coordinates).
     */
    public int tileScreenX(int tx) {
        return (int) Math.floor(screenX(tx * tileSpan()) + 1e-6);
    }

    public int tileScreenY(int tz) {
        return (int) Math.floor(screenY(tz * tileSpan()) + 1e-6);
    }

    /**
     * The column to teleport to for a click at (screenX, screenY): wrapped around a planet into the map's own x range,
     * and kept inside the map north-south. Returns {x, z}.
     */
    public int[] teleportTarget(double screenX, double screenY) {
        int x = (int) Math.floor(blockX(screenX)), z = (int) Math.floor(blockZ(screenY));
        x = shape.canonicalX(x);
        if (shape.bounded()) {
            int h = shape.height();
            z = Math.clamp(z, -h / 2, h - h / 2 - 1);
            if (!shape.wrapsX()) x = Math.clamp(x, -shape.width() / 2, shape.width() - shape.width() / 2 - 1);
        }
        return new int[]{x, z};
    }

    /** Keeps the centre over the map north-south (a planet's poles are the edge). */
    private void clampZ() {
        if (!shape.bounded()) return;
        double half = shape.height() / 2.0;
        centerZ = Math.clamp(centerZ, -half, half);
        if (!shape.wrapsX()) centerX = Math.clamp(centerX, -shape.width() / 2.0, shape.width() / 2.0);
    }

    /**
     * Brings the centre back around a wrapping planet once it has gone more than a full turn away, by whole periods
     * (the picture doesn't move). Tiles are keyed by their own index, so this only re-requests tiles after a full
     * circuit.
     */
    private void wrap() {
        if (!shape.wrapsX()) return;
        double period = shape.width();
        if (Math.abs(centerX) > period) centerX -= Math.floor((centerX + period / 2) / period) * period;
    }
}
