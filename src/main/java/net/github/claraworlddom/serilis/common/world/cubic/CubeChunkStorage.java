package net.github.claraworlddom.serilis.common.world.cubic;

import net.github.claraworlddom.serilis.common.world.lod.ByteBoundedCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.NbtOps;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.*;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.io.*;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Experimental disk bridge: sections live in 3D region records; vanilla still owns column metadata and tickets. */
public final class CubeChunkStorage implements AutoCloseable {
    private static final String FORMAT = "SerilisCubeFormat";
    private static final String RECORD = "SerilisCubeRecord";
    public static final String DEFERRED = "SerilisDeferredCube";
    private static final AtomicInteger NEXT_ID = new AtomicInteger();
    private static final ConcurrentHashMap<Integer,CubeChunkStorage> OPEN = new ConcurrentHashMap<>();
    private record Saved(byte[] data, CubeRegionStore.Reference reference) {}
    private final CubeRegionStore cubes;
    private final int id;
    private final CubeResidency residency;
    public interface ProceduralSource {
        String fingerprint();
        PalettedContainerFactory factory();
        LevelChunkSection generate(CubeRegionStore.Position pos,PalettedContainerRO<Holder<Biome>> biomes);
        default java.util.Set<net.minecraft.world.level.block.state.BlockState> palette(CubeRegionStore.Position pos){return null;}
    }
    private final ProceduralSource source;
    private final ByteBoundedCache<CubeRegionStore.Position, Saved> saved = new ByteBoundedCache<>(s -> s.data.length + 128L);

    public CubeChunkStorage(Path folder) { this(folder,new CubeResidency(SerilisConfig.residentCubes())); }
    public CubeChunkStorage(Path folder, CubeResidency residency) { this(folder,residency,null); }
    public CubeChunkStorage(Path folder, CubeResidency residency,ProceduralSource source) {
        cubes = new CubeRegionStore(folder); this.residency=residency;
        this.source=source; residency.storage(this);
        id=NEXT_ID.incrementAndGet(); OPEN.put(id,this);
    }

    public static CubeChunkStorage owner(CompoundTag ref) {
        CubeChunkStorage store=OPEN.get(ref.getIntOr("store",-1));
        if(store==null)throw new IllegalStateException("deferred cube store is closed");
        return store;
    }
    public CubeResidency residency() { return residency; }
    public CompoundTag proceduralRecord(CubeRegionStore.Position pos) {
        if(source==null)return null;
        CompoundTag ref=new CompoundTag(); ref.putBoolean("procedural",true); ref.putString("generator",source.fingerprint());
        ref.putInt("store",id); ref.putInt("x",pos.x()); ref.putInt("y",pos.y()); ref.putInt("z",pos.z());
        return ref;
    }
    private void validateProcedural(CompoundTag ref) {
        if(source==null || !source.fingerprint().equals(ref.getStringOr("generator","")))
            throw new IllegalStateException("procedural cube generator settings differ from the saved record");
    }
    public java.util.Set<net.minecraft.world.level.block.state.BlockState> proceduralPalette(CompoundTag ref) {
        if(!ref.getBooleanOr("procedural",false))return null;
        validateProcedural(ref);
        return source.palette(new CubeRegionStore.Position(ref.getIntOr("x",0),ref.getIntOr("y",0),ref.getIntOr("z",0)));
    }

    public synchronized CompoundTag encode(CompoundTag input) {
        try {
            int sx = input.getIntOr("xPos", 0), sz = input.getIntOr("zPos", 0);
            ListTag refs = new ListTag();
            boolean extended=false;
            for (CompoundTag section : input.getListOrEmpty("sections").compoundStream().toList()) {
                int sy = section.getIntOr("Y", 0);
                var position = new CubeRegionStore.Position(sx, sy, sz);
                CompoundTag reused=section.getCompoundOrEmpty(DEFERRED);
                if(!reused.isEmpty()) {
                    if(owner(reused)!=this || reused.getIntOr("x",Integer.MIN_VALUE)!=sx || reused.getIntOr("y",Integer.MIN_VALUE)!=sy
                            || reused.getIntOr("z",Integer.MIN_VALUE)!=sz)throw new IOException("invalid reused cube record");
                    if(reused.getBooleanOr("procedural",false)){validateProcedural(reused);extended=true;}
                    CompoundTag stub=section.copy(); stub.remove(DEFERRED); stub.remove("block_states");
                    CompoundTag ref=reused.copy(); ref.remove("store"); ref.remove("x"); ref.remove("y"); ref.remove("z");
                    stub.put(RECORD,ref); refs.add(stub); continue;
                }
                // Single-value palettes and light-only sections are already compact, complete records. Keeping
                // them inline avoids opening/forcing a 3D region file for every empty or uniform vertical band.
                if(!section.getCompoundOrEmpty("block_states").contains("data")) {
                    refs.add(section.copy()); extended=true; continue;
                }
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (var out = new DataOutputStream(new DeflaterOutputStream(bytes))) { NbtIo.write(section, out); }
                byte[] data = bytes.toByteArray();
                Saved previous = saved.get(position);
                var ref = previous != null && Arrays.equals(previous.data, data) ? previous.reference : cubes.append(position, data);
                saved.put(position, new Saved(data, ref), 8192, 32L << 20);
                // Light, biomes and unknown section metadata stay in the column manifest. Uniform palettes are tiny;
                // retain them inline too, so lighting can identify empty sections without reading their cube records.
                CompoundTag stub = section.copy();
                if(section.getCompoundOrEmpty("block_states").contains("data"))stub.remove("block_states");
                CompoundTag record=new CompoundTag();
                record.putLong("offset", ref.offset()); record.putInt("length", ref.length()); record.putInt("crc", ref.checksum());
                stub.put(RECORD,record);
                refs.add(stub);
            }
            cubes.flush();
            CompoundTag output = input.copy(); output.putInt(FORMAT, extended?3:2); output.put("sections", refs);
            return output;
        } catch (IOException e) { throw new UncheckedIOException("could not save cubic sections", e); }
    }

