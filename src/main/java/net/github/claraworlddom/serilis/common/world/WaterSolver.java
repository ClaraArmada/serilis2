package net.github.claraworlddom.serilis.common.world;

import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;

import java.util.Arrays;

/**
 * The water's chemistry (pure: the world is reached through {@link World}): dissolved oxygen, suspended food (plankton
 * and marine snow) and dissolved organic matter (DOM), per cell of {@value #CELL}x{@value #CELL}x{@value #CELL} blocks;
 * since 3 December 2026 also the carbonate system (dissolved inorganic carbon, carbonate alkalinity and calcium
 * carbonate loose on the floor: pH and the saturation of calcite and aragonite, see {@link Carbonate}).
 * <ul>
 *     <li><b>Sparse</b>: only cells where something happens exist ({@code materialised}): where producers, rotting
 *     detritus or organisms act, and the cells round them that a difference has spread to. Every other water cell is
 *     <i>background</i>: open water at rest, oxygen saturated, food and DOM from a depth profile ({@link #profileFood},
 *     {@link #profileDom}) worked out from the same processes. A materialised cell next to background exchanges with
 *     it as with an endless reservoir; when it differs from it by more than a threshold the background cell is
 *     materialised in turn, so a disturbance spreads as far as it matters and no further.</li>
 *     <li><b>Sleeping</b>: a cell whose contents stop changing sleeps and costs nothing (its sources and sinks are then
 *     in balance with its surroundings) until a neighbour, a block change or an organism disturbs it enough to wake
 *     it. Cells that are back at the background with nothing in them are dropped.</li>
 *     <li><b>Transport</b> moves, never creates: each face's flow is applied to both cells (asleep or awake), so a
 *     closed body of materialised water keeps its totals exactly. Mixing across faces (fast in the wind-mixed surface
 *     layer, slow below it), advection by the current field (upwind), food sinking as marine snow.</li>
 *     <li><b>Sources and sinks</b>: exchange with the air at the surface, producers (net photosynthesis), consumers
 *     (rotting detritus, mould, sponges), plankton growing in the light, dying into DOM and sinking, bacteria
 *     respiring DOM, organic matter settling on the floor and rotting there, plants taking up DOM (which fertilises
 *     them), organisms through the API.</li>
 * </ul>
 * <b>Units</b>: oxygen in mg/L (= grams per block of water, a block being a cubic metre); food and DOM in the
 * organisms' energy units per block of water; rates per <i>day</i> of {@link #DAY} ticks (one game day), times the
 * configured speed. Respiring one energy unit uses {@value #O2_PER_ENERGY} g of oxygen; producing it releases as much.
 * Updates are staggered: an awake cell is updated every {@value #INTERVAL} ticks or so, with the time since its last
 * update.
 */
public final class WaterSolver {
    /** Cell edge (blocks). */
    public static final int CELL = 4;
    /** Ticks per chemistry day (one game day). */
    public static final double DAY = 24000;
    /** Oxygen (g) used respiring one energy unit, and released producing one. */
    public static final double O2_PER_ENERGY = 1;
    /** Refractory DOM (per block): the old, unreactive background no one eats (real seawater: ~40 umol C/L). */
    public static final double REFRACTORY = 0.05;
    /** Plankton: the most bright, nutrient-poor water carries (per block); growth, mortality (per day); seed stock. */
    public static final double PLANKTON_MAX = 0.5, PLANKTON_GROWTH = 2, PLANKTON_MORTALITY = 0.2, SEED = 0.002;
    /** Labile DOM raises what plankton can reach (a bloom) up to {@code 1 + BLOOM} times, half-way at BLOOM_HALF. */
    public static final double BLOOM = 4, BLOOM_HALF = 0.3;
    /** Share of plankton growth taken from labile DOM (remineralised nutrients). */
    public static final double NUTRIENT_SHARE = 0.2;
    /** Marine snow sinks this many blocks a day. */
    public static final double SINKING = 2;
    /** Bacteria respire labile DOM at this share a day (at 20 °C, Q10 of 2). */
    public static final double BACTERIA = 0.5, Q10 = 2;
    /** Organic matter on the floor rots at this share a day. */
    public static final double SEDIMENT_DECAY = 0.1;
    /** Half-saturation of aerobic respiration (mg/L): below it, respiration slows (and turns anaerobic). */
    public static final double O2_HALF = 0.5;
    /** Plants take up labile DOM at this share a day per producer block per block of water; units per spreading chance. */
    public static final double PLANT_UPTAKE = 4, PER_SPREAD = 4;
    /** Mixing across faces (share of the smaller cell exchanged a day): sideways, vertically in the wind-mixed surface layer, below it. */
    public static final double MIX_SIDEWAYS = 6, MIX_SURFACE = 6, MIX_DEEP = 0.05;
    /** Depth of the wind-mixed surface layer (blocks). */
    public static final double MIXED_DEPTH = 10;
    /** Passive DOM uptake through a body surface (blocks a tick: what {@code Habitat.dissolved} reports per unit of labile DOM). */
    public static final double DOM_UPTAKE = 1e-3;
    /** Ticks between an awake cell's updates (target), and the most one update covers. */
    public static final int INTERVAL = 40, MAX_DT = 200;
    /** Ticks between censuses of a cell's blocks. */
    public static final int CENSUS_INTERVAL = 6000;
    /** Background differences that materialise a neighbour: oxygen (share of saturation), food and DOM (absolute + relative). */
    public static final double SPREAD_O2 = 0.05, SPREAD_ABS = 0.05, SPREAD_REL = 1.0;
    /** Change per tick under which a cell counts as settled (oxygen mg/L, food and DOM units); updates settled in a row before it sleeps. */
    public static final double SETTLED_O2 = 5e-6, SETTLED_ORGANIC = 5e-7;
    static final int SLEEP_AFTER = 3;
    /** Accumulated outside change that wakes a sleeping cell. */
    public static final double WAKE_O2 = 0.02, WAKE_ORGANIC = 0.002;
    // ---- carbonate chemistry (3 December 2026; see Carbonate)
    /** Background difference in DIC or alkalinity (µmol/kg) that materialises a neighbour; change per tick under which a cell counts as settled. */
    public static final double SPREAD_CARBON = 20, SETTLED_CARBON = 2e-5;
    /**
     * Carbonate dissolving where the water is undersaturated with calcite: from a carbonate floor (limestone, chalk,
     * stromatolite), {@code DISSOLUTION} mmol per block of floor a day at Ω = 0, falling linearly to nothing at Ω = 1
     * (near saturation, as in the deep sea, where diffusion through the sediment slows it further to 0.1-1), plus
     * acid's attack, {@code ACID_DISSOLUTION} × [H+] (mol/kg): about 1e-4 mol/m² a second at pH 4, as in Plummer,
     * Wigley and Parkhurst (1978), so limestone neutralises acid water quickly; calcium carbonate lying loose on the
     * floor (shells, precipitate) dissolves at {@code LOOSE_DISSOLUTION} of itself a day at Ω = 0.
     */
    public static final double DISSOLUTION = 30, ACID_DISSOLUTION = 8.64e7, LOOSE_DISSOLUTION = 0.5;
    /**
     * Carbonate precipitated by lit microbial mats and stromatolites where aragonite is supersaturated (their
     * photosynthesis raises the pH in the mat): {@code PRECIPITATION} mmol per lit block a day, from nothing at Ω = 1
     * to full at Ω = 5 and over (microbial carbonate forms in strongly supersaturated water: Shark Bay's
     * stromatolites grow in hypersaline water at Ω of aragonite about 4-5).
     */
    public static final double PRECIPITATION = 10, PRECIPITATION_FULL = 5;
    /** Carbon a sleeping cell's accumulated change (µmol/kg) wakes it at (counted with its oxygen: {@link Carbonate#C_PER_O2} per mg/L). */
    static final double CARBON_PER_O2_WAKE = Carbonate.C_PER_O2;
    /** Today's surface sea water at 15 °C (what a cell holds until its census). */
    private static final double[] DEFAULT_CONSTANTS = new double[Carbonate.CONSTANTS];
    private static final double DEFAULT_DIC;

    static {
        Carbonate.constants(15, 35, 0, DEFAULT_CONSTANTS);
        DEFAULT_DIC = Carbonate.equilibriumDic(Carbonate.SEA_ALKALINITY, DEFAULT_CONSTANTS[Carbonate.K0] * Carbonate.MODERN_CO2,
                DEFAULT_CONSTANTS[Carbonate.K1], DEFAULT_CONSTANTS[Carbonate.K2]);
    }
    /** Faces: +x, -x, up, down, +z, -z. */
    public static final int EAST = 0, WEST = 1, UP = 2, DOWN = 3, SOUTH = 4, NORTH = 5;
    private static final int[][] OFFSETS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int AWAKE = 1, NEEDS_CENSUS = 2, LIVE = 4, QUEUED = 8, CARBON_UNSET = 16;

