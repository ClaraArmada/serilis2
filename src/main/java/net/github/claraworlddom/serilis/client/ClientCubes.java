package net.github.claraworlddom.serilis.client;

import io.netty.buffer.Unpooled;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.wrap.ClientWrap;
import net.github.claraworlddom.serilis.client.lod.LodManager;
import net.github.claraworlddom.serilis.common.network.CubeSectionPayload;
import net.github.claraworlddom.serilis.common.world.cubic.CubeSubscriptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import java.util.*;

/** Client half of the experimental bounded-height stream. A missing cube is an unloaded render volume; it is never
 * sent back as an authoritative edit. Per-column receipt masks prevent partial terrain being remembered as empty. */
@EventBusSubscriber(modid=Serilis.MODID,value=Dist.CLIENT)
public final class ClientCubes {
    private static final Map<ClientLevel,Map<Long,Column>> LEVELS=new java.util.concurrent.ConcurrentHashMap<>();
    private static int previousY=Integer.MIN_VALUE;
    private static final class Column {
        final int radius;
        volatile BitSet received=new BitSet(); // published masks are immutable; LoD scans read them on worker threads
        boolean observed;
        Column(int radius){this.radius=radius;}
    }
    private ClientCubes() {}
    public static boolean received(ClientLevel level,int x,int y,int z) {
        if(level.getChunkSource().getChunk(x,z,false)==null)return false;
        var columns=LEVELS.get(level); if(columns==null)return false;
        Column column=columns.get(ChunkPos.pack(x,z));
        return column!=null && y>=level.getMinSectionY() && y<=level.getMaxSectionY() && column.received.get(y-level.getMinSectionY());
    }
    public static String debugReceipt(ClientLevel level,int x,int y,int z) {
        var columns=LEVELS.get(level); var column=columns==null?null:columns.get(ChunkPos.pack(x,z));
        return "cube="+x+","+y+","+z+" header="+(column!=null)+" chunk="+(level.getChunkSource().getChunk(x,z,false)!=null)
                +" received="+received(level,x,y,z);
    }
    @SubscribeEvent public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(CubeSectionPayload.TYPE,(payload,context)->receive(payload));
    }
    private static void receive(CubeSectionPayload payload) {
        Minecraft mc=Minecraft.getInstance(); ClientLevel level=mc.level;
        if(level==null || !level.dimension().identifier().equals(payload.dimension()))return;
        int x=ClientWrap.chunkX(payload.x()), z=payload.z(); long key=ChunkPos.pack(x,z);
        Map<Long,Column> columns=LEVELS.computeIfAbsent(level,l->new java.util.concurrent.ConcurrentHashMap<>());
        if(payload.header()) {
            if(payload.y()==0){columns.remove(key);return;} // switch back to ordinary complete chunk packets
            if(payload.y()<4 || payload.y()>128)throw new IllegalArgumentException("invalid cube stream radius");
            columns.put(key,new Column(payload.y())); return;
        }
        Column column=columns.get(key);
        LevelChunk chunk=level.getChunkSource().getChunk(x,z,false);
        if(column==null || chunk==null || payload.y()<level.getMinSectionY() || payload.y()>level.getMaxSectionY())return;
        int anchor=mc.player==null?payload.y():Math.clamp(mc.player.blockPosition().getY()>>4,level.getMinSectionY(),level.getMaxSectionY());
        if(Math.abs((long)payload.y()-anchor)>column.radius)return;
        int index=chunk.getSectionIndexFromSectionY(payload.y());
        LevelChunkSection section=chunk.getSection(index);
        FriendlyByteBuf buffer=new FriendlyByteBuf(Unpooled.wrappedBuffer(payload.blocks()));
        try { section.read(buffer); if(buffer.isReadable())throw new IllegalArgumentException("trailing cube packet data"); }
        finally { buffer.release(); }
        section.recalcBlockCounts();
        BitSet received=(BitSet)column.received.clone(); received.set(index); column.received=received;
        if(!column.observed && surfaceKnown(level,chunk)) {
            column.observed=true; LodManager.onChunk(x,z,false);
        }
        level.queueLightUpdate(()->{
            var engine=level.getLightEngine(); var pos=SectionPos.of(x,payload.y(),z);
            engine.updateSectionStatus(pos,section.hasOnlyAir());
            // The initial packet retains complete bounded-column light data. Refresh stored layers for this cube;
            // no-layer sections keep vanilla's inherited skylight rather than inventing a new sky source.
            if(payload.sky().length!=0)engine.queueSectionData(LightLayer.SKY,pos,new DataLayer(payload.sky().clone()));
            if(payload.light().length!=0)engine.queueSectionData(LightLayer.BLOCK,pos,new DataLayer(payload.light().clone()));
            engine.setLightEnabled(chunk.getPos(),true);
            level.setSectionDirtyWithNeighbors(x,payload.y(),z);
        });
    }

    /** Entire scan interval must be present before the LoD observer is allowed to cache a column's surface. */
    public static boolean surfaceKnown(ClientLevel level, LevelChunk chunk) {
        var columns=LEVELS.get(level); if(columns==null)return true;
        Column column=columns.get(chunk.getPos().pack()); if(column==null)return true;
        int top=level.getMinY(), bottom=level.getMaxY();
        for(int x=0;x<16;x++)for(int z=0;z<16;z++) {
            int y=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,x,z);
            top=Math.max(top,y); bottom=Math.min(bottom,y-96);
        }
        int low=chunk.getSectionIndex(Math.max(bottom,level.getMinY()));
        int high=chunk.getSectionIndex(Math.min(top,level.getMaxY()));
        return low>high || column.received.nextClearBit(low)>high;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        Minecraft mc=Minecraft.getInstance(); if(mc.level==null || mc.player==null)return;
        int y=mc.player.blockPosition().getY()>>4;
        if(y==previousY)return; previousY=y;
        var columns=LEVELS.get(mc.level); if(columns==null)return;
        for(var entry:columns.entrySet()) {
            var chunk=mc.level.getChunkSource().getChunk(ChunkPos.getX(entry.getKey()),ChunkPos.getZ(entry.getKey()),false);
            if(chunk==null)continue;
            Column column=entry.getValue(); BitSet old=(BitSet)column.received.clone(), retained=(BitSet)old.clone();
            CubeSubscriptions.retain(retained,y,column.radius,mc.level.getMinSectionY(),mc.level.getMaxSectionY());
            column.received=retained; old.andNot(retained);
            if(!old.isEmpty())column.observed=false;
            for(int i=old.nextSetBit(0);i>=0;i=old.nextSetBit(i+1)) {
                int sy=chunk.getSectionYFromSectionIndex(i);
                // Use a fresh mutable placeholder: sharing one would let a later cube packet overwrite other slots.
                chunk.getSections()[i]=new LevelChunkSection(mc.level.palettedContainerFactory());
                for(var pos:new java.util.ArrayList<>(chunk.getBlockEntities().keySet()))
                    if((pos.getY()>>4)==sy)chunk.removeBlockEntity(pos);
                mc.level.setSectionDirtyWithNeighbors(chunk.getPos().x(),sy,chunk.getPos().z());
            }
        }
    }
    @SubscribeEvent public static void unload(ChunkEvent.Unload event) {
        if(event.getLevel() instanceof ClientLevel level) {
            var columns=LEVELS.get(level); if(columns!=null)columns.remove(event.getChunk().getPos().pack());
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { LEVELS.clear(); previousY=Integer.MIN_VALUE; }
    @SubscribeEvent public static void levelUnload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if(event.getLevel() instanceof ClientLevel level){LEVELS.remove(level);previousY=Integer.MIN_VALUE;}
    }
}
