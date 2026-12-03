package net.github.claraworlddom.serilis.client.organisms;

import net.github.claraworlddom.serilis.common.organisms.CellProfile;
import net.github.claraworlddom.serilis.common.organisms.Divergence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The divergence view's layout and drawing, with plain filled rectangles and text (no game classes, so it can be
 * drawn offline): a spindle ("Muller"-like) diagram of the species over time.
 * <ul>
 *     <li>x is time (the last half hour of censuses), each species a band whose width is its numbers (linear, or the
 *     square root to see small ones);</li>
 *     <li>bands are stacked in the order of the tree, each daughter beside its parent (alternately below and above),
 *     and the gap between neighbouring bands grows with their genome distance (along the tree: each species'
 *     distance from its parent); colours drift with distance too, so close relatives look alike;</li>
 *     <li>a thin line joins a daughter to its parent where it began to diverge, and a dashed line marks where it
 *     crossed the species line (the compatibility threshold, where hybrids are sterile) and was confirmed; before
 *     that it is drawn faint and thin;</li>
 *     <li>incipient varieties are faint wisps inside their species' band, off its middle by their distance.</li>
 * </ul>
 */
public final class DivergenceView {
    /** What the view draws on: the game's GUI, or an image. */
    public interface Canvas {
        void fill(int x0, int y0, int x1, int y1, int argb);

        void text(String s, int x, int y, int argb);

        int textWidth(String s);
    }

    private final Divergence data;
    private final boolean sqrt;
    private final List<Divergence.Band> species = new ArrayList<>(), varieties = new ArrayList<>();
    private final Map<Integer, Divergence.Band> byId = new HashMap<>();
    private final Map<Integer, Float> lane = new HashMap<>(), hue = new HashMap<>(), reach = new HashMap<>();
    private final Map<Integer, Integer> side = new HashMap<>();
    private int x0, x1, y0, y1;
    private float scale;

    public DivergenceView(Divergence data, boolean sqrt) {
        this.data = data;
        this.sqrt = sqrt;
        for (Divergence.Band b : data.bands()) {
            if (b.variety()) varieties.add(b);
            else {
                species.add(b);
                byId.put(b.id(), b);
            }
        }
    }

    private float width(float n) {
        return n <= 0 ? 0 : sqrt ? (float) Math.sqrt(n) : n;
    }

    private Divergence.Band parentOf(Divergence.Band b) {
        return b.parent() != 0 && b.parent() != b.id() ? byId.get(b.parent()) : null;
    }

    /** The tree's order: each species with its daughters' subtrees alternately below and above it. */
    private void order(Divergence.Band b, Map<Integer, List<Divergence.Band>> children, List<Divergence.Band> out, int depth) {
        List<Divergence.Band> kids = children.getOrDefault(b.id(), List.of());
        List<Divergence.Band> above = new ArrayList<>(), below = new ArrayList<>();
        for (int k = 0; k < kids.size(); k++) (k % 2 == 0 ? below : above).add(kids.get(k));
        java.util.Collections.reverse(above);
        for (Divergence.Band a : above) {
            side.put(a.id(), -1);
            if (depth < 200) order(a, children, out, depth + 1);
        }
        out.add(b);
        for (Divergence.Band a : below) {
            side.put(a.id(), 1);
            if (depth < 200) order(a, children, out, depth + 1);
        }
    }

    /** Distance from the root along the tree (each step capped at twice the threshold). */
    private float rootDistance(Divergence.Band b) {
        float d = 0;
        int guard = 0;
        for (Divergence.Band p = parentOf(b); p != null && guard++ < 500; b = p, p = parentOf(p)) d += step(b);
        return d;
    }

    private Divergence.Band root(Divergence.Band b) {
        int guard = 0;
        for (Divergence.Band p = parentOf(b); p != null && guard++ < 500; p = parentOf(p)) b = p;
        return b;
    }

    private float step(Divergence.Band b) {
        return Math.min(Math.max(b.distance(), 0), 2 * data.threshold());
    }