    /** What the world tells about a cell's blocks; filled by {@link World#census}. */
    public static final class Census {
        public int flowing;
        /** Water blocks (0: no water; the cell is dropped). */
        public int volume;
        /** Open water surface (blocks; a floating mat counts a fifth, ice or a lid nothing). */
        public double surface;
        /** Mean light factor for plankton over the water blocks (0..1). */
        public double light;
        /** Net oxygen production of the producers (g a day), and the consumers' demand at full oxygen (g a day). */
        public double produce, demand;
        /** Producer blocks that take up DOM (plants and algae). */
        public double plants;
        /** Water blocks with a floor under them (where marine snow settles). */
        public int floor;
        /** Water faces shared with each neighbouring cell (0..16), in {@link #OFFSETS} order. */
        public final int[] faces = new int[6];
        /** Depth of the cell's middle under the water surface (blocks). */
        public double depth;
        /** Temperature (°C), salinity (‰), gas transfer velocity at the surface (blocks, i.e. metres, a day). */
        public double temperature = 15, salinity, transfer = 1;
        /**
         * Carbonate chemistry (3 December 2026, see {@link Carbonate}): the air's CO2 (µatm), the water's surface
         * carbonate alkalinity (µmol/kg; NaN: {@link Carbonate#SEA_ALKALINITY} for salt water, else
         * {@link Carbonate#FRESH_ALKALINITY}), metres under the surface (NaN: the depth in blocks times
         * {@link World#metresPerBlock}), CO2 from vents and lava (µmol/kg a day) and the acid that comes with it
         * (alkalinity lost, µmol/kg a day), the floor's carbonate (blocks of limestone, chalk, travertine,
         * stromatolite) and lit calcifiers (living stromatolites and algal mats, weighted by their light).
         */
        public double pco2 = Carbonate.MODERN_CO2, alkalinity = Double.NaN, metres = Double.NaN, ventCo2, ventAcid, carbonateFloor, calcifiers;

        public void clear() {
            volume = floor = 0;
            surface = light = produce = demand = plants = depth = 0;
            Arrays.fill(faces, 0);
            flowing = 0;
            temperature = 15;
            salinity = 0;
            transfer = 1;
            pco2 = Carbonate.MODERN_CO2;
            alkalinity = metres = Double.NaN;
            ventCo2 = ventAcid = carbonateFloor = calcifiers = 0;
        }
    }

    /** The world as the solver sees it. */
    public interface World {
        /** Fills in a cell's census; false if it isn't loaded. */
        boolean census(long cell, Census out);

        /** Whether a cell's blocks are loaded (it is updated only then). */
        boolean loaded(long cell);

        /** The current at a cell's middle (blocks a tick, {x, y, z} into {@code out}). */
        default void current(long cell, double depth, long time, float[] out) {
            out[0] = out[1] = out[2] = 0;
        }

        /** Metres of water a block of depth stands for (the carbonate chemistry's pressure and respired CO2 go by metres). */
        default double metresPerBlock() {
            return 1;
        }

        /** Plants in a cell took up enough DOM for this many chances to spread. */
        default void fertilise(long cell, int chances) {
        }
    }

    /** A cell's key: x and z in 26 bits, y in 12 (as Minecraft packs block positions). */
    public static long key(int cx, int cy, int cz) {
        return ((long) cx & 0x3FFFFFFL) << 38 | ((long) cz & 0x3FFFFFFL) << 12 | (cy & 0xFFFL);
    }

    public static int cx(long key) {
        return (int) (key >> 38);
    }

    public static int cy(long key) {
        return (int) (key << 52 >> 52);
    }

    public static int cz(long key) {
        return (int) (key << 26 >> 38);
    }

    /** The key of the cell holding a block. */
    public static long cellOf(int x, int y, int z) {
        return key(x >> 2, y >> 2, z >> 2);
    }

    public static long neighbour(long key, int face) {
        int[] o = OFFSETS[face];
        return key(cx(key) + o[0], cy(key) + o[1], cz(key) + o[2]);
    }

    // ---------------------------------------------------------------- physics shared with the world

    /**
     * Oxygen solubility (mg/L) in water at equilibrium with air at sea level: Weiss (1970), Deep-Sea Research 17,
     * 721-735, in mL/L, times 1.42905 mg/mL. Fresh water at 0 °C holds 14.6 mg/L, at 20 °C 9.1; sea water (35 ‰) at
     * 20 °C 7.4. The one place saturation is worked out (pressure and altitude are not modelled).
     */
    public static double saturation(double temperatureC, double salinity) {
        double t = Math.clamp(temperatureC, -2, 40) + 273.15, s = Math.clamp(salinity, 0, 45), t100 = t / 100;
        double ln = -173.4292 + 249.6339 * (100 / t) + 143.3483 * Math.log(t100) - 21.8492 * t100
                + s * (-0.033096 + 0.014259 * t100 - 0.0017 * t100 * t100);
        return Math.exp(ln) * 1.42905;
    }

    /** How much of full sunlight photosynthesis gets from a sky light level (0 at 2 or less, full from 12). */
    public static double lightFactor(double skyLight) {
        return Math.clamp((skyLight - 2) / 10, 0, 1);
    }

    /** Gas transfer velocity (metres a day) at a wind speed (m/s): Wanninkhof (1992), k = 0.31 u² cm/h, plus a calm floor. */
    public static double transfer(double wind) {
        return 0.5 + 0.0744 * wind * wind;
    }

    // ---------------------------------------------------------------- the background profile

    /** Background food and DOM by depth (blocks), in steps of one block. */
    private static final int PROFILE_DEPTH = 160;
    private static final double[] PROFILE_FOOD = new double[PROFILE_DEPTH + 1], PROFILE_DOM = new double[PROFILE_DEPTH + 1];

    static {
        // a column of isolated cells under open sky, each fed by the marine snow of the one above it, run to steady state
        for (int d = 0; d <= PROFILE_DEPTH; d++) {
            double lf = lightFactor(15 - d), food = lf > 0 ? PLANKTON_MAX * lf * 0.5 : 0, dom = REFRACTORY;
            double rain = d >= CELL ? PROFILE_FOOD[d - CELL] * SINKING / CELL : 0;
            double r = 0.05;
            for (int step = 0; step < 4000; step++) {
                double lab = Math.max(0, dom - REFRACTORY);
                double growth = 0;
                if (lf > 0) {
                    double k = PLANKTON_MAX * lf * (1 + BLOOM * lab / (lab + BLOOM_HALF));
                    if (food < k) growth = Math.min(k - food, PLANKTON_GROWTH * lf * Math.max(food, SEED) * (1 - food / k) * r);
                }
                double dead = food * PLANKTON_MORTALITY * r, sunk = food * SINKING / CELL * r, resp = lab * BACTERIA * r;
                food += growth - dead - sunk + rain * r;
                dom += dead - resp - Math.min(lab, growth * NUTRIENT_SHARE);
                dom = Math.max(REFRACTORY, dom);
            }
            PROFILE_FOOD[d] = food;
            PROFILE_DOM[d] = dom;
        }
    }

    /** Suspended food in background water at a depth (energy units per block). */
    public static double profileFood(double depth) {
        if (depth < 0) return 0;
        return PROFILE_FOOD[(int) Math.min(PROFILE_DEPTH, depth)];
    }

    /** DOM in background water at a depth (energy units per block, refractory included). */
    public static double profileDom(double depth) {
        if (depth < 0) return REFRACTORY;
        return PROFILE_DOM[(int) Math.min(PROFILE_DEPTH, depth)];
    }

    // ---------------------------------------------------------------- state

    private final World world;
    private final int cap;
    private final Long2IntOpenHashMap index = new Long2IntOpenHashMap();
    private int size, high;
    private final IntArrayList free = new IntArrayList();
    // per slot: state
    private long[] key = new long[0];
    private double[] o2 = new double[0], food = new double[0], dom = new double[0], sediment = new double[0];
    // census
    private int[] volume = new int[0], floor = new int[0];
    private byte[] faces = new byte[0];
    private float[] surface = new float[0], light = new float[0], produce = new float[0], demand = new float[0], plants = new float[0],
            depth = new float[0], sat = new float[0], temperature = new float[0], transfer = new float[0];
    // bookkeeping
    private long[] last = new long[0], censusAt = new long[0];
    private byte[] flags = new byte[0], quiet = new byte[0];
    private float[] driftO2 = new float[0], driftOrganic = new float[0], fertility = new float[0];
    /** Water the current brought in beyond what it carried out (blocks; negative: short), returned by {@link #relieve}. */
    private float[] excess = new float[0];
    /** Last update's oxygen budget (mg/L a tick): net, producers and plankton, consumers and respiration, the air, transport. */
    private float[] net = new float[0], gross = new float[0], used = new float[0], aerated = new float[0], moved = new float[0];
    /** Oxygen added through {@link #addO2} since the last update (g), and the rate it came at (g a tick). */
    private float[] added = new float[0], addedRate = new float[0];
    // ---- carbonate chemistry (3 December 2026; see Carbonate)
    /** DIC and carbonate alkalinity (µmol/kg); calcium carbonate on the floor (mol: shells, precipitate). */
    // Concentrations in model units per water block. Nutrient stores use the same
    // volume adjustment, mixing and conservative face transfers as dissolved carbon.
    private final double[][] ions = new double[3][0];
    private float[] river = new float[0];
    private static final double[] QUOTA = {16, 1, 0.002};

    static double backgroundIon(int kind, double depth) {
        double deep = Math.clamp(depth / 48, 0, 1);
        // Background has one standing crop plus a day of turnover. Bloom enrichment
        // above that requires river supply, recycling or deep mixing.
        double stock = PLANKTON_MAX * (1 + PLANKTON_MORTALITY + SINKING / CELL);
        return QUOTA[kind] * (stock * (switch (kind) { case 0 -> 1.1; case 1 -> 1.3; default -> 1.0; }) + deep * 1.8);
    }

