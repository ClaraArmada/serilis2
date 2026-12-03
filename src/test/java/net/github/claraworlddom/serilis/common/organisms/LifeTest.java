package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Attachment, filtering, feeding through the surface, oxygen, the shore, temperature and cell profiles (3 December
 * 2026), in a small pool habitat whose conditions each test sets.
 */
@org.junit.jupiter.api.Timeout(value = 300)
class LifeTest {
    /**
     * A pool: water below {@code waterTop} (open sky above), the floor at y = 0 (solid below), walls round it; land from
     * x = {@code shore} on (solid up to the water's top: a beach level with it). Everything about the water is a setting.
     */
    static class Pool implements Habitat {
        int size = 16, waterTop = 8, shore = Integer.MAX_VALUE;
        float oxygen = 1, plankton = 0, light = 0.5f, sun = 0, drying = 1, waves = 0, chemicals = 0, temperature = 15, current = 0, dom = 0;
        /** Food on the floor row (y 0), or null; how much has been eaten, filtered, breathed. */
        Food floor;
        double eaten, filtered, breathed, absorbed, made;
        Food last = Food.PLANT;

        @Override
        public Medium medium(int x, int y, int z) {
            if (x < 0 || z < 0 || y < 0 || x >= size || z >= size || y >= size + 8) return Medium.SOLID;
            if (x >= shore) return y < waterTop ? Medium.SOLID : Medium.AIR;
            return y < waterTop ? Medium.WATER : Medium.AIR;
        }

        @Override
        public float food(int x, int y, int z) {
            return floor != null && y <= 0 && medium(x, y, z) == Medium.WATER ? 1 : 0;
        }

        @Override
        public float food(int x, int y, int z, float[] efficiency) {
            return food(x, y, z) > 0 ? efficiency[floor.ordinal()] : 0;
        }

        @Override
        public float eat(int x, int y, int z, float amount) {
            if (food(x, y, z) <= 0) return 0;
            eaten += amount;
            last = floor;
            return amount;
        }

        @Override
        public float eat(int x, int y, int z, float amount, float[] efficiency) {
            return eat(x, y, z, amount);
        }

        @Override
        public Food lastFood() {
            return last;
        }

        @Override
        public float oxygen(double x, double y, double z) {
            return oxygen;
        }

        @Override
        public float breathe(double x, double y, double z, float demand) {
            breathed += demand;
            return demand;
        }

        @Override
        public float suspended(double x, double y, double z) {
            return plankton;
        }

        @Override
        public float filter(double x, double y, double z, float waterVolume, float efficiency) {
            float got = plankton * waterVolume * efficiency;
            filtered += got;
            return got;
        }

        @Override
        public float dissolved(double x, double y, double z) {
            return dom * 0.001f;
        }

        @Override
        public float absorb(double x, double y, double z, float demand) {
            absorbed += demand;
            return demand;
        }

        @Override
        public float light(double x, double y, double z) {
            return light;
        }

        @Override
        public float sun(double x, double y, double z) {
            return sun;
        }

        @Override
        public float drying(double x, double y, double z) {
            return drying;
        }

        @Override
        public float waves(double x, double z) {
            return waves;
        }

        @Override
        public float chemicals(double x, double y, double z) {
            return chemicals;
        }

        @Override
        public void photosynthesise(double x, double y, double z, float grams) {
            made += grams;
        }

        @Override
        public float temperature(double x, double y, double z) {
            return temperature;
        }

        @Override
        public void current(double x, double y, double z, long time, float[] out) {
            out[0] = current;
            out[1] = 0;
            out[2] = 0;
        }

        @Override
        public void deposit(int x, int y, int z, float size) {
        }
    }

    static final Population.Rules RULES = new Population.Rules(4, 1500, Genome.Limits.DEFAULT, Population.Control.BOTH, 24, 2);

    // ---------------------------------------------------------------- helpers

    /** Today's network index in the network of formats -9 and -10 (-1 for the oxygen, touch and attach nodes). */
    static final IntUnaryOperator BACK = i -> i < Genome.IN_OXYGEN ? i : i <= Genome.IN_TOUCH ? -1 : i < Genome.OUT_ATTACH ? i - 2 : i == Genome.OUT_ATTACH ? -1 : i - 3;

    /**
     * {@code g} saved as a genome of format {@code marker} (-9 or -10) was: the network of 14 sensors and 10 outputs,
     * no cell profile.
     */
    static float[] oldNetwork(Genome g, float marker) {
        java.util.List<Float> out = new java.util.ArrayList<>();
        out.add(marker);
        out.add((float) g.traits.length);
        for (float t : g.traits) out.add(t);
        out.add((float) (g.nodes - 3));
        out.add((float) g.from.length);
        for (int n = 0; n < g.nodes; n++) {
            if (BACK.applyAsInt(n) < 0) continue;
            out.add(g.bias[n]);
            out.add((float) (n < Genome.FIXED ? BACK.applyAsInt(n) : g.nodeId[n]));
        }
        for (int k = 0; k < g.from.length; k++) {
            out.add((float) BACK.applyAsInt(g.from[k]));
            out.add((float) BACK.applyAsInt(g.to[k]));
            out.add(g.weight[k]);
            out.add(g.threshold[k]);
            // links between fixed nodes had the IDs of then (they are given today's on loading)
            boolean fixed = g.from[k] < Genome.FIXED && g.to[k] < Genome.FIXED;
            out.add((float) (fixed ? Innovations.fixedLink(BACK.applyAsInt(g.from[k]), BACK.applyAsInt(g.to[k]), 0) : g.linkId[k]));
        }
        for (float v : SkinAndSkeletonTest.encodeV11(g.body.mapNetworkNodes(BACK))) out.add(v); // (the body layout of -10 and -11)
        for (float v : g.switches.mapNodes(BACK).encode()) out.add(v);
        for (float v : g.openings.encode()) out.add(v);
        for (float v : g.organs.encode()) out.add(v);
        float[] a = new float[out.size()];
        for (int k = 0; k < a.length; k++) a[k] = out.get(k);
        return a;
    }

