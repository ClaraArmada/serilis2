package net.github.claraworlddom.serilis.client.map;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.CoveragePayload;
import net.github.claraworlddom.serilis.common.organisms.Census;
import net.github.claraworlddom.serilis.common.organisms.Coverage;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

import java.util.Locale;

/**
 * The debug map's organism overlay (key O on the map cycles it): off, density (organisms per cell, detailed and
 * abstract, on a log scale), dominant species (a colour per species) or dominant kind; with a legend. Observation
 * stations are always marked (cyan squares: active, grey: idle, their radius drawn when it is big enough to see).
 * The grid follows the view: cells of at least 8 pixels, asked for again when the view moves and every 2 seconds.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class CoverageOverlay {
    public enum Mode {
        OFF("off"), DENSITY("density"), SPECIES("dominant species"), KIND("dominant kind");
        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    /** Kind colours (ARGB, opaque): animal-like, plant-like, fungus-like, chemotroph, walled phagotroph. */
    static final int[] KIND_COLOURS = kindColours();

    /** The five profile kinds' colours, then each kind of life's own ({@link net.github.claraworlddom.serilis.common.organisms.Lineage#colour}). */
    private static int[] kindColours() {
        int[] profiles = {0xFFE0603A, 0xFF4CC24C, 0xFFB070E0, 0xFFE8D040, 0xFF909090};
        var lineages = net.github.claraworlddom.serilis.common.organisms.Lineage.values();
        int[] all = java.util.Arrays.copyOf(profiles, Census.KINDS.length);
        for (int k = 1; k < lineages.length && profiles.length + k - 1 < all.length; k++) all[profiles.length + k - 1] = 0xFF000000 | lineages[k].colour;
        return all;
    }
    private static Mode mode = Mode.OFF;
    private static volatile Coverage latest;
    private static int[] requested = new int[0];
    private static long requestedAt;

    private CoverageOverlay() {
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(CoveragePayload.TYPE, (payload, context) -> {
            Coverage c = Coverage.decode(payload.data());
            if (c != null) latest = c;
        });
    }

    static Mode mode() {
        return mode;
    }

    public static Mode cycle() {
        mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
        requested = new int[0]; // ask again at once
        return mode;
    }

    /** The grid for a view: {x0, z0, cell, width, height}: cells of at least 8 pixels (a power of two blocks). */
    static int[] grid(MapView view, double width, double height) {
        double bpp = view.blocksPerPixel();
        int cell = 4;
        while (cell < bpp * 8) cell <<= 1;
        int x0, z0, w, h;
        while (true) {
            x0 = Math.floorDiv((int) Math.floor(view.left()), cell) * cell;
            z0 = Math.floorDiv((int) Math.floor(view.top()), cell) * cell;
            w = (int) Math.ceil((view.left() + width * bpp - x0) / cell);
            h = (int) Math.ceil((view.top() + height * bpp - z0) / cell);
            if (w <= Coverage.MAX_CELLS && h <= Coverage.MAX_CELLS || cell >= 1 << 24) break;
            cell <<= 1;
        }
        return new int[]{x0, z0, cell, Math.min(w, Coverage.MAX_CELLS), Math.min(h, Coverage.MAX_CELLS)};
    }

    /** Asks the server for the grid the view needs (only the stations while the overlay is off). */
    static void request(MapView view, double width, double height) {
        int[] g = grid(view, width, height);
        if (mode == Mode.OFF) g = new int[]{g[0], g[1], g[2], 0, 0};
        long now = System.nanoTime();
        if (java.util.Arrays.equals(g, requested) && now - requestedAt < 2_000_000_000L) return;
        if (!java.util.Arrays.equals(g, requested) && now - requestedAt < 150_000_000L) return; // at most ~7 a second while panning
        requested = g;
        requestedAt = now;
        ClientPacketDistributor.sendToServer(new CoveragePayload.Request(g[0], g[1], g[2], g[3], g[4]));
    }

    /** A distinct colour per species ID (golden-ratio hues). */
    static int speciesColour(int id) {
        if (id <= 0) return 0xFF808080;
        float h = (float) ((id * 0.6180339887) % 1.0);
        return hsv(h, 0.7f, 0.95f);
    }

    private static int hsv(float h, float s, float v) {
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
        return 0xFF000000 | Math.round((r + m) * 255) << 16 | Math.round((g + m) * 255) << 8 | Math.round((b + m) * 255);
    }

    /** Density on a log scale: dark blue, cyan, yellow, red. */
    static int densityColour(float t) {
        t = Math.clamp(t, 0f, 1f);
        float[][] stops = {{0.10f, 0.15f, 0.55f}, {0.10f, 0.75f, 0.85f}, {0.95f, 0.90f, 0.20f}, {0.90f, 0.20f, 0.15f}};
        float f = t * 3;
        int k = Math.min(2, (int) f);
        float u = f - k;
        float r = stops[k][0] + (stops[k + 1][0] - stops[k][0]) * u, g = stops[k][1] + (stops[k + 1][1] - stops[k][1]) * u,
                b = stops[k][2] + (stops[k + 1][2] - stops[k][2]) * u;
        return 0xFF000000 | Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }

    private static int withAlpha(int argb, float alpha) {
        return Math.round(Math.clamp(alpha, 0f, 1f) * 255) << 24 | argb & 0xFFFFFF;
    }

    /** Draws the cells (if on), the stations and the legend. */
    static void draw(GuiGraphicsExtractor g, Font font, MapView view, int width, int height) {
        Coverage c = latest;
        if (c == null) return;
        if (mode != Mode.OFF && c.width() > 0) {
            float max = Math.max(1, c.maxCount());
            double logMax = Math.log1p(max);
            for (Coverage.Cell cell : c.cells()) {
                int cx = cell.index() % c.width(), cz = cell.index() / c.width();
                double bx = c.x0() + (double) cx * c.cell(), bz = c.z0() + (double) cz * c.cell();
                int x0 = (int) Math.floor(view.screenX(bx)), y0 = (int) Math.floor(view.screenY(bz));
                int x1 = (int) Math.floor(view.screenX(bx + c.cell())), y1 = (int) Math.floor(view.screenY(bz + c.cell()));
                if (x1 <= 0 || y1 <= 0 || x0 >= width || y0 >= height) continue;
                float t = (float) (Math.log1p(cell.count()) / logMax);
                int colour = switch (mode) {
                    case DENSITY -> withAlpha(densityColour(t), 0.6f);
                    case SPECIES -> withAlpha(speciesColour(cell.species()), 0.3f + 0.45f * t);
                    case KIND -> withAlpha(KIND_COLOURS[cell.kind()], 0.3f + 0.45f * t);
                    default -> 0;
                };
                g.fill(x0, y0, Math.max(x1, x0 + 1), Math.max(y1, y0 + 1), colour);
            }
        }
        for (Coverage.Station s : c.stations()) {
            int sx = (int) Math.floor(view.screenX(s.x() + 0.5)), sy = (int) Math.floor(view.screenY(s.z() + 0.5));
            int r = (int) Math.round(s.radius() / view.blocksPerPixel());
            int colour = s.active() ? 0xFF40E0F0 : 0xFFA0A0A0;
            if (r >= 4) {
                g.fill(sx - r, sy - r, sx + r + 1, sy - r + 1, colour);
                g.fill(sx - r, sy + r, sx + r + 1, sy + r + 1, colour);
                g.fill(sx - r, sy - r, sx - r + 1, sy + r + 1, colour);
                g.fill(sx + r, sy - r, sx + r + 1, sy + r + 1, colour);
            }
            g.fill(sx - 2, sy - 2, sx + 3, sy + 3, colour);
            g.text(font, "S", sx + 4, sy - 4, colour);
        }
        if (mode != Mode.OFF) legend(g, font, c, height);
    }

    private static void legend(GuiGraphicsExtractor g, Font font, Coverage c, int height) {
        int lines = switch (mode) {
            case DENSITY -> 2;
            case SPECIES -> 1 + Math.max(1, c.legend().size());
            case KIND -> 1 + Census.KINDS.length;
            default -> 0;
        };
        int x = 6, y = height - 8 - lines * 10, w = 190;
        g.fill(x - 3, y - 3, x + w, height - 4, 0xB0101418);
        g.text(font, String.format(Locale.ROOT, "Organisms: %s (%d-block cells)", mode.label, c.cell()), x, y, 0xFFFFFFFF);
        y += 10;
        switch (mode) {
            case DENSITY -> {
                for (int k = 0; k < 60; k++) g.fill(x + k * 2, y + 1, x + k * 2 + 2, y + 8, densityColour(k / 59f));
                g.text(font, String.format(Locale.ROOT, "1 .. %.0f per cell", c.maxCount()), x + 124, y, 0xFFC8C8C8);
            }
            case SPECIES -> {
                if (c.legend().isEmpty()) g.text(font, "no organisms here", x, y, 0xFFA0A0A0);
                for (Coverage.LegendEntry e : c.legend()) {
                    g.fill(x, y + 1, x + 8, y + 8, speciesColour(e.species()));
                    g.text(font, String.format(Locale.ROOT, "#%d %s  %.0f", e.species(), e.name(), e.count()), x + 12, y, 0xFFC8C8C8);
                    y += 10;
                }
            }
            case KIND -> {
                for (int k = 0; k < Census.KINDS.length; k++) {
                    g.fill(x, y + 1, x + 8, y + 8, KIND_COLOURS[k]);
                    g.text(font, Census.KINDS[k], x + 12, y, 0xFFC8C8C8);
                    y += 10;
                }
            }
            default -> {
            }
        }
    }

    /** The readout for the cell under the cursor: "  | 12 organisms, 3 species, mostly #5 (animal-like)". */
    static String describe(double x, double z) {
        Coverage c = latest;
        if (c == null || mode == Mode.OFF) return "";
        Coverage.Cell cell = c.at(x, z);
        if (cell == null) return "  |  no organisms";
        return String.format(Locale.ROOT, "  |  %.0f organisms, %d species, mostly #%d (%s)", cell.count(), cell.richness(), cell.species(),
                Census.KINDS[cell.kind()]);
    }
}
