package net.github.claraworlddom.serilis.common.organisms;

/**
 * What a population sees of the world: the simulation core is pure Java and asks only this (the game supplies one
 * reading real blocks; tests and benchmarks supply simple ones). Calls are per block cell and kept rare: the medium
 * only when an organism crosses into a new cell, food and currents only on its thinking steps.
 */
public interface Habitat {
    /** What fills a block cell. */
    enum Medium { WATER, AIR, SOLID, UNLOADED }

    /**
     * Kinds of food, each digested by its own share of an organism's digestive investment (the diet traits): microbial
     * mats (hot-spring algal and ochre mats), plants and seaweeds, floating algae, detritus, and prey (other organisms,
     * engulfed whole), and (since 3 December 2026) suspended food: plankton and marine snow filtered from the water. It
     * is a kind of its own rather than floating algae or detritus because catching and digesting fine particles is its
     * own apparatus and enzymes (mucus nets, collars, intracellular digestion), so a filter feeder and a grazer trade
     * off as the other specialists do.
     */
    enum Food { MAT, PLANT, FLOATING, DETRITUS, PREY, SUSPENDED }

    Medium medium(int x, int y, int z);

    /** Organic food in the cell or just under it, 0..1 (0: none). */
    float food(int x, int y, int z);

    /**
     * Eats up to {@code amount} energy units of food at the cell (or under it); returns what was eaten. Food runs out:
     * an eaten-out organism or detritus layer is gone.
     */
    float eat(int x, int y, int z, float amount);

    /**
     * The best food within reach for an eater with these digestive efficiencies ({@link Food} order): that
     * efficiency, or 0 for no food it can use. By default every food is a plant.
     */
    default float food(int x, int y, int z, float[] efficiency) {
        return food(x, y, z) > 0 ? efficiency[Food.PLANT.ordinal()] : 0;
    }

    /** Eats from the best food within reach for these efficiencies (see {@link #food(int, int, int, float[])}). */
    default float eat(int x, int y, int z, float amount, float[] efficiency) {
        return eat(x, y, z, amount);
    }

    /** The kind of food the last {@link #eat} took. */
    default Food lastFood() {
        return Food.PLANT;
    }

    /**
     * The pigment of what the last {@link #eat} took: -1 green (chlorophyll: green algae, seagrass, moss) .. 1
     * orange-red (carotenoids: red and brown seaweeds, red tides), 0 for colourless food such as detritus.
     */
    default float lastPigment() {
        return 0;
    }

    // ---------------------------------------------------------------- the water's chemistry
    // (in the world: WaterChemistry, 4-block cells; every call is a cell lookup, allocation-free. Oxygen is in grams:
    // respiring one energy unit uses one gram, and a block of saturated water holds 6-15 g. Food and dissolved organic
    // matter are in energy units, concentrations per block of water.)

    /** What tests and worlds without a water field see: suspended food per block of water (a little plankton). */
    float SUSPENDED = 0.1f;

    /**
     * Food dissolved in the water, taken in passively, per tick and unit of body surface: the labile dissolved organic
     * matter here times a passive uptake rate ({@code WaterSolver.DOM_UPTAKE}); 0 without a water field. Take it with
     * {@link #absorb}, which removes it from the water.
     */
    default float dissolved(double x, double y, double z) {
        return 0;
    }

    /**
     * Takes up to {@code demand} energy units of dissolved organic matter (the labile part) from the water here;
     * returns what it got. Without a water field: all of it (whatever {@link #dissolved} reported is there).
     */
    default float absorb(double x, double y, double z, float demand) {
        return demand;
    }

    /**
     * Dissolved oxygen here as a share of saturation, 0..1 (more in sunlit beds of producers: supersaturated water
     * reads above 1). Outside water (air, rock, unloaded) 1: drying out is a separate matter. Default: saturated.
     */
    default float oxygen(double x, double y, double z) {
        return 1;
    }

    /**
     * Breathes: takes up to {@code demand} grams of oxygen from the water here and returns what it got (less where the
     * water is short of it). The physiology (how uptake falls with oxygen, see {@link #oxygen}) is the caller's.
     * Default: all of it.
     */
    default float breathe(double x, double y, double z, float demand) {
        return demand;
    }

    /** Suspended food here (plankton and marine snow), energy units per block of water. Default {@link #SUSPENDED}. */
    default float suspended(double x, double y, double z) {
        return SUSPENDED;
    }

    /**
     * Filters {@code waterVolume} blocks of water here, catching this share (0..1) of what is suspended in it: removes
     * the food from the water and returns it (energy units).
     */
    default float filter(double x, double y, double z, float waterVolume, float efficiency) {
        return suspended(x, y, z) * Math.max(0, waterVolume) * Math.clamp(efficiency, 0, 1);
    }

