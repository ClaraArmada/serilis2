package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.ClientCubes;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.cubic.CubeStreams;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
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
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import java.nio.file.*;
import java.util.*;

/** Actual client/server cube stream, light, deep build-boundary and save/reload fixture. Test options are confined
 * to this process and a generated report world. Authoritative comparisons run on the integrated server thread. */
@EventBusSubscriber(modid=Serilis.MODID,value=Dist.CLIENT)
public final class CubeHeightSmoke {
    private static final String OUTPUT=System.getProperty("serilis.cubeSmoke");
    private static final String RUN=System.getProperty("serilis.cubeSmokeWorld","").isEmpty()?"fresh":"reload";
    private static final long START=System.nanoTime();
    private static boolean started;
    private static boolean logStarted;
    private static volatile boolean moving, checking, done;
    private static volatile int stage, targetX, targetY, targetZ;
    private static int ticks, settled;
    private static final String[] NAMES={"surface","deep","high","lower-bound","seam-east","seam-crossed"};

    @SubscribeEvent public static void starting(ServerAboutToStartEvent event) {
        if(OUTPUT==null || done)return;
        SerilisConfig.CUBE_LOADING.set(true); SerilisConfig.CUBIC_DISK_STORAGE.set(true);
        SerilisConfig.CUBE_STREAMING.set(true); SerilisConfig.RESIDENT_CUBES.set(64); SerilisConfig.CUBE_STREAM_RADIUS.set(8);
        SerilisConfig.WIND_EFFECT.set(false); // fixed sampling positions; wind/vehicle motion is not this fixture's subject
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if(OUTPUT==null || done)return;
        Minecraft mc=Minecraft.getInstance();
        if((System.nanoTime()-START)/1e9>480){record("FAIL timeout");mc.stop();return;}
        if(!started && mc.gui.screen() instanceof TitleScreen screen) {
            started=true; mc.options.renderDistance().set(6); mc.options.simulationDistance().set(5);
            String existing=System.getProperty("serilis.cubeSmokeWorld","");
            if(!existing.isEmpty()){mc.createWorldOpenFlows().openWorld(existing,mc::stop);return;}
            var settings=new LevelSettings("Cube height smoke",GameType.CREATIVE,
                    new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,WorldDataConfiguration.DEFAULT);
            String name="cube-height-"+System.currentTimeMillis(); record("WORLD "+name);
            mc.createWorldOpenFlows().createFreshLevel(name,settings,new WorldOptions(777L,false,false),
                    registries->registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(PresetEditors.TERRAN_DEEP).value().createWorldDimensions(),screen);
            return;
        }
        if(mc.level==null || mc.player==null || moving || checking)return;
        ticks++;
        if(stage==0){move(0);return;}
        boolean arrived=Math.abs(WorldWrap.nearest(mc.player.getX(),targetX,32768)-targetX)<2
                && Math.abs(mc.player.getY()-targetY)<2 && Math.abs(mc.player.getZ()-targetZ)<2;
        boolean cubes=arrived;
        for(int d=-1;d<=1;d++)cubes &= ClientCubes.received(mc.level,mc.player.blockPosition().getX()>>4,
                Math.clamp((targetY>>4)+d,mc.level.getMinSectionY(),mc.level.getMaxSectionY()),mc.player.blockPosition().getZ()>>4);
        if(!cubes){
            settled=0;
            if(ticks%200==0)record("WAIT "+NAMES[stage-1]+" position="+mc.player.position()+" "+ClientCubes.debugReceipt(mc.level,
                    mc.player.blockPosition().getX()>>4,targetY>>4,mc.player.blockPosition().getZ()>>4));
            return;
        }
        if(++settled<50)return;
        checking=true;
        // Capture on the client thread. Reading the live client cache from the server thread raced with wrapping,
        // cache replacement and movement at chunk boundaries, producing false EmptyLevelChunk comparisons.
        var clientPositions=new ArrayList<BlockPos>();
        var clientStates=new ArrayList<net.minecraft.world.level.block.state.BlockState>();
        var clientSky=new ArrayList<Integer>();
        int sampleX=mc.player.blockPosition().getX() & ~15, sampleZ=mc.player.blockPosition().getZ() & ~15, sampleY=targetY & ~15;
        for(int x=0;x<16;x+=3)for(int z=0;z<16;z+=3)for(int y=0;y<16;y+=3) {
            BlockPos pos=new BlockPos(sampleX+x,sampleY+y,sampleZ+z);
            clientPositions.add(pos); clientStates.add(mc.level.getBlockState(pos));
            clientSky.add(mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY,pos));
        }
        var server=mc.getSingleplayerServer(); if(server==null)return;
        server.execute(()->{
            try {
                var level=server.overworld(); var player=server.getPlayerList().getPlayers().getFirst();
                var generator=(SLChunkGenerator)level.getChunkSource().getGenerator();
                int mismatches=0, samples=0, skyMismatch=0;
                BlockPos marker=new BlockPos(1280,-1502,1264);
                if(stage==2) {
                    if(System.getProperty("serilis.cubeSmokeWorld","").isEmpty()) {
                        level.setBlockAndUpdate(marker,net.minecraft.world.level.block.Blocks.GOLD_BLOCK.defaultBlockState());
                        record("EDIT gold marker "+marker);
                    } else {
                        if(!level.getBlockState(marker).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK))throw new IllegalStateException("saved gold marker lost");
                        record("EDIT persisted gold marker verified");
                    }
                }
                for(int i=0;i<clientPositions.size();i++) {
                    BlockPos pos=clientPositions.get(i);
                    BlockPos serverPos=new BlockPos(generator.shape().canonicalX(pos.getX()),pos.getY(),pos.getZ());
                    var expected=level.getBlockState(serverPos);
                    if(clientStates.get(i)!=expected) {
                        if(mismatches==0)record("DIFF "+pos+" client="+clientStates.get(i)+" server="+expected);
                        mismatches++;
                    }
                    if(clientSky.get(i)!=level.getBrightness(net.minecraft.world.level.LightLayer.SKY,serverPos))skyMismatch++;
                    samples++;
                }
                record(NAMES[stage-1]+" samples="+samples+" mismatches="+mismatches+" skyMismatch="+skyMismatch
                        +" bounds="+level.getMinY()+".."+level.getMaxY()+" cubes="+generator.cubeResidency().stats()+" stream="+CubeStreams.debug(player));
                if(mismatches!=0 || skyMismatch!=0 || level.getMinY()!=-2032) {record("FAIL comparison");mc.execute(mc::stop);return;}
                int completed=stage;
                mc.execute(()->Screenshot.grab(Path.of(OUTPUT).toFile(),RUN+"-"+NAMES[completed-1]+".png",mc.gameRenderer.mainRenderTarget(),1,t->{}));
                if(stage==NAMES.length) { done=true; record("PASS complete"); mc.execute(mc::stop); }
                else move(stage);
            } catch(Exception e){record("FAIL "+e);mc.execute(mc::stop);}
            finally {checking=false;}
        });
    }
    private static void move(int next) {
        var server=Minecraft.getInstance().getSingleplayerServer(); if(server==null)return;
        moving=true; settled=0;
        server.execute(()->{
            try {
                var level=server.overworld(); var player=server.getPlayerList().getPlayers().getFirst();
                int x=next>=4 ? (next==4?16352:16416) : 1290;
                int z=next>=4?4608:1272;
                var generator=(SLChunkGenerator)level.getChunkSource().getGenerator();
                int surface=generator.terrainSections(level.getChunkSource().randomState()).column(generator.shape().canonicalX(x),z).topNonAirY();
                targetX=x; targetZ=z;
                targetY=switch(next){case 1->-1500;case 2->1800;case 3->-2025;default->Math.min(1900,surface+16);};
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"gamemode spectator @a");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"time set noon");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tp @a "+x+" "+targetY+" "+z+" 180 20");
                stage=next+1;
            } finally {moving=false;}
        });
    }
    private static synchronized void record(String line) {
        try {
            Files.createDirectories(Path.of(OUTPUT));
            Path log=Path.of(OUTPUT,RUN+".txt");
            if(!logStarted){logStarted=true;Files.writeString(log,"RUN "+RUN+" "+java.time.Instant.now()+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);}
            Files.writeString(log,line+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        }
        catch(Exception e){throw new RuntimeException(e);}
    }
}
