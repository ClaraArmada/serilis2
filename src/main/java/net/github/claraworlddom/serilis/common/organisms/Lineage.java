package net.github.claraworlddom.serilis.common.organisms;

import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.tectonic.Period;

import java.util.Locale;
import java.util.random.RandomGenerator;

/**
 * The kind of life a lineage belongs to beyond its {@link CellProfile} (3 December 2026, genome format -12): the
 * multicellular grades that are neither animals, plants nor fungi, each a real group with its own way of living, which
 * arise in the world by themselves where and when they plausibly would ({@link #spawnsIn}) and evolve their own
 * capabilities ({@link #allows}: kind-gated traits). Fixed for the lineage, like the profile (inherited, never mutated).
 * <ul>
 *     <li>{@link #UNSPECIFIED}: animals and nucleated clusters, as before; their kind follows their profile.</li>
 *     <li>Macroalgae: {@link #GREEN_ALGA} (Ulva, sea lettuce: thin sheets in bright shallow water, fresh or salt),
 *     {@link #BROWN_ALGA} (kelps and wracks: a holdfast, a stipe and blades, gas bladders; cool seas; brown algae are
 *     young, Jurassic at the earliest, so Cenozoic only), {@link #RED_ALGA} (feathery fronds; phycoerythrin lets them
 *     live deepest; Bangiomorpha is over a billion years old). Phototrophs with rigid walls, growing modularly.</li>
 *     <li>{@link #SPONGE}: filter feeders held fast to hard floors; choanocytes pump water through the body. Sponge-grade
 *     animals are plausible in the Ediacaran (sponge biomarkers, Otavia), certain in the Cambrian.</li>
 *     <li>{@link #CHOANOFLAGELLATE}: colonial choanoflagellates (rosettes of collared cells, Salpingoeca rosetta), the
 *     animals' closest relatives: small swimming filter feeders.</li>
 *     <li>{@link #SLIME_MOULD}: plasmodial and cellular slime moulds (Physarum, Dictyostelium): amoeboid feeders on damp,
 *     shaded ground that eat the bacteria of soil and rotting matter, and when starved fruit and scatter spores.</li>
 *     <li>{@link #LICHEN}: a fungus with a photosynthetic partner, crusts on bare rock in the open; slow-growing,
 *     drying out and reviving (poikilohydric).</li>
 * </ul>
 * Pure Java (worlds, tests and tools share it).
 */
public enum Lineage {
    UNSPECIFIED(null, null, 0),
    GREEN_ALGA("green alga", CellProfile.Trophic.PHOTOTROPH, 0x4f9a3c),
    BROWN_ALGA("brown alga", CellProfile.Trophic.PHOTOTROPH, 0x6b5424),
    RED_ALGA("red alga", CellProfile.Trophic.PHOTOTROPH, 0x8c2a36),
    SPONGE("sponge", CellProfile.Trophic.PHAGOTROPH, 0xd0a040),
    CHOANOFLAGELLATE("choanoflagellate colony", CellProfile.Trophic.PHAGOTROPH, 0xd8d0c0),
    SLIME_MOULD("slime mould", CellProfile.Trophic.PHAGOTROPH, 0xe8c838),
    LICHEN("lichen", CellProfile.Trophic.PHOTOTROPH, 0x9aa088);

    /** For reports (null: the profile's kind). */
    public final String label;
    final CellProfile.Trophic trophic;
    /** Representative colour (maps, legends). */
    public final int colour;