    public double[] nutrients(long cell) {
        int i = index.get(cell);
        double[] result = new double[3];
        for (int j = 0; j < 3; j++) result[j] = i < 0 ? backgroundIon(j, 0) : ions[j][i] * real(i);
        return result;
    }

    private void carry(int from, int to, double amount, double factor) {
        for (double[] pool : ions) {
            double mass = Math.min(pool[from] * volume[from], amount * pool[from] * factor);
            pool[from] -= mass / volume[from];
            if (to >= 0) pool[to] += mass / volume[to];
        }
    }

    private double[] dic = new double[0], alk = new double[0], caco3 = new double[0];
    /** Per cell, from its census: {@link Carbonate#constants} ({@link Carbonate#CONSTANTS} each). */
    private double[] carb = new double[0];
    /** Background DIC and alkalinity at the cell's depth (µmol/kg); its CO2 at equilibrium with the air (µmol/kg). */
    private double[] bgDic = new double[0], bgAlk = new double[0], co2Sat = new double[0];
    /** Metres under the surface; vents' CO2 and acid (µmol/kg a day); the floor's carbonate and lit calcifiers (blocks). */
    private float[] metres = new float[0], vent = new float[0], acid = new float[0], carbFloor = new float[0], calcif = new float[0];
    /** Last update's DIC budget (µmol/kg a tick): the air, life (respiration less photosynthesis), carbonate dissolved less precipitated, vents. */
    private float[] cAir = new float[0], cLife = new float[0], cRock = new float[0], cVent = new float[0];

    private final IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
    private int awakeCount;
    private final LongLinkedOpenHashSet requested = new LongLinkedOpenHashSet();
    private final Long2DoubleOpenHashMap pendingO2 = new Long2DoubleOpenHashMap(), pendingFood = new Long2DoubleOpenHashMap(), pendingDom = new Long2DoubleOpenHashMap();
    /** Carbon (mmol), alkalinity (mmol) and floor carbonate (mol) waiting for a background cell to be materialised. */
    private final Long2DoubleOpenHashMap pendingDic = new Long2DoubleOpenHashMap(), pendingAlk = new Long2DoubleOpenHashMap(), pendingCaco3 = new Long2DoubleOpenHashMap();
    private final double[] constants = new double[Carbonate.CONSTANTS], background = new double[2], state = new double[Carbonate.STATE];
    private final Census census = new Census();
    private final float[] velocity = new float[3];
    private int cursor;
    private long now;
    private double speed = 1;
    /** Whether local processes run (off: transport only, for tests of conservation). */
    boolean processes = true;
    private int createBudget = 64, censusBudget = 8, updateBudget = 2000;
    // stats
    private int updatedLastTick, censusLastTick;
    private long refused, created, dropped, spent;
    private final long[] cost = new long[100];
    private int costIndex;
    private double exported, imported, fertiliseChances;

    public WaterSolver(World world, int cap) {
        this.world = world;
        this.cap = cap;
        index.defaultReturnValue(-1);
    }

    public void setSpeed(double speed) {
        this.speed = speed;
    }

    /** Per-tick budgets: cells materialised, censuses, cell updates. */
    public void setBudgets(int create, int census, int update) {
        createBudget = create;
        censusBudget = census;
        updateBudget = update;
    }

    private void grow(int n) {
        key = Arrays.copyOf(key, n);
        o2 = Arrays.copyOf(o2, n);
        food = Arrays.copyOf(food, n);
        dom = Arrays.copyOf(dom, n);
        sediment = Arrays.copyOf(sediment, n);
        volume = Arrays.copyOf(volume, n);
        floor = Arrays.copyOf(floor, n);
        faces = Arrays.copyOf(faces, n * 6);
        surface = Arrays.copyOf(surface, n);
        light = Arrays.copyOf(light, n);
        produce = Arrays.copyOf(produce, n);
        demand = Arrays.copyOf(demand, n);
        plants = Arrays.copyOf(plants, n);
        depth = Arrays.copyOf(depth, n);
        sat = Arrays.copyOf(sat, n);
        temperature = Arrays.copyOf(temperature, n);
        transfer = Arrays.copyOf(transfer, n);
        last = Arrays.copyOf(last, n);
        censusAt = Arrays.copyOf(censusAt, n);
        flags = Arrays.copyOf(flags, n);
        quiet = Arrays.copyOf(quiet, n);
        driftO2 = Arrays.copyOf(driftO2, n);
        driftOrganic = Arrays.copyOf(driftOrganic, n);
        fertility = Arrays.copyOf(fertility, n);
        excess = Arrays.copyOf(excess, n);
        net = Arrays.copyOf(net, n);
        gross = Arrays.copyOf(gross, n);
        used = Arrays.copyOf(used, n);
        aerated = Arrays.copyOf(aerated, n);
        moved = Arrays.copyOf(moved, n);
        added = Arrays.copyOf(added, n);
        addedRate = Arrays.copyOf(addedRate, n);
        dic = Arrays.copyOf(dic, n);
        alk = Arrays.copyOf(alk, n);
        river = Arrays.copyOf(river, n);
        for (int j = 0; j < 3; j++) ions[j] = Arrays.copyOf(ions[j], n);
        caco3 = Arrays.copyOf(caco3, n);
        carb = Arrays.copyOf(carb, n * Carbonate.CONSTANTS);
        bgDic = Arrays.copyOf(bgDic, n);
        bgAlk = Arrays.copyOf(bgAlk, n);
        co2Sat = Arrays.copyOf(co2Sat, n);
        metres = Arrays.copyOf(metres, n);
        vent = Arrays.copyOf(vent, n);
        acid = Arrays.copyOf(acid, n);
        carbFloor = Arrays.copyOf(carbFloor, n);
        calcif = Arrays.copyOf(calcif, n);
        cAir = Arrays.copyOf(cAir, n);
        cLife = Arrays.copyOf(cLife, n);
        cRock = Arrays.copyOf(cRock, n);
        cVent = Arrays.copyOf(cVent, n);
    }

    /** A fresh slot for a key (state zero, census unknown), or -1 at the cap. */
    private int allocate(long k) {
        if (size >= cap) {
            refused++;
            return -1;
        }
        int i;
        if (!free.isEmpty()) i = free.popInt();
        else {
            if (high == key.length) grow(Math.max(256, key.length * 2));
            i = high++;
        }
        key[i] = k;
        index.put(k, i);
        size++;
        flags[i] = LIVE | NEEDS_CENSUS | CARBON_UNSET;
        quiet[i] = 0;
        driftO2[i] = driftOrganic[i] = fertility[i] = excess[i] = 0;
        net[i] = gross[i] = used[i] = aerated[i] = moved[i] = added[i] = addedRate[i] = 0;
        o2[i] = food[i] = dom[i] = sediment[i] = 0;
        volume[i] = CELL * CELL * CELL;
        floor[i] = 0;
        Arrays.fill(faces, i * 6, i * 6 + 6, (byte) 0);
        surface[i] = light[i] = produce[i] = demand[i] = plants[i] = depth[i] = 0;
        sat[i] = (float) saturation(15, 0);
        temperature[i] = 15;
        river[i] = 0;
        for (int j = 0; j < 3; j++) ions[j][i] = backgroundIon(j, 0);
        transfer[i] = 1;
        last[i] = censusAt[i] = now;
        // (carbon: today's surface sea water until the census says better)
        System.arraycopy(DEFAULT_CONSTANTS, 0, carb, i * Carbonate.CONSTANTS, Carbonate.CONSTANTS);
        dic[i] = bgDic[i] = DEFAULT_DIC;
        alk[i] = bgAlk[i] = Carbonate.SEA_ALKALINITY;
        co2Sat[i] = DEFAULT_CONSTANTS[Carbonate.K0] * Carbonate.MODERN_CO2;
        caco3[i] = 0;
        metres[i] = vent[i] = acid[i] = carbFloor[i] = calcif[i] = cAir[i] = cLife[i] = cRock[i] = cVent[i] = 0;
        return i;
    }

    private void release(int i) {
        if ((flags[i] & AWAKE) != 0) awakeCount--;
        index.remove(key[i]);
        flags[i] = 0;
        free.add(i);
        size--;
    }

