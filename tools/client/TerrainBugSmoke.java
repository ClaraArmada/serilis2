package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import java.nio.file.*;

/** Opt-in rendering reproduction, with cube options off unless explicitly requested. */
@EventBusSubscriber(modid=Serilis.MODID,value=Dist.CLIENT)
public final class TerrainBugSmoke {
    private static final String OUTPUT=System.getProperty("serilis.terrainBugSmoke");
    private static final long START=System.nanoTime();
    private static boolean started, moved;
    private static volatile boolean ready;
    private static volatile boolean travelling;
    private static int ticks;
    @SubscribeEvent public static void starting(ServerAboutToStartEvent event) {
        if(OUTPUT==null)return;
        SerilisConfig.WIND_EFFECT.set(false);
        SerilisConfig.CUBE_LOADING.set(false);SerilisConfig.CUBIC_DISK_STORAGE.set(false);SerilisConfig.CUBE_STREAMING.set(false);
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if(OUTPUT==null)return;
        var mc=Minecraft.getInstance();
        if((System.nanoTime()-START)/1e9>360){record("FAIL timeout");mc.stop();return;}
        if(!started && mc.gui.screen() instanceof TitleScreen screen) {
            started=true;mc.options.renderDistance().set(6);mc.options.simulationDistance().set(5);
            SerilisClientConfig.LOD_DISTANCE.set(48);SerilisClientConfig.LOD_THREADS.set(1);
            SerilisClientConfig.LOD_GPU_MIB.set(64);SerilisClientConfig.LOD_COMPLETED_MIB.set(8);
            SerilisClientConfig.LOD_REMEMBERED_MIB.set(16);SerilisClientConfig.LOD_QUEUED_JOBS.set(16);
            SerilisClientConfig.LOD_ENABLED.set(true);
            SerilisClientConfig.VERTICAL_VIEW_DISTANCE.set(Integer.getInteger("serilis.terrainBugVertical",0));
            String existing=System.getProperty("serilis.terrainBugWorld","");
            if(!existing.isEmpty()){mc.createWorldOpenFlows().openWorld(existing,mc::stop);return;}
            mc.createWorldOpenFlows().createFreshLevel("terrain-bug-"+System.currentTimeMillis(),
                new LevelSettings("Terrain bug check",GameType.CREATIVE,new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,WorldDataConfiguration.DEFAULT),
                new WorldOptions(777L,false,false),r->r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(
                        Boolean.getBoolean("serilis.terrainBugRegular")?PresetEditors.TERRAN:PresetEditors.TERRAN_DEEP).value().createWorldDimensions(),screen);
        }
        if(mc.level==null || mc.player==null)return;
        if(!moved) {
            moved=true;
            var server=mc.getSingleplayerServer();
            server.execute(()->{
                var level=server.overworld();
                var gen=(SLChunkGenerator)level.getChunkSource().getGenerator();
                int y=gen.terrainSections(level.getChunkSource().randomState()).column(1290,1272).topNonAirY()+80;
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"gamemode spectator @a");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"time set noon");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tp @a 1290 "+y+" 1272 0 45");
                ready=true;
            });
        }
        if(!ready || travelling)return;
        ticks++;
        if(ticks%100==0)record(diagnostics());
        if(ticks==300)capture("01-lod-on");
        if(ticks==310)SerilisClientConfig.LOD_ENABLED.set(false);
        if(ticks==360)capture("02-lod-off");
        if(ticks==370){SerilisClientConfig.LOD_ENABLED.set(true);mc.player.setYRot(180);mc.player.setXRot(30);}
        if(ticks==570)capture("03-turned");
        if(ticks==580)move(1290,1272,300,60);
        if(ticks==880)capture("04-high-window");
        if(ticks==890)move(16352,4608,64,45);
        if(ticks==1190)capture("05-seam-east");
        if(ticks==1200)move(16416,4608,64,45);
        if(ticks==1500)capture("06-seam-crossed");
        if(ticks==1510){record("PASS completed capture");mc.stop();}
    }
    private static void capture(String name) {
        var mc=Minecraft.getInstance();
        record(name+" pos="+mc.player.position());
        String check=diagnostics();record(check);
        if(!check.contains("wrong=0"))throw new AssertionError(check);
        if(!name.equals("04-high-window") && name.startsWith("02") && !check.matches(".*compiled=[1-9][0-9]* .*"))
            throw new AssertionError("No native sections compiled: "+check);
        Screenshot.grab(Path.of(OUTPUT).toFile(),name+".png",mc.gameRenderer.mainRenderTarget(),1,t->{});
    }
    private static void move(int x,int z,int above,int pitch) {
        travelling=true;var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        server.execute(()->{
            try {
                var level=server.overworld();var gen=(SLChunkGenerator)level.getChunkSource().getGenerator();
                int y=Math.min(1950,gen.terrainSections(level.getChunkSource().randomState()).column(gen.shape().canonicalX(x),z).topNonAirY()+above);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tp @a "+x+" "+y+" "+z+" 0 "+pitch);
            } finally {travelling=false;}
        });
    }
    private static String diagnostics() {
        var mc=Minecraft.getInstance();var view=mc.levelRenderer.viewArea();
        int mapped=0, wrong=0, compiled=0, chunks=0;
        for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++) {
            int cx=(mc.player.blockPosition().getX()>>4)+dx,cz=(mc.player.blockPosition().getZ()>>4)+dz;
            var chunk=mc.level.getChunkSource().getChunk(cx,cz,false);if(chunk!=null)chunks++;
            for(int sy=(mc.player.blockPosition().getY()>>4)-6;sy<=(mc.player.blockPosition().getY()>>4)+6;sy++) {
                var pos=new BlockPos((cx<<4)+8,(sy<<4)+8,(cz<<4)+8);
                var section=view.getRenderSectionAt(pos);
                if(section!=null){mapped++;if(section.getSectionNode()!=SectionPos.asLong(pos))wrong++;}
                if(mc.levelRenderer.isSectionCompiledAndVisible(pos,0))compiled++;
            }
        }
        return "tick="+ticks+" chunks="+chunks+" mapped="+mapped+" wrong="+wrong+" compiled="+compiled+" worldSections="+view.sectionCount()+" resident="+view.size();
    }
    private static void record(String text) {
        try {Files.writeString(Path.of(OUTPUT,"render.txt"),text+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
        catch(Exception e){throw new RuntimeException(e);}
    }
}
