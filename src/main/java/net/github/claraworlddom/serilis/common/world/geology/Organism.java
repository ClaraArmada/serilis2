package net.github.claraworlddom.serilis.common.world.geology;

import java.util.Locale;

/**
 * Simple living things of the shores, seas and wet ground. Pure Java: world generation, the blocks' spreading and
 * dying, and the asset generator share it, and generation places an organism only where {@link #thrives} says it
 * lives, so what generates also survives.
 * <p>
 * Each lives under a few hard conditions (water or not, salt or fresh, depth, light, temperature, what it grows on).
 * Where they hold it spreads, extremely slowly, to a neighbouring spot where they also hold; where they don't it dies.
 * Nothing finer than that for now.
 */
public enum Organism {
    /** Cyanobacterial crust binding the top of bare regolith and sand: the only life on land in a barren world. */
    MICROBIAL_CRUST("Microbial Crust", Life.MICROBE, Form.CARPET, 0x4a4234, 80),
    /** Sea lettuce (Ulva): thin green sheets on shallow, well-lit floors. */
    SEA_LETTUCE("Sea Lettuce", Life.ALGA, Form.FROND, 0x5fae4a, 40),
    /** Kelp: brown seaweed growing in columns from rock up towards the light, in cool seas. */
    KELP("Kelp", Life.ALGA, Form.FROND, 0x6b5a26, 50),
    /** Red seaweed: shade-tolerant, deeper than the others. */
    RED_SEAWEED("Red Seaweed", Life.ALGA, Form.FROND, 0x9a2e3a, 50),
    /** Seagrass: a flowering plant gone back to the sea, in meadows on shallow sand and mud. */
    SEAGRASS("Seagrass", Life.PLANT, Form.FROND, 0x3f8a3a, 60),
    /** A sea sponge (the animal): filter feeders on hard floors, from the shallows to the deep. */
    SEA_SPONGE("Sea Sponge", Life.ANIMAL, Form.SPONGE, 0xd8a838, 400),
    /** Moss: on damp, shaded ground, and under cold, clear fresh water (never in the sea). */
    MOSS("Moss", Life.PLANT, Form.CARPET, 0x4f7a2a, 70),
    /** Sargassum: golden-brown floating seaweed drifting in lines on warm open ocean. */
    SARGASSUM("Sargassum", Life.ALGA, Form.FLOATING, 0xb08a2a, 30),
    /** A green bloom of floating cyanobacteria and algae on warm water. */
    GREEN_BLOOM("Green Algal Bloom", Life.MICROBE, Form.FLOATING, 0x4ea84a, 30),
    /** A red tide: dinoflagellates colouring warm coastal water rust red. */
    RED_TIDE("Red Tide", Life.ALGA, Form.FLOATING, 0xa83a2a, 30);

    /** What kind of life it is; a barren world (no plants, animals or fungi) keeps microbes and algae only. */
    public enum Life { MICROBE, ALGA, PLANT, ANIMAL }

    /** Its block: a frond rooted on the floor, a small solid body, a thin cover, or a mat floating on the water. */
    public enum Form { FROND, SPONGE, CARPET, FLOATING }

    /** What it stands on. {@code SAME} is more of itself (a kelp column). */
    public enum Substrate { ROCK, GRAVEL, SAND, MUD, SAME, NONE }

    /**
     * Where an organism is, as both generation and the running world see it.
     *
     * @param water       in water (submerged), or for a floating one: water below it
     * @param salt        sea water rather than fresh
     * @param depth       water depth: blocks of water from here to the surface (submerged) or below (floating)
     * @param light       sky light, 0..15 (water dims it by one a block)
     * @param temperature °C
     * @param humidity    the climate's moisture, 0..1
     */
    public record Conditions(boolean water, boolean salt, int depth, int light, double temperature, Substrate substrate, double humidity) {
    }

    public final String title;
    public final Life life;
    public final Form form;
    /** Representative colour (maps, previews). */
    public final int colour;
    /** Odds (1 in this) that a random tick, where it thrives, spreads it to a neighbouring spot. */
    public final int spreadOdds;