    /** Copies a census into a slot; true if it changed what the cell does enough to matter. */
    private boolean apply(int i, Census c) {
        boolean changed = (flags[i] & NEEDS_CENSUS) != 0 || volume[i] != c.volume
                || Math.abs(produce[i] - c.produce) > 0.05 * Math.max(1, produce[i]) || Math.abs(demand[i] - c.demand) > 0.05 * Math.max(1, demand[i])
                || Math.abs(surface[i] - c.surface) > 0.5 || Math.abs(light[i] - c.light) > 0.05;
        for (int d = 0; d < 6; d++) {
            if (faces[i * 6 + d] != c.faces[d]) changed = true;
            faces[i * 6 + d] = (byte) c.faces[d];
        }
        volume[i] = c.volume;
        floor[i] = c.floor;
        surface[i] = (float) c.surface;
        light[i] = (float) c.light;
        produce[i] = (float) c.produce;
        demand[i] = (float) c.demand;
        plants[i] = (float) c.plants;
        depth[i] = (float) c.depth;
        river[i] = c.salinity < 5 ? (float) c.flowing / Math.max(1, c.volume) : 0;

        temperature[i] = (float) c.temperature;
        sat[i] = (float) saturation(c.temperature, c.salinity);
        transfer[i] = (float) c.transfer;
        censusAt[i] = now;
        flags[i] &= ~NEEDS_CENSUS;
        // carbonate chemistry: the constants at its temperature, salinity and depth, the background, its sources
        double m = Double.isNaN(c.metres) ? c.depth * world.metresPerBlock() : c.metres;
        double surfaceAlk = Double.isNaN(c.alkalinity) ? c.salinity >= 5 ? Carbonate.SEA_ALKALINITY : Carbonate.FRESH_ALKALINITY : c.alkalinity;
        Carbonate.constants(c.temperature, c.salinity, m, constants);
        System.arraycopy(constants, 0, carb, i * Carbonate.CONSTANTS, Carbonate.CONSTANTS);
        Carbonate.background(constants, c.pco2, surfaceAlk, m, background);
        bgDic[i] = background[0];
        bgAlk[i] = background[1];
        co2Sat[i] = constants[Carbonate.K0] * c.pco2;
        metres[i] = (float) m;
        changed |= Math.abs(vent[i] - c.ventCo2) > 0.05 * Math.max(1, vent[i]) || Math.abs(carbFloor[i] - c.carbonateFloor) > 0.5
                || Math.abs(calcif[i] - c.calcifiers) > 0.25;
        vent[i] = (float) c.ventCo2;
        acid[i] = (float) c.ventAcid;
        carbFloor[i] = (float) c.carbonateFloor;
        calcif[i] = (float) c.calcifiers;
        if ((flags[i] & CARBON_UNSET) != 0) {
            // (a new cell, or one loaded from a save without carbon: background water)
            dic[i] = bgDic[i];
            alk[i] = bgAlk[i];
            flags[i] &= ~CARBON_UNSET;
        }
        return changed;
    }

    // ---------------------------------------------------------------- materialising

    /** Asks for a cell to be materialised (on a later tick, within the budget). */
    public void request(long k) {
        if (index.get(k) < 0) requested.add(k);
    }

    /** Materialises a cell now (from its census, at the background, plus anything pending); its slot or -1 (no water, unloaded, cap). */
    public int materialise(long k) {
        int i = index.get(k);
        if (i >= 0) return i;
        requested.remove(k);
        census.clear();
        if (!world.census(k, census) || census.volume <= 0) {
            discardPending(k);
            dropped++;
            return -1;
        }
        i = allocate(k);
        if (i < 0) {
            discardPending(k);
            return -1;
        }
        apply(i, census);
        double v = volume[i];
        o2[i] = Math.max(0, sat[i] + pendingO2.remove(k) / v);
        for (int j = 0; j < 3; j++) ions[j][i] = backgroundIon(j, depth[i]);
        food[i] = Math.max(0, profileFood(depth[i]) + pendingFood.remove(k) / v);
        dom[i] = Math.max(0, profileDom(depth[i]) + pendingDom.remove(k) / v);
        dic[i] = Math.max(1, dic[i] + pendingDic.remove(k) / v);
        alk[i] = Math.max(1, alk[i] + pendingAlk.remove(k) / v);
        caco3[i] = Math.max(0, pendingCaco3.remove(k));
        created++;
        wake(i);
        return i;
    }

    private void discardPending(long k) {
        pendingO2.remove(k);
        pendingFood.remove(k);
        pendingDom.remove(k);
        pendingDic.remove(k);
        pendingAlk.remove(k);
        pendingCaco3.remove(k);
    }

    private void wake(int i) {
        quiet[i] = 0;
        driftO2[i] = driftOrganic[i] = 0;
        if ((flags[i] & AWAKE) != 0) return;
        flags[i] |= AWAKE;
        last[i] = now;
        awakeCount++;
        enqueue(i);
    }

    private void enqueue(int i) {
        if ((flags[i] & QUEUED) != 0) return;
        flags[i] |= QUEUED;
        queue.enqueue(i);
    }

    /** The next queued slot (no longer queued). */
    private int dequeue() {
        int i = queue.dequeueInt();
        flags[i] &= ~QUEUED;
        return i;
    }

    /** Wakes a cell (if materialised), e.g. after a block in it changed; its blocks are counted again on its next update. */
    public void touch(long k, boolean recount) {
        int i = index.get(k);
        if (i < 0) return;
        if (recount) flags[i] |= NEEDS_CENSUS;
        wake(i);
    }

    /** A sleeping cell changed from outside: wakes once the change adds up. */
    private void nudge(int i, double dO2, double dOrganic) {
        if ((flags[i] & AWAKE) != 0) return;
        driftO2[i] += (float) Math.abs(dO2);
        driftOrganic[i] += (float) Math.abs(dOrganic);
        if (driftO2[i] > WAKE_O2 || driftOrganic[i] > WAKE_ORGANIC) wake(i);
    }

    // ---------------------------------------------------------------- ticking

    /** One tick at game time {@code time}. */
    public void tick(long time) {
        long start = System.nanoTime();
        now = time;
        // materialise what was asked for
        for (int k = 0; k < createBudget && !requested.isEmpty(); k++) {
            long c = requested.removeFirstLong();
            if (size >= cap) {
                refused++;
                discardPending(c);
                continue;
            }
            materialise(c);
        }
        // counts of the cells' blocks, round robin; sleeping cells back at the background are dropped
        censusLastTick = 0;
        int visits = Math.min(high, Math.max(64, high / 200));
        for (int v = 0; v < visits && high > 0; v++) {
            if (cursor >= high) cursor = 0;
            int i = cursor++;
            if ((flags[i] & LIVE) == 0) continue;
            boolean due = (flags[i] & NEEDS_CENSUS) != 0 || now - censusAt[i] >= CENSUS_INTERVAL;
            if (due && censusLastTick < censusBudget) {
                if (!world.loaded(key[i])) continue;
                censusLastTick++;
                census.clear();
                if (!world.census(key[i], census) || census.volume <= 0) {
                    if (census.volume <= 0 && world.loaded(key[i])) {
                        // no water left: dropped (once out of the update queue)
                        sleep(i);
                        flags[i] |= NEEDS_CENSUS;
                        if ((flags[i] & QUEUED) == 0) release(i);
                    }
                    continue;
                }
                if (apply(i, census)) wake(i);
            } else if ((flags[i] & (AWAKE | QUEUED)) == 0 && background(i)) {
                release(i);
            }
        }
        // updates: every awake cell about every INTERVAL ticks
        int n = Math.min(updateBudget, (awakeCount + INTERVAL - 1) / INTERVAL);
        updatedLastTick = 0;
        for (int k = 0; k < n && !queue.isEmpty(); k++) {
            int i = dequeue();
            if ((flags[i] & (AWAKE | LIVE)) != (AWAKE | LIVE)) continue;
            update(i);
            updatedLastTick++;
            if ((flags[i] & AWAKE) != 0) enqueue(i);
        }
        spent = System.nanoTime() - start;
        cost[costIndex++ % cost.length] = spent;
    }

    /** Asleep, nothing in it acts, and back at the background: dropped. */
    private boolean background(int i) {
        if ((flags[i] & NEEDS_CENSUS) != 0 || produce[i] != 0 || demand[i] != 0 || sediment[i] > 0.05 || plants[i] > 0) return false;
        double pf = profileFood(depth[i]), pd = profileDom(depth[i]);
        return Math.abs(o2[i] - sat[i]) < 0.5 * SPREAD_O2 * sat[i] && Math.abs(food[i] - pf) < 0.5 * (SPREAD_ABS + SPREAD_REL * pf)
                && Math.abs(dom[i] - pd) < 0.5 * (SPREAD_ABS + SPREAD_REL * pd)
                && Math.abs(dic[i] - bgDic[i]) < 0.5 * SPREAD_CARBON && Math.abs(alk[i] - bgAlk[i]) < 0.5 * SPREAD_CARBON
                && caco3[i] < 0.05 && vent[i] == 0 && calcif[i] == 0;
    }

    private void sleep(int i) {
        if ((flags[i] & AWAKE) == 0) return;
        flags[i] &= ~AWAKE;
        awakeCount--;
        driftO2[i] = driftOrganic[i] = 0;
    }

    /** Runs every awake cell forward by {@code ticks} (in updates of at most {@link #MAX_DT}), as if that much time had passed: for tests. */
    public void advance(long ticks) {
        advance(ticks, k -> true);
    }

    /**
     * {@link #advance(long)} for only the cells {@code only} accepts (the rest wait, untouched, for the ordinary tick):
     * so a test can run its own pools forward without running everyone else's water days ahead.
     */
    public void advance(long ticks, java.util.function.LongPredicate only) {
        long end = now + ticks;
        while (now < end) {
            now = Math.min(end, now + MAX_DT);
            for (int k = 0, n = queue.size(); k < n; k++) {
                int i = dequeue();
                if ((flags[i] & (AWAKE | LIVE)) != (AWAKE | LIVE)) continue;
                if (only.test(key[i])) update(i);
                if ((flags[i] & AWAKE) != 0) enqueue(i);
            }
            for (int k = 0, n = requested.size(); k < n; k++) {
                long c = requested.removeFirstLong();
                if (only.test(c)) materialise(c);
                else requested.add(c);
            }
        }
    }

