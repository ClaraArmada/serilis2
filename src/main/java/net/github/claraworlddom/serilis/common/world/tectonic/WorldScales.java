package net.github.claraworlddom.serilis.common.world.tectonic;

/** Horizontal scales only: planet, mountain systems and local detail have separate physical scales. */
public record WorldScales(double planetFactor, double mountainFactor, double massifFactor) {
    public static final int REFERENCE_WIDTH = 32768, EARTH_WIDTH = 40_000_000;

    public static WorldScales forShape(WorldShape shape) {
        return forShape(shape, true);
    }

    public static WorldScales forShape(WorldShape shape, boolean broadMountains) {
        double planet = shape.bounded() ? shape.width() / (double) REFERENCE_WIDTH : 1;
        return new WorldScales(planet, broadMountains ? Math.max(1, Math.sqrt(planet)) : 1,
                broadMountains ? Math.max(1, Math.pow(planet, 0.6)) : 1);
    }

    public double planet(double blocks) { return blocks * planetFactor; }

    /** Regional geological provinces track the map; individual valleys and surface detail do not. */
    public double province(double blocks) { return blocks * planetFactor; }

    /** Individual mountain ridges broaden progressively; Earth-sized maps reach kilometre-scale ridges. */
    public double mountain(double blocks) { return blocks * mountainFactor; }

    /** Massifs grow faster than individual ridges, leaving several ridges within a broad mountain group. */
    public double massif(double blocks) { return blocks * massifFactor; }

    public static boolean experimental(WorldShape shape) {
        return shape.bounded() && (shape.width() < 16384 || shape.width() > 65536
                || shape.aspectRatio() < 1 || shape.aspectRatio() > 2);
    }
}
