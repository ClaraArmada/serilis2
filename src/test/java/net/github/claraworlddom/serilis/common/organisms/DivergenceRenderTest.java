package net.github.claraworlddom.serilis.common.organisms;

import net.github.claraworlddom.serilis.client.organisms.DivergenceView;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The divergence view drawn offline from a simulated history: island populations of two lineages that drift apart,
 * found new islands and die out, censused by a species book; the summary goes through the wire format and is drawn
 * to {@code build/reports/species-2026-12-03/divergence.png} (and a square-root version).
 */
class DivergenceRenderTest {
    static final float THRESHOLD = 2.5f;

    @Test
    void drawsTheDivergenceOfASimulatedHistory() throws IOException {
        System.setProperty("java.awt.headless", "true");
        // the same history counted by the old one-census rule, for comparison
        SpeciesBook old = simulate(SpeciesBook.Criteria.IMMEDIATE);
        System.out.printf(java.util.Locale.ROOT, "old rule: %d species in the book, %d living, %d split off%n", old.all().size(), old.living().size(),
                old.speciationStats()[0]);
        SpeciesBook book = simulate(SpeciesBook.Criteria.DEFAULT);
        byte[] wire = Divergence.build(book).encode();
        Divergence d = Divergence.decode(wire);
        assertNotNull(d);
        System.out.printf(java.util.Locale.ROOT, "divergence summary: %d bytes, %d buckets, %d bands%n", wire.length, d.times().length, d.bands().size());
        assertTrue(wire.length < 64 * 1024, "small: " + wire.length);
        assertTrue(book.speciationStats()[0] >= 1, "some lineage split off");
        assertTrue(book.all().size() < old.all().size(), "fewer species than the one-census rule counts");
        Path dir = Path.of("build", "reports", "species-2026-12-03");
        Files.createDirectories(dir);
        draw(d, false, dir.resolve("divergence.png"));
        draw(d, true, dir.resolve("divergence-sqrt.png"));
    }

    private static SpeciesBook simulate(SpeciesBook.Criteria criteria) {
        RandomGenerator r = RandomGeneratorFactory.of("L64X128MixRandom").create(42);
        Innovations inn = new Innovations();
        Genome.Limits limits = new Genome.Limits(24, 64, 0.08, 0.08, 8);
        SpeciesBook book = new SpeciesBook();
        book.criteria(criteria);
        List<Genome> genomes = new ArrayList<>();
        List<Integer> island = new ArrayList<>();
        int[] capacity = {30, 30, 30, 40, 0, 0};
        Genome a = Genome.founder(0.2, "worm"), b = Genome.founder(0.7, "blob").withProfile(new CellProfile(CellProfile.Trophic.PHOTOTROPH,
                CellProfile.Wall.RIGID, CellProfile.Growth.MODULAR));
        for (int i = 0; i < 4; i++) for (int k = 0; k < capacity[i]; k++) {
            genomes.add(i < 3 ? a : b);
            island.add(i);
        }
        long cost = 0;
        int censuses = 175;
        for (int c = 1; c <= censuses; c++) {
            // events: a founder event onto empty islands, an island that crashes
            if (c == 50) colonise(genomes, island, 2, 4, 3, r, capacity, 30);
            if (c == 90) colonise(genomes, island, 3, 5, 4, r, capacity, 25);
            if (c == 130) capacity[1] = 0;
            // deaths, gene flow between islands 0 and 1, births up to each island's capacity
            for (int k = genomes.size() - 1; k >= 0; k--) {
                if (r.nextFloat() < 0.45f || capacity[island.get(k)] == 0) {
                    genomes.remove(k);
                    island.remove(k);
                } else if (island.get(k) <= 1 && r.nextFloat() < 0.004f) island.set(k, 1 - island.get(k));
            }
            int[] count = new int[capacity.length];
            for (int i : island) count[i]++;
            int n = genomes.size();
            for (int k = 0; k < n; k++) {
                int i = island.get(k);
                if (count[i] >= capacity[i] || r.nextFloat() < 0.2f) continue;
                for (int j = 0; j < 2 && count[i] < capacity[i]; j++) {
                    Genome parent = genomes.get(k), child = parent;
                    if (r.nextFloat() < 0.6f) for (int t = 0; t < 10 && child == parent; t++) child = parent.mutate(r, limits, inn);
                    book.born(parent, child, true);
                    genomes.add(child);
                    island.add(i);
                    count[i]++;
                }
            }
            SpeciesBookTest.Living l = new SpeciesBookTest.Living();
            for (int k = 0; k < genomes.size(); k++) l.add(genomes.get(k), island.get(k) * 100 + 5, 5);
            long t0 = System.nanoTime();
            book.update(l, null, THRESHOLD, c * 200L);
            cost += System.nanoTime() - t0;
        }
        int[] st = book.speciationStats();
        System.out.printf(java.util.Locale.ROOT, "simulated %d censuses: %d species in the book (%d living), %d varieties now; %d confirmed, %d absorbed, %d died out uncounted; %.2f ms a census%n",
                censuses, book.all().size(), book.living().size(), book.varieties().size(), st[0], st[1], st[2], cost / 1e6 / censuses);
        return book;
    }