    /** Cells overlapping a box of blocks (inclusive), for {@link #advance(long, java.util.function.LongPredicate)}. */
    public static java.util.function.LongPredicate cellsWithin(int x0, int y0, int z0, int x1, int y1, int z1) {
        int cx0 = Math.floorDiv(x0, CELL), cy0 = Math.floorDiv(y0, CELL), cz0 = Math.floorDiv(z0, CELL);
        int cx1 = Math.floorDiv(x1, CELL), cy1 = Math.floorDiv(y1, CELL), cz1 = Math.floorDiv(z1, CELL);
        return k -> cx(k) >= cx0 && cx(k) <= cx1 && cy(k) >= cy0 && cy(k) <= cy1 && cz(k) >= cz0 && cz(k) <= cz1;
    }

    private void update(int i) {
        long k = key[i];
        double dt = Math.clamp(now - last[i], 1, MAX_DT);
        last[i] = now;
        if (!world.loaded(k)) {
            sleep(i);
            return;
        }
        if ((flags[i] & NEEDS_CENSUS) != 0) {
            census.clear();
            if (!world.census(k, census) || census.volume <= 0) {
                sleep(i);
                return;
            }
            apply(i, census);
        }
        double r = dt * speed / DAY, v = volume[i], s = sat[i];
        double f = real(i), o0 = o2[i] * f, f0 = food[i] * f, d0 = dom[i] * f, c0 = dic[i] * f, a0 = alk[i] * f;
        double transport = 0;
        // ---- first, water the current brought in since the last update flows on (see below)
        if (Math.abs(excess[i]) > 1e-6) transport += relieve(i, v);
        // ---- mixing across faces
        for (int d = 0; d < 6; d++) {
            int area = faces[i * 6 + d];
            if (area == 0) continue;
            long nk = neighbour(k, d);
            // vertical mixing by the face's depth: wind-mixed above the mixed layer's floor, slow below it
            double mix = d == UP || d == DOWN ? depth[i] + (d == UP ? -CELL / 2.0 : CELL / 2.0) < MIXED_DEPTH ? MIX_SURFACE : MIX_DEEP : MIX_SIDEWAYS;
            double g = Math.min(0.25, mix * r * area / 16.0);
            int n = index.get(nk);
            if (n >= 0) {
                double vn = volume[n], vm = Math.min(Math.min(v, vn), Math.min(held(i), held(n))), fi = real(i), fn = real(n);
                double fo = g * vm * (o2[i] * fi - o2[n] * fn), ff = g * vm * (food[i] * fi - food[n] * fn), fd = g * vm * (dom[i] * fi - dom[n] * fn);
                double fc = g * vm * (dic[i] * fi - dic[n] * fn), fa = g * vm * (alk[i] * fi - alk[n] * fn);
                o2[i] -= fo / v;
                food[i] -= ff / v;
                dom[i] -= fd / v;
                dic[i] -= fc / v;
                alk[i] -= fa / v;
                o2[n] += fo / vn;
                food[n] += ff / vn;
                dom[n] += fd / vn;
                dic[n] += fc / vn;
                alk[n] += fa / vn;
                for (double[] pool : ions) {
                    double mass = g * vm * (pool[i] * fi - pool[n] * fn);
                    pool[i] -= mass / v;
                    pool[n] += mass / vn;
                }
                transport -= fo / v;
                nudge(n, (Math.abs(fo) + Math.abs(fc) / CARBON_PER_O2_WAKE) / vn, (Math.abs(ff) + Math.abs(fd)) / vn);
            } else {
                double nd = depth[i] + (d == UP ? -CELL : d == DOWN ? CELL : 0);
                double po = s, pf = profileFood(nd), pd = profileDom(nd), pc = backgroundDic(i, nd), pa = backgroundAlk(i, nd);
                double eo = g * (po - o2[i]);
                o2[i] += eo;
                food[i] += g * (pf - food[i]);
                dom[i] += g * (pd - dom[i]);
                dic[i] += g * (pc - dic[i]);
                alk[i] += g * (pa - alk[i]);
                for (int j = 0; j < 3; j++)
                    ions[j][i] += g * (backgroundIon(j, depth[i] + (d == DOWN ? CELL : d == UP ? -CELL : 0)) - ions[j][i]);
                transport += eo;
                imported += eo * v;
                if (differs(i, po, pf, pd) || differsCarbon(i, pc, pa)) request(nk);
            }
        }
        // ---- advection by the current (six faces, upwind)
        world.current(k, depth[i], now, velocity);
        // (a cell gives at most a quarter of the water it holds across each face in one update: explicit upwind
        // transport overshoots, and empties small cells into negative water, past that)
        double canGive = 0.25 * Math.max(0, v + excess[i]);
        for (int d = 0; d < 6; d++) {
            int area = faces[i * 6 + d];
            if (area == 0) continue;
            double u = d == UP ? velocity[1] : d == DOWN ? -velocity[1] : d == EAST ? velocity[0] : d == WEST ? -velocity[0] : d == SOUTH ? velocity[2] : -velocity[2];
            double frac = Math.min(0.3, Math.abs(u) * dt / CELL * area / 16.0);
            if (frac <= 0) continue;
            long nk = neighbour(k, d);
            int n = index.get(nk);
            if (u > 0) {
                // carried out: into the cell downstream, or away into the background
                double q = Math.min(frac * v, canGive), fi = real(i), ao = q * o2[i] * fi, af = q * food[i] * fi, ad = q * dom[i] * fi;
                double ac = q * dic[i] * fi, aa = q * alk[i] * fi;
                o2[i] -= ao / v;
                food[i] -= af / v;
                dom[i] -= ad / v;
                dic[i] -= ac / v;
                alk[i] -= aa / v;
                carry(i, n, q, fi);
                transport -= ao / v;
                excess[i] -= (float) q;
                if (n >= 0) {
                    double vn = volume[n];
                    o2[n] += ao / vn;
                    food[n] += af / vn;
                    dom[n] += ad / vn;
                    dic[n] += ac / vn;
                    alk[n] += aa / vn;
                    excess[n] += (float) q;
                    nudge(n, ao / vn, (af + ad) / vn);
                } else {
                    exported += ao;
                    if (differs(i, s, profileFood(depth[i]), profileDom(depth[i])) || differsCarbon(i, bgDic[i], bgAlk[i])) request(nk);
                }
            } else if (n < 0) {
                // background water carried in from upstream
                double eo = frac * s;
                o2[i] += eo;
                food[i] += frac * profileFood(depth[i]);
                dom[i] += frac * profileDom(depth[i]);
                dic[i] += frac * bgDic[i];
                alk[i] += frac * bgAlk[i];
                for (int j = 0; j < 3; j++) ions[j][i] += frac * backgroundIon(j, depth[i] + (d == DOWN ? CELL : d == UP ? -CELL : 0));
                excess[i] += (float) (frac * v);
                transport += eo;
                imported += eo * v;
            }
        }
        // ---- the current's water must go somewhere: what piled up (or ran short) flows to (or from) the open neighbours.
        // (The current field doesn't know the coasts, so flow into a wall would otherwise heap up there; this return
        // flow keeps a uniform field uniform while moving every amount between two cells, so nothing is created.)
        if (Math.abs(excess[i]) > 1e-6) transport += relieve(i, v);
        // ---- marine snow: food sinks, onto the floor here or into the cell below; background snow falls in from above
        double sinkFrac = Math.min(0.5, SINKING / CELL * r);
        double sunk = food[i] * sinkFrac * v;
        int down = faces[i * 6 + DOWN], fl = floor[i];
        if (sunk > 0 && down + fl > 0) {
            food[i] -= sunk / v;
            double toFloor = sunk * fl / (fl + down), toBelow = sunk - toFloor;
            sediment[i] += toFloor;
            if (toBelow > 0) {
                int n = index.get(neighbour(k, DOWN));
                if (n >= 0) {
                    food[n] += toBelow / volume[n];
                    nudge(n, 0, toBelow / volume[n]);
                } else {
                    exported += toBelow;
                }
            }
        }
        int up = faces[i * 6 + UP];
        if (up > 0 && index.get(neighbour(k, UP)) < 0) food[i] += profileFood(depth[i] - CELL) * sinkFrac * up * CELL / v;
        double produced = 0, consumed = 0, aeration = 0, anaerobic = 0, exchange = 0;
        if (processes) {
            double lim = o2[i] / (o2[i] + O2_HALF);
            // ---- the air: re-aeration (or degassing) at the open surface
            if (surface[i] > 0) {
                double rate = transfer[i] * surface[i] / v;
                exchange = 1 - Math.exp(-rate * r);
                aeration = (s - o2[i]) * exchange;
                o2[i] += aeration;
            }
            // ---- producers (net photosynthesis) and consumers (detritus, mould, sponges)
            double prod = produce[i] * r / v + added[i] / v, cons = demand[i] * lim * r / v;
            added[i] = 0;
            o2[i] += prod - cons;
            produced += prod;
            consumed += cons;
            // ---- the floor's organic matter rots: half respired, half to DOM (slower without oxygen)
            if (sediment[i] > 0) {
                double rot = sediment[i] * Math.min(1, SEDIMENT_DECAY * r * (0.2 + 0.8 * lim));
                sediment[i] -= rot;
                for (int j = 0; j < 3; j++) ions[j][i] += 0.5 * rot * QUOTA[j] / v;
                dom[i] += 0.5 * rot / v;
                double resp = 0.5 * rot * O2_PER_ENERGY * lim / v;
                o2[i] -= resp;
                consumed += resp;
                anaerobic += 0.5 * rot * O2_PER_ENERGY * (1 - lim) / v;
            }
            // ---- bacteria respire labile DOM (anaerobically, without oxygen, a tenth as fast)
            double tf = Math.pow(Q10, (temperature[i] - 20) / 10.0);
            double lab = Math.max(0, dom[i] - REFRACTORY);
            double resp = lab * Math.min(1, BACTERIA * tf * r * (0.1 + 0.9 * lim));
            dom[i] -= resp;
            for (int j = 0; j < 3; j++) ions[j][i] += resp * QUOTA[j];
            o2[i] -= resp * O2_PER_ENERGY * lim;
            consumed += resp * O2_PER_ENERGY * lim;
            anaerobic += resp * O2_PER_ENERGY * (1 - lim);
            // ---- plants take up labile DOM, which helps them spread
            if (plants[i] > 0) {
                lab = Math.max(0, dom[i] - REFRACTORY);
                double take = lab * Math.min(1, PLANT_UPTAKE * plants[i] / v * r);
                dom[i] -= take;
                fertility[i] += (float) (take * v);
                if (fertility[i] >= PER_SPREAD) {
                    int chances = (int) (fertility[i] / PER_SPREAD);
                    fertility[i] -= (float) (chances * PER_SPREAD);
                    fertiliseChances += chances;
                    world.fertilise(k, Math.min(4, chances));
                }
            }
            // ---- plankton: grows in the light (on labile DOM's nutrients, a bloom where there is plenty), dies into DOM
            double available = Double.POSITIVE_INFINITY;
            for (int j = 0; j < 3; j++) {
                double supply = river[i] * (j == 2 ? 3 : 1) + Math.max(0, velocity[1]) * 80;
                ions[j][i] += Math.min(1, r * supply) * Math.max(0, backgroundIon(j, 48) - ions[j][i]);
                available = Math.min(available, ions[j][i] / QUOTA[j]);
            }
            double lf = light[i];
            if (lf > 0) {
                lab = Math.max(0, dom[i] - REFRACTORY);
                double kk = PLANKTON_MAX * lf * (1 + BLOOM * lab / (lab + BLOOM_HALF));
                kk *= 1 + Math.min(0.6, Math.max(0, available - PLANKTON_MAX));
                if (food[i] < kk) {
                    double growth = Math.min(kk - food[i], PLANKTON_GROWTH * lf * Math.max(food[i], SEED) * (1 - food[i] / kk) * r);
                    growth = Math.min(available, growth * Math.min(1, available / 0.12));
                    for (int j = 0; j < 3; j++) ions[j][i] = Math.max(0, ions[j][i] - growth * QUOTA[j]);
                    food[i] += growth;
                    o2[i] += growth * O2_PER_ENERGY;
                    produced += growth * O2_PER_ENERGY;
                    dom[i] -= Math.min(lab, growth * NUTRIENT_SHARE);
                }
            }
            double dead = food[i] * Math.min(1, PLANKTON_MORTALITY * r);
            food[i] -= dead;
            dom[i] += dead;
            // Dead plankton returns its nutrients as bacteria consume its DOM.
            carbonate(i, r, dt, v, exchange, produced, consumed, anaerobic);
        }
        if (o2[i] < 0) o2[i] = 0;
        if (food[i] < 0) food[i] = 0;
        if (dom[i] < 0) dom[i] = 0;
        if (dic[i] < 1) dic[i] = 1;
        if (alk[i] < 1) alk[i] = 1;
        // ---- bookkeeping and sleep
        f = real(i);
        double o1 = o2[i] * f, f1 = food[i] * f, d1 = dom[i] * f, c1 = dic[i] * f, a1 = alk[i] * f;
        net[i] = (float) ((o1 - o0) / dt);
        gross[i] = (float) (produced / dt);
        used[i] = (float) (consumed / dt);
        aerated[i] = (float) (aeration / dt);
        moved[i] = (float) (transport / dt);
        addedRate[i] *= 0.5f;
        boolean settled = Math.abs(o1 - o0) < SETTLED_O2 * dt && Math.abs(f1 - f0) < SETTLED_ORGANIC * dt
                && Math.abs(d1 - d0) < SETTLED_ORGANIC * dt && Math.abs(c1 - c0) < SETTLED_CARBON * dt && Math.abs(a1 - a0) < SETTLED_CARBON * dt;
        if (!settled) quiet[i] = 0;
        else if (++quiet[i] >= SLEEP_AFTER) sleep(i);
    }