    Organism(String title, Life life, Form form, int colour, int spreadOdds) {
        this.title = title;
        this.life = life;
        this.form = form;
        this.colour = colour;
        this.spreadOdds = spreadOdds;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Whether it is one of the static large multicellular blocks retired on 3 December 2026 (sea lettuce, kelp, red
     * seaweed, seagrass, sea sponge, sargassum): no longer generated (from generator revision 11) nor spreading; ones in
     * the world rot into detritus. Evolving organisms (macroalgae, sponges: {@code Lineage}) took their place. Mats
     * (crusts, moss) and blooms stay.
     */
    public boolean retired() {
        return this == SEA_LETTUCE || this == KELP || this == RED_SEAWEED || this == SEAGRASS || this == SEA_SPONGE || this == SARGASSUM;
    }

    /** Odds (1 in this) that a random tick rots a retired organism block into detritus: about ten minutes on average. */
    public static final int RETIRED_ROT_ODDS = 8;

    /** Whether it can live in a barren world (microbes and algae: no plants, animals or fungi ever evolved there). */
    public boolean barrenAllowed() {
        return life == Life.MICROBE || life == Life.ALGA;
    }

    private static boolean hard(Substrate s) {
        return s == Substrate.ROCK || s == Substrate.GRAVEL;
    }

    private static boolean soft(Substrate s) {
        return s == Substrate.SAND || s == Substrate.MUD;
    }

    /**
     * The share of open dry ground microbial crust covers at a humidity (generator revision 13+, and the patches its
     * spreading keeps to): none in hyperarid country (under 0.15), rising smoothly through scattered patches in
     * deserts (about a quarter at 0.35) to near-continuous crust in semi-arid country, tapering off again just before
     * the crust's wet limit (0.75, where in a living world plants take over). {@code scale} is the most it covers: real
     * biological soil crusts cover up to ~70% of the ground between plants in semi-arid drylands and much less in
     * hyperarid ones (Belnap and Lange 2003); with no plants (Precambrian) they had the ground to themselves.
     */
    public static double crustCover(double humidity, double scale) {
        double t = Math.clamp((humidity - 0.15) / 0.5, 0, 1);
        double wetEdge = Math.clamp((0.75 - humidity) / 0.08, 0, 1);
        return scale * t * t * (3 - 2 * t) * wetEdge;
    }

    /** Whether it lives here. */
    public boolean thrives(Conditions c) {
        double t = c.temperature;
        return switch (this) {
            case MICROBIAL_CRUST -> !c.water && c.light >= 10 && t > -12 && t < 42 && c.humidity < 0.75
                    && (c.substrate == Substrate.SAND || c.substrate == Substrate.GRAVEL || c.substrate == Substrate.MUD);
            case SEA_LETTUCE -> c.water && c.salt && c.depth >= 1 && c.depth <= 8 && c.light >= 7 && t > 3 && t < 31
                    && c.substrate != Substrate.NONE && c.substrate != Substrate.SAME;
            case KELP -> c.water && c.salt && c.depth >= 2 && c.light >= 2 && t > -1 && t < 20
                    && (hard(c.substrate) || c.substrate == Substrate.SAME);
            case RED_SEAWEED -> c.water && c.salt && c.depth >= 1 && c.depth <= 26 && t > -1 && t < 29 && hard(c.substrate);
            case SEAGRASS -> c.water && c.salt && c.depth >= 1 && c.depth <= 10 && c.light >= 6 && t > 5 && t < 33 && soft(c.substrate);
            case SEA_SPONGE -> c.water && c.salt && c.depth >= 4 && t > -1 && t < 31 && hard(c.substrate);
            case MOSS -> c.water
                    ? !c.salt && c.depth >= 1 && c.depth <= 6 && c.light >= 5 && t > -1 && t < 16 && hard(c.substrate)
                    : c.humidity >= 0.55 && t > -6 && t < 24 && c.light >= 4 && (c.light <= 14 || c.humidity >= 0.8)
                      && c.substrate != Substrate.NONE && c.substrate != Substrate.SAME;
            case SARGASSUM -> c.water && c.salt && c.depth >= 4 && t > 18 && t < 31;
            case GREEN_BLOOM -> c.water && t > 16 && t < 36 && (!c.salt || c.depth <= 20);
            case RED_TIDE -> c.water && c.salt && c.depth >= 2 && c.depth <= 40 && t > 20 && t < 33;
        };
    }
}
