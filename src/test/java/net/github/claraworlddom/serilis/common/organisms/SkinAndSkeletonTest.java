package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Skin covers, endoskeleton kinds and their prerequisites, mouths, weight and broken joints (format -12). */
class SkinAndSkeletonTest {
    private static final float[] ZERO = new float[3];

    private static Genome withBody(Genome g, Body b) {
        return new Genome(g.traits, g.nodes, g.bias, g.from, g.to, g.weight, g.threshold, g.nodeId, g.linkId, b, g.switches, g.openings, g.organs);
    }

    @Test
    void coverFractionsSumToOneAndSurviveMutation() {
        SplittableRandom random = new SplittableRandom(3);
        Body body = Body.preset("worm", Genome.FIXED);
        for (int gen = 0; gen < 2000; gen++) {
            body = body.mutate(random, 0.3, Innovations.DETACHED);
            Phenotype ph = body.phenotype(12);
            for (int p = 0; p < ph.n; p++) {
                for (int s = 0; s < 2; s++) {
                    float sum = 0;
                    for (int k = 0; k < Integument.COVERS; k++) {
                        float f = ph.cover(p, s, k);
                        assertTrue(f >= 0 && f <= 1, "a fraction: " + f);
                        sum += f;
                    }
                    assertEquals(1, sum, 1e-4, "covers share the surface");
                }
            }
            float[] whole = ph.bodyCovers();
            for (int s = 0; s < 2; s++) {
                float sum = 0;
                for (int k = 0; k < Integument.COVERS; k++) sum += whole[s * Integument.COVERS + k];
                assertEquals(1, sum, 1e-4);
            }
        }
        // inherited: a child (no mutation) and a cross keep their parents' fractions summing to 1
        Body crossed = Body.cross(body, Body.preset("worm", Genome.FIXED), new SplittableRandom(4));
        for (int p = 0; p < crossed.phenotype(12).n; p++) {
            float sum = 0;
            for (int k = 0; k < Integument.COVERS; k++) sum += crossed.phenotype(12).cover(p, Integument.OUTER, k);
            assertEquals(1, sum, 1e-4);
        }
    }

    @Test
    void foundersBehaveAsBefore() {
        // the founders' skin is the reference: exchange, cilia, mucus and the sole all at 1, nothing heavy
        Phenotype blob = Body.SINGLE.phenotype(12);
        assertEquals(1, blob.permeable[0], 0.05);
        assertEquals(1, blob.ciliaCover, 0.05);
        assertEquals(1, blob.mucus, 0.05);
        assertEquals(1, blob.soleUptake, 1e-4);
        assertEquals(1, blob.soleMucus, 1e-4);
        assertEquals(1, blob.heaviness, 1e-6);
        assertEquals(1, blob.coverSpeed, 1e-6);
        assertEquals(0, blob.mineralVolume, 1e-9);
        assertTrue(Genome.founder(0.2).mouth(12).plain(), "a ciliated mouth handles everything as before");
        assertEquals(Population.ENGULF_RATIO, Genome.founder(0.2).mouth(12).engulfRatio(), 1e-6);
    }

    /** A one-node body with this outer cover (all of it) and inner skeleton. */
    private static Body part(int cover, float mineral, int kind) {
        float[] n = Body.node(0.5f, 0.4f, 0.5f, 1, 0, 0, Innovations.BODY_ROOT);
        float[] w = new float[Integument.COVERS];
        w[cover] = 1;
        Body.covers(n, Integument.OUTER, w);
        n[Body.MINERAL] = mineral;
        n[Body.SKELETON] = kind;
        return Body.of(new float[][]{n}, new float[0][]);
    }