    private static void colonise(List<Genome> genomes, List<Integer> island, int from, int to, int founders, RandomGenerator r, int[] capacity, int size) {
        List<Integer> there = new ArrayList<>();
        for (int k = 0; k < island.size(); k++) if (island.get(k) == from) there.add(k);
        for (int f = 0; f < founders && !there.isEmpty(); f++) {
            genomes.add(genomes.get(there.get(r.nextInt(there.size()))));
            island.add(to);
        }
        capacity[to] = size;
    }

    private static void draw(Divergence d, boolean sqrt, Path file) throws IOException {
        int w = 960, h = 540;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 9));
        g.setColor(new Color(0xFF101418, true));
        g.fillRect(0, 0, w, h);
        DivergenceView.Canvas canvas = new DivergenceView.Canvas() {
            public void fill(int x0, int y0, int x1, int y1, int argb) {
                g.setColor(new Color(argb, true));
                g.fillRect(Math.min(x0, x1), Math.min(y0, y1), Math.abs(x1 - x0), Math.abs(y1 - y0));
            }

            public void text(String s, int x, int y, int argb) {
                g.setColor(new Color(argb, true));
                g.drawString(s, x, y + 8);
            }

            public int textWidth(String s) {
                return g.getFontMetrics().stringWidth(s);
            }
        };
        DivergenceView view = new DivergenceView(d, sqrt);
        view.layout(16, 30, w - 160, h - 24);
        view.draw(canvas);
        canvas.text("Species divergence (offline render): width = numbers (" + (sqrt ? "square root" : "linear") + "), gap and colour = genome distance, dashed = confirmed past "
                + d.threshold(), 6, 3, 0xFFFFFFFF);
        // a hover box over a daughter species or variety, as the screen draws it
        outer:
        for (int x = w - 200; x > 40; x -= 7) {
            for (int y = 30; y < h - 24; y += 2) {
                Divergence.Band b = view.hit(x, y);
                if (b != null && b.parent() != 0) {
                    List<String> lines = view.describe(b, x);
                    int tw = 0;
                    for (String s : lines) tw = Math.max(tw, canvas.textWidth(s));
                    int bx = Math.min(x + 10, w - tw - 8), by = Math.min(y + 10, h - lines.size() * 10 - 8);
                    canvas.fill(x, y, x + 2, y + 2, 0xFFFFFFFF);
                    canvas.fill(bx - 3, by - 3, bx + tw + 3, by + lines.size() * 10 + 1, 0xE0000000);
                    for (int k = 0; k < lines.size(); k++) canvas.text(lines.get(k), bx, by + k * 10, k == 0 ? 0xFFFFFFFF : 0xFFC8C8C8);
                    break outer;
                }
            }
        }
        g.dispose();
        ImageIO.write(img, "png", file.toFile());
    }
}