    /**
     * The carbonate system's sources and sinks over an update ({@code r} days; see {@link Carbonate}):
     * <ul>
     *     <li><b>life</b>: every gram of oxygen made fixes {@link Carbonate#C_PER_O2} mmol of carbon, every gram used
     *     respires as much; organic matter rotting without oxygen ({@code anaerobic}, g of oxygen it would have used)
     *     releases its carbon too, and in sea water with alkalinity (sulfate reduction: a bicarbonate for each carbon,
     *     why anoxic muds are alkaline);</li>
     *     <li><b>the air</b>: CO2 exchanges towards the air's at the same transfer velocity as oxygen ({@code exchange}
     *     is the share of the gap closed), but only the dissolved CO2 itself, about 1% of the DIC in sea water, so
     *     DIC takes about ten times longer to settle than oxygen (the Revelle factor);</li>
     *     <li><b>vents and lava</b>: CO2 and acid (sulfur dioxide, hydrogen chloride, hydrogen sulfide turned to
     *     sulfuric acid);</li>
     *     <li><b>carbonate</b>: dissolving from the floor and the loose carbonate on it where calcite is undersaturated,
     *     precipitating where lit mats and stromatolites grow in water supersaturated with aragonite: a mole of
     *     calcium carbonate is a mole of DIC and two of alkalinity.</li>
     * </ul>
     */
    private void carbonate(int i, double r, double dt, double v, double exchange, double produced, double consumed, double anaerobic) {
        int o = i * Carbonate.CONSTANTS;
        double k1 = carb[o + Carbonate.K1], k2 = carb[o + Carbonate.K2];
        // life
        double life = Carbonate.C_PER_O2 * (consumed - produced + anaerobic);
        dic[i] += life;
        if (carb[o + Carbonate.CALCIUM] > 0) alk[i] += Carbonate.C_PER_O2 * anaerobic;
        if (dic[i] < 1) dic[i] = 1;
        // the air
        double air = 0;
        if (exchange > 0) {
            double h = Carbonate.hydrogen(dic[i], alk[i], k1, k2);
            air = (co2Sat[i] - Carbonate.co2(dic[i], h, k1, k2)) * exchange;
            dic[i] = Math.max(1, dic[i] + air);
        }
        // vents and lava
        double vented = vent[i] * r;
        dic[i] += vented;
        alk[i] = Math.max(1, alk[i] - acid[i] * r);
        // carbonate dissolving or precipitating
        double rock = 0;
        if (carbFloor[i] > 0 || caco3[i] > 0 || calcif[i] > 0) {
            double h = Carbonate.hydrogen(dic[i], alk[i], k1, k2);
            double co3 = Carbonate.carbonateIon(dic[i], h, k1, k2) * 1e-6, ca = Carbonate.calcium(carb[o + Carbonate.CALCIUM], alk[i]);
            double omegaC = ca * co3 / carb[o + Carbonate.KSP_CALCITE], omegaA = ca * co3 / carb[o + Carbonate.KSP_ARAGONITE];
            if (omegaC < 1) {
                double under = 1 - Math.max(0, omegaC), attack = under * (1 + ACID_DISSOLUTION / DISSOLUTION * h);
                double loose = caco3[i] * Math.min(1, LOOSE_DISSOLUTION * attack * r);
                // (mmol a block: µmol/kg; at most 100 an update, so a strong attack doesn't overshoot saturation)
                rock = (DISSOLUTION * carbFloor[i] * attack * r + 1000 * loose) / v;
                if (rock > 100) {
                    loose *= 100 / rock;
                    rock = 100;
                }
                caco3[i] -= loose;
            } else if (omegaA > 1 && calcif[i] > 0) {
                double p = Math.min(0.05 * alk[i], PRECIPITATION * calcif[i] * Math.min(1, (omegaA - 1) / (PRECIPITATION_FULL - 1)) * r / v);
                caco3[i] += p * v / 1000;
                rock = -p;
            }
            dic[i] += rock;
            alk[i] += 2 * rock;
        }
        cLife[i] = (float) (life / dt);
        cAir[i] = (float) (air / dt);
        cRock[i] = (float) (rock / dt);
        cVent[i] = (float) (vented / dt);
    }

    /** Background DIC at another depth (blocks) beside cell {@code i}: its own, with the respired CO2 of that depth. */
    private double backgroundDic(int i, double atDepth) {
        double m = metres[i] + (atDepth - depth[i]) * world.metresPerBlock();
        return bgDic[i] + Carbonate.regenerated(m) - Carbonate.regenerated(metres[i]);
    }

    private double backgroundAlk(int i, double atDepth) {
        double m = metres[i] + (atDepth - depth[i]) * world.metresPerBlock();
        return bgAlk[i] + Carbonate.REGEN_ALK * (Carbonate.regenerated(m) - Carbonate.regenerated(metres[i]));
    }

    /** Whether a cell's carbon differs from background water's enough to materialise its neighbour. */
    private boolean differsCarbon(int i, double pc, double pa) {
        return Math.abs(dic[i] - pc) > SPREAD_CARBON || Math.abs(alk[i] - pa) > SPREAD_CARBON;
    }

