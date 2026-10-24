package net.github.claraworlddom.serilis.common.world.geology;

import java.util.Locale;

/** The soils (block ids {@code soil/<id>}). Sands are separate: {@link SandType}. */
public enum SoilType {
    CLAY(0.8), RED_CLAY(0.8), SANDY_CLAY(0.6), SANDY_CLAY_LOAM(0.5), SANDY_LOAM(0.4), LOAMY_SAND(0.25), SILT(0.35),
    SILTY_LOAM(0.5), SILTY_CLAY_LOAM(0.65), SILTY_CLAY(0.75), CLAY_LOAM(0.7), LOAM(0.55), PERMAFROST(0.95),
    CHALKY_SOIL(0.5), PEAT(0.7), VOLCANIC_SOIL(0.45);

    /** Cohesion of sand (any colour) and of gravel, for comparison with the soils'. */
    public static final double SAND_COHESION = 0.1, GRAVEL_COHESION = 0.2;

    private static final SoilType[] VALUES = values();

    private final double cohesion;

    SoilType(double cohesion) {
        this.cohesion = cohesion;
    }

    /**
     * How well the soil holds a slope steeper than 45°, 0..1: clays stick together, sandy soils run. See the loose
     * blocks' sliding rules.
     */
    public double cohesion() {
        return cohesion;
    }

    public static SoilType byIndex(int index) {
        return VALUES[index];
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
