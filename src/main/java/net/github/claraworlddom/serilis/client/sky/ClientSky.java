package net.github.claraworlddom.serilis.client.sky;

import net.github.claraworlddom.serilis.common.network.SkyParamsPayload;
import net.github.claraworlddom.serilis.common.sky.Sky;
import net.github.claraworlddom.serilis.common.sky.SkyClock;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The client's real sky: the parameters each dimension's server sent ({@link SkyParamsPayload}), and each frame the
 * sky for the camera's place on the planet (its latitude and longitude from the world's shape) and the shared clock.
 * Hands the apparent time of day to {@link SkyClock}, so vanilla's sky colour and light follow the real sun.
 */
public final class ClientSky {
    private static final Map<Identifier, SkyParamsPayload> PARAMS = new ConcurrentHashMap<>();
    private static Sky.@Nullable State state;
    private static @Nullable SkyParamsPayload current;
    private static Sky.Params params;
    private static double latitude, longitude, ticks;
    /** For screenshots and checks: the sun and moon drawn this many times larger (NaN: as the server says). */
    private static double debugBodyScale = Double.NaN;

    public static void debugBodyScale(double scale) {
        debugBodyScale = scale;
        current = null; // rebuilt next frame
    }

    private ClientSky() {
    }

    public static void receive(SkyParamsPayload payload) {
        PARAMS.put(payload.dimension(), payload);
    }

    public static void clear() {
        PARAMS.clear();
        state = null;
        current = null;
        SkyClock.clear();
    }

    /** Whether the real sky is drawn this frame. */
    public static boolean active() {
        return state != null;
    }

    public static Sky.@Nullable State state() {
        return state;
    }

    public static Sky.Params params() {
        return params;
    }

    public static @Nullable SkyParamsPayload payload() {
        return current;
    }

    /** Called as the sky's render state is gathered: the sky for this frame. */
    public static void update(ClientLevel level, float partialTicks, Camera camera) {
        SkyParamsPayload p = PARAMS.get(level.dimension().identifier());
        if (p == null) {
            state = null;
            current = null;
            SkyClock.clear();
            return;
        }
        if (p != current) {
            current = p;
            double radius = p.shape().width() / (2 * Math.PI);
            params = new Sky.Params(p.skySeed(), radius, p.yearDays(), p.epochYears(), p.axialTilt(),
                    Double.isNaN(debugBodyScale) ? p.bodyScale() : debugBodyScale);
            CelestialRenderer.invalidateStars();
        }
        Vec3 at = camera.position();
        WorldShape shape = p.shape();
        latitude = shape.latitude(at.x, at.z);
        double period = shape.projection() == WorldShape.Projection.FLAT && !shape.bounded() ? WorldShape.UNBOUNDED_CLIMATE_PERIOD : shape.width();
        longitude = ((at.x / period * 360) % 360 + 540) % 360 - 180;
        ticks = level.getDefaultClockTime() + partialTicks;
        Sky.State s = Sky.at(params, ticks, latitude, longitude);
        state = s;
        if (p.localTime()) {
            SkyClock.set(level.clockManager(), Sky.apparentTime(Sky.effectiveAltitude(s), s.sunHourAngle() > 0));
        } else {
            SkyClock.clear();
        }
    }

    /**
     * The turn (radians about the vertical) that points vanilla's sunrise and sunset glow at the real sun: vanilla aims
     * it due east in the morning and due west in the evening.
     */
    public static float glowYaw() {
        Sky.State s = state;
        if (s == null) return 0;
        double hx = s.sun()[0], hz = s.sun()[2], len = Math.hypot(hx, hz);
        if (len < 1e-6) return 0;
        hx /= len;
        hz /= len;
        double side = s.sunHourAngle() < 0 ? 1 : -1; // morning: vanilla's glow is in the east (+x)
        return (float) Math.atan2(-side * hz, side * hx);
    }

    /** For the debug screen. */
    public static String debugLine() {
        Sky.State s = state;
        if (s == null) return "Sky: vanilla";
        double localHours = ((s.sunHourAngle() / (2 * Math.PI) * 24 + 12) % 24 + 24) % 24;
        return String.format(java.util.Locale.ROOT, "Sky: %.1f°%s %.1f°%s, local solar time %02d:%02d, sun %.1f°, moon %.1f° (%.0f%% lit)%s%s",
                Math.abs(latitude), latitude >= 0 ? "N" : "S", Math.abs(longitude), longitude >= 0 ? "E" : "W", (int) localHours,
                (int) (localHours % 1 * 60), Math.toDegrees(s.sunAltitude()), Math.toDegrees(s.moonAltitude()), 100 * s.moonIllumination(),
                s.sunVisible() < 0.999 ? String.format(java.util.Locale.ROOT, ", solar eclipse %.0f%%", 100 * (1 - s.sunVisible())) : "",
                s.umbra() > 0 ? String.format(java.util.Locale.ROOT, ", lunar eclipse %.0f%%", 100 * s.umbra()) : "");
    }
}