    /** {@code g} with extra links (from, to, weight, threshold). */
    static Genome withLinks(Genome g, float[]... links) {
        int n = g.from.length, m = links.length;
        short[] from = Arrays.copyOf(g.from, n + m), to = Arrays.copyOf(g.to, n + m);
        float[] w = Arrays.copyOf(g.weight, n + m), t = Arrays.copyOf(g.threshold, n + m);
        int[] ids = Arrays.copyOf(g.linkId, n + m);
        for (int k = 0; k < m; k++) {
            from[n + k] = (short) links[k][0];
            to[n + k] = (short) links[k][1];
            w[n + k] = links[k][2];
            t[n + k] = links[k][3];
            ids[n + k] = Innovations.fixedLink(from[n + k], to[n + k], 1);
        }
        return new Genome(g.traits, g.nodes, g.bias, from, to, w, t, g.nodeId, ids, g.body, g.switches, g.openings, g.organs, g.profile);
    }

    /** {@code g} without any link into output {@code out}. */
    static Genome without(Genome g, int out) {
        int kept = 0;
        for (int k = 0; k < g.from.length; k++) if (g.to[k] != out) kept++;
        short[] from = new short[kept], to = new short[kept];
        float[] w = new float[kept], t = new float[kept];
        int[] ids = new int[kept];
        for (int k = 0, j = 0; k < g.from.length; k++) {
            if (g.to[k] == out) continue;
            from[j] = g.from[k];
            to[j] = g.to[k];
            w[j] = g.weight[k];
            t[j] = g.threshold[k];
            ids[j++] = g.linkId[k];
        }
        return new Genome(g.traits, g.nodes, g.bias, from, to, w, t, g.nodeId, ids, g.body, g.switches, g.openings, g.organs, g.profile);
    }

    /** A one-part body of these proportions (relative half extents). */
    static Genome withBody(Genome g, float hx, float hy, float hz) {
        Body body = Body.of(new float[][]{Body.node(hx, hy, hz, 1, 0, 0, Innovations.BODY_ROOT)}, new float[0][]);
        return new Genome(g.traits, g.nodes, g.bias, g.from, g.to, g.weight, g.threshold, g.nodeId, g.linkId, body, g.switches, g.openings, g.organs,
                g.profile);
    }

    static Genome traits(Genome g, Object... pairs) {
        for (int k = 0; k < pairs.length; k += 2) g = g.withTrait((Genome.Trait) pairs[k], ((Number) pairs[k + 1]).doubleValue());
        return g;
    }

    static int add(Population p, Genome g, double x, double y, double z, float size) {
        return p.add(x, y, z, size, Population.capacity(size) * g.body().phenotype(12).tissue * 0.8f, 0, g, false);
    }

    static int run(Population p, Pool pool, int ticks) {
        for (int t = 0; t < ticks; t++) p.tick(pool, RULES);
        int alive = 0;
        for (int i = 0; i < p.count(); i++) if (!p.dead(i)) alive++;
        return alive;
    }

    /**
     * What an organism is worth in energy, as a share of its capacity: its reserve, its fat, its stomach and the tissue
     * it has grown since it started at {@code size0} (at what growth costs), so growing and storing count as gains.
     */
    static float worth(Population p, int i, float size0) {
        if (p.dead(i)) return 0;
        float fat = 0;
        for (float f : p.fat(i)) fat += f;
        float grown = (Population.capacity(p.size(i)) - Population.capacity(size0)) * 0.5f * p.genome(i).body().phenotype(12).tissue;
        return (p.energy(i) + fat + p.gut(i) + grown) / p.capacityOf(i);
    }

    /** The organism with this id, or -1 if it is gone. */
    static int find(Population p, long id) {
        for (int i = 0; i < p.count(); i++) if (p.id(i) == id) return i;
        return -1;
    }

    /** A founder that never splits (so a test follows one body). */
    static Genome lone(Genome g) {
        return without(g, Genome.OUT_SPLIT);
    }

    // ---------------------------------------------------------------- the genome

