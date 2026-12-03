package net.github.claraworlddom.serilis.common.world.temperature;

import net.github.claraworlddom.serilis.common.world.geology.Organism;

/**
 * How the simple organism blocks (seaweeds, seagrass, sponges, moss, crusts, floating mats) answer the temperature of
 * the moment. Where they live is still decided by the climate's annual mean ({@link Organism#thrives}); this only sets
 * how fast they grow and spread now, and when heat (or, for the tropical floating mats, cold) kills them.
 * <p>
 * Growth follows the cardinal temperature model with inflection (Rosso et al. 1993, J. Theor. Biol. 162, 447), used
 * widely for algae and bacteria: zero at and beyond a minimum and maximum, 1 at the optimum, rising slowly from the
 * minimum and falling steeply past the optimum. Below its minimum an organism is dormant (it neither grows nor dies:
 * kelp and seagrass under winter ice, moss under snow); past its lethal limits it dies. Values from the literature,
 * rounded:
 * <ul>
 *     <li>microbial crust (cyanobacterial soil crust): grows -5..50 °C, best 28; dies above 70 (the upper limit of
 *     photosynthesis, about 73 °C in hot-spring mats);</li>
 *     <li>sea lettuce (Ulva): 2..30, best 20; dies above 33;</li>
 *     <li>kelp (Laminaria, Macrocystis): -1.5..20, best 12; dies above 23 (the die-offs of marine heatwaves);</li>
 *     <li>red seaweed: -1.5..28, best 15; dies above 31;</li>
 *     <li>seagrass (Zostera): 4..32, best 20; dies above 35;</li>
 *     <li>sea sponge: -1.9..30, best 15; dies above 33;</li>
 *     <li>moss: -3..30, best 15 (mosses photosynthesise below freezing); dies above 45;</li>
 *     <li>sargassum: 18..32, best 26; dies below 10 and above 35;</li>
 *     <li>green bloom (Microcystis and the like): 12..37, best 28 (overwinters on the bed); dies above 45;</li>
 *     <li>red tide (Karenia): 15..32, best 24; dies below 6 and above 35.</li>
 * </ul>
 */
public final class OrganismTemperature {
    private OrganismTemperature() {
    }

    /** Cardinal temperatures (°C): growth minimum, optimum, maximum; lethal below, lethal above. */
    public record Cardinal(double min, double optimum, double max, double lethalLow, double lethalHigh) {
    }

    public static Cardinal of(Organism organism) {
        return switch (organism) {
            case MICROBIAL_CRUST -> new Cardinal(-5, 28, 50, Double.NEGATIVE_INFINITY, 70);
            case SEA_LETTUCE -> new Cardinal(2, 20, 30, Double.NEGATIVE_INFINITY, 33);
            case KELP -> new Cardinal(-1.5, 12, 20, Double.NEGATIVE_INFINITY, 23);
            case RED_SEAWEED -> new Cardinal(-1.5, 15, 28, Double.NEGATIVE_INFINITY, 31);
            case SEAGRASS -> new Cardinal(4, 20, 32, Double.NEGATIVE_INFINITY, 35);
            case SEA_SPONGE -> new Cardinal(-1.9, 15, 30, Double.NEGATIVE_INFINITY, 33);
            case MOSS -> new Cardinal(-3, 15, 30, Double.NEGATIVE_INFINITY, 45);
            case SARGASSUM -> new Cardinal(18, 26, 32, 10, 35);
            case GREEN_BLOOM -> new Cardinal(12, 28, 37, Double.NEGATIVE_INFINITY, 45);
            case RED_TIDE -> new Cardinal(15, 24, 32, 6, 35);
        };
    }

    /** Growth rate at {@code t} as a share of the best, 0..1 (cardinal temperature model with inflection). */
    public static double growth(Organism organism, double t) {
        Cardinal c = of(organism);
        return ctmi(t, c.min(), c.optimum(), c.max());
    }

    static double ctmi(double t, double min, double opt, double max) {
        if (t <= min || t >= max) return 0;
        double num = (t - max) * (t - min) * (t - min);
        double den = (opt - min) * ((opt - min) * (t - opt) - (opt - max) * (opt + min - 2 * t));
        return den == 0 ? 0 : Math.clamp(num / den, 0, 1);
    }

    /** Whether {@code t} kills it. */
    public static boolean lethal(Organism organism, double t) {
        Cardinal c = of(organism);
        return t < c.lethalLow() || t > c.lethalHigh();
    }

    /** Dormant: too cold to grow, not cold enough to die. */
    public static boolean dormant(Organism organism, double t) {
        Cardinal c = of(organism);
        return t <= c.min() && t >= c.lethalLow();
    }
}
