package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Switch genes (sex and morphs), developing body parts and their costs, and genomes saved in earlier layouts. */
class PhenotypeTest {
    /** A founder with these switch genes (and a node per morph switch, same ID). */
    private static Genome withSwitches(Genome g, float[]... switchGenes) {
        Switches sw = new Switches(new float[0]);
        int nodes = g.nodes;
        float[] bias = g.bias;
        int[] ids = g.nodeId;
        for (float[] gene : switchGenes) {
            sw = sw.with(gene);
            if (gene[Switches.ROLE] == Switches.MORPH) {
                bias = java.util.Arrays.copyOf(bias, nodes + 1);
                ids = java.util.Arrays.copyOf(ids, nodes + 1);
                ids[nodes++] = (int) gene[Switches.ID];
            }
        }
        return new Genome(g.traits, nodes, bias, g.from, g.to, g.weight, g.threshold, ids, g.linkId, g.body, sw);
    }

    private static float[] sexSwitch(float low, float high, float threshold) {
        return new float[]{Innovations.SEX_SWITCH, Switches.SEX, low, high, 1, threshold, 0.8f, 0.9f, -1, 0};
    }

    private static float[] morph(int id, float low, float high, int thresholds, float t1, float t2, int biasNode, float gain) {
        return new float[]{id, Switches.MORPH, low, high, thresholds, t1, t2, 0.95f, biasNode, gain};
    }

    /** Newborns of a genome, ticked to their first thinking step (switches drawn) with the given energy share. */
    private static Population newborns(Genome g, int n, float energyShare) {
        Population p = new Population(11);
        for (int k = 0; k < n; k++) p.add(1 + (k % 30), 1 + (k / 30) % 30, 1 + k / 900, 0.1f, Population.capacity(0.1f) * energyShare, 0, g, false);
        OrganismsTest.Tank tank = new OrganismsTest.Tank(64, 0);
        Population.Rules rules = new Population.Rules(4, 1, Genome.Limits.DEFAULT);
        for (int t = 0; t < 4; t++) p.tick(tank, rules);
        return p;
    }

    @Test
    void switchesDrawMorphsWithEvolvableOddsAndBiases() {
        // sex: a quarter female; a three-morph switch with thresholds at 0.3 and 0.8
        Genome g = withSwitches(Genome.founder(0.3), sexSwitch(0, 1, 0.75f), morph(20001, 0, 1, 2, 0.3f, 0.8f, -1, 0));
        assertEquals(0.25, g.femaleChance(), 1e-6);
        double[] odds = g.switches().odds(1);
        assertArrayEquals(new double[]{0.3, 0.5, 0.2}, odds, 1e-6);
        Population p = newborns(g, 3000, 0.5f);
        int females = 0;
        int[] morphs = new int[3];
        for (int i = 0; i < p.count(); i++) {
            assertTrue(p.switchesDrawn(i));
            if (p.female(i)) females++;
            morphs[p.morph(i, 0)]++;
        }
        assertEquals(0.25, females / (double) p.count(), 0.03, "female share");
        for (int c = 0; c < 3; c++) assertEquals(odds[c], morphs[c] / (double) p.count(), 0.03, "morph " + c + " share");
        // each morph is a network input: its own node, held through the network's step
        int node = g.switchNodes()[1];
        assertTrue(node >= Genome.FIXED);
        for (int i = 0; i < 20; i++) assertEquals(p.morph(i, 0) / 2f, p.node(i, node), 1e-6);
        assertEquals(p.node(0, node), p.node(0, Genome.IN_MORPH), 1e-6, "the first morph also feeds the morph input");
        // condition-dependent: biased by energy, well-fed newborns become the upper morph, hungry ones the lower
        Genome byEnergy = withSwitches(Genome.founder(0.3), sexSwitch(0, 1, 0.5f), morph(20002, 0.45f, 0.55f, 1, 0.5f, 0.9f, Genome.IN_ENERGY, 1));
        Population fed = newborns(byEnergy, 400, 0.95f), hungry = newborns(byEnergy, 400, 0.05f);
        int fedUpper = 0, hungryUpper = 0;
        for (int i = 0; i < 400; i++) {
            if (fed.morph(i, 0) == 1) fedUpper++;
            if (hungry.morph(i, 0) == 1) hungryUpper++;
        }
        assertTrue(fedUpper > 380 && hungryUpper < 20, "condition-dependent switch: " + fedUpper + " fed vs " + hungryUpper + " hungry");
        // sex-limited: biased by the female input (the sex switch is drawn first): females the upper morph, males the lower
        Genome bySex = withSwitches(Genome.founder(0.3), sexSwitch(0, 1, 0.5f), morph(20003, 0.45f, 0.55f, 1, 0.5f, 0.9f, Genome.IN_SEX, 1));
        Population mixed = newborns(bySex, 600, 0.5f);
        int agree = 0, females2 = 0;
        for (int i = 0; i < mixed.count(); i++) {
            if ((mixed.morph(i, 0) == 1) == mixed.female(i)) agree++;
            if (mixed.female(i)) females2++;
        }
        assertEquals(mixed.count(), agree, "a sex-limited morph follows sex exactly");
        assertTrue(females2 > 200 && females2 < 400, "both sexes present: " + females2);
    }