    @Test
    void genomesOfFormatsNineAndTenLoadWithTheirNetworksRemapped() {
        for (String plan : new String[]{"blob", "worm", "paddler", "medusa", "dickinsonia"}) {
            for (boolean sexual : new boolean[]{false, true}) {
                Genome g = Genome.founder(0.4, plan, sexual, !sexual);
                // (format -9 also had the older body layout: EarlyAnimalsTest.bodiesSavedInFormatNineLoadUnchanged)
                for (float marker : new float[]{-10}) {
                    Genome back = Genome.decode(oldNetwork(g, marker), Genome.Limits.DEFAULT, new Innovations());
                    assertNotNull(back, plan);
                    assertArrayEquals(g.encode(), back.encode(), plan + " " + marker + ": reads back as today's genome");
                    assertSame(CellProfile.ANIMAL, back.profile(), "older genomes are animals");
                }
            }
        }
        // the new traits take their defaults: founders don't filter, hold, digest through the sole or wear a cuticle
        Genome f = Genome.founder(0.2);
        assertEquals(0, f.trait(Genome.Trait.DIET_SUSPENDED));
        assertEquals(0, f.trait(Genome.Trait.HOLDFAST));
        assertEquals(0, f.efficiency()[Habitat.Food.SUSPENDED.ordinal()]);
        assertEquals(0.672, f.efficiency()[Habitat.Food.MAT.ordinal()], 0.002, "the new diet trait leaves founders' digestion as it was");
        // a profile is kept by saving, inherited by mutation and recombination, and never mutates
        var random = java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(5);
        for (int key = 0; key < 16; key++) {
            CellProfile cp = CellProfile.ofKey(key);
            Genome g = f.withProfile(cp);
            assertEquals(cp, Genome.decode(g.encode(), Genome.Limits.DEFAULT).profile());
            Genome child = g;
            for (int k = 0; k < 50; k++) child = child.mutate(random, new Genome.Limits(Genome.FIXED + 4, 64, 0.25, 0.25));
            assertEquals(cp, child.profile());
            assertEquals(cp, Genome.cross(g, f, random, Genome.Limits.DEFAULT).profile(), "the egg's profile");
        }
        assertTrue(Genome.distance(f, f.withProfile(CellProfile.ofKey(5))) > Population.Rules.DEFAULT_COMPATIBILITY, "other profiles are other species");
    }

    // ---------------------------------------------------------------- attachment

    @Test
    void aHoldfastHoldsAgainstTheCurrentUntilItIsTornOff() {
        Genome settler = lone(withLinks(Genome.founder(0.3), new float[]{Genome.IN_TOUCH, Genome.OUT_ATTACH, 1, 0}));
        double[] drift = new double[4];
        long[] torn = new long[4];
        boolean[] held = new boolean[4];
        // {settler with a holdfast, the same in a strong current, no holdfast in that current, a founder that doesn't attach}
        for (int c = 0; c < 4; c++) {
            Pool pool = new Pool();
            pool.size = 64;
            pool.current = c == 0 || c == 3 ? 0.01f : 0.05f;
            Genome g = c == 3 ? lone(Genome.founder(0.3)) : traits(settler, Genome.Trait.HOLDFAST, c == 2 ? 0 : 1);
            Population p = new Population(1);
            int i = add(p, g, 8, 0.05, 8, 0.15f);
            long id = p.id(i);
            run(p, pool, 600);
            i = find(p, id);
            drift[c] = p.x(i) - 8;
            torn[c] = p.lifeStats()[1];
            held[c] = p.attached(i);
        }
        System.out.printf(Locale.ROOT, "attachment: drift %.2f / %.2f / %.2f / %.2f blocks, torn off %d / %d / %d / %d%n", drift[0], drift[1], drift[2], drift[3],
                torn[0], torn[1], torn[2], torn[3]);
        assertTrue(held[0] && Math.abs(drift[0]) < 0.2, "a settler on the floor holds on and stays put");
        assertTrue(held[1] && Math.abs(drift[1]) < 0.3, "a strong holdfast holds in a strong current");
        assertTrue(torn[2] > 0 && drift[2] > 1, "without a holdfast the strong current tears it off (again and again)");
        assertTrue(drift[3] > 3, "a founder that doesn't attach drifts with the current");
    }

    @Test
    void lettingGoIsTheNetworksCall() {
        // attached while well fed, lets go when hungry (energy below half: the network's output falls)
        Genome g = traits(lone(withLinks(Genome.founder(0.3), new float[]{Genome.IN_TOUCH, Genome.OUT_ATTACH, 2, 0},
                new float[]{Genome.IN_ENERGY, Genome.OUT_ATTACH, -4, 0.0f})), Genome.Trait.HOLDFAST, 1);
        Pool pool = new Pool();
        pool.current = 0.01f;
        Population p = new Population(2);
        int i = add(p, g, 8, 0.05, 8, 0.15f);
        p.energy[i] = Population.capacity(0.15f) * 0.2f;
        run(p, pool, 40);
        assertTrue(p.attached(0), "hungry: touch (2) outweighs a low energy (-4 x 0.2)");
        p.energy[0] = Population.capacity(0.15f);
        run(p, pool, 40);
        assertFalse(p.attached(0), "well fed: lets go");
    }

    // ---------------------------------------------------------------- food in the water and on the floor

    static Genome filterFeeder() {
        return traits(lone(withLinks(Genome.founder(0.5), new float[]{Genome.IN_TOUCH, Genome.OUT_ATTACH, 1, 0})), Genome.Trait.DIET_SUSPENDED, 1,
                Genome.Trait.FILTER, 1, Genome.Trait.HOLDFAST, 1);
    }

