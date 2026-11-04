package net.github.claraworlddom.serilis.common.world.cubic;

import io.netty.buffer.Unpooled;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.network.CubeSectionPayload;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.wrap.WorldWrap;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Experimental bounded-height subscriptions. The queue contains at most one entry per sent column, not one per
 * possible cube. Client capability is checked before a sparse header is sent. Vanilla retains the column tickets,
 * edits, entities and complete light boundary information; this path does not widen engine coordinate formats. */
@EventBusSubscriber(modid = Serilis.MODID)
public final class CubeStreams {
    private static final Map<ServerPlayer, State> PLAYERS = new WeakHashMap<>();
    private static final ThreadLocal<Header> HEADER = new ThreadLocal<>();
    private record Header(LevelChunk chunk, LevelChunkSection[] empty) {}
    private static final class Column {
        final ChunkPos pos;
        final BitSet sent = new BitSet();
        Column(ChunkPos pos) { this.pos=pos; }
    }
    private record Pending(Column column, int y, long distance) {}
    private static final class State {
        final ServerLevel level;
        final Map<Long,Column> columns = new HashMap<>();
        final PriorityQueue<Pending> queue = new PriorityQueue<>(Comparator.comparingLong(Pending::distance));
        int x=Integer.MIN_VALUE, y, z;
        long sentCubes, sentBytes;
        State(ServerLevel level) { this.level=level; }
        void offer(Column column) {
            int radius=SerilisConfig.cubeStreamRadius();
            int sy=CubeSubscriptions.nextY(column.sent, y, radius, level.getMinSectionY(), level.getMaxSectionY());
            if (sy == Integer.MIN_VALUE) return;
            long dx=WorldWrap.nearestChunk(column.pos.x(),x,WorldWrap.width(level))-(long)x, dz=column.pos.z()-(long)z, dy=sy-(long)y;
            queue.add(new Pending(column,sy,dx*dx+dz*dz+dy*dy));
        }
        void move(ServerPlayer player) {
            int px=player.blockPosition().getX()>>4, py=player.blockPosition().getY()>>4, pz=player.blockPosition().getZ()>>4;
            if (px==x && py==y && pz==z) return;
            x=px; y=py; z=pz; queue.clear();
            columns.values().removeIf(c -> !level.getChunkSource().chunkMap.isChunkTracked(player,c.pos.x(),c.pos.z()));
            for (Column column:columns.values()) {
                CubeSubscriptions.retain(column.sent,y,SerilisConfig.cubeStreamRadius(),level.getMinSectionY(),level.getMaxSectionY());
                offer(column);
            }
        }
    }
    private CubeStreams() {}

    public static boolean enabled(ServerPlayer player, ServerLevel level) {
        return SerilisConfig.cubeLoading() && SerilisConfig.cubeStreaming()
                && level.getChunkSource().getGenerator() instanceof SLChunkGenerator && player.connection.hasChannel(CubeSectionPayload.TYPE);
    }

    /** Called only by the normal chunk sender. The normal batch protocol still owns horizontal delivery. */
    public static ClientboundLevelChunkWithLightPacket header(ServerPlayer player, ServerLevel level, LevelChunk chunk) {
        State state=PLAYERS.computeIfAbsent(player,p -> new State(level));
        if (state.level!=level) { state=new State(level); PLAYERS.put(player,state); }
        state.move(player);
        // A fresh header invalidates all previously received cubes for this column. TCP preserves this ordering.
        PacketDistributor.sendToPlayer(player,new CubeSectionPayload(level.dimension().identifier(),chunk.getPos().x(),SerilisConfig.cubeStreamRadius(),chunk.getPos().z(),true,
                new byte[0],new byte[0],new byte[0]));
        Column column=new Column(chunk.getPos());
        state.columns.put(column.pos.pack(),column); state.offer(column);
        if (state.queue.size()>state.columns.size()*2+64) { state.queue.clear(); for(Column c:state.columns.values())state.offer(c); }
        LevelChunkSection[] empty=new LevelChunkSection[chunk.getSectionsCount()];
        Arrays.fill(empty,new LevelChunkSection(level.palettedContainerFactory()));
        HEADER.set(new Header(chunk,empty));
        try { return new ClientboundLevelChunkWithLightPacket(chunk,level.getLightEngine(),null,null); }
        finally { HEADER.remove(); }
    }