    /** Genome distance between two species along the tree (unrelated roots: twice the threshold). */
    private float treeDistance(Divergence.Band a, Divergence.Band b) {
        if (root(a) != root(b)) return 2 * data.threshold();
        java.util.Set<Integer> up = new java.util.HashSet<>();
        int guard = 0;
        for (Divergence.Band p = a; p != null && guard++ < 500; p = parentOf(p)) up.add(p.id());
        Divergence.Band lca = b;
        guard = 0;
        while (lca != null && !up.contains(lca.id()) && guard++ < 500) lca = parentOf(lca);
        float common = lca == null ? 0 : rootDistance(lca);
        return rootDistance(a) + rootDistance(b) - 2 * common;
    }

    /** Lays the bands out in a plot area. */
    public void layout(int left, int top, int right, int bottom) {
        x0 = left;
        x1 = right;
        y0 = top;
        y1 = bottom;
        lane.clear();
        hue.clear();
        side.clear();
        reach.clear();
        Map<Integer, List<Divergence.Band>> children = new HashMap<>();
        List<Divergence.Band> roots = new ArrayList<>();
        for (Divergence.Band b : species) {
            if (parentOf(b) != null) children.computeIfAbsent(b.parent(), k -> new ArrayList<>()).add(b);
            else roots.add(b);
        }
        for (List<Divergence.Band> l : children.values()) l.sort(Comparator.comparingLong(Divergence.Band::firstSeen).thenComparingInt(Divergence.Band::id));
        roots.sort(Comparator.comparingInt(Divergence.Band::profile).thenComparingLong(Divergence.Band::firstSeen).thenComparingInt(Divergence.Band::id));
        List<Divergence.Band> order = new ArrayList<>();
        for (Divergence.Band r : roots) order(r, children, order, 0);
        // budget: 65% of the height for the bands' widths, 25% for the distances, the rest for margins
        float widths = 0, distances = 0;
        for (Divergence.Band b : order) widths += width(b.max());
        float[] gaps = new float[Math.max(0, order.size() - 1)];
        for (int k = 0; k + 1 < order.size(); k++) distances += gaps[k] = treeDistance(order.get(k), order.get(k + 1));
        float h = bottom - top;
        float margin = order.isEmpty() ? 0 : h * 0.10f / order.size();
        scale = widths > 0 ? h * 0.65f / widths : 1;
        float perDistance = distances > 0 ? h * 0.25f / distances : 0;
        if (distances == 0) scale = widths > 0 ? h * 0.9f / widths : 1;
        float y = top + margin / 2;
        for (int k = 0; k < order.size(); k++) {
            Divergence.Band b = order.get(k);
            float half = width(b.max()) * scale / 2;
            y += half;
            lane.put(b.id(), y);
            reach.put(b.id(), half);
            y += half + margin + (k < gaps.length ? gaps[k] * perDistance : 0);
        }
        // colours: a hue per root lineage, drifting with each split's distance (up or down with the side it lies on)
        for (Divergence.Band b : order) {
            Divergence.Band p = parentOf(b);
            float hh;
            if (p == null || !hue.containsKey(p.id())) hh = (float) ((b.id() * 0.6180339887 + b.profile() * 0.13) % 1.0);
            else hh = hue.get(p.id()) + side.getOrDefault(b.id(), 1) * step(b) / Math.max(0.01f, data.threshold()) * 0.07f;
            hue.put(b.id(), hh - (float) Math.floor(hh));
        }
    }

    // ---------------------------------------------------------------- coordinates

    private int buckets() {
        return data.times().length;
    }

    /** Screen x of a bucket's middle. */
    private float bucketX(float b) {
        int n = buckets();
        return n <= 1 ? (x0 + x1) / 2f : x0 + (x1 - x0) * b / (n - 1);
    }

    /** The bucket (fractional) at a time; NaN before the window. */
    private float bucketAt(long t) {
        long[] times = data.times();
        if (times.length == 0 || t < times[0]) return Float.NaN;
        for (int k = 0; k + 1 < times.length; k++) {
            if (t < times[k + 1]) return k + (float) (t - times[k]) / Math.max(1, times[k + 1] - times[k]);
        }
        return times.length - 1;
    }

    /** Numbers at a fractional bucket, interpolated (zero beyond the span: bands taper at birth and extinction). */
    private static float at(Divergence.Band b, float u) {
        int k = (int) Math.floor(u);
        float f = u - k;
        return b.at(k) * (1 - f) + b.at(k + 1) * f;
    }

