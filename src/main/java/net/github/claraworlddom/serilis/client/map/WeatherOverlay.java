package net.github.claraworlddom.serilis.client.map;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.WeatherPayload;
import net.github.claraworlddom.serilis.common.world.weather.WeatherSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

import java.util.Locale;

/**
 * The debug map's weather overlay (key C on the map cycles it): off, clouds (white by cover, yellow to red where
 * thunderstorms are), precipitation (blue by rain rate at the ground) or pressure (blue lows, red highs, ±20 hPa);
 * the whole planet's grid, asked for every 2 seconds while shown.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class WeatherOverlay {
    public enum Mode {
        OFF("off"), CLOUDS("clouds"), RAIN("rain"), PRESSURE("pressure");
        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    private static Mode mode = Mode.OFF;
    private static volatile WeatherSnapshot.Map latest;
    private static long requestedAt;

    private WeatherOverlay() {
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(WeatherPayload.Map.TYPE, (payload, context) -> {
            WeatherSnapshot.Map m = WeatherSnapshot.decodeMap(payload.data());
            if (m != null) latest = m;
        });
    }

    static Mode mode() {
        return mode;
    }

    public static Mode cycle() {
        mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
        requestedAt = 0;
        return mode;
    }

    static void request() {
        if (mode == Mode.OFF) return;
        long now = System.nanoTime();
        if (now - requestedAt < 2_000_000_000L) return;
        requestedAt = now;
        ClientPacketDistributor.sendToServer(new WeatherPayload.MapRequest(0));
    }

    static void draw(GuiGraphicsExtractor g, Font font, MapView view, int width, int height) {
        WeatherSnapshot.Map m = latest;
        if (mode == Mode.OFF || m == null) return;
        double bpp = view.blocksPerPixel();
        int stride = Math.max(1, (int) Math.floor(2 * bpp / m.cellX()));
        double left = view.left(), top = view.top();
        int ix0 = (int) Math.floor((left - m.x0()) / m.cellX()), ix1 = (int) Math.ceil((left + width * bpp - m.x0()) / m.cellX());
        int iz0 = Math.max(0, (int) Math.floor((top - m.z0()) / m.cellZ())), iz1 = Math.min(m.nz(), (int) Math.ceil((top + height * bpp - m.z0()) / m.cellZ()));
        ix0 = Math.floorDiv(ix0, stride) * stride;
        iz0 = iz0 / stride * stride;
        for (int iz = iz0; iz < iz1; iz += stride) {
            for (int ix = ix0; ix < ix1; ix += stride) {
                int i = iz * m.nx() + Math.floorMod(ix, m.nx());
                int colour = colour(m, i);
                if (colour == 0) continue;
                double bx = m.x0() + ix * m.cellX(), bz = m.z0() + iz * m.cellZ();
                int x0 = (int) Math.floor(view.screenX(bx)), y0 = (int) Math.floor(view.screenY(bz));
                int x1 = (int) Math.floor(view.screenX(bx + stride * m.cellX())), y1 = (int) Math.floor(view.screenY(bz + stride * m.cellZ()));
                g.fill(x0, y0, Math.max(x1, x0 + 1), Math.max(y1, y0 + 1), colour);
            }
        }
        int y = height - 18;
        g.fill(width - 230, y - 3, width - 4, height - 4, 0xB0101418);
        String legend = switch (mode) {
            case CLOUDS -> "Weather: cloud cover (yellow-red: thunderstorms)";
            case RAIN -> "Weather: rain at the ground, 0.1 .. 20 mm/h";
            case PRESSURE -> "Weather: pressure, blue low .. red high (±20 hPa)";
            default -> "";
        };
        g.text(font, String.format(Locale.ROOT, "%s, %.0f-block cells", legend, m.cellX()), width - 226, y, 0xFFFFFFFF);
    }

    private static int colour(WeatherSnapshot.Map m, int i) {
        return switch (mode) {
            case CLOUDS -> {
                double c = m.cover(i), s = m.storm(i);
                if (c < 0.03) yield 0;
                if (s > 0.05) yield argb(0.35 + 0.5 * c, 1, 0.9 - 0.7 * s, 0.2);
                yield argb(0.7 * c, 1, 1, 1);
            }
            case RAIN -> {
                double r = m.rain(i);
                if (r < 0.1) yield 0;
                double t = Math.clamp(Math.log10(r / 0.1) / Math.log10(200), 0, 1);
                yield argb(0.35 + 0.45 * t, 0.2 * (1 - t), 0.5 + 0.3 * (1 - t), 1);
            }
            case PRESSURE -> {
                double p = Math.clamp(m.pressure(i) / 20, -1, 1);
                if (Math.abs(p) < 0.05) yield 0;
                yield p < 0 ? argb(0.6 * -p, 0.2, 0.4, 1) : argb(0.6 * p, 1, 0.3, 0.2);
            }
            default -> 0;
        };
    }

    private static int argb(double a, double r, double g, double b) {
        return (int) Math.round(Math.clamp(a, 0, 1) * 255) << 24 | (int) Math.round(Math.clamp(r, 0, 1) * 255) << 16
                | (int) Math.round(Math.clamp(g, 0, 1) * 255) << 8 | (int) Math.round(Math.clamp(b, 0, 1) * 255);
    }

    /** The readout under the cursor. */
    static String describe(double x, double z) {
        WeatherSnapshot.Map m = latest;
        if (m == null || mode == Mode.OFF) return "";
        int i = m.at(x, z);
        if (i < 0) return "";
        return String.format(Locale.ROOT, "  |  cloud %.0f%%, rain %.1f mm/h, %+.0f hPa%s", 100 * m.cover(i), m.rain(i), m.pressure(i),
                m.storm(i) > 0.05 ? ", thunderstorm" : "");
    }
}