    @Test
    void shellsAndSkeletonsWeighSinkAndSlow() {
        Phenotype bare = part(Integument.BARE, 0, 0).phenotype(12), shell = part(Integument.SHELL, 0, 0).phenotype(12),
                spines = part(Integument.SPINES, 0, 0).phenotype(12), solid = part(Integument.BARE, 1, Integument.BONE).phenotype(12),
                hollow = part(Integument.BARE, 1, Integument.HOLLOW).phenotype(12), hydro = part(Integument.BARE, 1, Integument.HYDROSTATIC).phenotype(12),
                spongy = part(Integument.BARE, 1, Integument.TRABECULAR).phenotype(12), marrow = part(Integument.BARE, 1, Integument.MARROW).phenotype(12);
        System.out.printf(Locale.ROOT, "mass per volume: bare %.3f shell %.3f spines %.3f bone %.3f hollow %.3f spongy %.3f hydrostatic %.3f%n",
                bare.heaviness, shell.heaviness, spines.heaviness, solid.heaviness, hollow.heaviness, spongy.heaviness, hydro.heaviness);
        assertTrue(shell.heaviness > bare.heaviness + 0.1f, "a shell is heavy");
        assertTrue(shell.excess[0] > 5 * bare.excess[0], "and sinks");
        assertTrue(shell.coverSpeed < 0.95f * bare.coverSpeed && spines.coverSpeed < 0.9f * bare.coverSpeed, "armour slows the cilia");
        assertTrue(shell.permeable[0] < 0.5f * bare.permeable[0], "a shell blocks the skin");
        assertTrue(shell.ciliated < 0.5f * Body.SINGLE.phenotype(12).ciliated, "and covers the cilia");
        assertTrue(shell.armour[0] > 0.5f && bare.armour[0] == 0, "and protects");
        assertTrue(shell.mineralVolume > 0.05f, "at a cost");
        // inner skeletons: hollow bone light and stiff for its mass, a fluid skeleton weightless, spongy bone the store
        assertTrue(hollow.heaviness < solid.heaviness && hydro.heaviness < hollow.heaviness);
        float stiffPerMass = (hollow.rigidity[0] / (hollow.heaviness - 1)), solidPerMass = solid.rigidity[0] / (solid.heaviness - 1);
        assertTrue(stiffPerMass > solidPerMass, "hollow bone is stiffer for its weight: " + stiffPerMass + " vs " + solidPerMass);
        assertTrue(spongy.calciumStore > 2 * solid.calciumStore, "spongy bone stores mineral");
        assertTrue(marrow.tissue > solid.tissue, "marrow holds energy");
        assertTrue(hydro.rigidity[0] < 0.2f * solid.rigidity[0], "a fluid skeleton is flexible");
        // in a population: a shelled body sinks and swims slower than a bare one
        Population p = new Population(1);
        Genome g = Genome.founder(0.3).withTrait(Genome.Trait.BUOYANCY, 0);
        int a = p.add(5, 5, 5, 0.3f, 1, 0, withBody(g, part(Integument.BARE, 0, 0)), false);
        int b = p.add(5, 5, 5, 0.3f, 1, 0, withBody(g, part(Integument.SHELL, 0, 0)), false);
        assertTrue(p.buoyancySpeed(b) < p.buoyancySpeed(a) - 0.005f, "heavy shells sink: " + p.buoyancySpeed(b) + " vs " + p.buoyancySpeed(a));
    }

    @Test
    void prerequisitesGateTheNextSkeleton() {
        // only kinds whose precursors are in the toolkit
        assertTrue(Integument.allowed(Integument.HYDROSTATIC, 0));
        assertFalse(Integument.allowed(Integument.CARTILAGE, 0));
        assertTrue(Integument.allowed(Integument.CARTILAGE, Integument.T_HYDRO));
        assertFalse(Integument.allowed(Integument.BONE, Integument.T_HYDRO | Integument.T_CARTILAGE), "bone needs mineral in the skin or teeth first");
        assertTrue(Integument.allowed(Integument.BONE, Integument.T_CARTILAGE | Integument.T_DERMAL));
        assertFalse(Integument.allowed(Integument.HOLLOW, Integument.T_CARTILAGE | Integument.T_DERMAL));
        assertTrue(Integument.allowed(Integument.MARROW, Integument.T_BONE));
        assertFalse(Integument.teethAllowed(Integument.T_HYDRO | Integument.T_CARTILAGE));
        assertFalse(Integument.jawAllowed(Integument.T_HYDRO | Integument.T_DERMAL));
        // along lineages, each kind first appears only after its precursors (mutation, not presets)
        int lineages = 30, reachedBone = 0;
        for (int l = 0; l < lineages; l++) {
            SplittableRandom random = new SplittableRandom(100 + l);
            Body body = Body.SINGLE;
            int[] first = new int[8];
            java.util.Arrays.fill(first, -1);
            for (int gen = 0; gen < 4000; gen++) {
                Body child = body.mutate(random, 0.4, Innovations.DETACHED);
                int before = body.toolkit();
                for (int n = 0; n < child.nodeCount(); n++) {
                    if (child.node(n, Body.MINERAL) <= 0) continue;
                    int kind = Math.round(child.node(n, Body.SKELETON));
                    // a skeleton (or kind) new at this node must have been allowed by the parent's toolkit
                    boolean had = false;
                    for (int m = 0; m < body.nodeCount(); m++) {
                        if (body.nodeId(m) == child.nodeId(n) && body.node(m, Body.MINERAL) > 0 && Math.round(body.node(m, Body.SKELETON)) == kind) had = true;
                    }
                    if (!had) assertTrue(Integument.allowed(kind, before), "kind " + kind + " from toolkit " + before);
                }
                if (child.hard(Body.TEETH) >= 1 && body.hard(Body.TEETH) < 1) assertTrue(Integument.teethAllowed(before), "teeth need dermal mineral");
                if (child.hard(Body.JAW) > 0 && body.hard(Body.JAW) <= 0) assertTrue(Integument.jawAllowed(before), "jaws need cartilage or bone");
                int now = child.toolkit();
                for (int bit = 0; bit < 5; bit++) if ((now & 1 << bit) != 0 && first[bit] < 0) first[bit] = gen;
                body = child;
            }
            if (first[4] >= 0) {
                reachedBone++;
                assertTrue(first[3] >= 0 && first[3] <= first[4], "cartilage before bone");
                assertTrue(first[0] >= 0 && first[0] <= first[3], "a hydrostatic skeleton before cartilage");
                assertTrue(first[1] >= 0 && first[1] <= first[4] || first[2] >= 0 && first[2] <= first[4], "mineral in the skin or teeth before bone");
            }
        }
        System.out.printf(Locale.ROOT, "lineages reaching bone by mutation alone in 4000 generations: %d of %d%n", reachedBone, lineages);
        assertTrue(reachedBone > 0, "bone stays reachable");
    }