    @Test
    void aFilterFeederLivesOnPlankton() {
        float[] energy = new float[4];
        double[] filtered = new double[4];
        // {plankton-rich still water, the same in a current (held fast), no plankton, a founder that can't digest it}
        for (int c = 0; c < 4; c++) {
            Pool pool = new Pool();
            pool.plankton = c == 2 ? 0 : 0.5f;
            pool.current = c == 1 ? 0.03f : 0;
            Genome g = c == 3 ? lone(Genome.founder(0.5)) : filterFeeder();
            Population p = new Population(3);
            add(p, g, 8, 0.05, 8, 0.15f);
            run(p, pool, 6000);
            energy[c] = worth(p, 0, 0.15f);
            filtered[c] = p.surfaceFood()[0];
        }
        System.out.printf(Locale.ROOT, "filter feeding (energy after 5 min): still %.3f, current %.3f, no plankton %.3f, founder %.3f; filtered %.2f / %.2f%n",
                energy[0], energy[1], energy[2], energy[3], filtered[0], filtered[1]);
        assertTrue(energy[0] > energy[2] * 1.5, "plankton feeds it");
        assertTrue(filtered[1] > filtered[0] * 1.3, "a current past a held body brings more");
        assertEquals(0, filtered[3], "founders can't digest plankton, so they don't keep it");
    }

    // ---------------------------------------------------------------- feeding through the surface

    @Test
    void anOsmotrophLivesOnTheDetritusUnderIt() {
        Genome g = lone(Nucleation.genome(java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(1),
                new CellProfile(CellProfile.Trophic.OSMOTROPH, CellProfile.Wall.FLEXIBLE, CellProfile.Growth.DETERMINATE), 3, 15));
        float[] energy = new float[2];
        float fed = 0;
        for (int c = 0; c < 2; c++) {
            Pool pool = new Pool();
            pool.floor = c == 0 ? Habitat.Food.DETRITUS : null;
            Population p = new Population(4);
            add(p, g, 8, 0.02, 8, Nucleation.size(3));
            run(p, pool, 4000);
            energy[c] = worth(p, 0, Nucleation.size(3));
            if (c == 0) fed = p.selfFed(0);
            if (c == 0) assertEquals(0, p.gut(0), "nothing goes in through a mouth");
        }
        System.out.printf(Locale.ROOT, "osmotroph: energy on detritus %.2f, on bare floor %.2f; self-fed %.0f%%%n", energy[0], energy[1], 100 * fed);
        assertTrue(energy[0] > energy[1] + 0.2, "digesting the detritus under it feeds it");
        assertTrue(fed > 0.5, "its parts feed themselves");
    }

    @Test
    void skinTakesUpDissolvedMatterByItsArea() {
        // the same volume as a cube and as a flat sheet: the sheet has more skin
        Genome cube = lone(Genome.founder(0.1)), sheet = withBody(cube, 1, 0.1f, 1);
        double[] absorbed = new double[2];
        for (int c = 0; c < 2; c++) {
            Pool pool = new Pool();
            pool.dom = 2;
            Population p = new Population(5);
            add(p, c == 0 ? cube : sheet, 8, 4, 8, 0.2f);
            run(p, pool, 400);
            absorbed[c] = pool.absorbed;
        }
        assertTrue(absorbed[1] > absorbed[0] * 1.5, "a flat sheet absorbs more: " + Arrays.toString(absorbed));
    }

    @Test
    void aSoleDigestsTheMatAPhagotrophLiesOn() {
        // a founder whose mouth can't reach (gut kept full) still feeds through its sole with the sole gene
        Genome sole = traits(lone(Genome.founder(0.6)), Genome.Trait.SOLE, 1);
        Pool pool = new Pool();
        pool.floor = Habitat.Food.MAT;
        Population p = new Population(6);
        add(p, sole, 8, 0.02, 8, 0.15f);
        run(p, pool, 800);
        assertTrue(p.surfaceFood()[1] > 0, "food digested through the sole");
    }

    // ---------------------------------------------------------------- oxygen

    @Test
    void foundersBreatheFreelyInOxygenatedWater() {
        for (String plan : new String[]{"blob", "worm", "paddler", "radial", "crawler", "frond", "dickinsonia", "medusa", "cloudina"}) {
            Pool pool = new Pool();
            pool.size = 24;
            Population p = new Population(7);
            p.spawn(12, 6, 12, 0.3, plan);
            run(p, pool, 400);
            assertTrue(p.oxygenLevel(0) > 0.99f, plan + " breathes all it needs: " + p.oxygenLevel(0));
        }
    }

    @Test
    void thickBodiesRunShortOfOxygenThinOnesDont() {
        Genome cube = traits(lone(Genome.founder(0.1)), Genome.Trait.MAX_SIZE, 0.8), sheet = withBody(cube, 1, 0.08f, 1);
        float[] level = new float[2];
        for (int c = 0; c < 2; c++) {
            Pool pool = new Pool();
            pool.size = 24;
            Population p = new Population(8);
            add(p, c == 0 ? cube : sheet, 12, 6, 12, 0.8f);
            run(p, pool, 200);
            level[c] = p.oxygenLevel(0);
        }
        System.out.printf(Locale.ROOT, "oxygen met at 0.8 blocks: cube %.2f, sheet %.2f%n", level[0], level[1]);
        assertTrue(level[0] < 0.9f, "a thick body can't breathe all it needs through its skin");
        assertTrue(level[1] > 0.99f, "a flat one of the same volume can");
    }

