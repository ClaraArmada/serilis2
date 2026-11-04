package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import java.nio.file.*;

/** Matched coast, ocean, underwater and wrapping captures, with an isolated save and bounded LoD budgets. */
@EventBusSubscriber(modid=Serilis.MODID,value=Dist.CLIENT)
public final class LodWaterSmoke {
    private static final String OUTPUT=System.getProperty("serilis.lodWaterSmoke");
    private static final long START=System.nanoTime();
    private static final String[] NAMES={"coast","coast-turn","ocean","waterline","underwater","underwater-up","seam-crossed","high-coast","ocean-settled","ocean-native",
            "seabed-native","seabed-lod","seabed-turn","seabed-up"};
    private static final int[][] POSES={{1290,180,1272,0,45},{1290,180,1272,180,30},{16352,80,4608,0,25},
            {16352,62,4608,0,5},{16352,53,4608,0,20},{16352,53,4608,0,-35},{16416,80,4608,0,25},{1290,400,1272,0,60},
            {16352,80,4608,0,25},{16352,80,4608,0,25},
            {16352,-62,4608,0,20},{16352,-62,4608,0,20},{16352,-62,4608,90,20},{16352,-62,4608,0,-35}};
    private static boolean started,done;
    private static volatile boolean moving;
    private static int stage=-1,ticks;
    @SubscribeEvent public static void starting(ServerAboutToStartEvent event) {
        if(OUTPUT==null)return;
        SerilisConfig.WIND_EFFECT.set(false);SerilisConfig.CUBE_LOADING.set(false);
        SerilisConfig.CUBIC_DISK_STORAGE.set(false);SerilisConfig.CUBE_STREAMING.set(false);
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event)throws Exception {
        if(OUTPUT==null || done)return;var mc=Minecraft.getInstance();
        if((System.nanoTime()-START)/1e9>480){record("FAIL timeout");done=true;mc.stop();return;}
        if(!started && mc.gui.screen() instanceof TitleScreen) {
            started=true;mc.options.renderDistance().set(6);mc.options.simulationDistance().set(5);
            SerilisClientConfig.VERTICAL_VIEW_DISTANCE.set(12);SerilisClientConfig.LOD_ENABLED.set(true);
            SerilisClientConfig.LOD_DISTANCE.set(48);SerilisClientConfig.LOD_THREADS.set(1);
            SerilisClientConfig.LOD_TEXTURED_WATER.set(false);
            SerilisClientConfig.LOD_WATER_ABSORPTION.set(false);SerilisClientConfig.LOD_WATER_OPACITY.set(1.0);
            SerilisClientConfig.LOD_DEPTH_HANDOVER.set(true);SerilisClientConfig.LOD_SEAFLOOR.set(true);
            SerilisClientConfig.LOD_DITHER_TRANSITIONS.set(false);
            SerilisClientConfig.LOD_GPU_MIB.set(64);SerilisClientConfig.LOD_COMPLETED_MIB.set(8);
            SerilisClientConfig.LOD_REMEMBERED_MIB.set(16);SerilisClientConfig.LOD_QUEUED_JOBS.set(16);
            record("fixture settings: texturedWater="+SerilisClientConfig.lodTexturedWater()
                    +" absorption="+SerilisClientConfig.lodWaterAbsorption()+" depthHandover="+SerilisClientConfig.lodDepthHandover()
                    +" seafloor="+SerilisClientConfig.lodSeafloor()+" dither="+SerilisClientConfig.lodDitherTransitions());
            mc.createWorldOpenFlows().openWorld(System.getProperty("serilis.terrainBugWorld"),mc::stop);return;
        }
        if(mc.level==null || mc.player==null || moving)return;
        if(stage<0){move(0);return;}
        if(++ticks<(stage==8?600:180))return;
        record(NAMES[stage]+" pos="+mc.player.position()+" camera="+mc.gameRenderer.mainCamera().position()
                +" fluid="+mc.gameRenderer.mainCamera().getFluidInCamera());
        if(stage==2) {
            var water=net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
            var model=mc.getModelManager().getFluidStateModelSet().get(water.getFluidState());
            record("nativeWaterTint="+Integer.toHexString(model.fluidTintSource().colorInWorld(water.getFluidState(),water,mc.level,mc.player.blockPosition())));
        }
        if(stage==8)probe(mc);
        Screenshot.grab(Path.of(OUTPUT).toFile(),NAMES[stage]+".png",mc.gameRenderer.mainRenderTarget(),1,t->{});
        if(stage==NAMES.length-1){done=true;record("PASS captures");mc.stop();}else move(stage+1);
    }
    private static void move(int next) {
        moving=true;var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        SerilisClientConfig.LOD_ENABLED.set(next!=9 && next!=10);
        mc.options.renderDistance().set(next>=10?2:6);
        server.execute(()->{try{int[] p=POSES[next];
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"gamemode spectator @a");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"time set noon");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tp @a "+p[0]+" "+p[1]+" "+p[2]+" "+p[3]+" "+p[4]);
            stage=next;ticks=0;
        }finally{moving=false;}});
    }
    private static void probe(Minecraft mc)throws Exception {
        var server=mc.getSingleplayerServer();var world=server.getLevel(mc.level.dimension());
        var generator=(net.github.claraworlddom.serilis.common.world.SLChunkGenerator)world.getChunkSource().getGenerator();
        var terrain=generator.terrainSections(world.getChunkSource().randomState()).terrain();
        StringBuilder csv=new StringBuilder("x,z,lodGround,lodWater,nativeTop\n");
        for(int z=4608;z<=5376;z+=32)for(int x=15968;x<=16736;x+=32){
            int[] c=terrain.lodColumnAt(x,z);var chunk=mc.level.getChunkSource().getChunk(x>>4,z>>4,false);
            csv.append(x).append(',').append(z).append(',').append(c[0]).append(',').append(c[1]).append(',')
                    .append(chunk==null?"":chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,x&15,z&15)).append('\n');
        }
        Files.writeString(Path.of(OUTPUT,"ocean-heights.csv"),csv);
    }
    private static void record(String text)throws Exception {Files.writeString(Path.of(OUTPUT,"water.txt"),text+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
}
