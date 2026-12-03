package net.github.claraworlddom.serilis.client.organisms;

import net.github.claraworlddom.serilis.common.network.OrganismFlags;
import net.github.claraworlddom.serilis.common.organisms.Genome;
import net.github.claraworlddom.serilis.common.organisms.Habitat;
import net.github.claraworlddom.serilis.common.organisms.Population;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The sound rules against real simulated bodies, through the real snapshot encoding and decoding: strokes are heard
 * about as often as the bodies actually stroke, still bodies are silent, and the flags say what the organisms are.
 */
class OrganismSoundCalibrationTest {
    /** Still water everywhere with a floor at y = 0, and food on it. */
    static final Habitat POOL = new Habitat() {
        @Override
        public Medium medium(int x, int y, int z) {
            return y < 0 ? Medium.SOLID : Medium.WATER;
        }

        @Override
        public float food(int x, int y, int z) {
            return y == 0 ? 1 : 0;
        }

        @Override
        public float eat(int x, int y, int z, float amount) {
            return y == 0 ? amount : 0;
        }

        @Override
        public void current(double x, double y, double z, long time, float[] out) {
            out[0] = out[1] = out[2] = 0;
        }

        @Override
        public void deposit(int x, int y, int z, float size) {
        }
    };

    static final int SYNC = OrganismSoundRules.SNAPSHOT_TICKS;

    /** Runs one demonstration body for {@code ticks}, snapshotting as the server does: strokes heard, and snapshots flagged contracting. */
    private static int[] strokes(String plan, float size, int ticks) {
        Population p = new Population(7);
        // (no mutation: the halves of its splits keep its rhythm; which mutations strike depends on every gene the
        // genome has, so a mutating run is about the random sequence, not the sounds)
        p.add(20, 3, 20, size, Population.capacity(size), 0, Genome.founder(0.3, plan).withTrait(Genome.Trait.MUTATION_RATE, 0), false);
        Population.Rules rules = new Population.Rules(4, 4, new Genome.Limits(Genome.FIXED + 4, 64, 0, 0.25, Genome.Limits.DEFAULT_PARTS));
        OrganismFlags.Tracker tracker = new OrganismFlags.Tracker();
        OrganismSoundRules.Voices voices = new OrganismSoundRules.Voices(4);
        int onsets = 0, flagged = 0;
        StringBuilder trace = new StringBuilder();
        for (int t = 0; t < ticks; t++) {
            p.tick(POOL, rules);
            if (t % SYNC != 0 || p.dead(0)) continue;
            byte f = OrganismFlags.of(p, 0, p.genome(0).body().phenotype(p.maxParts()), tracker);
            boolean contracting = (f & OrganismFlags.FLAG_CONTRACTING) != 0;
            int slot = voices.slot((int) p.id(0), t);
            boolean stroke = voices.stroke(slot, contracting);
            if (stroke) {
                onsets++;
                trace.append(' ').append(t / 20);
            }
            if (contracting) flagged++;
        }
        System.out.printf(Locale.ROOT, "%-8s strokes heard at (s):%s%n", plan, trace);
        return new int[]{onsets, flagged};
    }

    @Test
    void strokesFollowTheBodiesRhythm() {
        // the demonstration bodies' rhythm is a ~45 s sawtooth: 2400 ticks hold about two and a half cycles
        int ticks = 2400;
        for (String plan : new String[]{"medusa", "paddler", "worm", "crawler", "radial"}) {
            int[] r = strokes(plan, 0.4f, ticks);
            System.out.printf(Locale.ROOT, "%-8s %d strokes heard in %d s, %d snapshots contracting%n", plan, r[0], ticks / 20, r[1]);
            assertTrue(r[0] >= 1, plan + ": its strokes are heard");
            assertTrue(r[0] <= 12, plan + ": a sound per stroke, not per snapshot: " + r[0]);
        }
    }