    @Test
    void switchGenesArriseDuplicateAndAreLost() {
        java.util.random.RandomGenerator random = java.util.random.RandomGeneratorFactory.of("L64X128MixRandom").create(31);
        Genome.Limits limits = new Genome.Limits(32, 64, 0.1, 0.25, 8);
        Innovations innovations = new Innovations();
        Genome g = Genome.founder(0.2);
        int most = 0, appeared = 0, lost = 0;
        for (int k = 0; k < 20000; k++) {
            Genome next = g.mutate(random, limits, innovations);
            int before = g.switches().morphs(), after = next.switches().morphs();
            if (after > before) appeared++;
            if (after < before) lost++;
            g = next;
            Switches sw = g.switches();
            assertEquals(1, java.util.stream.IntStream.range(0, sw.count()).filter(sw::sex).count(), "exactly one sex switch");
            assertTrue(sw.count() <= Switches.MAX_SWITCHES);
            int[] nodes = g.switchNodes();
            for (int s2 = 0; s2 < sw.count(); s2++) if (!sw.sex(s2)) assertTrue(nodes[s2] >= Genome.FIXED, "a morph switch without its node");
            most = Math.max(most, sw.morphs());
            if (k % 1000 == 0) assertArrayEquals(g.encode(), Genome.decode(g.encode(), limits, innovations).encode());
        }
        assertTrue(appeared > 5 && lost > 0 && most >= 2, "switches should arise, copy and go: " + appeared + " arose, " + lost + " lost, at most " + most);
        // recombination keeps the mother's switches (and their nodes)
        Genome other = Genome.founder(0.6);
        for (int k = 0; k < 3000; k++) other = other.mutate(random, limits, innovations);
        Genome child = Genome.cross(g, other, random, limits);
        for (int k = 0; k < g.switches().count(); k++) {
            int id = g.switches().id(k);
            boolean found = false;
            for (int c = 0; c < child.switches().count(); c++) if (child.switches().id(c) == id) found = true;
            assertTrue(found, "the mother's switch " + id + " was lost in recombination");
        }
        int[] childNodes = child.switchNodes();
        for (int c = 0; c < child.switches().count(); c++) if (!child.switches().sex(c)) assertTrue(childNodes[c] >= Genome.FIXED);
    }

    @Test
    void genomesWithSexAndMorphTraitsBecomeSwitches() {
        // layout -5: 28 traits (the last six: sex low, high, threshold, morph low, high, threshold), no switch genes
        // (built from today's founder: its first 22 traits, the old network layout (18 fixed nodes), no switches)
        float[] today = Genome.founder(0.4).encode();
        int traits = (int) today[1], oldTraits = 22;
        int afterTraits = 2 + traits, nodes = (int) today[afterTraits], links = (int) today[afterTraits + 1];
        java.util.List<Float> v = new java.util.ArrayList<>();
        v.add(-5f);
        v.add((float) (oldTraits + 6));
        for (int k = 0; k < oldTraits; k++) v.add(today[2 + k]);
        for (float x : new float[]{0.2f, 1f, 0.6f, 0f, 1f, 0.3f}) v.add(x);
        int skipped = 0;
        for (int n = 0; n < Genome.FIXED; n++) if (Genome.remapBack(n) < 0) skipped++;
        v.add((float) (nodes - skipped));
        v.add((float) links);
        int p = afterTraits + 2;
        for (int n = 0; n < nodes; n++, p += 2) {
            if (Genome.remapBack(n) < 0) continue; // not in the old layout
            v.add(today[p]);
            v.add(today[p + 1]);
        }
        for (int k = 0; k < links; k++, p += 5) {
            v.add((float) Genome.remapBack((int) today[p]));
            v.add((float) Genome.remapBack((int) today[p + 1]));
            for (int f = 2; f < 5; f++) v.add(today[p + f]);
        }
        int bodyEnd = p + 2 + (int) today[p] * Body.NODE_FIELDS + (int) today[p + 1] * Body.CONNECTION_FIELDS;
        for (; p < bodyEnd; p++) v.add(today[p]);
        float[] v5 = new float[v.size()];
        for (int k = 0; k < v5.length; k++) v5[k] = v.get(k);
        Genome g = Genome.decode(v5, Genome.Limits.DEFAULT, new Innovations());
        assertNotNull(g);
        Switches sw = g.switches();
        assertEquals(2, sw.count());
        assertEquals(0.5, g.femaleChance(), 1e-5, "sex: 0.2-1 against 0.6");
        assertEquals(0.7, sw.odds(sw.morphIndex(0))[1], 1e-5, "morph: 0-1 against 0.3");
        assertEquals(Genome.FIXED + 1, g.nodes(), "the morph switch has a node of its own");
    }