    /** A cell's true concentrations over its stored ones: it holds {@code excess} more water than its volume until relieved. */
    private double real(int i) {
        double e = excess[i];
        return e == 0 ? 1 : volume[i] / held(i);
    }

    /**
     * The water a cell holds (blocks): its volume and its excess, but never under a quarter of its volume (transport
     * keeps a cell from giving more than it holds, so this floor only guards against concentrations blowing up).
     */
    private double held(int i) {
        return Math.max(Math.max(1.0, 0.25 * volume[i]), volume[i] + excess[i]);
    }

    /** Sends a cell's excess water (or draws its shortfall) across its open faces, by area; returns its oxygen change (mg/L). */
    private double relieve(int i, double v) {
        long k = key[i];
        int total = 0;
        for (int d = 0; d < 6; d++) total += faces[i * 6 + d];
        double e = excess[i], before = o2[i], fi = real(i);
        // the true concentrations, which every share sent goes at
        double co = o2[i] * fi, cf = food[i] * fi, cd = dom[i] * fi, cc = dic[i] * fi, ca = alk[i] * fi;
        excess[i] = 0;
        if (total == 0) return 0;
        for (int d = 0; d < 6; d++) {
            int area = faces[i * 6 + d];
            if (area == 0) continue;
            double w = e * area / total;
            int n = index.get(neighbour(k, d));
            if (n >= 0) {
                double vn = volume[n];
                if (w > 0) {
                    double ao = w * co, af = w * cf, ad = w * cd, ac = w * cc, aa = w * ca;
                    o2[i] -= ao / v;
                    food[i] -= af / v;
                    dom[i] -= ad / v;
                    dic[i] -= ac / v;
                    alk[i] -= aa / v;
                    carry(i, n, w, fi);
                    o2[n] += ao / vn;
                    food[n] += af / vn;
                    dom[n] += ad / vn;
                    dic[n] += ac / vn;
                    alk[n] += aa / vn;
                    nudge(n, ao / vn, (af + ad) / vn);
                    excess[n] += (float) w;
                } else {
                    // drawn from the neighbour: at most half of what it holds (the rest of the shortfall stays here, for later)
                    double take = Math.min(-w, 0.5 * Math.max(0, vn + excess[n])), fn = real(n);
                    double ao = take * o2[n] * fn, af = take * food[n] * fn, ad = take * dom[n] * fn, ac = take * dic[n] * fn, aa = take * alk[n] * fn;
                    o2[n] -= ao / vn;
                    food[n] -= af / vn;
                    dom[n] -= ad / vn;
                    dic[n] -= ac / vn;
                    alk[n] -= aa / vn;
                    carry(n, i, take, fn);
                    o2[i] += ao / v;
                    food[i] += af / v;
                    dom[i] += ad / v;
                    dic[i] += ac / v;
                    alk[i] += aa / v;
                    nudge(n, ao / vn, (af + ad) / vn);
                    excess[n] -= (float) take;
                    excess[i] += (float) (w + take);
                }
            } else {
                double nd = depth[i] + (d == UP ? -CELL : d == DOWN ? CELL : 0);
                if (w > 0) {
                    exported += w * co;
                    o2[i] -= w * co / v;
                    food[i] -= w * cf / v;
                    dom[i] -= w * cd / v;
                    dic[i] -= w * cc / v;
                    alk[i] -= w * ca / v;
                    carry(i, -1, w, fi);
                } else {
                    imported += -w * sat[i];
                    o2[i] += -w * sat[i] / v;
                    food[i] += -w * profileFood(nd) / v;
                    dom[i] += -w * profileDom(nd) / v;
                    dic[i] += -w * backgroundDic(i, nd) / v;
                    alk[i] += -w * backgroundAlk(i, nd) / v;
                    for (int j = 0; j < 3; j++) ions[j][i] += -w * backgroundIon(j, nd) / v;
                }
            }
        }
        return o2[i] - before;
    }

    /** Whether a cell differs from background water enough to materialise its neighbour. */
    private boolean differs(int i, double po, double pf, double pd) {
        return Math.abs(o2[i] - po) > SPREAD_O2 * po || Math.abs(food[i] - pf) > SPREAD_ABS + SPREAD_REL * pf
                || Math.abs(dom[i] - pd) > SPREAD_ABS + SPREAD_REL * pd;
    }

    // ---------------------------------------------------------------- the API (cells by key; depth only matters for background cells)

    /** Whether a cell is materialised. */
    public boolean has(long k) {
        return index.get(k) >= 0;
    }

    /** Oxygen as a share of saturation (background water: 1). */
    public double oxygen(long k) {
        int i = index.get(k);
        return i < 0 ? 1 : o2[i] * real(i) / sat[i];
    }

    /** Oxygen (mg/L; background: NaN, saturated at its own temperature). */
    public double oxygenMgL(long k) {
        int i = index.get(k);
        return i < 0 ? Double.NaN : o2[i] * real(i);
    }

    /** Saturation (mg/L; background: NaN). */
    public double saturationOf(long k) {
        int i = index.get(k);
        return i < 0 ? Double.NaN : sat[i];
    }

    public double food(long k, double depth) {
        int i = index.get(k);
        return i < 0 ? profileFood(depth) : food[i] * real(i);
    }

    public double dom(long k, double depth) {
        int i = index.get(k);
        return i < 0 ? profileDom(depth) : dom[i] * real(i);
    }

    /** Labile DOM (what can be eaten: DOM above the refractory background). */
    public double labile(long k, double depth) {
        return Math.max(0, dom(k, depth) - REFRACTORY);
    }

    public double sediment(long k) {
        int i = index.get(k);
        return i < 0 ? 0 : sediment[i];
    }

    /**
     * Takes up to {@code demand} g of oxygen; returns what it got (all of it from background water, which is then
     * materialised so the take shows).
     */
    public double breathe(long k, double demand) {
        if (!(demand > 0)) return 0;
        int i = index.get(k);
        if (i < 0) {
            pend(pendingO2, k, -demand);
            pend(pendingDic, k, demand * Carbonate.C_PER_O2);
            return demand;
        }
        double v = volume[i], got = Math.min(demand, o2[i] * v);
        o2[i] -= got / v;
        if (o2[i] < 0) o2[i] = 0;
        dic[i] += got * Carbonate.C_PER_O2 / v; // (the CO2 it breathes out)
        disturbed(i, got / v, 0);
        return got;
    }

    /** Filters {@code water} blocks of water with an efficiency (0..1): removes and returns the food caught. */
    public double filter(long k, double depth, double water, double efficiency) {
        if (!(water > 0) || !(efficiency > 0)) return 0;
        double e = Math.min(1, efficiency);
        int i = index.get(k);
        if (i < 0) {
            double got = profileFood(depth) * Math.min(water, CELL * CELL * CELL) * e;
            pend(pendingFood, k, -got);
            return got;
        }
        double v = volume[i], got = food[i] * Math.min(water, v) * e;
        food[i] -= got / v;
        disturbed(i, 0, got / v);
        return got;
    }

    /** Takes up to {@code demand} energy units of labile DOM; returns what it got. */
    public double absorb(long k, double depth, double demand) {
        if (!(demand > 0)) return 0;
        int i = index.get(k);
        if (i < 0) {
            double got = Math.min(demand, Math.max(0, profileDom(depth) - REFRACTORY) * CELL * CELL * CELL);
            if (got > 0) pend(pendingDom, k, -got);
            return got;
        }
        double v = volume[i], got = Math.min(demand, Math.max(0, dom[i] - REFRACTORY) * v);
        dom[i] -= got / v;
        disturbed(i, 0, got / v);
        return got;
    }

    /** Adds DOM (energy units). */
    public void addDom(long k, double amount) {
        if (!(amount > 0)) return;
        int i = index.get(k);
        if (i < 0) {
            pend(pendingDom, k, amount);
            return;
        }
        dom[i] += amount / volume[i];
        disturbed(i, 0, amount / volume[i]);
    }

    /** Adds suspended food (energy units). */
    public void addFood(long k, double amount) {
        if (!(amount > 0)) return;
        int i = index.get(k);
        if (i < 0) {
            pend(pendingFood, k, amount);
            return;
        }
        food[i] += amount / volume[i];
        disturbed(i, 0, amount / volume[i]);
    }

    /** Adds oxygen (g), e.g. from a producer outside the census; counted into the cell's production rate. */
    public void addO2(long k, double grams) {
        if (!(grams > 0)) return;
        int i = index.get(k);
        if (i < 0) {
            pend(pendingO2, k, grams);
            return;
        }
        added[i] += (float) grams;
        addedRate[i] += (float) grams / INTERVAL;
        disturbed(i, grams / volume[i], 0);
    }

    // ---- carbonate chemistry (3 December 2026)

    /**
     * A materialised cell's carbonate chemistry into {@code out} ({@link Carbonate#STATE} values: pH, Ω of calcite and
     * aragonite, pCO2 in µatm); false (and nothing written) for background water.
     */
    public boolean carbonate(long k, double[] out) {
        int i = index.get(k);
        if (i < 0) return false;
        double f = real(i);
        int o = i * Carbonate.CONSTANTS;
        System.arraycopy(carb, o, constants, 0, Carbonate.CONSTANTS);
        Carbonate.state(dic[i] * f, alk[i] * f, constants, out);
        return true;
    }