    @Test
    void mouthsChangeWhatIsEaten() {
        Mouth ciliated = Mouth.of(Mouth.CILIATED, 0.5f, 0, 0, 0, 0), rasping = Mouth.of(Mouth.RASPING, 0.5f, 0, 0, 0, 0),
                toothed = Mouth.of(Mouth.TOOTHED, 0.5f, 12, 0.6f, 1, 1), noJaw = Mouth.of(Mouth.TOOTHED, 0.5f, 12, 0.6f, 1, 0);
        int mat = Habitat.Food.MAT.ordinal(), plant = Habitat.Food.PLANT.ordinal(), sus = Habitat.Food.SUSPENDED.ordinal();
        assertTrue(rasping.handling()[mat] > ciliated.handling()[mat], "a radula grazes mats");
        assertTrue(toothed.handling()[plant] > rasping.handling()[plant], "teeth and a jaw bite seaweed");
        assertTrue(ciliated.filter() > toothed.filter() && ciliated.handling()[sus] > rasping.handling()[sus], "cilia filter best");
        assertTrue(!ciliated.bites() && toothed.bites() && toothed.biteRatio() > 1, "teeth take chunks off bigger organisms");
        assertTrue(toothed.biteForce() > 2 * noJaw.biteForce(), "a jaw needs a skeleton to work: " + toothed.biteForce() + " vs " + noJaw.biteForce());
        assertTrue(Mouth.of(Mouth.CILIATED, 1, 0, 0, 0, 0).engulfRatio() > ciliated.engulfRatio(), "a wider gape swallows bigger prey");
    }

    /** A holdfast with a stalk standing up from it, in a current, held fast; returns the stalk's state after 1500 ticks. */
    private static BodyState stalkInCurrent(float mineral, float current) {
        float[] holdfast = Body.node(0.5f, 0.15f, 0.5f, 1, 0, 0, Innovations.BODY_ROOT), stalk = Body.node(0.6f, 0.06f, 0.06f, 1, 0, 0, 9107);
        holdfast[Body.MINERAL] = 1;
        stalk[Body.MINERAL] = mineral;
        Phenotype ph = Body.of(new float[][]{holdfast, stalk},
                new float[][]{Body.connection(0, 1, 2, 0, 0, 0, 0, 0, 2.5f, 0, 1, 0, 0, Body.Drive.RHYTHM, 0, 9108)}).phenotype(12);
        BodyState st = new BodyState(ph);
        float s = 0.6f;
        float[] flow = {current, 0, 0}, slip = {0, 0, 0}, network = new float[1];
        for (int t = 0; t < 1500; t++) {
            // held fast to the floor by its holdfast, as the population holds an attached body: it stays put
            st.contactAge = 0;
            BodyPhysics.full(ph, st, s, flow, slip, 1, new EarlyAnimalsTest.Wave(60, 160, 100000, 100000), network, 0, 1);
            st.velocity[0] = -current; // (still, the water flowing past it)
            st.velocity[1] = st.velocity[2] = 0;
        }
        return st;
    }