    public static LevelChunkSection[] packetSections(LevelChunk chunk) {
        Header header=HEADER.get();
        return header!=null && header.chunk==chunk ? header.empty : chunk.getSections();
    }
    public static boolean sendingHeader(LevelChunk chunk) { Header header=HEADER.get(); return header!=null && header.chunk==chunk; }
    public static String debug(ServerPlayer player) {
        State state=PLAYERS.get(player);
        return state==null?"inactive":"columns="+state.columns.size()+" pending="+state.queue.size()+" sent="+state.sentCubes+" bytes="+state.sentBytes;
    }

    public static void drop(ServerPlayer player, ChunkPos pos) {
        State state=PLAYERS.get(player);
        if(state!=null)state.columns.remove(pos.pack());
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if(event.getEntity() instanceof ServerPlayer player)PLAYERS.remove(player);
    }

    @SubscribeEvent public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State state=PLAYERS.get(player);
        if(state==null)return;
        if(state.level!=player.level()) { PLAYERS.remove(player); return; }
        if(!enabled(player,state.level)) {
            // A live config change must not strand clients with partial columns. Reset their sparse bookkeeping and
            // let the existing quota-controlled chunk sender deliver complete replacements.
            for(Column column:state.columns.values()) {
                LevelChunk chunk=state.level.getChunkSource().getChunkNow(column.pos.x(),column.pos.z());
                if(chunk==null || !state.level.getChunkSource().chunkMap.isChunkTracked(player,column.pos.x(),column.pos.z()))continue;
                PacketDistributor.sendToPlayer(player,new CubeSectionPayload(state.level.dimension().identifier(),column.pos.x(),0,column.pos.z(),true,
                        new byte[0],new byte[0],new byte[0]));
                player.connection.chunkSender.markChunkPendingToSend(chunk);
            }
            PLAYERS.remove(player); return;
        }
        state.move(player);
        int bytes=0, count=0, examined=0;
        while(count<16 && bytes<(256<<10) && !state.queue.isEmpty() && examined++<128) {
            Pending pending=state.queue.remove(); Column column=pending.column;
            if(state.columns.get(column.pos.pack())!=column)continue;
            LevelChunk chunk=state.level.getChunkSource().getChunkNow(column.pos.x(),column.pos.z());
            if(chunk==null || !state.level.getChunkSource().chunkMap.isChunkTracked(player,column.pos.x(),column.pos.z())) {
                state.columns.remove(column.pos.pack()); continue;
            }
            int index=chunk.getSectionIndexFromSectionY(pending.y);
            if(column.sent.get(index))continue;
            FriendlyByteBuf buffer=new FriendlyByteBuf(Unpooled.buffer());
            byte[] blocks;
            try {
                chunk.getSection(index).write(buffer);
                if(buffer.readableBytes()>CubeSectionPayload.MAX_BLOCK_BYTES)throw new IllegalStateException("cube exceeds packet budget");
                blocks=new byte[buffer.readableBytes()]; buffer.readBytes(blocks);
            } finally {buffer.release();}
            var light=state.level.getLightEngine(); var pos=SectionPos.of(column.pos,pending.y);
            var sky=light.getLayerListener(LightLayer.SKY).getDataLayerData(pos);
            var block=light.getLayerListener(LightLayer.BLOCK).getDataLayerData(pos);
            PacketDistributor.sendToPlayer(player,new CubeSectionPayload(state.level.dimension().identifier(),column.pos.x(),pending.y,column.pos.z(),false,
                    blocks,sky==null?new byte[0]:sky.getData().clone(),block==null?new byte[0]:block.getData().clone()));
            for(var entry:chunk.getBlockEntities().entrySet())if((entry.getKey().getY()>>4)==pending.y) {
                player.connection.send(ClientboundBlockEntityDataPacket.create(entry.getValue()));
            }
            state.sentCubes++; state.sentBytes+=blocks.length+4096;
            column.sent.set(index); count++; bytes+=blocks.length+4096; state.offer(column);
        }
    }
}
