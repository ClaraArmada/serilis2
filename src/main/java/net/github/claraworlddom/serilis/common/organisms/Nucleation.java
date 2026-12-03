package net.github.claraworlddom.serilis.common.organisms;

import java.util.random.RandomGenerator;

/**
 * The first multicellular organisms arising from the world (in periods that allow it): where microbial mats are dense
 * and the water carries oxygen and food, cells stay together after dividing and a colonial cluster of a few identical
 * units starts (as colonial choanoflagellates, volvocine algae and slime moulds do today). Each gets a random
 * {@link CellProfile}; nothing here decides which survive: the rules for feeding, walls, oxygen and growth do (a
 * rigid phagotroph can't eat, a phototroph in the dark starves, an osmotroph off detritus finds little).
 * <p>
 * The genome is a founder's (traits jittered a little), one body node of 2-4 repeated units (one part: cheap, drawn as
 * its units), and a simple network: it feeds where there is food, grows when fed, splits when full, beats its cilia a
 * little, turns now and then, and holds on to what it touches as strongly as a random link says (some settle, some
 * drift).
 */
public final class Nucleation {
    private Nucleation() {
    }

    /** A cluster's size (blocks across): a unit is about 5 cm. */
    public static float size(int units) {
        return 0.05f * (float) Math.cbrt(units);
    }

    public static Genome genome(RandomGenerator random, CellProfile profile, int units, float celsius) {
        Genome.Trait[] all = Genome.Trait.values();
        float[] traits = new float[all.length];
        for (Genome.Trait t : all) {
            // (the kinds-of-life traits after THERMAL_BREADTH start at their defaults, drawing nothing: clusters stay as
            // they were drawn before those traits existed)
            if (t.ordinal() > Genome.Trait.THERMAL_BREADTH.ordinal()) {
                traits[t.ordinal()] = (float) t.initial;
                continue;
            }
            double v = t.initial + random.nextGaussian() * 0.05 * (t.max - t.min);
            traits[t.ordinal()] = (float) Math.clamp(v, t.min, t.max);
        }
        double hue = random.nextDouble();
        traits[Genome.Trait.HUE.ordinal()] = (float) hue;
        traits[Genome.Trait.TRANSLUCENCY.ordinal()] = Genome.defaultTranslucency(hue);
        traits[Genome.Trait.THERMAL_OPTIMUM.ordinal()] = (float) Math.clamp(celsius, Genome.Trait.THERMAL_OPTIMUM.min, Genome.Trait.THERMAL_OPTIMUM.max);
        traits[Genome.Trait.MAX_SIZE.ordinal()] = (float) (0.12 + random.nextDouble() * 0.15);
        traits[Genome.Trait.MAKES_EGGS.ordinal()] = traits[Genome.Trait.MAKES_SPERM.ordinal()] = 0.1f;
        short[][] links = {{Genome.IN_ONE, Genome.OUT_CILIA}, {Genome.IN_NOISE, Genome.OUT_TURN}, {Genome.IN_ENERGY, Genome.OUT_SPLIT},
                {Genome.IN_FOOD, Genome.OUT_FEED}, {Genome.IN_ONE, Genome.OUT_FEED}, {Genome.IN_FOOD, Genome.OUT_GROW},
                {Genome.IN_ENERGY, Genome.OUT_GROW}, {Genome.IN_TOUCH, Genome.OUT_ATTACH}};
        float[] weights = {0.4f, 0.8f, 1.0f, 1.0f, 0.3f, 1.0f, 1.0f, (float) (random.nextDouble() * 1.6)};
        float[] thresholds = {0, 0.4f, 0.6f, 0, 0, 0, 0.5f, 0};
        int n = links.length;
        short[] from = new short[n], to = new short[n];
        float[] w = new float[n], t = new float[n];
        int[] ids = new int[n];
        for (int k = 0; k < n; k++) {
            from[k] = links[k][0];
            to[k] = links[k][1];
            w[k] = weights[k] * (float) (0.75 + random.nextDouble() * 0.5);
            t[k] = thresholds[k];
            ids[k] = Innovations.fixedLink(from[k], to[k], 0);
        }
        int[] nodeIds = new int[Genome.FIXED];
        for (int k = 0; k < nodeIds.length; k++) nodeIds[k] = k;
        // one node of identical units (cells or small modules side by side), a little flattened, of random proportions
        float[] node = Body.node((float) (0.3 + random.nextDouble() * 0.3), (float) (0.2 + random.nextDouble() * 0.3),
                (float) (0.3 + random.nextDouble() * 0.3), 1, 0, 0, Innovations.BODY_ROOT);
        node[Body.UNITS] = units;
        Body body = Body.of(new float[][]{node}, new float[0][]);
        return new Genome(traits, Genome.FIXED, new float[Genome.FIXED], from, to, w, t, nodeIds, ids, body, Switches.FOUNDER, Openings.FOUNDER,
                Organs.FOUNDER, profile);
    }
}