    @Test
    void hypoxicWaterKills() {
        int[] alive = new int[3];
        long[] hypoxic = new long[3];
        float[] oxygen = {1, 0.3f, 0.03f};
        for (int c = 0; c < 3; c++) {
            Pool pool = new Pool();
            pool.size = 24;
            pool.oxygen = oxygen[c];
            pool.floor = Habitat.Food.MAT;
            Population p = new Population(9);
            for (int k = 0; k < 40; k++) p.spawn(2 + (k * 7.31) % 20, 0.5 + k % 6, 2 + (k * 5.3) % 20, k / 40.0);
            alive[c] = run(p, pool, 6000);
            hypoxic[c] = p.lifeStats()[4];
        }
        System.out.printf(Locale.ROOT, "hypoxia: living after 5 min at 100%% / 30%% / 3%% oxygen: %d / %d / %d (deaths short of oxygen %d / %d / %d)%n",
                alive[0], alive[1], alive[2], hypoxic[0], hypoxic[1], hypoxic[2]);
        // (since one-part bodies lie on the floor, 3 December 2026, founders on an endless mat floor graze all the time
        // and outbreed the hypoxic wear for a while: fewer, with deaths short of oxygen, rather than wiped out; before,
        // bouncing off the floor, they spent much of the time out of reach of their food and starved on fermentation)
        assertTrue(alive[2] * 4 <= alive[0] * 3, "nearly anoxic water thins them out");
        assertTrue(hypoxic[2] > 0);
        assertTrue(alive[0] >= 40, "oxygenated water keeps them");
        // (a small founder still breathes all it needs at 30%: mild hypoxia is tolerated by thin bodies)
        assertTrue(alive[1] * 2 >= alive[0], "mildly hypoxic water doesn't");
    }

    // ---------------------------------------------------------------- the shore

    /** A pool whose beach starts at x = 10, level with the water's top (y 8). */
    static Pool beach() {
        Pool pool = new Pool();
        pool.size = 16;
        pool.shore = 10;
        return pool;
    }

    /** Ticks until a stranded founder (genome {@code g}) on the beach dies, at most {@code limit}. */
    static int strandedFor(Genome g, Pool pool, int limit, float size) {
        Population p = new Population(10);
        add(p, g, 12.5, 8.02, 8.5, size);
        p.dry[0] = 1;
        for (int t = 0; t < limit; t++) {
            p.tick(pool, RULES);
            if (p.dead(0)) return t;
        }
        return limit;
    }

    @Test
    void strandedOrganismsDryOutAndSuffocate() {
        Genome g = lone(Genome.founder(0.2));
        int mild = strandedFor(g, beach(), 20000, 0.15f);
        Pool sunny = beach();
        sunny.sun = 1;
        sunny.drying = 2;
        sunny.temperature = 25;
        int hot = strandedFor(g, sunny, 20000, 0.15f);
        Pool rain = beach();
        rain.drying = -1;
        int wet = strandedFor(g, rain, 20000, 0.15f);
        int cuticle = strandedFor(traits(g, Genome.Trait.CUTICLE, 1), beach(), 20000, 0.15f);
        int big = strandedFor(traits(g, Genome.Trait.MAX_SIZE, 0.8), beach(), 20000, 0.6f);
        int jelly = strandedFor(lone(Genome.founder(0.2, "medusa")), beach(), 20000, 0.4f);
        System.out.printf(Locale.ROOT, "stranded (ticks to death): mild %d, hot sun %d, rain %d, cuticle %d, big %d, medusa %d%n", mild, hot, wet, cuticle, big,
                jelly);
        assertTrue(mild < 4000, "a founder dies ashore within a few minutes");
        assertTrue(hot < mild, "faster in the hot sun");
        assertTrue(wet > 3 * mild, "rain keeps it wet");
        assertTrue(cuticle > 2 * mild, "a cuticle slows the drying: a reason to adapt");
        assertTrue(big > mild, "a big body has less surface for its volume");
        // what kills: dry, and its moist skin no longer breathing
        Population p = new Population(11);
        add(p, g, 12.5, 8.02, 8.5, 0.15f);
        p.dry[0] = 1;
        float lowestOxygen = 1;
        for (int t = 0; t < 20000 && !p.dead(0); t++) {
            p.tick(beach(), RULES);
            lowestOxygen = Math.min(lowestOxygen, p.oxygenLevel(0));
        }
        assertTrue(p.hydration(0) < Population.DESICCATION, "dried out");
        assertTrue(lowestOxygen < 0.5f, "its skin stopped taking up oxygen as it dried");
    }

    @Test
    void wavesThrowDriftersAshore() {
        long[] stranded = new long[2];
        for (int c = 0; c < 2; c++) {
            Pool pool = beach();
            pool.waves = c == 0 ? 1 : 0;
            Population p = new Population(12);
            // floaters at the surface beside the beach
            Genome floater = traits(lone(Genome.founder(0.7)), Genome.Trait.BUOYANCY, 1);
            for (int k = 0; k < 30; k++) add(p, floater, 8 + (k % 2) * 0.9, 7.5, 2 + k * 0.4, 0.15f);
            run(p, pool, 6000);
            stranded[c] = p.lifeStats()[2];
        }
        System.out.printf(Locale.ROOT, "surf: thrown ashore in 5 min, waves %d, calm %d%n", stranded[0], stranded[1]);
        // (a risk, not the fate of all: storm waves throw a sixth or so in 5 minutes since 3 December 2026)
        assertTrue(stranded[0] >= 4, "waves throw floaters near the shore up the beach");
        assertEquals(0, stranded[1], "calm water doesn't");
    }

    // ---------------------------------------------------------------- temperature

