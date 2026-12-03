package net.github.claraworlddom.serilis.common.world.geology;

import java.util.Locale;

/**
 * The composition of molten rock, from silica-poor basaltic melt to silica-rich rhyolitic melt. Pure Java: shared by
 * world generation (which magma a volcano holds), the molten rock fluid (how it flows and what it freezes into) and the
 * asset generator (how its textures look).
 * <p>
 * Silica makes melt cooler and far more viscous: basaltic melt is hot and runny, rhyolitic melt barely moves. The flow
 * values are game values chosen to keep that order, not physical viscosities.
 *
 * @param extrusive  what it freezes into at the surface or when quenched
 * @param intrusive  what it crystallises into slowly at depth (crystal mush, old chambers)
 * @param solidus    temperature (°C) at which the last melt freezes
 * @param liquidus   temperature (°C) above which it is fully molten
 * @param tickDelay  ticks between flow steps at full heat (lava is 30 in the overworld)
 * @param slopeFind  how far (blocks) it looks for a way down
 * @param dropOff    level lost per block of sideways flow: higher stops sooner
 * @param crust      0..1, how much of its surface a cooling crust covers (textures)
 */
public enum MagmaComposition {
    BASALTIC(RockType.BASALT, RockType.GABBRO, 1000, 1250, 12, 4, 1, 0.35),
    ANDESITIC(RockType.ANDESITE, RockType.DIORITE, 900, 1150, 30, 2, 2, 0.5),
    DACITIC(RockType.DACITE, RockType.DIORITE, 820, 1050, 50, 2, 2, 0.62),
    RHYOLITIC(RockType.RHYOLITE, RockType.GRANITE, 700, 950, 80, 1, 3, 0.75);

    /** Heat steps a molten rock state can have: 0 is just above the solidus, the top step is fully molten. */
    public static final int HEAT_STEPS = 4;

    public final RockType extrusive, intrusive;
    public final int solidus, liquidus, tickDelay, slopeFind, dropOff;
    public final double crust;

    MagmaComposition(RockType extrusive, RockType intrusive, int solidus, int liquidus, int tickDelay, int slopeFind,
                     int dropOff, double crust) {
        this.extrusive = extrusive;
        this.intrusive = intrusive;
        this.solidus = solidus;
        this.liquidus = liquidus;
        this.tickDelay = tickDelay;
        this.slopeFind = slopeFind;
        this.dropOff = dropOff;
        this.crust = crust;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Temperature (°C) of a heat step: evenly between just above the solidus and the liquidus. */
    public int temperature(int heat) {
        return solidus + (liquidus - solidus) * (Math.clamp(heat, 0, HEAT_STEPS - 1) * 2 + 1) / (2 * HEAT_STEPS - 1);
    }

    /** Flow steps take longer as the melt cools and stiffens: this many times the hot delay. */
    public double coolingSlowdown(int heat) {
        return 1 + 0.6 * (HEAT_STEPS - 1 - Math.clamp(heat, 0, HEAT_STEPS - 1));
    }

    /** Light emitted by a heat step (hotter melt glows brighter). */
    public static int light(int heat) {
        return new int[]{8, 11, 13, 15}[Math.clamp(heat, 0, HEAT_STEPS - 1)];
    }

    /** Packs a composition and heat into a 4-bit variant (for terrain materials). */
    public int variant(int heat) {
        return ordinal() << 2 | Math.clamp(heat, 0, HEAT_STEPS - 1);
    }

    public static MagmaComposition ofVariant(int variant) {
        return values()[(variant >> 2) & 3];
    }

    public static int heatOfVariant(int variant) {
        return variant & 3;
    }

    /**
     * Incandescent colour (RGB) of melt at a temperature: an approximation of the visible colour of a hot body,
     * from dull red around 650 °C through cherry red and orange to yellow-white above 1200 °C.
     */
    public static int glow(double celsius) {
        double[][] stops = {
                {550, 0x30, 0x08, 0x04}, {650, 0x5a, 0x0c, 0x02}, {750, 0x8c, 0x18, 0x04}, {850, 0xbe, 0x2c, 0x06},
                {950, 0xe6, 0x50, 0x0c}, {1050, 0xfa, 0x7a, 0x18}, {1150, 0xff, 0xa8, 0x30}, {1250, 0xff, 0xcc, 0x60},
                {1350, 0xff, 0xe6, 0xa0}};
        if (celsius <= stops[0][0]) return rgb(stops[0][1], stops[0][2], stops[0][3]);
        for (int k = 1; k < stops.length; k++) {
            if (celsius <= stops[k][0]) {
                double t = (celsius - stops[k - 1][0]) / (stops[k][0] - stops[k - 1][0]);
                return rgb(lerp(t, stops[k - 1][1], stops[k][1]), lerp(t, stops[k - 1][2], stops[k][2]), lerp(t, stops[k - 1][3], stops[k][3]));
            }
        }
        double[] last = stops[stops.length - 1];
        return rgb(last[1], last[2], last[3]);
    }

    /**
     * Colour of this melt at a heat step: its glow, dimmer as it cools (a thickening crust covers more of the
     * glowing surface), and more so for crust-forming silica-rich melt.
     */
    public int colour(int heat) {
        int glow = glow(temperature(heat));
        double dim = 1 - (0.35 + 0.3 * crust) * (HEAT_STEPS - 1 - heat) / (HEAT_STEPS - 1.0);
        return rgb((glow >> 16 & 255) * dim, (glow >> 8 & 255) * dim, (glow & 255) * dim);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }

    private static int rgb(double r, double g, double b) {
        return (int) Math.clamp(Math.round(r), 0, 255) << 16 | (int) Math.clamp(Math.round(g), 0, 255) << 8
                | (int) Math.clamp(Math.round(b), 0, 255);
    }
}
