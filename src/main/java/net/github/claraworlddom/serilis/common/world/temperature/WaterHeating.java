package net.github.claraworlddom.serilis.common.world.temperature;

/**
 * Water heated by a hot block beside it (lava, molten rock, a magma block, crystal mush): pure physics, used by
 * {@link TemperatureEffects#heatTick}.
 * <ul>
 *     <li><b>Heat flux</b>: a surface far above boiling under water is wrapped in a film of steam (film boiling, past
 *     the Leidenfrost point): heat crosses the film by conduction (h ≈ 250 W/m²K) and radiation (εσT⁴, ε = 0.9).
 *     About 470 kW/m² from lava at 1150 °C, 300 kW/m² from a magma block at 900 °C, 195 kW/m² from crystal mush at
 *     700 °C. Below boiling, plain convection (h ≈ 500 W/m²K).</li>
 *     <li><b>Boiling a block off</b> takes heating it to 100 °C and the latent heat of vaporisation: about 2.6 GJ for
 *     a cubic metre at 15 °C, so a magma block under a puddle boils it off in about two and a half hours of world time
 *     (two random-tick intervals at the default tick speed; lava in about one).</li>
 *     <li><b>Plumes</b>: the heated water rises, entraining cold water as it goes: it is at the boil at the contact,
 *     its excess falling off with height over {@link #PLUME} blocks, and the heat reaching the surface falls off the
 *     same way. Past {@link #REACH} blocks of water the heat is lost in the body of a lake or the sea.</li>
 * </ul>
 */
public final class WaterHeating {
    /** Boiling point (°C; at sea level, fresh: salt raises it about half a degree). */
    public static final double BOILING = 100;
    /** Film-boiling conductance across the steam film (W/m²K), emissivity of hot rock, Stefan-Boltzmann (W/m²K⁴). */
    static final double FILM = 250, EMISSIVITY = 0.9, SIGMA = 5.67e-8;
    /** Natural convection below boiling (W/m²K). */
    static final double CONVECTION = 500;
    /** Water: density (kg/m³), specific heat (J/kg K), latent heat of vaporisation (J/kg). */
    static final double DENSITY = 1000, SPECIFIC_HEAT = 4186, LATENT = 2.257e6;
    /** A plume's entrainment length (blocks), and the most water (blocks over the contact) heat reaches the top through. */
    public static final double PLUME = 3;
    public static final int REACH = 4;

    private WaterHeating() {
    }

    /** Heat flux (W/m²) from a hot surface at {@code sourceC} into water. */
    public static double flux(double sourceC) {
        if (sourceC <= BOILING) return Math.max(0, CONVECTION * (sourceC - 20));
        double ts = sourceC + 273.15, tw = BOILING + 273.15;
        return FILM * (sourceC - BOILING) + EMISSIVITY * SIGMA * (ts * ts * ts * ts - tw * tw * tw * tw);
    }

    /** Energy (J) to bring a block of water ({@code metresTall} high, a square metre across) from {@code waterC} to the boil and boil it away. */
    public static double boilEnergy(double waterC, double metresTall) {
        double mass = DENSITY * metresTall;
        return mass * (SPECIFIC_HEAT * Math.max(0, BOILING - waterC) + LATENT);
    }

    /** Temperature of the water {@code above} blocks up the plume over a contact, in water otherwise at {@code ambientC}. */
    public static double plume(double ambientC, int above) {
        if (ambientC >= BOILING) return ambientC;
        return ambientC + (BOILING - ambientC) * Math.exp(-above / PLUME);
    }

    /**
     * Chance a random tick boils off the surface block of water {@code above} blocks over a contact with a source at
     * {@code sourceC} (0 deeper than {@link #REACH}): the heat delivered in {@code seconds} of world time over the
     * energy it takes.
     */
    public static double boilChance(double sourceC, double waterC, int above, double seconds, double metresTall) {
        if (above > REACH || seconds <= 0 || sourceC <= BOILING) return 0;
        double heat = flux(sourceC) * Math.exp(-above / PLUME) * seconds;
        return Math.clamp(heat / boilEnergy(waterC, metresTall), 0, 1);
    }
}