    @Test
    void growingCostsResorbingIsSlowAndWeakens() {
        Body preset = Body.preset("paddler", Genome.FIXED);
        float[] nodes = preset.nodes.clone();
        nodes[Body.NODE_FIELDS + Body.SIZE_NODE] = Genome.FIXED; // the rhythm node: on, the paddles grow; off, they shrink
        nodes[Body.NODE_FIELDS + Body.SIZE_MIN] = 0.2f;
        Phenotype ph = new Body(nodes, preset.connections).phenotype(12);
        BodyState st = new BodyState(ph);
        float[] network = new float[32];
        network[Genome.FIXED] = 1;
        float grown = 0;
        int growTicks = 0;
        while (st.scale[1] < 0.9f) {
            grown += BodyPhysics.develop(ph, st, network, 0, 32, 4, 0.3f);
            growTicks += 4;
        }
        assertTrue(grown > 0, "growing costs energy");
        assertEquals(0, st.condition[1], 1e-6, "growing doesn't weaken");
        network[Genome.FIXED] = 0;
        float back = 0;
        int shrinkTicks = 0;
        float worst = 0;
        while (st.scale[1] > 0.3f) {
            back -= BodyPhysics.develop(ph, st, network, 0, 32, 4, 0.3f);
            shrinkTicks += 4;
            worst = Math.max(worst, st.condition[1]);
        }
        assertTrue(shrinkTicks > 2 * growTicks, "resorbing is slower: " + shrinkTicks + " ticks against " + growTicks);
        assertTrue(back > 0 && back < 0.3f * grown, "resorbing gives back only a fraction: " + back + " of " + grown);
        assertTrue(worst > 0.5f, "a shrinking part is weakened: condition " + worst);
        // a weakened part's muscle is weaker and dearer
        BodyState fine = new BodyState(ph), weak = new BodyState(ph);
        java.util.Arrays.fill(fine.scale, 1);
        java.util.Arrays.fill(weak.scale, 1);
        weak.condition[1] = weak.condition[2] = 1;
        float[] drive = new float[32];
        drive[Genome.FIXED] = 1;
        float costFine = 0, costWeak = 0;
        for (int t = 0; t < 150; t++) {
            costFine += BodyPhysics.muscles(ph, fine, PreNeuralControl.INSTANCE, drive, 0, 32, 0.3f, 1);
            costWeak += BodyPhysics.muscles(ph, weak, PreNeuralControl.INSTANCE, drive, 0, 32, 0.3f, 1);
        }
        assertTrue(Math.abs(weak.angle[1] - ph.relaxed[1]) < Math.abs(fine.angle[1] - ph.relaxed[1]), "weaker muscle");
        assertTrue(costWeak > costFine, "dearer muscle");
        // condition recovers once the shrinking stops
        network[Genome.FIXED] = 0;
        for (int t = 0; t < 1000; t++) BodyPhysics.develop(ph, st, network, 0, 32, 4, 0.3f);
        assertTrue(st.condition[1] < worst, "recovering");
        BodyState saved = new BodyState(ph);
        assertTrue(saved.load(st.save()));
        assertEquals(st.condition[1], saved.condition[1]);
    }