    @Test
    void jointsBreakUnderExcessLoadAndGoLimp() {
        // an ordinary current: neither breaks; a storm current: the stiff stalk snaps, the soft one bends over
        BodyState softCalm = stalkInCurrent(0, 0.03f), hardCalm = stalkInCurrent(1, 0.03f);
        BodyState softStorm = stalkInCurrent(0, 0.15f), hardStorm = stalkInCurrent(1, 0.15f);
        System.out.printf(Locale.ROOT, "stalk joints: calm soft %.2f hard %.2f; storm soft %.2f hard %.2f (1 broken)%n",
                softCalm.fracture(1), hardCalm.fracture(1), softStorm.fracture(1), hardStorm.fracture(1));
        assertFalse(softCalm.broken(1), "a soft stalk bends in an ordinary current");
        assertFalse(hardCalm.broken(1), "a mineralised one stands");
        assertTrue(hardStorm.broken(1), "a stiff stalk snaps in a storm");
        assertFalse(softStorm.broken(1), "a soft one bends over and lies flat");
        // a broken joint's muscle moves nothing; whole, the same muscle swings it
        float[] a = Body.node(0.5f, 0.3f, 0.3f, 1, 0, 0, Innovations.BODY_ROOT), b = Body.node(0.5f, 0.2f, 0.2f, 1, 0, 0, 9109);
        Phenotype ph = Body.of(new float[][]{a, b},
                new float[][]{Body.connection(0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 1f, Body.Drive.RHYTHM, 0, 9110)}).phenotype(12);
        float[] swing = new float[2];
        for (int k = 0; k < 2; k++) {
            BodyState st = new BodyState(ph);
            if (k == 1) st.fracture[1] = 1;
            float[] network = new float[1];
            for (int t = 0; t < 600; t++) {
                network[0] = t;
                BodyPhysics.full(ph, st, 0.3f, ZERO, ZERO, 1, new EarlyAnimalsTest.Wave(60, 160, 200, 0), network, 0, 1);
                swing[k] = Math.max(swing[k], Math.abs(st.angle[1]));
            }
        }
        assertTrue(swing[1] < 0.2f * swing[0], "limp: " + swing[1] + " vs " + swing[0]);
        // a direct overload on a jointed bone breaks it; a weaker load doesn't
        float[] c = a.clone(), d = b.clone();
        c[Body.MINERAL] = d[Body.MINERAL] = 1;
        Phenotype bones = Body.of(new float[][]{c, d}, new float[][]{Body.connection(0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0.3f, Body.Drive.RHYTHM, 0, 9110)}).phenotype(12);
        BodyState st = new BodyState(bones);
        float limit = BodyPhysics.breakMoment(bones, st, 1, 0.3f);
        assertTrue(limit > 5 * BodyPhysics.breakMoment(ph, new BodyState(ph), 1, 0.3f), "bone makes a joint stronger");
        assertFalse(BodyPhysics.stress(bones, st, 1, 0.9f * limit, 0.3f));
        assertTrue(BodyPhysics.stress(bones, st, 1, 1.1f * limit, 0.3f));
        assertTrue(st.broken(1) && (st.newBreaks & 2) != 0);
    }

    @Test
    void brokenJointsWoundBleedAndHeal() {
        OrganismsTest.Tank tank = new OrganismsTest.Tank(32, 0.33);
        Population p = new Population(5);
        Genome g = Genome.founder(0.3, "worm").withTrait(Genome.Trait.REPAIR, 1).withTrait(Genome.Trait.MUTATION_RATE, 0);
        int k = p.add(16, 16, 16, 0.3f, Population.capacity(0.3f) * 0.9f, 0, g, false);
        Population.Rules rules = new Population.Rules(4, 1000, Genome.Limits.DEFAULT);
        p.tick(tank, rules);
        BodyState b = p.body(k);
        float before = p.damage(k)[1];
        assertTrue(BodyPhysics.stress(b.body, b, 1, 1e9f, p.size(k)));
        for (int t = 0; t < 8; t++) p.tick(tank, rules);
        assertTrue(p.damage(k)[1] > before + 0.1f, "a break wounds the part: " + p.damage(k)[1]);
        assertEquals(1, p.skinStats()[2]);
        int healed = -1;
        for (int t = 0; t < 20000 && !p.dead(k); t++) {
            p.tick(tank, rules);
            if (!p.body(k).broken(1)) { // (a split's halves both keep the break)
                healed = t;
                break;
            }
        }
        System.out.printf(Locale.ROOT, "a broken joint healed after %d ticks%n", healed);
        assertTrue(healed > 200, "slowly: " + healed);
    }