    @Test
    void temperatureSetsTheMetabolismAndItsLimits() {
        Genome g = lone(without(Genome.founder(0.4), Genome.OUT_FEED));
        float[] left = new float[4];
        float[] celsius = {5, 15, 25, 40};
        for (int c = 0; c < 4; c++) {
            Pool pool = new Pool();
            pool.temperature = celsius[c];
            Population p = new Population(13);
            add(p, g, 8, 4, 8, 0.15f);
            run(p, pool, 2000);
            left[c] = p.dead(0) ? -1 : p.energy(0) / p.capacityOf(0);
        }
        System.out.printf(Locale.ROOT, "temperature (energy left after 100 s unfed, optimum 15): 5 °C %.3f, 15 °C %.3f, 25 °C %.3f, 40 °C %.3f%n", left[0], left[1],
                left[2], left[3]);
        assertTrue(left[0] > left[1] && left[1] > left[2], "colder, slower: it burns less");
        Pool hot = new Pool();
        hot.temperature = 40;
        Population p = new Population(14);
        add(p, g, 8, 4, 8, 0.15f);
        run(p, hot, 6000);
        assertTrue(p.dead(0), "far past its window it dies");
        // acclimated founders work best where they were seeded
        Population q = new Population(15);
        q.acclimate(q.spawn(8, 4, 8, 0.3), 28);
        assertEquals(28, q.genome(0).trait(Genome.Trait.THERMAL_OPTIMUM), 1e-6);
    }

    // ---------------------------------------------------------------- cell profiles

    static CellProfile profile(CellProfile.Trophic t, CellProfile.Wall w, CellProfile.Growth g) {
        return new CellProfile(t, w, g);
    }

    @Test
    void aRigidWallStopsCiliaAndMuscles() {
        double[] moved = new double[2];
        for (int c = 0; c < 2; c++) {
            Genome g = lone(Genome.founder(0.4));
            g = traits(g, Genome.Trait.BUOYANCY, 0.5, Genome.Trait.CILIA_POWER, 1);
            if (c == 1) g = g.withProfile(profile(CellProfile.Trophic.PHAGOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.DETERMINATE));
            Pool pool = new Pool();
            pool.size = 64;
            pool.waterTop = 64;
            Population p = new Population(16);
            add(p, g, 32, 32, 32, 0.15f);
            double sum = 0;
            double px = 32, pz = 32;
            for (int t = 0; t < 400; t++) {
                p.tick(pool, RULES);
                sum += Math.hypot(p.x(0) - px, p.z(0) - pz);
                px = p.x(0);
                pz = p.z(0);
            }
            moved[c] = sum;
        }
        assertTrue(moved[0] > 1 && moved[1] < 0.01, "a walled body doesn't swim: " + Arrays.toString(moved));
        // nor do its muscles bend its joints
        Genome worm = Genome.founder(0.3, "worm").withProfile(profile(CellProfile.Trophic.PHAGOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.DETERMINATE));
        Population p = new Population(17);
        p.add(8, 4, 8, 0.3f, 10, 0, worm, false);
        run(p, new Pool(), 1500);
        for (int j = 1; j < p.body(0).body().parts(); j++) assertEquals(0, p.body(0).muscle(j), 1e-4, "joint " + j);
    }

    @Test
    void aPhototrophLivesOnLightAndARigidPhagotrophStarves() {
        CellProfile plant = profile(CellProfile.Trophic.PHOTOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.DETERMINATE);
        Genome g = lone(Nucleation.genome(java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(2), plant, 3, 15));
        g = traits(g, Genome.Trait.METABOLISM, 0.5);
        float[] energy = new float[3];
        for (int c = 0; c < 3; c++) {
            Pool pool = new Pool();
            pool.light = c == 1 ? 0 : 1;
            pool.floor = Habitat.Food.MAT;
            Genome gg = c == 2 ? g.withProfile(profile(CellProfile.Trophic.PHAGOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.DETERMINATE)) : g;
            Population p = new Population(18);
            add(p, gg, 8, 0.02, 8, Nucleation.size(3));
            run(p, pool, 6000);
            energy[c] = worth(p, 0, Nucleation.size(3));
        }
        System.out.printf(Locale.ROOT, "phototroph: energy in light %.2f, in the dark %.2f; a rigid phagotroph on mats %.2f%n", energy[0], energy[1], energy[2]);
        assertTrue(energy[0] > energy[1] + 0.2, "light feeds it");
        assertTrue(energy[2] < energy[0] - 0.2, "a wall can't take in food it lies on");
    }

    @Test
    void aChemotrophLivesOnSeepingChemicals() {
        CellProfile chemo = profile(CellProfile.Trophic.CHEMOTROPH, CellProfile.Wall.FLEXIBLE, CellProfile.Growth.DETERMINATE);
        Genome g = lone(Nucleation.genome(java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(3), chemo, 3, 15));
        float[] energy = new float[2];
        for (int c = 0; c < 2; c++) {
            Pool pool = new Pool();
            pool.chemicals = c == 0 ? 1 : 0;
            Population p = new Population(19);
            add(p, g, 8, 0.02, 8, Nucleation.size(3));
            run(p, pool, 4000);
            energy[c] = worth(p, 0, Nucleation.size(3));
        }
        assertTrue(energy[0] > energy[1] + 0.2, "chemicals feed it: " + Arrays.toString(energy));
    }