    /**
     * Releases dissolved organic matter (energy units) into the water here, as {@link #excrete} does at a block cell.
     */
    default void release(double x, double y, double z, float dom) {
        excrete((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), dom);
    }

    /**
     * Releases organic waste (energy units) into the water here: undigested food, metabolic waste, lost gametes. In the
     * world it becomes dissolved organic matter in the water's chemistry (on land, a nutrient pool), which feeds
     * plankton and bacteria and helps plants spread.
     */
    default void excrete(int x, int y, int z, float amount) {
    }

    /**
     * Whether jointed bodies here get full physics (every part, joint and face) or the simplified single-body model;
     * in the world, full near players only.
     */
    default boolean detailed(double x, double y, double z) {
        return true;
    }

    /**
     * Water temperature here (°C). 15 °C unless the world says better (in the world: the climate's surface temperature,
     * falling towards 4 °C with depth, as the heat field has it). Read on thinking steps: cold water is more viscous, so
     * cilia beat less effectively in it.
     */
    default float temperature(double x, double y, double z) {
        return 15;
    }

    /**
     * How rough the floor block at a cell is, 0 (fine mud, sand) .. 1 (rubble, bare rock); 0 unless the world says.
     * Cilia glide well over smooth, mucus-coated floors and poorly over rough ones.
     */
    default float floorRoughness(int x, int y, int z) {
        return 0;
    }

    // ---------------------------------------------------------------- light, air, shore and chemicals (3 December 2026)

    /**
     * Daylight reaching here, 0..1 (a daily mean: water dims it with depth, shade and roofs block it). For phototrophs.
     * Default 0.5.
     */
    default float light(double x, double y, double z) {
        return 0.5f;
    }

    /**
     * Sun on a body out of the water here, 0..1 (open sky, daytime, no rain): it heats the body and dries it faster.
     * Default 0.
     */
    default float sun(double x, double y, double z) {
        return 0;
    }

    /**
     * How fast the air here dries a wet body, relative to a mild day in the shade (1): about doubling every 11 °C and
     * faster in wind; 0 or less where it is kept wet (rain, spray from the waves), which re-wets a body. Default 1.
     */
    default float drying(double x, double y, double z) {
        return 1;
    }

    /**
     * Wave action at the water's edge here, 0..1 (wind and storms): what throws drifting organisms near the surface up
     * on a shore and splashes those stranded there. Default 0 (calm).
     */
    default float waves(double x, double z) {
        return 0;
    }

    /**
     * Reduced chemicals seeping out here, 0..1 (hydrogen sulfide, ferrous iron, hydrogen, methane at vents, hot springs,
     * nodule fields): what chemotrophs live on. Default 0.
     */
    default float chemicals(double x, double y, double z) {
        return 0;
    }

    /** A phototroph releases oxygen it made (grams) into the water here. Default: nothing kept. */
    default void photosynthesise(double x, double y, double z, float grams) {
    }

    /**
     * Bacteria and fungi in damp soil under a body on land here, 0..1 (3 December 2026): what slime moulds and other
     * land lineages graze through their underside (the soil's microbes regrow fast, so it is not used up). Default 0.
     */
    default float soil(double x, double y, double z) {
        return 0;
    }

    // ---------------------------------------------------------------- acidity (3 December 2026)

    /** What tests and worlds without a water field see: today's surface sea water (pH, Ω of calcite, Ω of aragonite). */
    float PH = 8.1f, OMEGA_CALCITE = 5, OMEGA_ARAGONITE = 3.3f;

    /**
     * The water's carbonate chemistry here into {@code out}: {pH, saturation (Ω) of calcite, of aragonite}. Below Ω = 1
     * the water dissolves that mineral. False outside water (nothing written). Default: today's surface sea water.
     */
    default boolean carbonate(double x, double y, double z, float[] out) {
        out[0] = PH;
        out[1] = OMEGA_CALCITE;
        out[2] = OMEGA_ARAGONITE;
        return true;
    }

    /**
     * Calcium carbonate (mol) dissolved into the water here from a shell or skeleton, or taken from it if negative (a
     * shell growing). Default: nothing kept.
     */
    default void calcify(double x, double y, double z, float mol) {
    }

    /** Shells (mol of calcium carbonate) left on the floor here by a corpse. Default: nothing kept. */
    default void depositShell(int x, int y, int z, float mol) {
    }

    /** The water's own motion here, blocks per tick ({x, y, z} into {@code out}). */
    void current(double x, double y, double z, long time, float[] out);

    /** A corpse has settled at this cell: leaves its organic matter (detritus) of a body {@code size} across. */
    void deposit(int x, int y, int z, float size);
}
