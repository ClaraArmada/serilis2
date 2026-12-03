package net.github.claraworlddom.serilis.common.world;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;

import java.util.ArrayList;
import java.util.List;

/**
 * Heat flowing between blocks (pure: the world is reached through {@link Surroundings} and {@link Listener}; cells are
 * keyed by {@link #key}).
 * <ul>
 *     <li><b>Members</b> carry their own heat: the temperature test's conductors and molten rock. Everything else is a
 *     reservoir at a temperature the world gives it: air and water from the climate, rock from the geothermal
 *     gradient, lava and magma as hot sources, heaters (+100 °C) and coolers (-100 °C); insulators pass nothing.</li>
 *     <li><b>Exchange</b> happens only across faces: {@link #EXCHANGE} x the harmonic mean of the two materials'
 *     conductivities, per tick and degree of difference. There is no other loss or decay.</li>
 *     <li><b>Conservation</b>: each face's flow is computed once and applied to both sides (a sleeping neighbour too),
 *     in double precision, so a closed, insulated group keeps its total heat to rounding.</li>
 *     <li><b>Stability</b>: a step is a weighted average of the neighbours' temperatures as long as each member's
 *     summed conductance stays under its heat capacity; when it wouldn't (strong exchange), the tick is cut into
 *     sub-steps, so temperatures never overshoot or oscillate.</li>
 *     <li><b>Melt</b> holds heat as enthalpy: between solidus and liquidus it releases latent heat as it crystallises,
 *     so cooling melt lingers there. Below the solidus it becomes rock, chosen by composition and how fast it was
 *     cooling ({@link #product}).</li>
 *     <li><b>Sparse</b>: members whose temperature has stopped changing sleep and cost nothing until a neighbour wakes
 *     them; at most a budget of members is updated a tick.</li>
 * </ul>
 */
public final class HeatSolver {
    /** What is at a cell: a member (own heat), a fixed temperature (heater, cooler, environment), or nothing (insulator, unloaded). */
    public enum Kind {
        CONDUCTOR(true, 1), MELT(true, 0.067),
        HEATER(false, 1), COOLER(false, 1), INSULATOR(false, 0),
        AIR(false, 2e-4), WATER(false, 0.0175), ROCK(false, 6.7e-6), LAVA(false, 0.067), MAGMA(false, 0.01),
        /** Not loaded: passes nothing and is asked about again later. */
        UNLOADED(false, 0);

        public final boolean member;
        /** Relative conductivity (the conductor is 1). */
        public final double conductivity;

        Kind(boolean member, double conductivity) {
            this.member = member;
            this.conductivity = conductivity;
        }
    }

    /** A cell as the world describes it: its kind, its temperature (fixed, or a member's to start with), a melt's composition. */
    public record Cell(Kind kind, float temperature, int composition) {
        public static Cell of(Kind kind, float temperature) {
            return new Cell(kind, temperature, 0);
        }
    }

    public interface Surroundings {
        /** The cell at a key ({@link HeatSolver#key}); asked once, until invalidated. */
        Cell describe(long key);
    }

    public interface Listener {
        /** A member's temperature after a step (the world updates what shows it). */
        default void updated(long key, Kind kind, double temperature) {
        }

        /** Melt cooled below its solidus: the world turns it into this rock. */
        default void solidified(long key, MagmaComposition composition, Product product, boolean wet) {
        }
    }

    /** What solidified melt becomes. */
    public enum Product {
        /** Quenched silicic melt. */
        OBSIDIAN,
        /** Quenched mafic or intermediate melt in air: glassy basalt (tachylite). */
        GLASSY,
        /** Quenched mafic or intermediate melt under water: pillow basalt. */
        PILLOW,
        /** Moderate cooling: fine-grained volcanic rock. */
        EXTRUSIVE,
        /** Slow cooling, buried: coarse-grained plutonic rock. */
        INTRUSIVE,
        /** Quenched while advancing into water: shattered glass (see {@link MeltWater}; never chosen by {@link #product}). */
        HYALOCLASTITE
    }