    @Test
    void modularBodiesGrowWithWhatTheyGet() {
        // no grow link at all: a determinate body stays its size, a modular one grows while fed
        float[] size = new float[2];
        for (int c = 0; c < 2; c++) {
            Genome g = lone(without(without(Genome.founder(0.5), Genome.OUT_GROW), Genome.OUT_GROW));
            if (c == 1) g = g.withProfile(profile(CellProfile.Trophic.PHAGOTROPH, CellProfile.Wall.FLEXIBLE, CellProfile.Growth.MODULAR));
            Pool pool = new Pool();
            pool.floor = Habitat.Food.MAT;
            Population p = new Population(20);
            add(p, g, 8, 0.02, 8, 0.12f);
            run(p, pool, 4000);
            size[c] = p.size(0);
        }
        assertEquals(0.12f, size[0], 1e-4, "determinate: the network decides, and it says nothing");
        assertTrue(size[1] > 0.2f, "modular: grows on its food: " + size[1]);
    }

    // ---------------------------------------------------------------- nucleation

    /**
     * A tidal flat (3 December 2026): a lit channel 3 blocks deep and 16 wide, a patch of detritus floor 16 blocks
     * long at its head (finite: grazed down, settling back slowly as marine snow), and beyond it a channel 144 blocks
     * long with a bare floor in deep, dim water (as the channel a flat drains into; still 3 blocks here, its light 5%), and
     * a tidal current along it (0.03 blocks a tick, 60 cm/s, at the peak of a 10-minute tide, ebbing and flooding over a
     * residual drift of 0.004 downstream): what doesn't hold on is carried off the patch. Plankton and dissolved matter come with the
     * water. Grazers (founder animals eating the detritus) and predators (engulfing smaller organisms) live on it.
     */
    static class Flat extends Pool {
        static final int PATCH = 16, LENGTH = 160;
        static final float STOCK = 3, SNOW = 0.0004f;
        final float[] stock = new float[PATCH * 16];
        long lastGrow;

        Flat() {
            size = 16;
            waterTop = 3;
            floor = Habitat.Food.DETRITUS;
            light = 1;
            plankton = 0.3f;
            dom = 0.5f;
            Arrays.fill(stock, STOCK);
        }

        @Override
        public Medium medium(int x, int y, int z) {
            if (x < 0 || z < 0 || y < 0 || x >= LENGTH || z >= size || y >= size + 8) return Medium.SOLID;
            return y < waterTop ? Medium.WATER : Medium.AIR;
        }

        private int cell(int x, int y, int z) {
            return x >= 0 && x < PATCH && z >= 0 && z < 16 && y <= 0 && y >= -1 ? x * 16 + z : -1;
        }

        @Override
        public float food(int x, int y, int z) {
            int c = cell(x, y, z);
            return c >= 0 && stock[c] > 0.2f ? 1 : 0;
        }

        @Override
        public float eat(int x, int y, int z, float amount) {
            int c = cell(x, y, z);
            if (c < 0 || stock[c] <= 0.2f) return 0;
            float got = Math.min(amount, stock[c]);
            stock[c] -= got;
            eaten += got;
            last = floor;
            return got;
        }

        /** Marine snow settling on the patch (once a tick, at the population's clock). */
        void grow(long time) {
            if (time == lastGrow) return;
            float g = SNOW * (time - lastGrow);
            lastGrow = time;
            for (int k = 0; k < stock.length; k++) stock[k] = Math.min(STOCK, stock[k] + g);
        }

        /** Full daylight over the flat; the channel beyond it drops into deep, dim water. */
        @Override
        public float light(double x, double y, double z) {
            return x < PATCH ? light : 0.05f;
        }

        @Override
        public void current(double x, double y, double z, long time, float[] out) {
            out[0] = 0.004f + 0.03f * (float) Math.sin(2 * Math.PI * time / 12000.0);
            out[1] = 0;
            out[2] = 0;
        }
    }

    /** Living organisms on the patch (the rest were carried off it). */
    static int onPatch(Population p) {
        int n = 0;
        for (int i = 0; i < p.count(); i++) if (!p.dead(i) && p.x(i) < Flat.PATCH) n++;
        return n;
    }

    /**
     * Runs a tidal flat (growing its detritus back) for {@code ticks}; returns those living on the patch. Grazers and
     * predators come and go with the tide: every 20 seconds those carried off are replaced at the patch's head (15
     * founder grazers, 3 founder predators), so the patch always has them.
     */
    static int runFlat(Population p, Flat flat, int ticks) {
        for (int t = 0; t < ticks; t++) {
            if (p.time() % 400 == 0) {
                int grazers = 0, predators = 0;
                for (int i = 0; i < p.count(); i++) {
                    if (p.dead(i) || p.x(i) >= Flat.PATCH || cluster(p.genome(i)) || !p.genome(i).profile().equals(CellProfile.ANIMAL)) continue;
                    if (p.genome(i).trait(Genome.Trait.FILTER) > 0.5) continue;
                    if (p.genome(i).efficiency()[Habitat.Food.PREY.ordinal()] > 0.2f) predators++;
                    else grazers++;
                }
                for (int k = grazers; k < 15; k++) p.spawn(0.5 + random(k, p.time()) * 4, 0.3, 0.5 + random(k + 7, p.time()) * 15, 0.3, "blob");
                for (int k = predators; k < 3; k++) p.spawn(0.5 + random(k + 3, p.time()) * 4, 1, 0.5 + random(k + 11, p.time()) * 15, 0.9, "blob", false, true);
            }
            flat.grow(p.time());
            p.tick(flat, RULES);
        }
        return onPatch(p);
    }

