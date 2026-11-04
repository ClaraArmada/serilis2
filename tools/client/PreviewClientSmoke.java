package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.nio.file.*;
import java.lang.reflect.*;

/** Exercises the real creation screen, view reuse, rapid seed replacement, cancellation and final repaint. */
@EventBusSubscriber(modid=Serilis.MODID,value=Dist.CLIENT)
public final class PreviewClientSmoke {
    private static final String OUTPUT=System.getProperty("serilis.previewSmoke");
    private static final long START=System.nanoTime();
    private static int phase, mode, settled;
    private static long opened, firstChecksum;
    private static boolean overview;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event)throws Exception {
        if(OUTPUT==null)return;
        var mc=Minecraft.getInstance();
        if((System.nanoTime()-START)/1e9>360){record("FAIL timeout phase="+phase);mc.stop();return;}
        if(phase==0 && mc.gui.screen() instanceof TitleScreen) {
            SerilisClientConfig.PREVIEW_RESOLUTION.set(256);phase=1;CreateWorldScreen.openFresh(mc,mc::stop);return;
        }
        if(phase==1 && mc.gui.screen() instanceof CreateWorldScreen create) {
            var state=create.getUiState();state.setSeed("777");
            state.setWorldType(state.getNormalPresetList().stream().filter(p->p.preset()!=null && p.preset().is(PresetEditors.TERRAN_DEEP)).findFirst().orElseThrow());
            opened=System.nanoTime();phase=2;mc.gui.setScreen(new TerrainPreviewScreen(create,state.getSettings()));return;
        }
        if(!(mc.gui.screen() instanceof TerrainPreviewScreen preview))return;
        int step=(int)field(preview,"paintStep");
        if(!overview && step<8) {
            overview=true;capture("01-overview");record("overviewSeconds="+(System.nanoTime()-opened)/1e9);
        }
        if(step!=0 || (int)field(preview,"recolourRow")>=0){settled=0;return;}
        // Readback sees the previous rendered frame. Let the last texture upload and legend reach that frame.
        if(++settled<3)return;
        if(phase==2) {
            firstChecksum=checksum(preview);capture("02-final-terrain");
            record("completeSeconds="+(System.nanoTime()-opened)/1e9+" checksum="+firstChecksum);phase=3;
        }
        if(phase==3 && mode>0)capture("03-mode-"+mode);
        if(phase==3 && mode<3) {
            mode++;settled=0;setMode(preview,mode);return;
        }
        if(phase==3) {
            if(firstChecksum!=checksum(preview))throw new AssertionError("view switch resampled data");
            record("viewReuse PASS");
            for(long seed:new long[]{123,456,777}) {
                invoke(preview,"setSeed",long.class,seed);invoke(preview,"startRender",null,null);
            }
            phase=4;return;
        }
        if(phase==4) {
            if(firstChecksum!=checksum(preview))throw new AssertionError("stale seed publication");
            capture("04-replaced-seeds");record("replacement PASS checksum="+checksum(preview));
            invoke(preview,"startRender",null,null);preview.onClose();
            record("PASS closed active preview");phase=5;mc.stop();
        }
    }
    private static long checksum(Object screen)throws Exception {
        long hash=1;for(double v:(double[])field(screen,"heights"))hash=31*hash+Double.doubleToLongBits(v);
        for(int v:(int[])field(screen,"surfaces"))hash=31*hash+v;return hash;
    }
    private static Object field(Object screen,String name)throws Exception {var f=screen.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(screen);}
    private static void invoke(Object screen,String name,Class<?> type,Object value)throws Exception {
        var m=type==null?screen.getClass().getDeclaredMethod(name):screen.getClass().getDeclaredMethod(name,type);m.setAccessible(true);
        if(type==null)m.invoke(screen);else m.invoke(screen,value);
    }
    private static void setMode(Object screen,int index)throws Exception {
        Class<?> type=Class.forName(TerrainPreviewScreen.class.getName()+"$Mode");invoke(screen,"setMode",type,type.getEnumConstants()[index]);
    }
    private static void capture(String name) {var mc=Minecraft.getInstance();Screenshot.grab(Path.of(OUTPUT).toFile(),name+".png",mc.gameRenderer.mainRenderTarget(),1,t->{});}
    private static void record(String text)throws Exception {Files.writeString(Path.of(OUTPUT,"preview-ui.txt"),text+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
}