    @Test
    void aStillBodyMakesNoStrokes() {
        // a blob has no muscles
        assertEquals(0, strokes("blob", 0.3f, 800)[0]);
    }

    @Test
    void flagsDescribeTheOrganisms() {
        Population p = new Population(3);
        p.spawn(20, 3, 20, 0.3);
        p.spawn(22, 3, 20, 0.3, "medusa");
        p.spawn(24, 3, 20, 0.3, "cloudina");
        Population.Rules rules = new Population.Rules(4, 8, Genome.Limits.DEFAULT);
        OrganismFlags.Tracker tracker = new OrganismFlags.Tracker();
        int fed = 0, cilia = 0, seen = 0;
        long[] ids = {p.id(0), p.id(1), p.id(2)};
        byte[] last = new byte[3];
        for (int t = 0; t < 800; t++) {
            p.tick(POOL, rules);
            if (t % SYNC != 0) continue;
            for (int i = 0; i < p.count(); i++) {
                byte f = OrganismFlags.of(p, i, p.genome(i).body().phenotype(p.maxParts()), tracker);
                for (int k = 0; k < 3; k++) if (p.id(i) == ids[k]) last[k] = f;
                seen++;
                if ((f & OrganismFlags.FLAG_FEEDING) != 0) fed++;
                if ((f & OrganismFlags.CILIA_MASK) != 0) cilia++;
            }
        }
        assertEquals(0, last[0] & (OrganismFlags.FLAG_JELLY | OrganismFlags.FLAG_MINERAL | OrganismFlags.FLAG_DEAD), "a founder blob: soft, alive");
        assertNotEquals(0, last[1] & OrganismFlags.FLAG_JELLY, "a medusa is jelly");
        assertNotEquals(0, last[2] & OrganismFlags.FLAG_MINERAL, "cloudina has a skeleton");
        assertTrue(cilia > 0, "founders beat their cilia");
        System.out.printf(Locale.ROOT, "over 800 ticks: %d snapshots of an organism feeding, %d with cilia beating (of %d)%n", fed, cilia, seen);
        assertTrue(fed > 0, "food on the floor gets eaten");
    }

    @Test
    void theFeedTrackerSeesOnlyARise() {
        OrganismFlags.Tracker tracker = new OrganismFlags.Tracker();
        assertFalse(tracker.fed(1, 0.5f, 100), "first look: nothing known");
        assertFalse(tracker.fed(1, 0.4f, 104), "digesting");
        assertTrue(tracker.fed(1, 0.6f, 108), "swallowed");
        assertTrue(tracker.fed(1, 0.6f, 108), "a second player asks the same tick");
        assertTrue(tracker.fed(1, 0.6f, 112));
        assertFalse(tracker.fed(1, 0.6f, 120), "over");
        assertFalse(tracker.contracting(1, 0.0f, 100));
        assertTrue(tracker.contracting(1, 0.2f, 104), "activation rising");
        assertTrue(tracker.contracting(1, 0.2f, 104), "a second player asks the same tick");
        assertTrue(tracker.contracting(1, 0.4f, 108));
        assertFalse(tracker.contracting(1, 0.405f, 112), "holding");
        assertFalse(tracker.contracting(1, 0.1f, 116), "relaxing");
    }

    @Test
    void flagsRoundTrip() {
        for (int c = 0; c < 4; c++) {
            byte f = OrganismFlags.flags(false, c, c == 1, c == 2, c == 3, c != 3, c == 0);
            assertEquals(c, (f & OrganismFlags.CILIA_MASK) >> OrganismFlags.CILIA_SHIFT);
            assertEquals(0, f & OrganismFlags.FLAG_DEAD);
            assertEquals(c == 1, (f & OrganismFlags.FLAG_FEEDING) != 0);
            assertEquals(c == 2, (f & OrganismFlags.FLAG_EXPELLING) != 0);
            assertEquals(c == 3, (f & OrganismFlags.FLAG_JELLY) != 0);
            assertEquals(c != 3, (f & OrganismFlags.FLAG_MINERAL) != 0);
            assertEquals(c == 0, (f & OrganismFlags.FLAG_CONTRACTING) != 0);
        }
        assertEquals(OrganismFlags.FLAG_DEAD, OrganismFlags.flags(true, 0, false, false, false, false, false));
        assertEquals(0, OrganismFlags.ciliaLevel(0.01f));
        assertEquals(3, OrganismFlags.ciliaLevel(0.9f));
    }