    private float laneOf(Divergence.Band b) {
        if (!b.variety()) return lane.getOrDefault(b.id(), (float) y0);
        Divergence.Band p = byId.get(b.parent());
        float centre = p == null ? y0 : lane.getOrDefault(p.id(), (float) y0);
        float room = p == null ? 0 : reach.getOrDefault(p.id(), 0f);
        float off = Math.min(1, b.distance() / Math.max(0.01f, data.threshold())) * room * 0.8f;
        return centre + (b.id() % 2 == 0 ? off : -off);
    }

    private int colour(Divergence.Band b, int alpha) {
        float h;
        if (b.variety()) {
            Divergence.Band p = byId.get(b.parent());
            float base = p == null ? 0 : hue.getOrDefault(p.id(), 0f);
            h = base + (b.id() % 2 == 0 ? 1 : -1) * b.distance() / Math.max(0.01f, data.threshold()) * 0.07f;
            h -= (float) Math.floor(h);
            return alpha << 24 | hsv(h, 0.35f, 1f);
        }
        h = hue.getOrDefault(b.id(), 0f);
        boolean gone = b.extinct() >= 0;
        return alpha << 24 | hsv(h, gone ? 0.25f : 0.65f, gone ? 0.6f : 0.92f);
    }

    static int hsv(float h, float s, float v) {
        float c = v * s, x = c * (1 - Math.abs(h * 6 % 2 - 1)), m = v - c;
        float r, g, b;
        switch ((int) (h * 6) % 6) {
            case 0 -> { r = c; g = x; b = 0; }
            case 1 -> { r = x; g = c; b = 0; }
            case 2 -> { r = 0; g = c; b = x; }
            case 3 -> { r = 0; g = x; b = c; }
            case 4 -> { r = x; g = 0; b = c; }
            default -> { r = c; g = 0; b = x; }
        }
        return (int) ((r + m) * 255) << 16 | (int) ((g + m) * 255) << 8 | (int) ((b + m) * 255);
    }

    // ---------------------------------------------------------------- drawing

    /** Draws the diagram in the laid-out area, with a time axis and labels. */
    public void draw(Canvas c) {
        c.fill(x0 - 4, y0 - 4, x1 + 4, y1 + 4, 0xFF0C1014);
        int n = buckets();
        if (n == 0) {
            c.text("No census history yet.", x0 + 4, y0 + 4, 0xFFA0A0A0);
            return;
        }
        // time grid: a line every 5 minutes back from now
        long now = data.times()[n - 1];
        for (int m = 0; m <= 60; m += 5) {
            float u = bucketAt(now - m * 1200L);
            if (Float.isNaN(u)) break;
            int x = Math.round(bucketX(u));
            c.fill(x, y0, x + 1, y1, 0x30FFFFFF);
            String label = m == 0 ? "now" : "-" + m + " min";
            c.text(label, x - c.textWidth(label) / 2, y1 + 6, 0xFF909090);
        }
        int step = 2;
        // parents' joins first, then bands, wisps, the confirmation lines and names on top
        for (Divergence.Band b : species) {
            Divergence.Band p = parentOf(b);
            float u = bucketAt(b.firstSeen());
            if (p == null || Float.isNaN(u)) continue;
            int x = Math.round(bucketX(u));
            int a = Math.round(lane.get(p.id())), d = Math.round(lane.get(b.id()));
            c.fill(x, Math.min(a, d), x + 1, Math.max(a, d) + 1, colour(b, 0x90));
        }
        for (Divergence.Band b : species) {
            float centre = lane.get(b.id());
            float confirmedU = b.confirmedAt() >= 0 ? bucketAt(b.confirmedAt()) : Float.NaN;
            for (int x = x0; x < x1; x += step) {
                float u = (x + step / 2f - x0) / Math.max(1f, x1 - x0) * (n - 1);
                float v = at(b, u);
                if (v <= 0) continue;
                boolean incipient = !Float.isNaN(confirmedU) && u < confirmedU;
                float half = Math.max(0.5f, width(v) * scale / 2 * (incipient ? 0.5f : 1));
                c.fill(x, Math.round(centre - half), x + step, Math.max(Math.round(centre - half) + 1, Math.round(centre + half)), colour(b, incipient ? 0x60 : 0xD0));
            }
        }
        for (Divergence.Band b : varieties) {
            float centre = laneOf(b);
            for (int x = x0; x < x1; x += step) {
                float u = (x + step / 2f - x0) / Math.max(1f, x1 - x0) * (n - 1);
                float v = at(b, u);
                if (v <= 0) continue;
                float half = Math.max(0.5f, width(v) * scale / 4);
                c.fill(x, Math.round(centre - half), x + step, Math.max(Math.round(centre - half) + 1, Math.round(centre + half)), colour(b, 0x70));
            }
        }
        for (Divergence.Band b : species) {
            Divergence.Band p = parentOf(b);
            float u = b.confirmedAt() >= 0 ? bucketAt(b.confirmedAt()) : Float.NaN;
            if (p == null || Float.isNaN(u)) continue;
            int x = Math.round(bucketX(u));
            int a = Math.round(lane.get(p.id())), d = Math.round(lane.get(b.id()));
            for (int y = Math.min(a, d); y <= Math.max(a, d); y += 4) c.fill(x, y, x + 1, Math.min(y + 2, Math.max(a, d) + 1), 0xE0FFFFFF);
        }
        for (Divergence.Band b : species) {
            float half = reach.get(b.id());
            if (half * 2 < 3 && species.size() > 24) continue;
            // its name where it ends (right edge if living)
            int end = b.start() + b.values().length - 1;
            int x = Math.min(x1 - 2, Math.round(bucketX(Math.max(0, end))) + 3);
            String name = SpeciesNames.shortName(b);
            if (x + c.textWidth(name) > x1 + 150) x = x1 + 150 - c.textWidth(name);
            c.text(name, x, Math.round(lane.get(b.id())) - 4, colour(b, 0xFF));
        }
    }