    /** DIC and carbonate alkalinity (µmol/kg; background: NaN). */
    public double dic(long k) {
        int i = index.get(k);
        return i < 0 ? Double.NaN : dic[i] * real(i);
    }

    public double alkalinity(long k) {
        int i = index.get(k);
        return i < 0 ? Double.NaN : alk[i] * real(i);
    }

    /** Calcium carbonate lying loose on a cell's floor (mol; shells, precipitate). */
    public double looseCarbonate(long k) {
        int i = index.get(k);
        return i < 0 ? 0 : caco3[i];
    }

    /**
     * Calcium carbonate dissolved into the water (mol: a shell dissolving), or taken from it if negative (a shell
     * growing; at most a tenth of the cell's alkalinity at a time): a mole of DIC and two of alkalinity per mole.
     */
    public void addCarbonate(long k, double mol) {
        if (!(mol != 0) || !Double.isFinite(mol)) return;
        int i = index.get(k);
        if (i < 0) {
            pend(pendingDic, k, 1000 * mol);
            pend(pendingAlk, k, 2000 * mol);
            return;
        }
        double v = volume[i], d = 1000 * mol / v;
        if (d < 0) d = Math.max(d, -0.05 * alk[i]);
        dic[i] = Math.max(1, dic[i] + d);
        alk[i] = Math.max(1, alk[i] + 2 * d);
        disturbed(i, Math.abs(d) / CARBON_PER_O2_WAKE, 0);
    }

    /** Calcium carbonate laid on a cell's floor (mol: shells of the dead), kept while the water is saturated. */
    public void addLooseCarbonate(long k, double mol) {
        if (!(mol > 0)) return;
        int i = index.get(k);
        if (i < 0) {
            pend(pendingCaco3, k, mol);
            return;
        }
        caco3[i] += mol;
        disturbed(i, 0, 0);
        if ((flags[i] & AWAKE) == 0) wake(i);
    }

    /** A cell's last DIC budget (µmol/kg a tick): {the air, life, carbonate dissolved less precipitated, vents}; null for background. */
    public double[] carbonBudget(long k) {
        int i = index.get(k);
        return i < 0 ? null : new double[]{cAir[i], cLife[i], cRock[i], cVent[i]};
    }

    /** A cell's carbonate sources from its census: {vent CO2, acid (µmol/kg a day), carbonate floor, lit calcifiers (blocks), metres}; null for background. */
    public double[] carbonSources(long k) {
        int i = index.get(k);
        return i < 0 ? null : new double[]{vent[i], acid[i], carbFloor[i], calcif[i], metres[i]};
    }

    private void pend(Long2DoubleOpenHashMap pending, long k, double amount) {
        if (requested.size() > 100_000) return; // flooded: forget
        pending.addTo(k, amount);
        requested.add(k);
    }

    /** The API changed a cell: a sleeping one wakes once the changes add up. */
    private void disturbed(int i, double dO2, double dOrganic) {
        if ((flags[i] & AWAKE) != 0) return;
        nudge(i, dO2, dOrganic);
    }

    // ---------------------------------------------------------------- inspection

    /** The producers' net oxygen production in a cell, from its census plus what was added (g a tick; 0 for background). */
    public double production(long k) {
        int i = index.get(k);
        return i < 0 ? 0 : produce[i] * speed / DAY + addedRate[i];
    }

    /** A cell's last oxygen budget (mg/L a tick): {net, producers and plankton, consumers and respiration, the air, transport}; null for background. */
    public double[] budget(long k) {
        int i = index.get(k);
        return i < 0 ? null : new double[]{net[i], gross[i], used[i], aerated[i], moved[i]};
    }

    /** A cell's census as last seen: {volume, surface, light, produce g/day, demand g/day, plants, floor, depth, temperature, saturation, transfer}. */
    public double[] describe(long k) {
        int i = index.get(k);
        return i < 0 ? null : new double[]{volume[i], surface[i], light[i], produce[i], demand[i], plants[i], floor[i], depth[i], temperature[i], sat[i], transfer[i]};
    }

    public boolean awake(long k) {
        int i = index.get(k);
        return i >= 0 && (flags[i] & AWAKE) != 0;
    }

    public int size() {
        return size;
    }

    public int awakeCount() {
        return awakeCount;
    }

    public int cap() {
        return cap;
    }

    public int requestedCount() {
        return requested.size();
    }

    public int updatedLastTick() {
        return updatedLastTick;
    }

    public int censusLastTick() {
        return censusLastTick;
    }

    public long spentNanos() {
        return spent;
    }

    /** Mean and worst tick cost over the last 100 ticks (ms). */
    public double[] cost() {
        int n = Math.min(costIndex, cost.length);
        long sum = 0, worst = 0;
        for (int k = 0; k < n; k++) {
            sum += cost[k];
            worst = Math.max(worst, cost[k]);
        }
        return new double[]{n == 0 ? 0 : sum / 1e6 / n, worst / 1e6};
    }

    /** {cells created, requests dropped (no water or unloaded), refused at the cap, oxygen carried out (g), oxygen brought in (g), spreading chances given}. */
    public double[] counters() {
        return new double[]{created, dropped, refused, exported, imported, fertiliseChances};
    }

    /** Totals over materialised cells: {oxygen g, food units, DOM units, sediment units, water blocks, DIC mmol, alkalinity mmol, loose carbonate mol}. */
    public double[] totals() {
        double to = 0, tf = 0, td = 0, ts = 0, tv = 0, tc = 0, ta = 0, tl = 0;
        for (int i = 0; i < high; i++) {
            if ((flags[i] & LIVE) == 0) continue;
            double v = volume[i];
            to += o2[i] * v;
            tf += food[i] * v;
            td += dom[i] * v;
            ts += sediment[i];
            tv += v;
            tc += dic[i] * v;
            ta += alk[i] * v;
            tl += caco3[i];
        }
        return new double[]{to, tf, td, ts, tv, tc, ta, tl};
    }

    // ---------------------------------------------------------------- saving

    /** The state to save: {keys}, and per cell {o2, food, dom, sediment} (census is counted again after loading). */
    public long[] savedKeys() {
        long[] out = new long[size];
        int n = 0;
        for (int i = 0; i < high; i++) if ((flags[i] & LIVE) != 0) out[n++] = key[i];
        return out;
    }

    /** Values saved per cell: oxygen, food, DOM, sediment, then (since water format 2) DIC, alkalinity, loose carbonate. */
    public static final int SAVED = 10;

    public float[] savedValues() {
        float[] out = new float[size * SAVED];
        int n = 0;
        for (int i = 0; i < high; i++) {
            if ((flags[i] & LIVE) == 0) continue;
            out[n++] = (float) o2[i];
            out[n++] = (float) food[i];
            out[n++] = (float) dom[i];
            out[n++] = (float) sediment[i];
            out[n++] = (float) dic[i];
            out[n++] = (float) alk[i];
            out[n++] = (float) caco3[i];
            for (int j = 0; j < 3; j++) out[n++] = (float) Math.max(0, ions[j][i]);
        }
        return out;
    }

    /** Restores saved cells: asleep, their blocks counted again before they next update. */
    public void load(long[] keys, float[] values) {
        load(keys, values, SAVED);
    }

    /**
     * Restores saved cells with {@code stride} values each: 4 (water format 1: no carbon, which the census then sets
     * to the background) or {@link #SAVED}.
     */
    public void load(long[] keys, float[] values, int stride) {
        for (int c = 0; c < keys.length && c * stride + stride - 1 < values.length; c++) {
            if (index.get(keys[c]) >= 0) continue;
            int i = allocate(keys[c]);
            if (i < 0) break;
            int at = c * stride;
            o2[i] = values[at];
            food[i] = values[at + 1];
            dom[i] = values[at + 2];
            sediment[i] = values[at + 3];
            if (stride >= SAVED) for (int j = 0; j < 3; j++) ions[j][i] = values[at + 7 + j];
            if (stride >= 7 && values[at + 4] > 0 && values[at + 5] > 0) {
                dic[i] = values[at + 4];
                alk[i] = values[at + 5];
                caco3[i] = Math.max(0, values[at + 6]);
                flags[i] &= ~CARBON_UNSET;
            }
            // saturation unknown until counted: keep the share of saturation meaningful meanwhile
            sat[i] = (float) Math.max(sat[i], o2[i]);
        }
    }

    /** Drops every cell. */
    public void clear() {
        index.clear();
        free.clear();
        queue.clear();
        requested.clear();
        pendingO2.clear();
        pendingFood.clear();
        pendingDom.clear();
        pendingDic.clear();
        pendingAlk.clear();
        pendingCaco3.clear();
        Arrays.fill(flags, (byte) 0);
        size = high = awakeCount = cursor = 0;
    }

    /** For tests: sets a materialised cell's contents (mg/L, units per block). */
    void set(long k, double o2, double food, double dom) {
        int i = index.get(k);
        this.o2[i] = o2;
        this.food[i] = food;
        this.dom[i] = dom;
        wake(i);
    }

    /** For tests: sets a materialised cell's DIC and alkalinity (µmol/kg). */
    void setCarbon(long k, double dic, double alk) {
        int i = index.get(k);
        this.dic[i] = dic;
        this.alk[i] = alk;
        flags[i] &= ~CARBON_UNSET;
        wake(i);
    }

    /** For tests: every materialised key. */
    LongIterator keys() {
        return index.keySet().iterator();
    }
}