    @Test
    void everySoundHasItsClipsAndSubtitle() throws Exception {
        java.nio.file.Path res = java.nio.file.Path.of("src/main/resources/assets/serilis");
        String sounds = java.nio.file.Files.readString(res.resolve("sounds.json"));
        String lang = java.nio.file.Files.readString(res.resolve("lang/en_us.json"));
        for (OrganismSoundRules.Kind k : OrganismSoundRules.Kind.values()) {
            assertTrue(sounds.contains("\"organism." + k.path + "\""), k.path);
            assertTrue(lang.contains("\"sounds.serilis.organism." + k.path + "\""), k.path);
            assertTrue(java.nio.file.Files.exists(res.resolve("sounds/organism/" + k.path + "_1.ogg")), k.path);
        }
        // every clip sounds.json names exists
        var m = java.util.regex.Pattern.compile("\"serilis:(organism/[a-z_0-9]+)\"").matcher(sounds);
        int clips = 0;
        while (m.find()) {
            assertTrue(java.nio.file.Files.exists(res.resolve("sounds/" + m.group(1) + ".ogg")), m.group(1));
            clips++;
        }
        assertTrue(clips >= 40, "several variants each: " + clips);
    }

    @Test
    void costsAreSmall() {
        // the server's share: the flags for 1000 organisms (one snapshot for one player)
        Population p = new Population(11);
        String[] plans = {"blob", "medusa", "paddler", "worm", "cloudina"};
        for (int k = 0; k < 1000; k++) p.spawn(20 + k % 30, 3 + (k / 30) % 10, 20 + k / 300, k / 1000.0, plans[k % plans.length]);
        Population.Rules rules = new Population.Rules(4, 2000, Genome.Limits.DEFAULT);
        for (int t = 0; t < 8; t++) p.tick(POOL, rules);
        OrganismFlags.Tracker tracker = new OrganismFlags.Tracker();
        long best = Long.MAX_VALUE;
        int sink = 0;
        // (the encoder has each body's form at hand already)
        var forms = new net.github.claraworlddom.serilis.common.organisms.Phenotype[p.count()];
        for (int i = 0; i < p.count(); i++) forms[i] = p.genome(i).body().phenotype(p.maxParts());
        for (int round = 0; round < 50; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < p.count(); i++) sink += OrganismFlags.of(p, i, forms[i], tracker);
            best = Math.min(best, System.nanoTime() - start);
        }
        // the client's: picking the nearest 24 of 5000 organisms
        double[] xyz = new double[5000 * 3];
        java.util.SplittableRandom r = new java.util.SplittableRandom(1);
        for (int k = 0; k < xyz.length; k++) xyz[k] = r.nextDouble(-96, 96);
        OrganismSoundRules.Nearest nearest = new OrganismSoundRules.Nearest(64);
        long bestNearest = Long.MAX_VALUE;
        for (int round = 0; round < 200; round++) {
            long start = System.nanoTime();
            sink += nearest.select(xyz, 5000, 0, 0, 0, 14, 24);
            bestNearest = Math.min(bestNearest, System.nanoTime() - start);
        }
        System.out.printf(Locale.ROOT, "flags for %d organisms: %.3f ms; nearest 24 of 5000: %.3f ms (%d)%n", p.count(), best / 1e6, bestNearest / 1e6, sink & 1);
        assertTrue(best < 5_000_000 && bestNearest < 2_000_000);
    }
}
