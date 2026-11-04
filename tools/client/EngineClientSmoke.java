package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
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
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import java.nio.file.*;
import java.util.*;

/** Creates only an isolated fixture world, captures LoD/vertical-window scenes, saves, and exits. */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class EngineClientSmoke {
    private static final String OUTPUT = System.getProperty("serilis.engineSmoke");
    private static final long START = System.nanoTime();
    private static boolean started;
    private static int ticks, phase;
    private static long previousFrame;
    private static final List<Double> frames = new ArrayList<>();
    private static int mountainX, mountainZ;
    private static volatile boolean moving;
    private static volatile int requestedX, requestedY, requestedZ;

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (OUTPUT == null) return;
        Minecraft mc = Minecraft.getInstance();
        if ((System.nanoTime()-START)/1e9>420) { record("timeout"); mc.stop(); return; }
        if (!started && mc.gui.screen() instanceof TitleScreen screen) {
            started = true;
            String existing=System.getProperty("serilis.engineSmokeWorld","");
            if(!existing.isEmpty()) { mc.createWorldOpenFlows().openWorld(existing,mc::stop); return; }
            var settings = new LevelSettings("Engine smoke",GameType.CREATIVE,
                    new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("engine-smoke-"+System.currentTimeMillis(),settings,
                    new WorldOptions(777L,false,false), registries -> registries.lookupOrThrow(Registries.WORLD_PRESET)
                            .getOrThrow(PresetEditors.TERRAN).value().createWorldDimensions(),screen);
            return;
        }
        if (mc.level == null || mc.player == null) return;
        if (moving) return;
        ticks++;
        if (phase==0) {
            var server=mc.getSingleplayerServer();
            if(server==null)return;
            var level=server.overworld();
            var t=((SLChunkGenerator)level.getChunkSource().getGenerator()).terrainSections(level.getChunkSource().randomState()).terrain();
            double best=Double.NEGATIVE_INFINITY;
            for(int x=-7;x<=7;x++)for(int z=-3;z<=3;z++) {
                int bx=x*2048,bz=z*2048;double h=t.baseHeight(bx,bz);
                if(h>best){best=h;mountainX=bx;mountainZ=bz;}
            }
            move(mountainX,mountainZ,96); phase=1;
        }
        if (ticks==400) { capture("01-mountains"); record("mountains"); }
        if (ticks==420) { move(mountainX,mountainZ,416); phase=2; frames.clear(); }
        if (ticks==720) { capture("02-high-window"); record("high-window"); }
        if (ticks==740) { move(16352,4608,96); phase=3; frames.clear(); }
        if (ticks==1140) { capture("03-seam-east"); record("seam-east"); }
        if (ticks==1160) { move(16416,4608,96); phase=4; frames.clear(); }
        if (ticks==1460) { capture("04-seam-crossed"); record("seam-crossed"); }
        if (ticks==1500) { record("complete"); mc.stop(); }
    }

    private static void move(int x,int z,int above) {
        var server=Minecraft.getInstance().getSingleplayerServer();
        if(server==null)return;
        moving=true; requestedX=x; requestedZ=z;
        server.execute(()->{
          try {
            var level=server.overworld();
            var generator=(SLChunkGenerator)level.getChunkSource().getGenerator();
            int[] column=generator.terrainSections(level.getChunkSource().randomState()).terrain().columnAt(generator.shape().canonicalX(x),z);
            int top=Math.max(column[0],column[1]);
            requestedY=top+above;
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"gamemode spectator @a");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"time set noon");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tp @a "+x+" "+(top+above)+" "+z+" 180 20");
          } finally { moving=false; }
        });
    }

    @SubscribeEvent public static void frame(RenderLevelStageEvent.AfterSky event) {
        if(OUTPUT==null)return;
        long now=System.nanoTime();
        if(previousFrame!=0 && frames.size()<20000)frames.add((now-previousFrame)/1e6);
        previousFrame=now;
    }

    private static void capture(String name) {
        var mc=Minecraft.getInstance();
        Screenshot.grab(Path.of(OUTPUT).toFile(),name+".png",mc.gameRenderer.mainRenderTarget(),1,
                text->Serilis.LOGGER.info("Engine smoke screenshot: {}",text.getString()));
    }

    private static void record(String label) {
        try {
            var type=Class.forName("net.github.claraworlddom.serilis.client.lod.LodManager");
            var method=type.getDeclaredMethod("debugLine");method.setAccessible(true);
            double[] times=frames.stream().mapToDouble(Double::doubleValue).sorted().toArray();
            var player=Minecraft.getInstance().player;
            boolean arrived=player!=null && Math.abs(net.github.claraworlddom.serilis.common.world.wrap.WrapMath.delta(player.getX(),requestedX,32768))<2
                    && Math.abs(player.getY()-requestedY)<2 && Math.abs(player.getZ()-requestedZ)<2;
            String text=label+" phase="+phase+" position="+(player==null?"none":player.position())+" frames="+times.length+" p50Ms="+(times.length==0?0:times[times.length/2])
                    +" p95Ms="+(times.length==0?0:times[(int)(times.length*.95)])+" arrived="+arrived+" "+method.invoke(null)+System.lineSeparator();
            Files.writeString(Path.of(OUTPUT,"client-smoke.txt"),text,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        } catch(Exception e) { throw new RuntimeException(e); }
    }
}