    /** Whether a genome is of a nucleated lineage (they start with a tenth's egg and sperm making, founders a fifth). */
    static boolean cluster(Genome g) {
        return g.trait(Genome.Trait.MAKES_EGGS) < 0.15;
    }

    /** A repeatable number in 0..1 from two seeds. */
    static double random(long a, long b) {
        long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    /**
     * Every profile from nucleation on a tidal flat ({@link Flat}), together as nucleation makes them (side by side, so
     * they compete), with grazers and predators always about and filter feeders settled among them: most combinations
     * die out, the viable ones persist (osmotrophs on the detritus, phototrophs in the light, filter feeders in the
     * plankton). Prints the table for the docs.
     */
    @Test
    void nucleatedProfilesSortThemselvesOut() {
        int[][] living = new int[3][17];
        int[] marks = {1, 10, 20};
        for (int run = 0; run < 2; run++) {
            Flat flat = new Flat();
            Population p = new Population(21 + run);
            for (int key = 0; key < 16; key++) {
                for (int k = 0; k < 8; k++) {
                    p.nucleate(0.5 + random(key * 8 + k, run) * 15, 0.05, 0.5 + random(key * 8 + k + 500, run) * 15, 15, CellProfile.ofKey(key));
                }
            }
            for (int k = 0; k < 8; k++) add(p, settlingFilterFeeder(), 0.5 + random(k + 900, run) * 15, 0.05, 0.5 + random(k + 950, run) * 15, 0.15f);
            int t = 0;
            for (int m = 0; m < marks.length; m++) {
                runFlat(p, flat, marks[m] * 1200 - t);
                t = marks[m] * 1200;
                for (int i = 0; i < p.count(); i++) {
                    if (p.dead(i)) continue;
                    Genome g = p.genome(i);
                    if (cluster(g)) living[m][g.profile().key()]++;
                    else if (g.trait(Genome.Trait.FILTER) > 0.5) living[m][16]++;
                }
            }
        }
        StringBuilder report = new StringBuilder("nucleation on a tidal flat (8 clusters of each profile together, twice; grazers and predators kept on the patch; "
                + "living after 1 / 10 / 20 minutes):\n");
        for (int key = 0; key <= 16; key++) {
            CellProfile cp = CellProfile.ofKey(key & 15);
            report.append(String.format(Locale.ROOT, "  %-50s %4d %4d %4d%n", key < 16 ? cp.describe() + " (" + cp.kind() + ")" : "filter feeder (founder animal)",
                    living[0][key], living[1][key], living[2][key]));
        }
        System.out.print(report);
        int[] end = living[2];
        int dead = 0;
        for (int k = 0; k < 16; k++) if (end[k] == 0) dead++;
        int osmotroph = 0, phototroph = 0;
        for (int k = 0; k < 16; k++) {
            CellProfile cp = CellProfile.ofKey(k);
            if (cp.trophic() == CellProfile.Trophic.OSMOTROPH) osmotroph += end[k];
            if (cp.trophic() == CellProfile.Trophic.PHOTOTROPH) phototroph += end[k];
        }
        int rigidPhagotroph = end[profile(CellProfile.Trophic.PHAGOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.DETERMINATE).key()]
                + end[profile(CellProfile.Trophic.PHAGOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.MODULAR).key()];
        int chemotroph = 0;
        for (int k = 0; k < 16; k++) if (CellProfile.ofKey(k).trophic() == CellProfile.Trophic.CHEMOTROPH) chemotroph += end[k];
        assertTrue(dead >= 9, "most profiles die out: " + dead + " of 16");
        assertTrue(osmotroph > 0, "osmotrophs persist on the detritus");
        assertTrue(phototroph > 0, "phototrophs persist in the light");
        assertTrue(end[16] > 0, "filter feeders settled in the plankton persist");
        assertEquals(0, rigidPhagotroph, "a walled phagotroph can't feed");
        assertEquals(0, chemotroph, "chemotrophs find no chemicals here");
    }

    /** A founder filter feeder that settles where it lands and splits when fed (a lineage, not one body). */
    static Genome settlingFilterFeeder() {
        return traits(withLinks(Genome.founder(0.5), new float[]{Genome.IN_TOUCH, Genome.OUT_ATTACH, 1, 0}), Genome.Trait.DIET_SUSPENDED, 1,
                Genome.Trait.FILTER, 1, Genome.Trait.HOLDFAST, 1);
    }

    @Test
    void theCensusCountsKinds() {
        Population p = new Population(40);
        p.spawn(4, 4, 4, 0.1);
        p.nucleate(5, 4, 5, 15, profile(CellProfile.Trophic.PHOTOTROPH, CellProfile.Wall.RIGID, CellProfile.Growth.MODULAR));
        p.nucleate(6, 4, 6, 15, profile(CellProfile.Trophic.OSMOTROPH, CellProfile.Wall.FLEXIBLE, CellProfile.Growth.DETERMINATE));
        for (int t = 0; t < Census.INTERVAL; t++) p.tick(new Pool(), RULES);
        int[] kinds = p.census().latest().kinds();
        assertEquals(1, kinds[0], "animal-like");
        assertEquals(1, kinds[1], "plant-like");
        assertEquals(1, kinds[2], "fungus-like");
        String text = Inspection.of(p, 1, 12).text();
        assertTrue(text.contains("plant-like"), text);
    }
}
