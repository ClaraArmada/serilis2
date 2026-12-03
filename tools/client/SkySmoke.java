package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.sky.ClientSky;
import net.github.claraworlddom.serilis.common.sky.Sky;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sky check (opt-in, tools/sky-smoke.gradle): a fresh seed-777 terran world; scenes found with the sky model itself (noon,
 * a night sky with the Milky Way up, the moon, a sunset, a solar and a lunar eclipse), each captured looking at it,
 * with the sky's debug line. Then it quits.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class SkySmoke {
    private static final String OUTPUT = System.getProperty("serilis.skySmoke");
    private static final long START = System.nanoTime();
    private static boolean started;
    private static int ticks, scene = -1, settle;
    private static final List<Scene> SCENES = new ArrayList<>();

    /** A scene: where, when, where to look, how wide, how large the bodies are drawn. */
    record Scene(String name, double latitude, double longitude, long time, double[] look, double fov, double bodyScale) {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (OUTPUT == null) return;
        Minecraft mc = Minecraft.getInstance();
        if ((System.nanoTime() - START) / 1e9 > 900) {
            log("timeout");
            mc.stop();
            return;
        }
        if (!started && mc.gui.screen() instanceof TitleScreen screen) {
            started = true;
            var settings = new LevelSettings("Sky smoke", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true,
                    WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("sky-smoke-" + System.currentTimeMillis(), settings, new WorldOptions(777L, false, false),
                    registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(PresetEditors.TERRAN).value().createWorldDimensions(), screen);
            return;
        }
        if (mc.level == null || mc.player == null || !ClientSky.active() && scene < 0 && ticks++ < 200) return;
        if (scene < 0) {
            if (ClientSky.payload() == null) {
                log("no sky parameters received");
                mc.stop();
                return;
            }
            plan();
            scene = 0;
            begin(SCENES.get(0));
            return;
        }
        if (++settle == 230) { // (chat has faded by then)
            Scene s = SCENES.get(scene);
            Screenshot.grab(Path.of(OUTPUT).toFile(), String.format(Locale.ROOT, "%02d-%s.png", scene + 1, s.name), mc.gameRenderer.mainRenderTarget(), 1,
                    text -> Serilis.LOGGER.info("Sky smoke screenshot: {}", text.getString()));
            log(s.name + ": " + ClientSky.debugLine() + "; " + net.github.claraworlddom.serilis.client.sky.CelestialRenderer.lastFrame());
        }
        if (settle == 240) {
            scene++;
            if (scene >= SCENES.size()) {
                log("complete");
                mc.stop();
                return;
            }
            begin(SCENES.get(scene));
        }
    }

    /** Finds the scenes with the sky model (the client's parameters for this world). */
    private static void plan() {
        Sky.Params p = ClientSky.params();
        double lat = 25, lon = 0;
        // noon, looking at the sun
        long noon = 30L * 24000 + 6000;
        SCENES.add(new Scene("noon", lat, lon, noon, Sky.at(p, noon, lat, lon).sun(), 70, 1));
        // a dark night with the galactic centre up (the sun well down, the moon down or thin)
        long night = -1;
        double[] look = null;
        for (long t = 40L * 24000; t < 400L * 24000 && night < 0; t += 1000) {
            Sky.State s = Sky.at(p, t, -20, lon);
            if (s.sunAltitude() > Math.toRadians(-25) || s.moonAltitude() > 0 && s.moonIllumination() > 0.2) continue;
            // the galactic centre's direction
            double[] eqToLocal = Sky.multiply(s.equatorialToLocal(), Sky.precession(p.epochYears(), p.axialTilt()));
            double ra = Math.toRadians(266.4), dec = Math.toRadians(-28.9);
            double[] gc = {Math.cos(dec) * Math.cos(ra), Math.cos(dec) * Math.sin(ra), Math.sin(dec)};
            double[] local = {eqToLocal[0] * gc[0] + eqToLocal[1] * gc[1] + eqToLocal[2] * gc[2], eqToLocal[3] * gc[0] + eqToLocal[4] * gc[1] + eqToLocal[5] * gc[2],
                    eqToLocal[6] * gc[0] + eqToLocal[7] * gc[1] + eqToLocal[8] * gc[2]};
            if (local[1] > 0.6) {
                night = t;
                look = local;
            }
        }
        if (night > 0) SCENES.add(new Scene("night-milky-way", -20, lon, night, look, 90, 1));
        // the moon, high, gibbous, at night; then magnified to see its face
        for (long t = 40L * 24000; t < 200L * 24000; t += 500) {
            Sky.State s = Sky.at(p, t, lat, lon);
            if (s.sunAltitude() < Math.toRadians(-12) && s.moonAltitude() > Math.toRadians(40) && s.moonIllumination() > 0.55 && s.moonIllumination() < 0.85) {
                SCENES.add(new Scene("moon", lat, lon, t, s.moon(), 70, 1));
                SCENES.add(new Scene("moon-magnified", lat, lon, t, s.moon(), 30, 12));
                break;
            }
        }
        // a sunset, looking at the sun
        for (long t = 60L * 24000; t < 61L * 24000; t += 20) {
            Sky.State s = Sky.at(p, t, 45, lon);
            if (s.sunHourAngle() > 0 && s.sunAltitude() < Math.toRadians(3)) {
                SCENES.add(new Scene("sunset", 45, lon, t, s.sun(), 70, 1));
                break;
            }
        }
        // a solar eclipse somewhere on the planet, seen from there by day
        search:
        for (double day = 0; day < 4000; day += 0.01) {
            long t = (long) (day * 24000);
            if (Sky.at(p, t, 0, 0).moonIllumination() > 0.01) continue;
            for (int la = -60; la <= 60; la += 10) {
                for (int lo = -180; lo < 180; lo += 15) {
                    Sky.State s = Sky.at(p, t, la, lo);
                    if (s.sunVisible() < 0.2 && s.sunAltitude() > Math.toRadians(20)) {
                        SCENES.add(new Scene("solar-eclipse", la, lo, t, s.sun(), 70, 1));
                        SCENES.add(new Scene("solar-eclipse-magnified", la, lo, t, s.sun(), 30, 1));
                        log(String.format(Locale.ROOT, "solar eclipse on day %.2f at %d, %d: %.0f%% covered", day, la, lo, 100 * (1 - s.sunVisible())));
                        break search;
                    }
                }
            }
        }
        // a lunar eclipse, the moon well up
        search:
        for (double day = 0; day < 4000; day += 0.01) {
            long t = (long) (day * 24000);
            if (Sky.at(p, t, 0, 0).umbra() < 0.9) continue;
            for (int lo = -180; lo < 180; lo += 15) {
                Sky.State s = Sky.at(p, t, lat, lo);
                if (s.moonAltitude() > Math.toRadians(30) && s.sunAltitude() < Math.toRadians(-12)) {
                    SCENES.add(new Scene("lunar-eclipse", lat, lo, t, s.moon(), 70, 1));
                    SCENES.add(new Scene("lunar-eclipse-magnified", lat, lo, t, s.moon(), 30, 12));
                    log(String.format(Locale.ROOT, "lunar eclipse on day %.2f at longitude %d", day, lo));
                    break search;
                }
            }
        }
        for (Scene s : SCENES) log("planned " + s.name + " t=" + s.time + " lat=" + s.latitude + " lon=" + s.longitude);
    }

    private static void begin(Scene s) {
        Minecraft mc = Minecraft.getInstance();
        settle = 0;
        ClientSky.debugBodyScale(s.bodyScale == 1 ? Double.NaN : s.bodyScale);
        mc.options.fov().set((int) s.fov);
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            var level = server.overworld();
            var generator = (SLChunkGenerator) level.getChunkSource().getGenerator();
            var shape = generator.shape();
            int x = (int) Math.round(s.longitude / 360 * shape.width());
            int z = (int) Math.round(-s.latitude / 180 * shape.height());
            double[] d = s.look;
            double yaw = Math.toDegrees(Math.atan2(-d[0], d[2])), pitch = -Math.toDegrees(Math.asin(Math.clamp(d[1], -1, 1)));
            var commands = server.getCommands();
            var source = server.createCommandSourceStack();
            commands.performPrefixedCommand(source, "gamemode spectator @a");
            commands.performPrefixedCommand(source, "gamerule advance_time false");
            commands.performPrefixedCommand(source, "weather clear 100000");
            commands.performPrefixedCommand(source, "time set " + s.time);
            commands.performPrefixedCommand(source, String.format(Locale.ROOT, "tp @a %d 300 %d %.2f %.2f", x, z, yaw, pitch));
        });
    }

    private static void log(String text) {
        try {
            Files.createDirectories(Path.of(OUTPUT));
            Files.writeString(Path.of(OUTPUT, "sky-smoke.txt"), text + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
