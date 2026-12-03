package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * A steady load for profiling the organism tick (1000 blobs and 1000 worms with full physics and part collisions, in a
 * tank with food), with the mean tick cost printed. Run with {@code ./gradlew perfTest --tests "*TickProfileTest"}.
 */
class TickProfileTest {
    @Test
    @Tag("perf")
    void steadyLoad() {
        StringBuilder out = new StringBuilder("organism tick profile load:\n");
        for (String plan : new String[]{"blob", "worm", "crawler", "medusa"}) {
            OrganismsTest.Tank tank = new OrganismsTest.Tank(64, 0.33);
            Population p = new Population(1);
            for (int k = 0; k < 1000; k++) p.spawn(2 + (k * 7.31) % 60, 2 + (k * 3.77) % 60, 2 + (k * 5.13) % 60, k / 1000.0, plan);
            Population.Rules rules = new Population.Rules(4, 1000, Genome.Limits.DEFAULT);
            for (int t = 0; t < 400; t++) p.tick(tank, rules);
            long sum = 0;
            int ticks = 3000;
            for (int t = 0; t < ticks; t++) {
                long s = System.nanoTime();
                p.tick(tank, rules);
                sum += System.nanoTime() - s;
            }
            out.append(String.format(Locale.ROOT, "  %-5s 1000: %.4f ms/tick%n", plan, sum / 1e6 / ticks));
        }
        System.out.print(out);
    }
}