    /** The band under a point (varieties first, then the narrowest species), or null. */
    public Divergence.Band hit(int mx, int my) {
        int n = buckets();
        if (n == 0 || mx < x0 || mx > x1) return null;
        float u = (mx - x0) / Math.max(1f, x1 - x0) * (n - 1);
        Divergence.Band best = null;
        float bestHalf = Float.MAX_VALUE;
        for (Divergence.Band b : varieties) {
            float v = at(b, u), half = Math.max(1.5f, width(v) * scale / 4);
            if (v > 0 && Math.abs(my - laneOf(b)) <= half && half < bestHalf) {
                best = b;
                bestHalf = half;
            }
        }
        if (best != null) return best;
        for (Divergence.Band b : species) {
            float v = at(b, u), half = Math.max(1.5f, width(v) * scale / 2);
            if (v > 0 && Math.abs(my - lane.get(b.id())) <= half && half < bestHalf) {
                best = b;
                bestHalf = half;
            }
        }
        return best;
    }

    /** Hover lines about a band at a screen x. */
    public List<String> describe(Divergence.Band b, int mx) {
        List<String> out = new ArrayList<>();
        int n = buckets();
        float u = n == 0 ? 0 : Math.clamp((mx - x0) / Math.max(1f, x1 - x0) * (n - 1), 0, n - 1);
        Divergence.Band p = byId.get(b.parent());
        out.add(b.name() + (b.variety() ? " (incipient variety)" : ""));
        out.add(CellProfile.ofKey(b.profile()).kind() + String.format(Locale.ROOT, ", %.0f living here", at(b, u)));
        if (p != null || b.parent() != 0) {
            out.add(String.format(Locale.ROOT, "%.2f from %s (the species line: %.1f)", b.distance(), p == null ? "#" + b.parent() : p.name(), data.threshold()));
        } else out.add("a founding lineage");
        if (b.variety()) out.add(String.format(Locale.ROOT, "%.1f generations so far, since t%d", b.generations(), b.firstSeen()));
        else {
            out.add("since t" + b.firstSeen() + (b.confirmedAt() >= 0 ? ", a species from t" + b.confirmedAt() : "") + (b.extinct() >= 0 ? ", extinct t" + b.extinct() : ""));
        }
        return out;
    }

    /** Species names, shortened for labels. */
    static final class SpeciesNames {
        static String shortName(Divergence.Band b) {
            String n = b.name();
            return n.length() > 28 ? n.substring(0, 27) + "…" : n;
        }
    }
}
