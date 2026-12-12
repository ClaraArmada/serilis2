package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.TectonicTerrain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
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
 * Batch-3 check (opt-in, tools/batch3-smoke.gradle). With serilis.batch3World set it reopens that save (the user's
 * revision-12 world): the look-at panel on the ground, crusts round loaded chunks, the distant terrain at the coast
 * from the bug report, then clouds. Without it, a fresh seed-777 Terran world (revision 13): coast styles, rock forms,
 * dunes, smooth and rough land, found with the terrain's own land-style probe and seen from the air.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class Batch3Smoke {
    private static final String OUTPUT = System.getProperty("serilis.batch3Smoke");
    private static final String WORLD = System.getProperty("serilis.batch3World", "");
    private static final int SETTLE = Integer.getInteger("serilis.batch3Settle", 700);
    private static final long START = System.nanoTime();
    private static boolean started, planning;
    private static volatile boolean planned;
    private static int ticks, scene = -1, settle;
    private static final List<Scene> SCENES = new ArrayList<>();

    /** A shot: where the camera is, where it looks, game mode, commands run first. */
    record Scene(String name, double x, double y, double z, float yaw, float pitch, boolean spectator, String note, String... commands) {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (OUTPUT == null) return;
        Minecraft mc = Minecraft.getInstance();
        if ((System.nanoTime() - START) / 1e9 > 1700) {
            log("timeout");
            mc.stop();
            return;
        }
        if (!started && mc.gui.screen() instanceof TitleScreen screen) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            if (!WORLD.isEmpty()) {
                mc.createWorldOpenFlows().openWorld(WORLD, mc::stop);
                return;
            }
            var settings = new LevelSettings("Batch3 smoke", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true,
                    WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("batch3-smoke-" + System.currentTimeMillis(), settings, new WorldOptions(777L, false, false),
                    registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(PresetEditors.TERRAN).value().createWorldDimensions(), screen);
            return;
        }
        if (mc.level == null || mc.player == null || ticks++ < 200) return;
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        if (!planning) {
            planning = true;
            server.execute(() -> {
                var level = server.overworld();
                var generator = (SLChunkGenerator) level.getChunkSource().getGenerator();
                TectonicTerrain terrain = generator.terrainSections(level.getChunkSource().randomState()).terrain();
                var player = server.getPlayerList().getPlayers().getFirst();
                int px = player.getBlockX(), pz = player.getBlockZ();
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, px, pz);
                log("world revision " + terrain.generationRevision() + ", seed " + terrain.seed() + ", player at " + px + ", " + pz + " ground " + ground);
                Thread t = new Thread(() -> {
                    try {
                        plan(terrain, px, ground, pz);
                    } catch (Throwable e) {
                        log("planning failed: " + e);
                    }
                    planned = true;
                }, "batch3-plan");
                t.setDaemon(true);
                t.start();
            });
            return;
        }
        if (!planned) return;
        if (scene < 0) {
            if (SCENES.isEmpty()) {
                log("nothing planned");
                mc.stop();
                return;
            }
            scene = 0;
            begin(SCENES.get(0));
            return;
        }
        if (++settle == SETTLE) {
            Scene s = SCENES.get(scene);
            Screenshot.grab(Path.of(OUTPUT).toFile(), String.format(Locale.ROOT, "%s%02d-%s.png", WORLD.isEmpty() ? "new-" : "w49-", scene + 1, s.name),
                    mc.gameRenderer.mainRenderTarget(), 1, text -> {});
            log("   " + cloudState());
            log(String.format(Locale.ROOT, "%02d %s at %.0f %.0f %.0f yaw %.0f pitch %.0f: %s", scene + 1, s.name, s.x, s.y, s.z, s.yaw, s.pitch, s.note));
        }
        if (settle == SETTLE + 10) {
            scene++;
            if (scene >= SCENES.size()) {
                log("complete");
                mc.stop();
                return;
            }
            begin(SCENES.get(scene));
        }
    }

    /** The client's weather snapshot round the camera and the cloud renderer's own line. */
    private static String cloudState() {
        String line;
        try {
            var m = net.github.claraworlddom.serilis.client.weather.SerilisClouds.class.getDeclaredMethod("debugLine");
            m.setAccessible(true);
            line = (String) m.invoke(null);
        } catch (ReflectiveOperationException e) {
            line = e.toString();
        }
        var w = net.github.claraworlddom.serilis.client.weather.ClientWeather.latest();
        if (w == null) return "weather active " + net.github.claraworlddom.serilis.client.weather.ClientWeather.active() + ", no snapshot; " + line;
        float maxCover = 0, sum = 0, maxRain = 0;
        for (int k = 0; k < w.cover().length; k++) {
            maxCover = Math.max(maxCover, w.cover()[k]);
            sum += w.cover()[k];
            maxRain = Math.max(maxRain, w.rain()[k]);
        }
        return String.format(Locale.ROOT, "snapshot %dx%d, cover mean %.2f max %.2f, rain max %.2f; %s", w.width(), w.height(), sum / w.cover().length, maxCover,
                maxRain, line);
    }

    private static void plan(TectonicTerrain t, int px, int ground, int pz) {
        int sea = t.seaLevel();
        if (!WORLD.isEmpty()) {
            SCENES.add(new Scene("look-at-ground", px + 0.5, ground, pz + 0.5, 0, 55, false, "look-at panel, debug detail",
                    "weather clear 100000", "time set 6000"));
            SCENES.add(new Scene("crusts-round-chunks", px, ground + 90, pz, 0, 50, true, "loaded chunks against distant terrain (crust squares)"));
            double gx = -372007, gz = 538650;
            SCENES.add(new Scene("lod-coast-oblique", gx, Math.max(sea, t.baseHeight(gx, gz)) + 60, gz, 180, 15, true,
                    "bug-report coast, 60 up looking north (sand flats, coastline inside cells, no squares)"));
            SCENES.add(new Scene("lod-coast-topdown", -372300, sea + 400, 538500, 180, 90, true, "same coast from 400 up"));
            SCENES.add(new Scene("clouds-storm", gx, Math.max(sea, t.baseHeight(gx, gz)) + 40, gz, 180, -12, true, "after /serilis weather storm 20",
                    "serilis weather storm 20", "serilis weather fastforward 40"));
            SCENES.add(new Scene("clouds-rain", px, ground + 30, pz, 90, -10, true, "after /weather rain at spawn", "weather rain"));
            return;
        }
        // fresh revision-13 world: scan the planet for each land style
        String[] coastNames = {"strand", "archipelago", "cliffed", "barrier", "deltaic"};
        double[] bestCoast = new double[5];
        double[][] coastAt = new double[5][];
        double bestForms = 0, bestDunes = 0, bestSmooth = 0, bestRough = 0;
        double[] formsAt = null, dunesAt = null, smoothAt = null, roughAt = null;
        int span = 60000, step = 500, samples = 0;
        for (int x = -span; x <= span; x += step) {
            for (int z = -span / 2; z <= span / 2; z += step) {
                double h = t.baseHeight(x, z);
                if (h < sea - 12) continue;
                double[] p = t.landStyleProbe(x, z);
                if (p == null) {
                    log("no land-style probe: revision " + t.generationRevision());
                    return;
                }
                samples++;
                if (Math.abs(h - sea) < 5) {
                    for (int i = 0; i < 5; i++) if (p[i] > bestCoast[i]) { bestCoast[i] = p[i]; coastAt[i] = new double[]{x, z}; }
                }
                if (h > sea + 4) {
                    if (p[7] > bestForms) { bestForms = p[7]; formsAt = new double[]{x, z, h}; }
                    double dunes = p[8] * p[9];
                    if (dunes > bestDunes) { bestDunes = dunes; dunesAt = new double[]{x, z, h, p[8], p[9], p[10]}; }
                }
                if (h > sea + 20) {
                    if (p[5] > bestSmooth) { bestSmooth = p[5]; smoothAt = new double[]{x, z, h}; }
                    if (p[6] > bestRough) { bestRough = p[6]; roughAt = new double[]{x, z, h}; }
                }
            }
        }
        log(samples + " land samples scanned");
        for (int i = 0; i < 5; i++) {
            if (coastAt[i] == null) continue;
            double x = coastAt[i][0], z = coastAt[i][1];
            SCENES.add(new Scene("coast-" + coastNames[i], x, sea + 420, z + 330, 180, 52, true, String.format(Locale.ROOT, "weight %.2f", bestCoast[i]),
                    "weather clear 100000"));
        }
        if (formsAt != null) SCENES.add(new Scene("rock-forms", formsAt[0], formsAt[2] + 110, formsAt[1] + 200, 180, 28, true,
                String.format(Locale.ROOT, "form height %.1f", bestForms)));
        if (dunesAt != null) SCENES.add(new Scene("dunes", dunesAt[0], dunesAt[2] + 160, dunesAt[1] + 160, 180, 45, true,
                String.format(Locale.ROOT, "wind activity %.2f supply %.2f directionality %.2f", dunesAt[3], dunesAt[4], dunesAt[5])));
        if (smoothAt != null) SCENES.add(new Scene("smooth-land", smoothAt[0], smoothAt[2] + 160, smoothAt[1] + 300, 180, 28, true,
                String.format(Locale.ROOT, "smooth %.2f", bestSmooth)));
        if (roughAt != null) SCENES.add(new Scene("rough-land", roughAt[0], roughAt[2] + 160, roughAt[1] + 300, 180, 28, true,
                String.format(Locale.ROOT, "rough %.2f", bestRough)));
        if (Boolean.getBoolean("serilis.batch3Clouds")) {
        double cx = smoothAt != null ? smoothAt[0] : px, cz = smoothAt != null ? smoothAt[1] : pz;
        double cy = (smoothAt != null ? smoothAt[2] : ground) + 30;
        SCENES.add(new Scene("clouds-before", cx, cy, cz, 0, -15, true, "the sky as the weather has it", "time set 6000"));
        SCENES.add(new Scene("clouds-storm", cx, cy, cz, 0, -15, true, "after /serilis weather storm 20 and a fast-forward",
                "serilis weather storm 20", "serilis weather fastforward 20"));
        SCENES.add(new Scene("clouds-rain-later", cx, cy, cz, 90, -15, true, "after /weather rain, a second wait", "weather rain"));
        }
    }

    private static void begin(Scene s) {
        Minecraft mc = Minecraft.getInstance();
        settle = 0;
        boolean lookAt = s.name.startsWith("look-at");
        SerilisClientConfig.LOOK_AT.set(lookAt ? SerilisClientConfig.LookAt.DEBUG : SerilisClientConfig.LookAt.ON);
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            var commands = server.getCommands();
            var source = server.createCommandSourceStack();
            commands.performPrefixedCommand(source, "gamemode " + (s.spectator ? "spectator" : "creative") + " @a");
            commands.performPrefixedCommand(source, "gamerule advance_time false");
            long noon = localNoon(server, s.x, s.z);
            if (noon >= 0) commands.performPrefixedCommand(source, "time set " + noon);
            commands.performPrefixedCommand(source, String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f %.1f %.1f", s.x, s.y, s.z, s.yaw, s.pitch));
            for (String c : s.commands) commands.performPrefixedCommand(source, "execute as @p at @p run " + c);
        });
    }

    /** The time of the sun's highest point at x, z (Serilis skies keep local time by longitude), or -1. */
    private static long localNoon(net.minecraft.server.MinecraftServer server, double x, double z) {
        var params = net.github.claraworlddom.serilis.client.sky.ClientSky.params();
        if (params == null) return -1;
        var shape = ((SLChunkGenerator) server.overworld().getChunkSource().getGenerator()).shape();
        double lon = x / shape.width() * 360, lat = -z / shape.height() * 180;
        long best = -1;
        double highest = -10;
        for (long t = 30L * 24000; t < 31L * 24000; t += 50) {
            double a = net.github.claraworlddom.serilis.common.sky.Sky.at(params, t, lat, lon).sunAltitude();
            if (a > highest) { highest = a; best = t; }
        }
        return best;
    }

    private static synchronized void log(String text) {
        try {
            Files.createDirectories(Path.of(OUTPUT));
            Files.writeString(Path.of(OUTPUT, "batch3-smoke.txt"), text + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
