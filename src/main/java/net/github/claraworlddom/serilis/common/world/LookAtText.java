package net.github.claraworlddom.serilis.common.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Text for the look-at panel (pure: unit-tested). Lines are {@code "label: value"}; the client draws the label dim and
 * the value bright. One block is one metre.
 */
public final class LookAtText {
    private static final Set<String> DIRECTIONS = Set.of("up", "down", "north", "east", "south", "west");

    private LookAtText() {
    }

    public static String line(String label, String value) {
        return label + ": " + value;
    }

    /** A length in blocks (metres) as mm, cm or m. */
    public static String size(double blocks) {
        double m = Math.abs(blocks);
        if (m < 0.01) return String.format(Locale.ROOT, "%.1f mm", blocks * 1000);
        if (m < 1) return String.format(Locale.ROOT, "%.1f cm", blocks * 100);
        return String.format(Locale.ROOT, "%.2f m", blocks);
    }

    /**
     * Life stage from size: dead; a juvenile growing towards the size it may split or spawn at ({@code splitFraction}
     * of its largest size; how far grown); adult past it.
     */
    public static String lifeStage(boolean dead, double size, double maxSize, double splitFraction) {
        if (dead) return "dead (decaying)";
        double adult = maxSize * splitFraction;
        if (adult <= 0 || size >= adult) return size >= maxSize * 0.98 ? "adult, full grown" : "adult";
        return String.format(Locale.ROOT, "juvenile (%.0f%% of adult size)", 100 * size / adult);
    }

    public static String percent(double share) {
        return String.format(Locale.ROOT, "%.0f%%", 100 * share);
    }

    /** "NE" etc. for a bearing in degrees (0 north, clockwise). */
    public static String compass(double bearing) {
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return names[(int) Math.round((bearing % 360 + 360) % 360 / 45) % 8];
    }

    /**
     * The water's lines: temperature and salt, oxygen, carbonate chemistry, plankton and dissolved organic matter,
     * depth. NaN fields are left out ({@code o2MgL} NaN: background water, saturated; {@code ph} NaN: unknown).
     */
    public static List<String> water(double temperature, boolean salt, double o2Share, double o2MgL, double ph, double calcite,
                                     double aragonite, double plankton, double dom, int below, int above, boolean background) {
        List<String> out = new ArrayList<>();
        out.add(line("Water", String.format(Locale.ROOT, "%.1f °C, %s", temperature, salt ? "sea water" : "fresh water")));
        out.add(line("Oxygen", Double.isNaN(o2MgL) ? percent(o2Share) + " of saturation" + (background ? " (open water)" : "")
                : String.format(Locale.ROOT, "%s of saturation (%.1f mg/L)", percent(o2Share), o2MgL)));
        if (!Double.isNaN(ph)) out.add(line("Carbonate", String.format(Locale.ROOT, "pH %.2f, calcite Ω %.2f, aragonite Ω %.2f%s", ph, calcite, aragonite,
                calcite < 1 ? " (dissolves calcite)" : aragonite < 1 ? " (dissolves aragonite)" : "")));
        out.add(line("Plankton", String.format(Locale.ROOT, "%.4f, DOM %.4f a block", plankton, dom)));
        out.add(line("Depth", above < 0 ? String.format(Locale.ROOT, "%d to the floor", below)
                : String.format(Locale.ROOT, "%d below the surface, %d to the floor", above, below)));
        return out;
    }

    /** The wind's line: felt (sheltered and at this height), free, and how much the shelter lets through. */
    public static String wind(double felt, double feltBearing, double free, double freeBearing, double shelter, double heightFactor) {
        return line("Wind", String.format(Locale.ROOT, "felt %.1f m/s to %s; free %.1f m/s to %s; shelter lets %s through, height ×%.2f",
                felt, compass(feltBearing), free, compass(freeBearing), percent(shelter), heightFactor));
    }

    /**
     * A block state's properties worth showing: direction flags that are set gathered into one {@code sides} entry,
     * other flags only when set (waterlogged), everything else as {@code name value}. Empty if none.
     */
    public static String properties(Map<String, String> values) {
        List<String> parts = new ArrayList<>(), sides = new ArrayList<>();
        for (var e : values.entrySet()) {
            String name = e.getKey(), value = e.getValue();
            if (DIRECTIONS.contains(name) && (value.equals("true") || value.equals("false"))) {
                if (value.equals("true")) sides.add(name);
            } else if (value.equals("true")) parts.add(name.replace('_', ' '));
            else if (!value.equals("false")) parts.add(name.replace('_', ' ') + " " + value.replace('_', ' '));
        }
        if (!sides.isEmpty()) parts.add("sides " + String.join(", ", sides));
        return String.join("; ", parts);
    }
}