    /** Conductance scale: a face between two conductors passes this share of their difference a tick. */
    public static final double EXCHANGE = 0.15;
    /** Latent heat of crystallisation, as degrees of the melt's own heat capacity (basalt: ~400 kJ/kg over ~1.2 kJ/kg K). */
    public static final double LATENT = 300;
    /** A member whose temperature changes less than this a tick goes to sleep. */
    public static final double SETTLED = 1e-6;
    /** Cooling rates (°C/tick, averaged) separating glass from fine-grained rock, and fine from coarse. */
    public static final double QUENCH_RATE = 0.5, SLOW_RATE = 0.02;
    /** The most a member's summed conductance may be per sub-step, as a share of its heat capacity. */
    static final double STABLE = 0.9;

    /** The six face neighbours, as {dx, dy, dz}. */
    private static final int[][] OFFSETS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** A cell's key: x and z in 25 bits each (±16 million blocks), y in 14 (±8192: Serilis worlds are taller than vanilla's). */
    public static long key(int x, int y, int z) {
        return ((long) x & 0x1FFFFFF) << 39 | ((long) z & 0x1FFFFFF) << 14 | (y & 0x3FFF);
    }

    public static int x(long key) {
        return (int) (key >> 39);
    }

    public static int y(long key) {
        return (int) (key << 50 >> 50);
    }

    public static int z(long key) {
        return (int) (key << 25 >> 39);
    }

    private final Surroundings world;
    private final Listener listener;
    private final double exchange;
    private final int budget;
    /** Cached kinds (ordinal + 1; 0 unknown), fixed temperatures, members' heat (enthalpy), melts' composition and cooling rate. */
    private final Long2ByteOpenHashMap kind = new Long2ByteOpenHashMap();
    private final Long2FloatOpenHashMap fixed = new Long2FloatOpenHashMap();
    private final Long2DoubleOpenHashMap heat = new Long2DoubleOpenHashMap();
    private final Long2ByteOpenHashMap composition = new Long2ByteOpenHashMap();
    private final Long2FloatOpenHashMap rate = new Long2FloatOpenHashMap();
    private LongOpenHashSet active = new LongOpenHashSet(), next = new LongOpenHashSet();
    private final LongArrayList batch = new LongArrayList();
    private final LongOpenHashSet inBatch = new LongOpenHashSet();
    private final Long2DoubleOpenHashMap delta = new Long2DoubleOpenHashMap(), before = new Long2DoubleOpenHashMap();
    private int updated, substeps;
    private long spent;

    public HeatSolver(Surroundings world, Listener listener) {
        this(world, listener, EXCHANGE, 50_000);
    }

    /** With another conductance scale (tests of stability) and budget (members a tick). */
    public HeatSolver(Surroundings world, Listener listener, double exchange, int budget) {
        this.world = world;
        this.listener = listener;
        this.exchange = exchange;
        this.budget = budget;
    }

    static long neighbour(long key, int[] o) {
        return key(x(key) + o[0], y(key) + o[1], z(key) + o[2]);
    }

    // ---------------------------------------------------------------- cells

    public Kind kindAt(long key) {
        byte k = kind.get(key);
        if (k != 0) return Kind.values()[k - 1];
        Cell c = world.describe(key);
        if (c == null || c.kind() == Kind.UNLOADED) return Kind.UNLOADED; // not cached: asked again once loaded
        kind.put(key, (byte) (c.kind().ordinal() + 1));
        if (c.kind().member) {
            if (c.kind() == Kind.MELT) composition.put(key, (byte) c.composition());
            if (!heat.containsKey(key)) heat.put(key, enthalpy(c.kind(), key, c.temperature()));
        } else {
            fixed.put(key, c.temperature());
            heat.remove(key);
        }
        return c.kind();
    }

    private MagmaComposition meltOf(long key) {
        return MagmaComposition.values()[composition.get(key)];
    }

    /** A member's enthalpy at a temperature (heat capacity 1 a block; melt adds its latent heat as it melts). */
    double enthalpy(Kind k, long key, double t) {
        if (k != Kind.MELT) return t;
        MagmaComposition c = meltOf(key);
        double molten = Math.clamp((t - c.solidus) / (c.liquidus - c.solidus), 0, 1);
        return t + LATENT * molten;
    }

    /** A member's temperature from its enthalpy. */
    double temperatureOf(Kind k, long key, double h) {
        if (k != Kind.MELT) return h;
        MagmaComposition c = meltOf(key);
        if (h <= c.solidus) return h;
        if (h >= c.liquidus + LATENT) return h - LATENT;
        return c.solidus + (h - c.solidus) / (1 + LATENT / (c.liquidus - c.solidus));
    }

    /** The temperature at a cell: a member's own, or a fixed one (NaN for insulators and unloaded cells). */
    public double temperature(long key) {
        Kind k = kindAt(key);
        if (k.member) return temperatureOf(k, key, heat.get(key));
        if (k == Kind.INSULATOR || k == Kind.UNLOADED) return Double.NaN;
        return fixed.get(key);
    }

    /** Heat held by a member (enthalpy; NaN if not a member). */
    public double heat(long key) {
        return kindAt(key).member ? heat.get(key) : Double.NaN;
    }

    /** Share of a melt still molten (0..1), NaN if not melt. */
    public double molten(long key) {
        if (kindAt(key) != Kind.MELT) return Double.NaN;
        MagmaComposition c = meltOf(key);
        return Math.clamp((temperature(key) - c.solidus) / (c.liquidus - c.solidus), 0, 1);
    }

    /** A melt's recent cooling rate (°C/tick). */
    public double coolingRate(long key) {
        return rate.get(key);
    }

    public boolean awake(long key) {
        return active.contains(key);
    }

    /** Conductance of the face between two kinds (per tick and degree). */
    double conductance(Kind a, Kind b) {
        double ka = a.conductivity, kb = b.conductivity;
        return ka <= 0 || kb <= 0 ? 0 : exchange * 2 * ka * kb / (ka + kb);
    }

    /** Conductance of the face between two cells. */
    public double faceConductance(long a, long b) {
        return conductance(kindAt(a), kindAt(b));
    }

    /** Net heat flowing into a cell per tick (degrees of a block's heat capacity), from its six faces. */
    public double netFlow(long key) {
        Kind k = kindAt(key);
        double t = temperature(key);
        if (Double.isNaN(t)) return 0;
        double flow = 0;
        for (int[] o : OFFSETS) {
            long n = neighbour(key, o);
            Kind kn = kindAt(n);
            double g = conductance(k, kn);
            if (g > 0) flow += g * (temperature(n) - t);
        }
        return flow;
    }

    /** Total heat of these members (for conservation checks). */
    public double totalHeat(Iterable<Long> keys) {
        double sum = 0;
        for (long key : keys) if (kindAt(key).member) sum += heat.get(key);
        return sum;
    }

    // ---------------------------------------------------------------- changes

    /** Wakes a cell and its neighbours. */
    public void wake(long key) {
        active.add(key);
        for (int[] o : OFFSETS) active.add(neighbour(key, o));
    }

    /** Something changed at a cell: asked about again (a member of the same kind keeps its heat); it and its neighbours wake. */
    public void invalidate(long key) {
        kind.remove(key);
        fixed.remove(key);
        wake(key);
    }

    /** A member placed with a known temperature (a new conductor, melt that flowed in). */
    public void place(long key, Kind k, double t, int meltComposition) {
        kind.put(key, (byte) (k.ordinal() + 1));
        if (k == Kind.MELT) composition.put(key, (byte) meltComposition);
        heat.put(key, enthalpy(k, key, t));
        rate.remove(key);
        wake(key);
    }

    /** A member gone (broken, replaced, flowed away). */
    public void removed(long key) {
        heat.remove(key);
        composition.remove(key);
        rate.remove(key);
        invalidate(key);
    }

    /** Forgets fixed cells no member touches (bounds the cache). */
    public void trim() {
        if (kind.size() < 400_000) return;
        LongArrayList drop = new LongArrayList();
        for (var e : kind.long2ByteEntrySet()) if (!Kind.values()[e.getByteValue() - 1].member) drop.add(e.getLongKey());
        for (long key : drop) {
            kind.remove(key);
            fixed.remove(key);
        }
    }

    public int active() {
        return active.size();
    }

    public int updated() {
        return updated;
    }

    public int substeps() {
        return substeps;
    }

    public long spentNanos() {
        return spent;
    }

    // ---------------------------------------------------------------- the step

    private record Freeze(long key, MagmaComposition composition, Product product, boolean wet) {}

    // per-tick work arrays, indexed by position in the batch (faces: six per member)
    private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap index = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
    private Kind[] kinds = new Kind[256];
    private MagmaComposition[] melts = new MagmaComposition[256];
    private double[] h = new double[256], t0 = new double[256], t = new double[256], d = new double[256];
    private double[] faceG = new double[256 * 6], faceT = new double[256 * 6];
    /** Per face: the neighbour's batch index, or {@link #FIXED} (a reservoir), {@link #NONE} (passes nothing), {@link #OUTSIDE} (a member outside the batch). */
    private int[] faceTo = new int[256 * 6];
    private long[] faceKey = new long[256 * 6];
    private static final int FIXED = -1, NONE = -2, OUTSIDE = -3;

    private void room(int n) {
        if (kinds.length >= n) return;
        int c = Math.max(n, kinds.length * 2);
        kinds = new Kind[c];
        melts = new MagmaComposition[c];
        h = new double[c];
        t0 = new double[c];
        t = new double[c];
        d = new double[c];
        faceG = new double[c * 6];
        faceT = new double[c * 6];
        faceTo = new int[c * 6];
        faceKey = new long[c * 6];
    }

    public void tick() {
        if (active.isEmpty()) {
            updated = 0;
            spent = 0;
            return;
        }
        long start = System.nanoTime();
        batch.clear();
        inBatch.clear();
        LongIterator it = active.iterator();
        while (it.hasNext() && batch.size() < budget) {
            long key = it.nextLong();
            it.remove();
            if (kindAt(key).member) {
                batch.add(key);
                inBatch.add(key);
            }
        }
        // the members touching an awake one are updated with it (all their faces, reservoirs too), so a sleeping
        // neighbour never feels one side of its balance without the other
        for (int b = 0, end = batch.size(); b < end; b++) {
            long key = batch.getLong(b);
            for (int[] o : OFFSETS) {
                long m = neighbour(key, o);
                if (!inBatch.contains(m) && kindAt(m).member) {
                    batch.add(m);
                    inBatch.add(m);
                }
            }
        }
        int size = batch.size();
        room(size);
        index.clear();
        index.defaultReturnValue(-1);
        for (int b = 0; b < size; b++) index.put(batch.getLong(b), b);
        // each member's faces, looked up once: neighbour, conductance, a reservoir's temperature
        double worst = 0;
        for (int b = 0; b < size; b++) {
            long key = batch.getLong(b);
            Kind k = kindAt(key);
            kinds[b] = k;
            melts[b] = k == Kind.MELT ? meltOf(key) : null;
            h[b] = heat.get(key);
            t0[b] = temperatureOf(b);
            double sum = 0;
            for (int f = 0; f < 6; f++) {
                long m = neighbour(key, OFFSETS[f]);
                Kind km = kindAt(m);
                double g = conductance(k, km);
                int at = b * 6 + f;
                faceG[at] = g;
                faceKey[at] = m;
                if (g <= 0) faceTo[at] = NONE;
                else if (km.member) {
                    int j = index.get(m);
                    faceTo[at] = j >= 0 ? j : OUTSIDE;
                } else {
                    faceTo[at] = FIXED;
                    faceT[at] = fixed.get(m);
                }
                sum += g;
            }
            worst = Math.max(worst, sum);
        }
        // sub-steps: enough that no member's summed conductance exceeds its heat capacity in one (stable, monotone)
        int n = Math.max(1, (int) Math.ceil(worst / STABLE));
        before.clear();
        for (int s = 0; s < n; s++) {
            for (int b = 0; b < size; b++) {
                t[b] = temperatureOf(b);
                d[b] = 0;
            }
            delta.clear();
            for (int b = 0; b < size; b++) {
                double tb = t[b];
                for (int f = 0, at = b * 6; f < 6; f++, at++) {
                    int to = faceTo[at];
                    if (to == NONE) continue;
                    double g = faceG[at] / n;
                    if (to >= 0) {
                        if (to < b) continue; // the lower index computes this face
                        double flow = g * (t[to] - tb);
                        d[b] += flow;
                        d[to] -= flow;
                    } else if (to == FIXED) {
                        d[b] += g * (faceT[at] - tb);
                    } else {
                        long m = faceKey[at];
                        Kind km = kindAt(m);
                        double flow = g * (temperatureOf(km, m, heat.get(m)) - tb);
                        d[b] += flow;
                        delta.addTo(m, -flow);
                    }
                }
            }
            for (int b = 0; b < size; b++) h[b] += d[b];
            for (var e : delta.long2DoubleEntrySet()) {
                long key = e.getLongKey();
                if (!before.containsKey(key)) before.put(key, temperatureOf(kindAt(key), key, heat.get(key)));
                heat.addTo(key, e.getDoubleValue());
            }
        }
        // what changed wakes itself and its member neighbours; melt tracks its cooling and may freeze
        List<Freeze> frozen = new ArrayList<>();
        for (int b = 0; b < size; b++) {
            long key = batch.getLong(b);
            heat.put(key, h[b]);
            settle(key, kinds[b], temperatureOf(b), t0[b], frozen);
        }
        for (var e : before.long2DoubleEntrySet()) {
            long key = e.getLongKey();
            Kind k = kindAt(key);
            settle(key, k, temperatureOf(k, key, heat.get(key)), e.getDoubleValue(), frozen);
        }
        next.addAll(active); // whatever the budget left over waits its turn
        LongOpenHashSet swap = active;
        active = next;
        next = swap;
        next.clear();
        for (Freeze f : frozen) {
            removed(f.key());
            listener.solidified(f.key(), f.composition(), f.product(), f.wet());
        }
        updated = size;
        substeps = n;
        spent = System.nanoTime() - start;
    }

    /** A batch member's temperature from its heat in the work arrays. */
    private double temperatureOf(int b) {
        MagmaComposition c = melts[b];
        double hb = h[b];
        if (c == null || hb <= c.solidus) return hb;
        if (hb >= c.liquidus + LATENT) return hb - LATENT;
        return c.solidus + (hb - c.solidus) / (1 + LATENT / (c.liquidus - c.solidus));
    }

    /** After a step: a member that changed wakes itself and its member neighbours; melt tracks its cooling and may freeze. */
    private void settle(long key, Kind k, double now, double was, List<Freeze> frozen) {
        double change = now - was;
        // (its member neighbours come along next tick: an awake member's ring is updated with it)
        if (Math.abs(change) > SETTLED) next.add(key);
        if (k == Kind.MELT) {
            rate.put(key, (float) (rate.get(key) * 0.9 + Math.max(0, -change) * 0.1));
            MagmaComposition c = meltOf(key);
            if (now < c.solidus) {
                boolean wet = false, exposed = false;
                for (int[] o : OFFSETS) {
                    Kind km = kindAt(neighbour(key, o));
                    wet |= km == Kind.WATER;
                    exposed |= km == Kind.WATER || km == Kind.AIR;
                }
                frozen.add(new Freeze(key, c, product(c, rate.get(key), wet, !exposed), wet));
                return;
            }
        }
        listener.updated(key, k, now);
    }

    /**
     * What melt becomes, by composition and how fast it was cooling as it froze (°C/tick, averaged): quenched, glass
     * (obsidian from silicic melt; glassy basalt, or pillows under water, from mafic and intermediate melt); moderate,
     * fine-grained volcanic rock; slow and buried, coarse-grained plutonic rock.
     */
    public static Product product(MagmaComposition c, double rate, boolean wet, boolean buried) {
        boolean silicic = c == MagmaComposition.DACITIC || c == MagmaComposition.RHYOLITIC;
        if (rate >= QUENCH_RATE) return silicic ? Product.OBSIDIAN : wet ? Product.PILLOW : Product.GLASSY;
        if (rate < SLOW_RATE && buried) return Product.INTRUSIVE;
        return Product.EXTRUSIVE;
    }
}
