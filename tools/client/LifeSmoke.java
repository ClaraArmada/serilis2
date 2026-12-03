package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.map.CoverageOverlay;
import net.github.claraworlddom.serilis.client.map.DebugMapScreen;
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
import java.util.List;
import java.util.Locale;

/**
 * Life check (opt-in, tools/life-smoke.gradle): a fresh seed-777 terran world; an aquarium built high in the air (glass,
 * water, a sand floor) with each stromatolite form, mats on the walls and organisms of several body plans; screenshots
 * from a few angles, then the debug map with the organism overlay. Then it quits.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class LifeSmoke {
    private static final String OUTPUT = System.getProperty("serilis.lifeSmoke");
    private static final long START = System.nanoTime();
    private static boolean started;
    private static int ticks, step = -1, settle;
    private static int bx, by = 230, bz;

    /** A shot: name, camera position relative to the aquarium's corner, yaw, pitch; or a map shot. */
    record Shot(String name, double x, double y, double z, float yaw, float pitch, int overlay) {}

    private static final List<Shot> SHOTS = List.of(
            new Shot("aquarium-overview", 8, 14, -6, 0, 40, -1),
            new Shot("stromatolites", 4, 4.2, 1.5, 0, 20, -1),
            new Shot("stromatolites-side", 1.5, 3.5, 6, -90, 15, -1),
            new Shot("mats-on-walls", 12, 4, 4, 90, 0, -1),
            new Shot("organisms", 8, 5, 3, 0, 15, -1),
            new Shot("organisms-low", 9, 2.6, 12, 180, 0, -1),
            new Shot("map-density", 0, 0, 0, 0, 0, 1),
            new Shot("map-species", 0, 0, 0, 0, 0, 1));

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (OUTPUT == null) return;
        Minecraft mc = Minecraft.getInstance();
        if ((System.nanoTime() - START) / 1e9 > 1200) {
            log("timeout");
            mc.stop();
            return;
        }
        if (!started && mc.gui.screen() instanceof TitleScreen screen) {
            started = true;
            var settings = new LevelSettings("Life smoke", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true,
                    WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("life-smoke-" + System.currentTimeMillis(), settings, new WorldOptions(777L, false, false),
                    registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(PresetEditors.TERRAN).value().createWorldDimensions(), screen);
            return;
        }
        if (mc.level == null || mc.player == null || ticks++ < 200) return;
        if (step < 0) {
            build(mc);
            step = 0;
            settle = -400; // organisms settle, chunks mesh
            return;
        }
        Shot s = SHOTS.get(step);
        if (settle == 0) begin(mc, s);
        settle++;
        if (settle == 200) {
            Screenshot.grab(Path.of(OUTPUT).toFile(), String.format(Locale.ROOT, "%02d-%s.png", step + 1, s.name), mc.gameRenderer.mainRenderTarget(), 1,
                    text -> Serilis.LOGGER.info("Life smoke screenshot: {}", text.getString()));
            log(s.name + " at " + mc.player.blockPosition());
        }
        if (settle == 210) {
            if (s.overlay >= 0) mc.gui.setScreen(null);
            step++;
            settle = 0;
            if (step >= SHOTS.size()) {
                log("complete");
                mc.stop();
            }
        }
    }

    private static void run(Minecraft mc, String... commands) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            var source = server.createCommandSourceStack();
            for (String c : commands) {
                log("> " + c);
                server.getCommands().performPrefixedCommand(source, c);
            }
        });
    }

    private static void build(Minecraft mc) {
        bx = mc.player.getBlockX() & ~15;
        bz = mc.player.getBlockZ() & ~15;
        int x0 = bx, z0 = bz, x1 = bx + 16, z1 = bz + 16, y0 = by, y1 = by + 8;
        String w = "[waterlogged=true]";
        run(mc, "gamemode spectator @a", "gamerule advance_time false", "time set 6000", "weather clear 100000",
                f("fill %d %d %d %d %d %d glass hollow", x0, y0, z0, x1, y1, z1),
                f("fill %d %d %d %d %d %d water", x0 + 1, y0 + 2, z0 + 1, x1 - 1, y1 - 2, z1 - 1),
                f("fill %d %d %d %d %d %d sand", x0 + 1, y0 + 1, z0 + 1, x1 - 1, y0 + 1, z1 - 1),
                f("fill %d %d %d %d %d %d air", x0 + 1, y1, z0 + 1, x1 - 1, y1, z1 - 1),
                // stromatolites: each form, two or three high, in a row along the north
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=columnar,waterlogged=true]", x0 + 3, y0 + 2, z0 + 3),
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=columnar,waterlogged=true]", x0 + 3, y0 + 3, z0 + 3),
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=columnar,waterlogged=true]", x0 + 3, y0 + 4, z0 + 3),
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=conical,waterlogged=true]", x0 + 5, y0 + 2, z0 + 3),
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=conical,waterlogged=true]", x0 + 5, y0 + 3, z0 + 3),
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=branching,waterlogged=true]", x0 + 7, y0 + 2, z0 + 3),
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=branching,waterlogged=true]", x0 + 7, y0 + 3, z0 + 3),
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=domal,waterlogged=true]", x0 + 9, y0 + 2, z0 + 3),
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=domal,waterlogged=true]", x0 + 10, y0 + 2, z0 + 3),
                f("setblock %d %d %d serilis:biogenic/stromatolite[form=domal,waterlogged=true]", x0 + 9, y0 + 2, z0 + 4),
                // a stone pillar on the east side with mats on its west face, and crust on the floor
                f("fill %d %d %d %d %d %d stone", x1 - 3, y0 + 2, z0 + 3, x1 - 2, y0 + 5, z0 + 6),
                f("fill %d %d %d %d %d %d serilis:life/microbial_crust[down=false,east=true,waterlogged=true]", x1 - 4, y0 + 2, z0 + 3, x1 - 4, y0 + 4, z0 + 4),
                f("fill %d %d %d %d %d %d serilis:life/moss[down=false,east=true,waterlogged=true]", x1 - 4, y0 + 2, z0 + 5, x1 - 4, y0 + 3, z0 + 6),
                f("fill %d %d %d %d %d %d serilis:life/microbial_crust%s", x0 + 2, y0 + 2, z0 + 10, x0 + 6, y0 + 2, z0 + 14, w),
                f("tp @a %d %d %d", x0 + 8, y0 + 4, z0 + 8),
                "execute as @p at @p run serilis organisms spawn 3 4 medusa",
                "execute as @p at @p run serilis organisms spawn 3 4 frond",
                "execute as @p at @p run serilis organisms spawn 3 4 dickinsonia",
                "execute as @p at @p run serilis organisms spawn 3 4 crawler",
                "execute as @p at @p run serilis organisms spawn 3 4 cloudina",
                "execute as @p at @p run serilis organisms spawn 3 4 tribrachidium",
                "execute as @p at @p run serilis organisms spawn 8 4",
                "execute as @p at @p run serilis organisms spawn 4 4 cluster");
    }

    private static void begin(Minecraft mc, Shot s) {
        if (s.overlay >= 0) {
            run(mc, f("tp @a %d %d %d 0 90", bx + 8, by + 4, bz + 8));
            mc.execute(() -> {
                DebugMapScreen.open();
                for (int k = 0; k < s.overlay; k++) CoverageOverlay.cycle();
            });
            return;
        }
        run(mc, String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", bx + s.x, by + s.y, bz + s.z, s.yaw, s.pitch));
    }

    private static String f(String format, Object... args) {
        return String.format(Locale.ROOT, format, args);
    }

    private static void log(String text) {
        try {
            Files.createDirectories(Path.of(OUTPUT));
            Files.writeString(Path.of(OUTPUT, "life-smoke.txt"), text + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