    public synchronized CompoundTag decode(CompoundTag input) {
        int format = input.getIntOr(FORMAT, 0);
        if (format == 0) return input;
        if (format < 1 || format > 3) throw new IllegalArgumentException("unsupported cubic manifest version " + format);
        try {
            int sx = input.getIntOr("xPos", 0), sz = input.getIntOr("zPos", 0);
            ListTag sections = new ListTag();
            for (CompoundTag stub : input.getListOrEmpty("sections").compoundStream().toList()) {
                if(format==3 && !stub.contains(RECORD)){sections.add(stub.copy());continue;}
                int sy = stub.getIntOr("Y", 0);
                CompoundTag record=format==1?stub:stub.getCompoundOrEmpty(RECORD);
                CompoundTag section;
                if(record.getBooleanOr("procedural",false)) {
                    validateProcedural(record);
                    var biomes=source.factory().biomeContainerCodec().parse(NbtOps.INSTANCE,stub.getCompoundOrEmpty("biomes")).getOrThrow();
                    var generated=source.generate(new CubeRegionStore.Position(sx,sy,sz),biomes);
                    section=new CompoundTag();
                    section.put("block_states",source.factory().blockStatesContainerCodec().encodeStart(NbtOps.INSTANCE,generated.getStates()).getOrThrow());
                } else section=read(sx,sy,sz,record);
                if(format>=2) {
                    CompoundTag merged=stub.copy(); merged.remove(RECORD);
                    var states=section.get("block_states"); if(states!=null)merged.put("block_states",states.copy());
                    section=merged;
                }
                sections.add(section);
            }
            CompoundTag output = input.copy(); output.remove(FORMAT); output.put("sections", sections);
            return output;
        } catch (IOException e) { throw new UncheckedIOException("could not load cubic sections", e); }
    }

    private CompoundTag read(int sx,int sy,int sz,CompoundTag ref) throws IOException {
        var position=new CubeRegionStore.Position(sx,sy,sz);
        var reference=new CubeRegionStore.Reference(ref.getLongOr("offset",-1),ref.getIntOr("length",-1),ref.getIntOr("crc",0));
        byte[] data=cubes.read(position,reference);
        CompoundTag section;
        try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(data)))) {
            section=NbtIo.read(in,NbtAccounter.create(CubeRegionStore.MAX_PAYLOAD));
        }
        if(section.getIntOr("Y",Integer.MIN_VALUE)!=sy)throw new IOException("cube Y mismatch");
        saved.put(position,new Saved(data,reference),8192,32L<<20);
        return section;
    }

    public synchronized CompoundTag loadDeferred(CompoundTag ref) {
        if(owner(ref)!=this)throw new IllegalArgumentException("wrong cube store");
        try {return read(ref.getIntOr("x",0),ref.getIntOr("y",0),ref.getIntOr("z",0),ref);}
        catch(IOException e){throw new UncheckedIOException("could not read deferred cube",e);}
    }

    public LevelChunkSection loadSection(CompoundTag ref,PalettedContainerFactory factory,PalettedContainerRO<Holder<Biome>> biomes) {
        if(ref.getBooleanOr("procedural",false)) {
            validateProcedural(ref);
            return source.generate(new CubeRegionStore.Position(ref.getIntOr("x",0),ref.getIntOr("y",0),ref.getIntOr("z",0)),biomes);
        }
        var saved=loadDeferred(ref);
        var states=factory.blockStatesContainerCodec().parse(NbtOps.INSTANCE,saved.getCompoundOrEmpty("block_states")).getOrThrow();
        return new LevelChunkSection(states,biomes);
    }

    public synchronized CompoundTag decodeForRuntime(CompoundTag input) {
        // Data fixes must see the real block states. Only defer records written by this exact data version.
        int current=NbtUtils.addCurrentDataVersion(new CompoundTag()).getIntOr("DataVersion",-1);
        int format=input.getIntOr(FORMAT,0);
        if(!SerilisConfig.cubeLoading() || !SerilisConfig.cubicDiskStorage() || (format!=2 && format!=3)
                || input.getIntOr("DataVersion",-2)!=current)return decode(input);
        return defer(input);
    }

    /** Also used by the save/reload fixture; does not touch a cube file. */
    public synchronized CompoundTag defer(CompoundTag input) {
        if(input.getIntOr(FORMAT,0)<2 || input.getIntOr(FORMAT,0)>3)throw new IllegalArgumentException("unsupported deferred manifest");
        int sx=input.getIntOr("xPos",0), sz=input.getIntOr("zPos",0);
        ListTag sections=new ListTag();
        for(CompoundTag stub:input.getListOrEmpty("sections").compoundStream().toList()) {
            CompoundTag metadata=stub.copy(), ref=metadata.getCompoundOrEmpty(RECORD).copy(); metadata.remove(RECORD);
            if(!ref.isEmpty() && !metadata.contains("block_states") && metadata.contains("biomes")) {
                if(ref.getBooleanOr("procedural",false))validateProcedural(ref);
                ref.putInt("store",id); ref.putInt("x",sx); ref.putInt("y",metadata.getIntOr("Y",0)); ref.putInt("z",sz);
                metadata.put(DEFERRED,ref);
            }
            sections.add(metadata);
        }
        CompoundTag output=input.copy(); output.remove(FORMAT); output.put("sections",sections); return output;
    }

    @Override public synchronized void close() throws IOException { OPEN.remove(id,this); saved.close(); cubes.close(); }
}