    @Test
    void bodyPartsDevelopFromTheNetwork() {
        // the paddler, its paddles sized by the constant node: they start small and grow to full size
        Body preset = Body.preset("paddler", Genome.FIXED);
        float[] nodes = preset.nodes.clone();
        nodes[Body.NODE_FIELDS + Body.SIZE_NODE] = Genome.IN_ONE;
        nodes[Body.NODE_FIELDS + Body.SIZE_MIN] = 0.1f;
        Body body = new Body(nodes, preset.connections);
        Phenotype ph = body.phenotype(12);
        BodyState st = new BodyState(ph);
        assertEquals(0.1f, st.scale[1], 1e-6, "a developing part starts at its minimum");
        assertEquals(1, st.scale[0], 1e-6, "parts without a size node are full size");
        float reach0 = Math.abs(st.position[1 * 3 + 2] - st.position[2]);
        float[] network = new float[32];
        network[Genome.IN_ONE] = 1;
        for (int t = 0; t < 2000; t++) BodyPhysics.develop(ph, st, network, 0, 32, 4, 0.3f);
        assertTrue(st.scale[1] > 0.95f, "grown: " + st.scale[1]);
        BodyPhysics.pose(ph, st);
        float reach1 = Math.abs(st.position[1 * 3 + 2] - st.position[2]);
        assertTrue(reach1 > reach0, "a grown paddle reaches further out (" + reach0 + " -> " + reach1 + ")");
        // with the node off it stays at its minimum
        BodyState off = new BodyState(ph);
        for (int t = 0; t < 2000; t++) BodyPhysics.develop(ph, off, new float[32], 0, 32, 4, 0.3f);
        assertEquals(0.1f, off.scale[1], 1e-4);
        // the saved state keeps the sizes; recombination keeps size nodes on network nodes
        BodyState back = new BodyState(ph);
        assertTrue(back.load(st.save()));
        assertEquals(st.scale[1], back.scale[1]);
    }

    @Test
    void genomesFromLastRoundLoadRemapped() {
        // a genome saved with 16 fixed nodes (9 sensors, 7 outputs) and innovation IDs: one hidden node (index 16)
        int oldTraits = 22, oldFixed = 16, links = 2;
        float[] old = new float[2 + oldTraits + 2 + 17 * 2 + links * 5 + 2 + Body.V4_NODE_FIELDS];
        int p = 0;
        old[p++] = -4;
        old[p++] = oldTraits;
        for (int k = 0; k < oldTraits; k++) old[p++] = (float) Genome.Trait.values()[k].initial;
        old[p++] = 17;
        old[p++] = links;
        for (int n = 0; n < 17; n++) {
            old[p++] = n == 16 ? 0.3f : 0;
            old[p++] = n < oldFixed ? n : 12345;
        }
        // one (6) -> cilia (old 9); hidden (old 16) -> spawn (old 14)
        float[][] l = {{6, 9, 0.5f, 0, 1000 + (6 * 16 + 9) * 4}, {16, 14, 0.7f, 0.1f, 20000}};
        for (float[] link : l) for (float v : link) old[p++] = v;
        old[p++] = 1;
        old[p++] = 0;
        float[] node = {0.5f, 0.4f, 0.5f, 1, 0, 0, Body.FAT_CAP_DEFAULT, Body.FAT_RATE_DEFAULT, Body.FAT_RATE_DEFAULT, Innovations.BODY_ROOT};
        System.arraycopy(node, 0, old, p, node.length);
        Genome g = Genome.decode(old, Genome.Limits.DEFAULT, new Innovations());
        assertNotNull(g);
        assertEquals(Genome.FIXED + 1, g.nodes());
        assertEquals(12345, g.nodeId[Genome.FIXED], "the hidden node keeps its marking");
        assertEquals(0.3f, g.bias[Genome.FIXED], 1e-6);
        assertEquals(Genome.IN_ONE, g.from[0]);
        assertEquals(Genome.OUT_CILIA, g.to[0]);
        assertEquals(Innovations.fixedLink(Genome.IN_ONE, Genome.OUT_CILIA, 0), g.linkId[0], "fixed links take today's reserved IDs");
        assertEquals(Genome.FIXED, g.from[1]);
        assertEquals(Genome.OUT_SPAWN, g.to[1]);
        assertEquals(20000, g.linkId[1]);
        assertSame(Body.SINGLE, g.body());
        assertEquals(Switches.FOUNDER, g.switches(), "sex switch by default");
    }
}