    @Test
    void oldGenomesMigrate() {
        // a cloudina (outer mineral skeleton) and a worm saved in format -11: body nodes of 21 fields, connections of
        // 24, no mouth genes
        for (String plan : new String[]{"cloudina", "worm", "blob"}) {
            Genome today = Genome.founder(0.4, plan);
            float[] old = toFormatEleven(today.encode(), today, plan.equals("cloudina"));
            Genome back = Genome.decode(old, Genome.Limits.DEFAULT);
            assertNotNull(back, plan);
            Body body = back.body();
            assertEquals(Mouth.CILIATED, Math.round(body.hard(Body.MOUTH)));
            for (int c = 0; c < body.connectionCount(); c++) assertEquals(Body.LIGAMENT_DEFAULT, body.connection(c, Body.LIGAMENT), 1e-6);
            Phenotype ph = body.phenotype(12);
            if (plan.equals("cloudina")) {
                for (int n = 0; n < body.nodeCount(); n++) assertEquals(0, body.node(n, Body.EXTERNAL), "the outer skeleton is now a shell");
                assertEquals(0.8f, ph.cover(0, Integument.OUTER, Integument.SHELL), 1e-4);
                assertTrue((body.toolkit() & Integument.T_DERMAL) != 0, "its lineage has dermal mineral");
                assertTrue(ph.armour(0) > 0.5f && ph.mineralVolume() > 0.1f);
            } else {
                assertEquals(Integument.OUTER_DEFAULT[Integument.BARE] / 1f, ph.cover(0, Integument.OUTER, Integument.BARE), 1e-4);
            }
            if (plan.equals("blob")) assertSame(Body.SINGLE, body, "a founder blob is the founder body again");
            // and today's format round-trips
            assertEquals(back.body(), Genome.decode(back.encode(), Genome.Limits.DEFAULT).body());
        }
    }

    /** A body as formats -10 and -11 saved it (nodes of 21 fields, connections of 24, no body-wide genes). */
    static float[] encodeV11(Body body) {
        float[] out = new float[2 + body.nodeCount() * Body.V11_NODE_FIELDS + body.connectionCount() * Body.V11_CONNECTION_FIELDS];
        int k = 0;
        out[k++] = body.nodeCount();
        out[k++] = body.connectionCount();
        for (int n = 0; n < body.nodeCount(); n++) for (int f = 0; f < Body.V11_NODE_FIELDS; f++) out[k++] = body.node(n, f);
        for (int c = 0; c < body.connectionCount(); c++) for (int f = 0; f < Body.V11_CONNECTION_FIELDS; f++) out[k++] = body.connection(c, f);
        return out;
    }

    /** Today's encoding rewritten in format -11 (the body's skin, skeleton kind, ligaments and mouth genes dropped). */
    private static float[] toFormatEleven(float[] today, Genome g, boolean outerSkeleton) {
        int traits = (int) today[1], bodyAt = 2 + traits + 2 + (int) today[2 + traits] * 2 + (int) today[3 + traits] * 5;
        Body body = g.body();
        java.util.List<Float> out = new java.util.ArrayList<>();
        for (int k = 0; k < bodyAt; k++) out.add(today[k]);
        out.set(0, -11f);
        out.add((float) body.nodeCount());
        out.add((float) body.connectionCount());
        for (int n = 0; n < body.nodeCount(); n++) {
            for (int f = 0; f < Body.V11_NODE_FIELDS; f++) {
                float v = body.node(n, f);
                // (as an old cloudina had it: mineral 0.8, outside)
                if (outerSkeleton && f == Body.MINERAL) v = 0.8f;
                if (outerSkeleton && f == Body.EXTERNAL) v = 1;
                out.add(v);
            }
        }
        for (int c = 0; c < body.connectionCount(); c++) for (int f = 0; f < Body.V11_CONNECTION_FIELDS; f++) out.add(body.connection(c, f));
        for (int k = bodyAt + body.encodedLength(); k < today.length; k++) out.add(today[k]);
        float[] in = new float[out.size()];
        for (int k = 0; k < in.length; k++) in[k] = out.get(k);
        return in;
    }
}