    Lineage(String label, CellProfile.Trophic trophic, int colour) {
        this.label = label;
        this.trophic = trophic;
        this.colour = colour;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The lineages that arise in the world by themselves (all but {@link #UNSPECIFIED}). */
    public static final Lineage[] NATURAL = {GREEN_ALGA, BROWN_ALGA, RED_ALGA, SPONGE, CHOANOFLAGELLATE, SLIME_MOULD, LICHEN};

    /** The cell profile of this kind's lineages. */
    public CellProfile profile() {
        return switch (this) {
            case UNSPECIFIED -> CellProfile.ANIMAL;
            case GREEN_ALGA, BROWN_ALGA, RED_ALGA, LICHEN ->
                    new CellProfile(CellProfile.Trophic.PHOTOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.MODULAR, this);
            case SPONGE, CHOANOFLAGELLATE, SLIME_MOULD ->
                    new CellProfile(CellProfile.Trophic.PHAGOTROPH, CellProfile.Wall.FLEXIBLE, CellProfile.Growth.MODULAR, this);
        };
    }

    public boolean alga() {
        return this == GREEN_ALGA || this == BROWN_ALGA || this == RED_ALGA;
    }

    /** Lives on land (out of the water): feeds, grows, holds on and reproduces there while moist enough. */
    public boolean terrestrial() {
        return this == SLIME_MOULD || this == LICHEN;
    }

    /** Sessile producers grazers can bite (macroalgae and lichens). */
    public boolean grazeable() {
        return alga() || this == LICHEN;
    }

    // ---------------------------------------------------------------- kind-gated traits

    /**
     * Whether a trait can evolve (mutate) in a lineage of this profile: the kind-specific traits only where they make
     * sense, so non-animals are not just immobile animals and animals don't drift in traits they can't use.
     * <ul>
     *     <li>pigment (accessory pigments for depth): phototrophs; gas bladders: phototrophs in the water;</li>
     *     <li>spores: modular lineages (but slime moulds, which fruit);</li>
     *     <li>drought tolerance and dispersal over land: land lineages; aggregation: slime moulds;</li>
     *     <li>hyphae and decomposing enzymes: osmotrophs (fungus-like).</li>
     * </ul>
     * Every other trait evolves in every lineage, as before.
     */
    public static boolean allows(CellProfile profile, Genome.Trait trait) {
        Lineage l = profile.lineage();
        return switch (trait) {
            case PIGMENT -> profile.trophic() == CellProfile.Trophic.PHOTOTROPH;
            case GAS_BLADDER -> profile.trophic() == CellProfile.Trophic.PHOTOTROPH && !l.terrestrial();
            case SPORES -> profile.modular() && l != SLIME_MOULD;
            case DROUGHT, DISPERSAL -> l.terrestrial();
            case AGGREGATION -> l == SLIME_MOULD;
            case HYPHAE, ENZYMES -> profile.trophic() == CellProfile.Trophic.OSMOTROPH;
            default -> true;
        };
    }

    // ---------------------------------------------------------------- where and when they arise

    /**
     * A place, as natural spawning sees it: in water or on land, salt, water depth above (blocks), sky light (0-15),
     * temperature (°C), what lies under it, the climate's humidity (0..1), the water's oxygen (share of saturation; 1 on
     * land), food in the water (suspended plus dissolved, units a block), and whether rotting matter or moss lies near.
     */
    public record Site(boolean water, boolean salt, int depth, int light, double temperature, Organism.Substrate substrate, double humidity,
                       float oxygen, float food, boolean detritus) {
    }

    private static boolean hard(Organism.Substrate s) {
        return s == Organism.Substrate.ROCK || s == Organism.Substrate.GRAVEL;
    }

    /** Whether this kind has evolved by a period: none of them in the Tonian; green and red algae, sponges and choanoflagellate colonies in the Early Ediacaran; all in the Cenozoic. */
    public boolean evolvedBy(Period period) {
        return switch (period) {
            case TONIAN -> false;
            case EARLY_EDIACARAN -> this == GREEN_ALGA || this == RED_ALGA || this == SPONGE || this == CHOANOFLAGELLATE;
            case CENOZOIC -> this != UNSPECIFIED;
        };
    }

    /**
     * Whether a founder of this kind can arise (settle from elsewhere, or appear from mats) at a site in a period. The
     * conditions follow where the real groups live:
     * <ul>
     *     <li>green algae: bright shallows (1-10 deep, light 8+), 2-32 °C, salt or fresh, any floor but loose sand;
     *     </li>
     *     <li>brown algae (kelp): the sea, 2-30 deep, light 4+, cool water (-1.5-20 °C), rock or gravel;</li>
     *     <li>red algae: the sea, 1-40 deep, light 2+ (the deepest), -1.5-30 °C, rock or gravel;</li>
     *     <li>sponges: water 3+ deep, -1.5-30 °C, rock or gravel, oxygen 30%+, plankton or dissolved food 0.05+;</li>
     *     <li>choanoflagellate colonies: open water, 0-32 °C, oxygen 40%+, food 0.1+;</li>
     *     <li>slime moulds: damp land (humidity 0.6+), 5-30 °C, shade (light 13 or less), on soil or mud or by rotting
     *     matter;</li>
     *     <li>lichens: bare rock or gravel on land in the open (light 9+), -25-35 °C, humidity 0.2+.</li>
     * </ul>
     */
    public boolean spawnsIn(Site s, Period period) {
        if (!evolvedBy(period)) return false;
        double t = s.temperature;
        return switch (this) {
            case UNSPECIFIED -> false;
            case GREEN_ALGA -> s.water && s.depth >= 1 && s.depth <= 10 && s.light >= 8 && t > 2 && t < 32
                    && s.substrate != Organism.Substrate.NONE && s.substrate != Organism.Substrate.SAND;
            case BROWN_ALGA -> s.water && s.salt && s.depth >= 2 && s.depth <= 30 && s.light >= 4 && t > -1.5 && t < 20 && hard(s.substrate);
            case RED_ALGA -> s.water && s.salt && s.depth >= 1 && s.depth <= 40 && s.light >= 2 && t > -1.5 && t < 30 && hard(s.substrate);
            case SPONGE -> s.water && s.depth >= 3 && t > -1.5 && t < 30 && hard(s.substrate) && s.oxygen >= 0.3f && s.food >= 0.05f;
            case CHOANOFLAGELLATE -> s.water && s.depth >= 1 && t > 0 && t < 32 && s.oxygen >= 0.4f && s.food >= 0.1f;
            case SLIME_MOULD -> !s.water && s.humidity >= 0.6 && t > 5 && t < 30 && s.light <= 13
                    && (s.detritus || s.substrate == Organism.Substrate.MUD);
            case LICHEN -> !s.water && s.light >= 9 && t > -25 && t < 35 && s.humidity >= 0.2 && hard(s.substrate);
        };
    }

    /** Relative odds a kind is tried at a sampled site (land kinds are tried on land, the rest in water). */
    public double weight() {
        return switch (this) {
            case GREEN_ALGA, RED_ALGA -> 1;
            case BROWN_ALGA -> 1.2;
            case SPONGE -> 0.5;
            case CHOANOFLAGELLATE -> 0.4;
            case SLIME_MOULD -> 0.5;
            case LICHEN -> 1;
            case UNSPECIFIED -> 0;
        };
    }

    // ---------------------------------------------------------------- founders

    /** Reserved body IDs for the kinds' founders (after the demonstration presets'). */
    private static final int NODES = Innovations.BODY_PRESET_NODES + 40, CONNECTIONS = Innovations.BODY_PRESET_CONNECTIONS + 40;

    /**
     * A founder of this kind: its body (a holdfast, stipe and blades for kelp; a holdfast and a broad blade for sea
     * lettuce; a holdfast and a feathery frond of repeated branches for a red alga; a vase for a sponge; a rosette of
     * cells for a choanoflagellate colony; a flat plasmodium for a slime mould; a thin crust for a lichen), its traits
     * (the kind's own as below, the rest a founder's, jittered a little), and a simple network: hold on to what it
     * touches, feed where there is food, split (fragment, release spores) when well fed. Its thermal optimum is the
     * place's.
     */
    public Genome founder(RandomGenerator random, float celsius) {
        Genome.Trait[] all = Genome.Trait.values();
        float[] tr = new float[all.length];
        for (Genome.Trait t : all) {
            double v = t.initial + random.nextGaussian() * 0.03 * (t.max - t.min);
            tr[t.ordinal()] = (float) Math.clamp(v, t.min, t.max);
        }
        double hue = random.nextDouble();
        tr[Genome.Trait.HUE.ordinal()] = (float) hue;
        tr[Genome.Trait.TRANSLUCENCY.ordinal()] = 0.15f;
        tr[Genome.Trait.THERMAL_OPTIMUM.ordinal()] = (float) Math.clamp(celsius, Genome.Trait.THERMAL_OPTIMUM.min, Genome.Trait.THERMAL_OPTIMUM.max);
        tr[Genome.Trait.MAKES_EGGS.ordinal()] = tr[Genome.Trait.MAKES_SPERM.ordinal()] = 0.1f;
        for (Genome.Trait d : Genome.Trait.DIET) tr[d.ordinal()] = 0;
        CellProfile profile = profile();
        // (kind-gated traits start at their defaults where the kind can't use them)
        for (Genome.Trait t : all) if (!allows(profile, t)) tr[t.ordinal()] = (float) t.initial;
        java.util.function.BiConsumer<Genome.Trait, Double> set = (t, v) -> tr[t.ordinal()] = (float) Math.clamp(v + random.nextGaussian() * 0.02, t.min, t.max);
        // (all of them grow modularly, spending what is over half their capacity on growth: they reproduce (split,
        // fragment, release spores) once well grown and over 60% full, the network's split output on from half full)
        set.accept(Genome.Trait.SPLIT_ENERGY, 0.6);
        set.accept(Genome.Trait.SPLIT_SIZE, 0.45);
        short[][] links;
        float[] weights, thresholds;
        Body body;
        switch (this) {
            case GREEN_ALGA, BROWN_ALGA, RED_ALGA -> {
                set.accept(Genome.Trait.METABOLISM, 0.6);
                set.accept(Genome.Trait.HOLDFAST, this == BROWN_ALGA ? 0.6 : 0.4);
                set.accept(Genome.Trait.CILIA_POWER, 0.0);
                set.accept(Genome.Trait.BUOYANCY, -0.2);
                set.accept(Genome.Trait.MAX_SIZE, this == BROWN_ALGA ? 0.4 : this == GREEN_ALGA ? 0.22 : 0.28);
                set.accept(Genome.Trait.PIGMENT, this == GREEN_ALGA ? 0.05 : this == BROWN_ALGA ? 0.45 : 0.85);
                set.accept(Genome.Trait.GAS_BLADDER, this == BROWN_ALGA ? 0.5 : 0.0);
                set.accept(Genome.Trait.SPORES, 0.6);
                links = new short[][]{{Genome.IN_ONE, Genome.OUT_ATTACH}, {Genome.IN_TOUCH, Genome.OUT_ATTACH}, {Genome.IN_ENERGY, Genome.OUT_SPLIT},
                        {Genome.IN_ONE, Genome.OUT_FEED}};
                weights = new float[]{0.4f, 1.2f, 3.0f, 0.3f};
                thresholds = new float[]{0, 0, 0.5f, 0};
                body = algaBody();
            }
            case SPONGE -> {
                set.accept(Genome.Trait.METABOLISM, 0.5);
                set.accept(Genome.Trait.HOLDFAST, 0.5);
                set.accept(Genome.Trait.FILTER, 0.8);
                set.accept(Genome.Trait.CILIA_POWER, 0.5);
                set.accept(Genome.Trait.CILIA_EFFICIENCY, 0.8);
                set.accept(Genome.Trait.MAX_SIZE, 0.3);
                set.accept(Genome.Trait.SPORES, 0.2);
                set.accept(Genome.Trait.BUOYANCY, -0.5);
                tr[Genome.Trait.DIET_SUSPENDED.ordinal()] = 1;
                tr[Genome.Trait.DIET_DETRITUS.ordinal()] = 0.15f;
                links = new short[][]{{Genome.IN_ONE, Genome.OUT_CILIA}, {Genome.IN_ONE, Genome.OUT_FEED}, {Genome.IN_TOUCH, Genome.OUT_ATTACH},
                        {Genome.IN_ONE, Genome.OUT_ATTACH}, {Genome.IN_ENERGY, Genome.OUT_SPLIT}};
                weights = new float[]{0.8f, 0.8f, 1.2f, 0.4f, 3.0f};
                thresholds = new float[]{0, 0, 0, 0, 0.5f};
                body = single(0.35f, 0.55f, 0.35f, 1, 0.3f);
            }
            case CHOANOFLAGELLATE -> {
                set.accept(Genome.Trait.FILTER, 0.6);
                set.accept(Genome.Trait.CILIA_POWER, 0.6);
                set.accept(Genome.Trait.MAX_SIZE, 0.1);
                set.accept(Genome.Trait.BUOYANCY, 0.0);
                tr[Genome.Trait.DIET_SUSPENDED.ordinal()] = 1;
                tr[Genome.Trait.DIET_DETRITUS.ordinal()] = 0.2f;
                links = new short[][]{{Genome.IN_ONE, Genome.OUT_CILIA}, {Genome.IN_NOISE, Genome.OUT_TURN}, {Genome.IN_ONE, Genome.OUT_FEED},
                        {Genome.IN_ENERGY, Genome.OUT_SPLIT}, {Genome.IN_TOUCH, Genome.OUT_ATTACH}};
                weights = new float[]{0.6f, 0.8f, 0.8f, 3.0f, (float) (random.nextDouble() * 1.2)};
                thresholds = new float[]{0, 0.4f, 0, 0.5f, 0};
                body = single(0.4f, 0.4f, 0.4f, 8, 0);
            }
            case SLIME_MOULD -> {
                set.accept(Genome.Trait.SOLE, 0.8);
                set.accept(Genome.Trait.CILIA_POWER, 0.25);
                set.accept(Genome.Trait.CUTICLE, 0.2);
                set.accept(Genome.Trait.MAX_SIZE, 0.25);
                set.accept(Genome.Trait.DROUGHT, 0.5);
                set.accept(Genome.Trait.AGGREGATION, 0.3);
                set.accept(Genome.Trait.DISPERSAL, 0.5);
                tr[Genome.Trait.DIET_DETRITUS.ordinal()] = 1;
                tr[Genome.Trait.DIET_MAT.ordinal()] = 0.6f;
                tr[Genome.Trait.DIET_PLANT.ordinal()] = 0.2f;
                links = new short[][]{{Genome.IN_ONE, Genome.OUT_CILIA}, {Genome.IN_NOISE, Genome.OUT_TURN}, {Genome.IN_ONE, Genome.OUT_FEED},
                        {Genome.IN_FOOD, Genome.OUT_FEED}, {Genome.IN_ENERGY, Genome.OUT_SPLIT}};
                weights = new float[]{0.5f, 0.6f, 0.4f, 1.0f, 3.0f};
                thresholds = new float[]{0, 0.5f, 0, 0, 0.5f};
                body = single(0.6f, 0.08f, 0.6f, 1, 0);
            }
            case LICHEN -> {
                set.accept(Genome.Trait.METABOLISM, 0.3);
                set.accept(Genome.Trait.HOLDFAST, 0.8);
                set.accept(Genome.Trait.CUTICLE, 0.3);
                set.accept(Genome.Trait.MAX_SIZE, 0.2);
                set.accept(Genome.Trait.THERMAL_BREADTH, 18.0);
                set.accept(Genome.Trait.DROUGHT, 0.8);
                set.accept(Genome.Trait.DISPERSAL, 0.3);
                set.accept(Genome.Trait.SPORES, 0.5);
                set.accept(Genome.Trait.PIGMENT, 0.3);
                links = new short[][]{{Genome.IN_ONE, Genome.OUT_ATTACH}, {Genome.IN_TOUCH, Genome.OUT_ATTACH}, {Genome.IN_ENERGY, Genome.OUT_SPLIT}};
                weights = new float[]{0.8f, 1.0f, 3.0f};
                thresholds = new float[]{0, 0, 0.5f};
                body = single(0.5f, 0.05f, 0.5f, 1, 0);
            }
            default -> {
                return Genome.founder(hue);
            }
        }
        int n = links.length;
        short[] from = new short[n], to = new short[n];
        float[] w = new float[n], t = new float[n];
        int[] ids = new int[n];
        java.util.Map<Long, Integer> seen = new java.util.HashMap<>();
        for (int k = 0; k < n; k++) {
            from[k] = links[k][0];
            to[k] = links[k][1];
            w[k] = weights[k] * (float) (0.85 + random.nextDouble() * 0.3);
            t[k] = thresholds[k];
            int occ = seen.merge((long) from[k] << 32 | to[k], 1, Integer::sum) - 1;
            ids[k] = Innovations.fixedLink(from[k], to[k], occ);
        }
        int[] nodeIds = new int[Genome.FIXED];
        for (int k = 0; k < nodeIds.length; k++) nodeIds[k] = k;
        return new Genome(tr, Genome.FIXED, new float[Genome.FIXED], from, to, w, t, nodeIds, ids, body, Switches.FOUNDER, Openings.FOUNDER,
                Organs.FOUNDER, profile);
    }

    /** A one-part body (cheap): half extents, repeated units, an internal mineral skeleton (a sponge's spicules). */
    private static Body single(float hx, float hy, float hz, int units, float mineral) {
        float[] node = Body.node(hx, hy, hz, 1, 0, 0, Innovations.BODY_ROOT);
        node[Body.UNITS] = units;
        node[Body.MINERAL] = mineral;
        return Body.of(new float[][]{node}, new float[0][]);
    }

    /**
     * Macroalgal thalli: a holdfast disc on the floor and what stands up from it (the child's x axis points out of the
     * face it is attached to; face 2 is the top).
     * <ul>
     *     <li>green (sea lettuce): one broad, thin blade;</li>
     *     <li>brown (kelp): a stipe of two segments, each with a strap-like blade on one side;</li>
     *     <li>red: a feathery frond, one part of alternating branches (repeated units).</li>
     * </ul>
     */
    private Body algaBody() {
        float[] holdfast = Body.node(0.4f, 0.12f, 0.4f, 1, 0, 0, Innovations.BODY_ROOT);
        return switch (this) {
            case GREEN_ALGA -> {
                float[] blade = Body.node(0.55f, 0.03f, 0.45f, 1, 0.01f, 0.1f, NODES);
                yield Body.of(new float[][]{holdfast, blade}, new float[][]{
                        Body.connection(0, 1, 2, 0, 0, 0, 0, 0, 1.4f, 0, 0, 0, 0, Body.Drive.FLOW, 0, CONNECTIONS)});
            }
            case BROWN_ALGA -> {
                float[] stipe = Body.node(0.6f, 0.06f, 0.06f, 2, 0.01f, 0, NODES + 1);
                float[] blade = Body.node(0.5f, 0.025f, 0.2f, 1, 0.02f, 0.05f, NODES + 2);
                float[] up = Body.connection(0, 1, 2, 0, 0, 0, 0, 0, 1.2f, 0, 0, 0, 0, Body.Drive.FLOW, 0, CONNECTIONS + 1);
                float[] chain = Body.connection(1, 1, 0, 0, 0, 0, 0, 0, 1.0f, 0, 0, 0, 0, Body.Drive.FLOW, 0, CONNECTIONS + 2);
                float[] blades = Body.connection(1, 2, 4, 0.3f, 0, 0, 0, 0, 1.0f, 0, 0, 0, 0, Body.Drive.FLOW, 0, CONNECTIONS + 3);
                yield Body.of(new float[][]{holdfast, stipe, blade}, new float[][]{up, chain, blades});
            }
            default -> {
                float[] frond = Body.node(0.5f, 0.04f, 0.3f, 1, -0.01f, 0.05f, NODES + 3);
                frond[Body.UNITS] = 8;
                frond[Body.UNIT_GLIDE] = 0.5f;
                frond[Body.UNIT_GROWTH] = 0.5f;
                yield Body.of(new float[][]{holdfast, frond}, new float[][]{
                        Body.connection(0, 1, 2, 0, 0, 0, 0, 0, 1.2f, 0, 0, 0, 0, Body.Drive.FLOW, 0, CONNECTIONS + 4)});
            }
        };
    }

    /** By name (commands): the lowercase id. */
    public static Lineage byId(String id) {
        for (Lineage l : values()) if (l.id().equals(id)) return l;
        return null;
    }

    /** Eligible Ediacaran body plan before the mat and density checks, or null. */
    public static String animalPlan(Lineage.Site site, Period period, double roll) {
        if (period != Period.EARLY_EDIACARAN || !site.water() || !site.salt() || site.depth() < 3
                || site.oxygen() < 0.3 || site.temperature() < 1 || site.temperature() > 32
                || site.substrate() == Organism.Substrate.NONE) return null;
        if (site.depth() > 20 || roll < 0.33) return "frond";
        return roll < 0.67 ? "dickinsonia" : "tribrachidium";
    }
}
