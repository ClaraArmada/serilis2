package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/** Acid water and shells (3 December 2026): what dissolves below saturation, what doesn't, and what it costs. */
class AcidityTest {
    /** A tank with set carbonate chemistry, counting the carbonate exchanged with its water. */
    static final class Acid extends OrganismsTest.Tank {
        final float ph, calcite, aragonite;
        double dissolved, taken;

        Acid(float ph, float calcite, float aragonite) {
            super(16, 0.3);
            this.ph = ph;
            this.calcite = calcite;
            this.aragonite = aragonite;
        }

        @Override
        public boolean carbonate(double x, double y, double z, float[] out) {
            out[0] = ph;
            out[1] = calcite;
            out[2] = aragonite;
            return true;
        }

        @Override
        public void calcify(double x, double y, double z, float mol) {
            if (mol > 0) dissolved += mol;
            else taken -= mol;
        }
    }

    private static Genome withBody(Genome g, Body b) {
        return new Genome(g.traits, g.nodes, g.bias, g.from, g.to, g.weight, g.threshold, g.nodeId, g.linkId, b, g.switches, g.openings, g.organs)
                .withProfile(g.profile());
    }

    /** A single cube covered with one cover. */
    private static Body part(int cover) {
        float[] w = new float[Integument.COVERS];
        w[cover] = 1;
        return part(w);
    }

    /** A single cube with these cover weights on its outer surface. */
    private static Body part(float[] w) {
        float[] n = Body.node(0.5f, 0.4f, 0.5f, 1, 0, 0, Innovations.BODY_ROOT);
        Body.covers(n, Integument.OUTER, w);
        return Body.of(new float[][]{n}, new float[0][]);
    }

    private static Genome shelled(double aragonite) {
        return withBody(Genome.founder(0.3), part(Integument.SHELL)).withTrait(Genome.Trait.ARAGONITE, aragonite)
                .withTrait(Genome.Trait.MUTATION_RATE, 0).withTrait(Genome.Trait.SPLIT_ENERGY, 0.98);
    }

    /** One organism of this genome run 4000 ticks in this water: {shell left, energy, count, dead}. */
    private static float[] run(Genome g, Acid water) {
        Population p = new Population(11);
        p.add(8, 8, 8, 0.3f, Population.capacity(0.3f) * 0.8f, 0, g, false);
        Population.Rules rules = new Population.Rules(4, 200, Genome.Limits.DEFAULT);
        for (int t = 0; t < 4000; t++) p.tick(water, rules);
        assertTrue(p.count() >= 1);
        return new float[]{p.shellIntegrity(0), p.energy(0), p.count(), p.dead(0) ? 1 : 0};
    }

    @Test
    void shellsDissolveBelowSaturationButNotAbove() {
        Acid corrosive = new Acid(7.6f, 0.5f, 0.33f), saturated = new Acid(8.1f, 5, 3.3f);
        float[] lost = run(shelled(0.5), corrosive), kept = run(shelled(0.5), saturated);
        System.out.printf("shell left after 4000 ticks: corrosive %.3f, saturated %.3f; carbonate dissolved into the water %.4f mol%n", lost[0], kept[0], corrosive.dissolved);
        assertTrue(lost[0] < 0.85f, "a shell dissolves at Ω 0.4: " + lost[0]);
        assertEquals(1, kept[0], 1e-6, "and not in saturated water");
        assertTrue(corrosive.dissolved > 0, "its carbonate goes into the water");
        assertEquals(0, saturated.dissolved, 1e-9);
    }

    @Test
    void aragoniteGoesFirst() {
        // calcite still saturated, aragonite not: an aragonite shell dissolves, a calcite one doesn't
        Acid between = new Acid(7.8f, 1.3f, 0.85f);
        float aragonite = run(shelled(1), between)[0], calcite = run(shelled(0), between)[0];
        assertTrue(aragonite < 0.99f, "aragonite dissolves: " + aragonite);
        assertEquals(1, calcite, 1e-6, "calcite holds");
    }

    @Test
    void organicCoversAndSilicaAreSpared() {
        Acid corrosive = new Acid(7.6f, 0.3f, 0.2f), saturated = new Acid(7.6f, 5, 3.3f);
        // a chitin-like cuticle and no mineral: nothing to dissolve, and its life goes exactly as in saturated water
        Genome cuticle = Genome.founder(0.3).withTrait(Genome.Trait.CUTICLE, 1).withTrait(Genome.Trait.MUTATION_RATE, 0).withTrait(Genome.Trait.SPLIT_ENERGY, 0.98);
        float[] a = run(cuticle, corrosive), b = run(cuticle, saturated);
        assertEquals(1, a[0]);
        assertEquals(b[1], a[1], 0, "a soft body with a cuticle doesn't care about carbonate saturation");
        assertEquals(0, corrosive.dissolved, 1e-9);
        // a periostracum (an organic cuticle over the shell) slows dissolution
        // (half shell, half bare skin, so a cuticle over it doesn't suffocate it)
        Genome half = withBody(Genome.founder(0.3), part(new float[]{0.5f, 0, 0.5f, 0, 0, 0})).withTrait(Genome.Trait.MUTATION_RATE, 0).withTrait(Genome.Trait.SPLIT_ENERGY, 0.98);
        float[] bareRun = run(half, new Acid(7.6f, 0.3f, 0.2f)), coveredRun = run(half.withTrait(Genome.Trait.CUTICLE, 1), new Acid(7.6f, 0.3f, 0.2f));
        assertEquals(0, bareRun[3] + coveredRun[3], "both alive");
        System.out.printf("bare shell %s, with a periostracum %s%n", java.util.Arrays.toString(bareRun), java.util.Arrays.toString(coveredRun));
        float bare = bareRun[0], covered = coveredRun[0];
        assertTrue(1 - covered < 0.5f * (1 - bare), "a periostracum slows it: " + covered + " vs " + bare);
        // sponges' spicules are silica
        Genome sponge = Lineage.SPONGE.founder(new SplittableRandom(1), 15);
        Genome glass = withBody(sponge, part(Integument.SHELL)).withTrait(Genome.Trait.MUTATION_RATE, 0);
        assertTrue(Population.silica(glass));
        Acid acid = new Acid(7.6f, 0.3f, 0.2f);
        assertEquals(1, run(glass, acid)[0], 1e-6, "silica doesn't dissolve");
        assertEquals(0, acid.dissolved, 1e-9);
    }

    @Test
    void acidWaterCostsSoftBodiesToo() {
        Genome soft = Genome.founder(0.3).withTrait(Genome.Trait.MUTATION_RATE, 0).withTrait(Genome.Trait.SPLIT_ENERGY, 0.98);
        float normal = run(soft, new Acid(8.1f, 5, 3.3f))[1], acid = run(soft, new Acid(6.2f, 0.05f, 0.03f))[1];
        assertTrue(acid < normal, "ion regulation at pH 6.2 costs energy: " + acid + " vs " + normal);
    }

    @Test
    void shellsCostMoreToGrowWhereBarelySaturated() {
        // growing from small, in water just saturated against water easily so: the shell costs more energy
        Genome g = shelled(0.5).withTrait(Genome.Trait.MAX_SIZE, 0.6);
        float easy = run(g, new Acid(8.1f, 6, 4))[1], hard = run(g, new Acid(7.8f, 1.2f, 1.05f))[1];
        assertTrue(hard < easy, "calcifying near saturation costs more: " + hard + " vs " + easy);
    }
}
