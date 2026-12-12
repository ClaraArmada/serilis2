package net.github.claraworlddom.serilis.common.world.tectonic;

import java.util.Locale;

/**
 * The geological period a world is set in (the generator's {@code period} setting): what has evolved, what life has
 * made, and the climate. It replaces the older {@code biosphere} setting: "alive" worlds are {@link #CENOZOIC}, "barren"
 * ones {@link #TONIAN}, and both generate exactly as before. Pure Java.
 * <ul>
 *     <li>{@link #CENOZOIC}: the modern world (the default): plants, animals, fungi and everything they make; today's
 *     climate.</li>
 *     <li>{@link #EARLY_EDIACARAN}: about 600 million years ago, just after the last snowball glaciation. No land plants,
 *     animals or fungi yet, nor anything they make (no soil, coal, shell limestone or chalk), but microbial mats are
 *     everywhere, on land as crusts and in the shallow seas, where nothing grazes them yet (the "matground" world the
 *     Ediacaran biota lived on). Multicellular organisms can arise by themselves where conditions suit them. A few
 *     degrees colder than today.</li>
 *     <li>{@link #TONIAN}: about 800 million years ago, multicellular life only just begun: microbes and algae only, and
 *     nothing multicellular arises by itself (the old "barren" world).</li>
 * </ul>
 */
public enum Period {
    CENOZOIC("cenozoic"),
    EARLY_EDIACARAN("early_ediacaran"),
    TONIAN("tonian");

    private final String name;

    Period(String name) {
        this.name = name;
    }

    /** The name in saves and commands. */
    public String serializedName() {
        return name;
    }

    /** The translation key of its name, {@code serilis.period.<name>} (and {@code .tooltip}). */
    public String translationKey() {
        return "serilis.period." + name;
    }

    /**
     * No land plants, animals or fungi have ever lived, so nothing they make forms (soil, peat, coal, shell and reef
     * limestone, chalk, siliceous ooze); life is microbes and algae.
     */
    public boolean barren() {
        return this != CENOZOIC;
    }

    /**
     * Multicellular organisms ("blobs") may arise by themselves in the right conditions (nucleation). Only the Early
     * Ediacaran: in the Tonian they have only just begun, and in the Cenozoic the niches are long taken.
     */
    public boolean nucleation() {
        return this == EARLY_EDIACARAN;
    }

    /** Microbial mats cover much more ground and shallow sea floor than today (no grazers or burrowers yet). */
    public boolean abundantMats() {
        return this == EARLY_EDIACARAN;
    }

    /** How widespread stromatolite reefs are in ordinary shallow seas (generator revision 13+; see {@link #stromatoliteReefs}). */
    public enum Reefs {
        /** Rare relicts: hypersaline lagoons and saline lakes, and the odd subtidal reef (the Cenozoic). */
        RELICT,
        /** Patch reefs on warm carbonate platforms (the Early Ediacaran). */
        PATCHY,
        /** Most warm carbonate platforms covered (the Tonian). */
        WIDESPREAD
    }

    /**
     * Stromatolite reefs in the shallow seas, from the fossil record: their diversity and abundance peaked about
     * 1.25 billion years ago and fell through the Neoproterozoic as grazing and burrowing animals, competing algae and
     * changing carbonate chemistry took their toll (Awramik 1971; Walter and Heys 1985; Grotzinger 1990; Riding 2006).
     * Tonian ones still covered the carbonate platforms; by the Early Ediacaran they were patchier, and thrombolites
     * (clotted, not laminated, microbialites) were on the rise; today they are relicts of hypersaline and other
     * extreme settings (Shark Bay, Lake Thetis) and of a few current-swept subtidal channels (the Bahamas).
     */
    public Reefs stromatoliteReefs() {
        return switch (this) {
            case CENOZOIC -> Reefs.RELICT;
            case EARLY_EDIACARAN -> Reefs.PATCHY;
            case TONIAN -> Reefs.WIDESPREAD;
        };
    }

    /**
     * Added to the climate's temperatures, in °C. The Early Ediacaran comes just after the Marinoan snowball glaciation
     * and before the Gaskiers one, and was somewhat cooler than today; -2.5 °C is a modest global offset.
     */
    public double temperatureOffset() {
        return this == EARLY_EDIACARAN ? -2.5 : 0;
    }

    /**
     * The air's CO2 (µatm, about ppm; 3 December 2026), which the water's carbonate chemistry tends to. Cenozoic:
     * pre-industrial, 280. The Neoproterozoic's is poorly known, but well above today's, which kept a fainter sun's
     * Earth warm: estimates from palaeosols and the carbon isotopes of organic matter run from a few to tens of times
     * today's (e.g. Kaufman and Xiao 2003). Early Ediacaran ~3,000 (about ten times), Tonian ~4,000.
     */
    public double co2() {
        return switch (this) {
            case CENOZOIC -> 280;
            case EARLY_EDIACARAN -> 3000;
            case TONIAN -> 4000;
        };
    }

    /**
     * Sea water's carbonate alkalinity (µmol/kg). Today 2,200 (total alkalinity ~2,300). Before skeletons, nothing
     * removed carbonate from the sea in bulk, so Neoproterozoic seas were far more supersaturated than today's in
     * spite of the higher CO2: carbonate precipitated on the sea floor as cements, ooids and microbial carbonate and
     * huge "cap carbonates" (Grotzinger and Kasting 1993; Ridgwell, Kennedy and Caldeira 2003). 7,000 and 7,500 give
     * warm surface water an aragonite saturation of about 5 (today's tropics: about 4) at a pH of 7.6-7.7.
     */
    public double seaAlkalinity() {
        return switch (this) {
            case CENOZOIC -> 2200;
            case EARLY_EDIACARAN -> 7000;
            case TONIAN -> 7500;
        };
    }

    /** The next one in the world creation screen's cycle. */
    public Period next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static Period byName(String name) {
        for (Period p : values()) if (p.name.equals(name.toLowerCase(Locale.ROOT))) return p;
        throw new IllegalArgumentException("unknown period '" + name + "', expected cenozoic, early_ediacaran or tonian");
    }

    /** The old {@code biosphere} setting: "alive" is the Cenozoic, "barren" the Tonian. */
    public static Period fromBiosphere(boolean barren) {
        return barren ? TONIAN : CENOZOIC;
    }
}
