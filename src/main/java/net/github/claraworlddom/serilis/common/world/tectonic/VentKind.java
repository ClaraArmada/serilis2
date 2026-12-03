package net.github.claraworlddom.serilis.common.world.tectonic;

/**
 * What a hydrothermal vent is where it reaches the surface. Generation decides it from the vent's role, the water
 * over it and the climate; the running world only knows where the vent's heat enters its throat and what kind it is,
 * and lets the steam or hot water find its own way up through whatever lies above (see
 * {@code HydrothermalActivity}).
 */
public enum VentKind {
    /** Steam and volcanic gas, all the time. */
    FUMAROLE,
    /** Hot water welling up into a pool, steaming. */
    HOT_SPRING,
    /** A water-filled tube that boils over now and then: eruptions on a fixed rhythm. */
    GEYSER,
    /** A vent on a lake or sea floor (a flooded caldera's springs): bubbles, and steam if the water is shallow. */
    LAKE_VENT,
    /** A sea-floor sulfide chimney issuing black, mineral-laden water. */
    BLACK_SMOKER;

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
