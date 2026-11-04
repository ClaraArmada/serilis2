package net.github.claraworlddom.serilis.common.world.cubic;

import io.netty.buffer.Unpooled;
import net.minecraft.core.Holder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.material.FluidState;
import java.io.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** A bounded-height compatibility section whose decoded blocks have an independent lifecycle.
 * Cold reads restore/generate real blocks synchronously; absence is never interpreted as air. Light and column
 * metadata remain vanilla-owned. This is deliberately not an unbounded-height LevelChunk replacement. */
public final class CubeSection extends LevelChunkSection {
    private static final Strategy<BlockState> STATES = Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);
    private static final int AIR = 1, FLUID = 2, TICK_BLOCK = 4, TICK_FLUID = 8;
    private final CubeResidency owner;
    private PalettedContainerRO<Holder<Biome>> cubeBiomes;
    private Function<PalettedContainerRO<Holder<Biome>>, LevelChunkSection> generate;
    private Predicate<Predicate<BlockState>> possible;
    private LevelChunkSection decoded;
    private byte[] frozen;
    private int flags = -1, leases;
    private boolean pinned;
    private CompoundTag reuse;
    public void sourcePalette(java.util.Set<BlockState> palette) {
        synchronized(owner){ var immutable=java.util.Set.copyOf(palette); possible=p->immutable.stream().anyMatch(p); }
    }

    public void reuseRecord(CompoundTag ref) {
        synchronized(owner) { reuse=ref.copy(); if(ref.contains("summary"))flags=ref.getIntOr("summary",-1); }
    }
    public CompoundTag reusedRecord() {
        synchronized(owner) {
            if(reuse==null)return null;
            CompoundTag ref=reuse.copy();
            if(flags>=0)ref.putInt("summary",flags);
            else if(possible!=null)ref.putInt("summary",FLUID | (possible.test(BlockState::isRandomlyTicking)?TICK_BLOCK:0)
                    | (possible.test(s->s.getFluidState().isRandomlyTicking())?TICK_FLUID:0));
            return ref;
        }
    }

    public CubeSection(CubeResidency owner, PalettedContainerRO<Holder<Biome>> biomes,
                       Function<PalettedContainerRO<Holder<Biome>>, LevelChunkSection> generate,
                       Predicate<Predicate<BlockState>> possible) {
        super(new PalettedContainer<>(Blocks.AIR.defaultBlockState(), STATES), biomes);
        this.owner = owner;
        cubeBiomes = biomes;
        this.generate = generate;
        this.possible = possible;
    }

    public static CubeSection loaded(CubeResidency owner, LevelChunkSection source) {
        CubeSection section = new CubeSection(owner, source.getBiomes(), null, null);
        synchronized (owner) {
            section.decoded = source;
            section.summarize();
            section.frozen = section.encode();
            section.decoded = null;
        }
        return section;
    }

    private LevelChunkSection blocks() {
        if (decoded == null) {
            boolean generated = frozen == null && (reuse == null || reuse.getBooleanOr("procedural",false));
            if (frozen == null) decoded = generate.apply(cubeBiomes);
            else {
                decoded = new LevelChunkSection(new PalettedContainer<>(Blocks.AIR.defaultBlockState(), STATES), cubeBiomes);
                try (var in = new InflaterInputStream(new ByteArrayInputStream(frozen))) {
                    byte[] bytes = in.readNBytes(CubeRegionStore.MAX_PAYLOAD + 1);
                    if (bytes.length > CubeRegionStore.MAX_PAYLOAD) throw new IOException("cube snapshot too large");
                    FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
                    try { decoded.read(buffer); if (buffer.isReadable()) throw new IOException("trailing cube data"); }
                    finally { buffer.release(); }
                    decoded.recalcBlockCounts(); // wire format omits the random-tick counts
                } catch (IOException e) { decoded = null; throw new UncheckedIOException(e); }
            }
            if(reuse==null)generate = null;
            if(reuse==null)possible = null;
            cubeBiomes = decoded.getBiomes();
            summarize();
            owner.accessed(this, generated);
        } else owner.touched(this);
        return decoded;
    }

    private void summarize() {
        flags = (decoded.hasOnlyAir() ? AIR : 0) | (decoded.hasFluid() ? FLUID : 0)
                | (decoded.isRandomlyTickingBlocks() ? TICK_BLOCK : 0) | (decoded.isRandomlyTickingFluids() ? TICK_FLUID : 0);
    }

    private byte[] encode() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(decoded.getSerializedSize()));
        try {
            decoded.write(buffer);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (var out = new DeflaterOutputStream(bytes)) {
                buffer.readBytes(out, buffer.readableBytes());
            }
            return bytes.toByteArray();
        } catch (IOException e) { throw new UncheckedIOException(e); }
        finally { buffer.release(); }
    }

    boolean leased() { return pinned || leases != 0; }
    void freeze() {
        if (decoded == null || leased()) return;
        summarize();
        frozen = encode();
        decoded = null;
    }

    public boolean resident() { synchronized (owner) { return decoded != null; } }

    @Override public BlockState getBlockState(int x, int y, int z) { synchronized (owner) { return blocks().getBlockState(x,y,z); } }
    @Override public FluidState getFluidState(int x, int y, int z) { synchronized (owner) { return blocks().getFluidState(x,y,z); } }
    @Override public BlockState setBlockState(int x, int y, int z, BlockState state) { return setBlockState(x,y,z,state,true); }
    @Override public BlockState setBlockState(int x, int y, int z, BlockState state, boolean checked) {
        synchronized (owner) {
            BlockState previous = blocks().setBlockState(x,y,z,state,checked);
            frozen = null; reuse=null; possible=null;
            summarize();
            return previous;
        }
    }
    // The owner serializes palette accesses; leases keep the same delegate alive through vanilla's acquire/release.
    @Override public void acquire() { synchronized (owner) { leases++; blocks(); } }
    @Override public void release() { synchronized (owner) { if (leases == 0) throw new IllegalStateException("unbalanced cube release"); leases--; owner.trim(this); } }
    @Override public boolean hasOnlyAir() { synchronized (owner) { return flags >= 0 && (flags & AIR) != 0; } }
    @Override public boolean hasFluid() { synchronized (owner) { return flags < 0 || (flags & FLUID) != 0; } }
    @Override public boolean isRandomlyTicking() { return isRandomlyTickingBlocks() || isRandomlyTickingFluids(); }
    @Override public boolean isRandomlyTickingBlocks() {
        synchronized (owner) {
            if (flags < 0 && possible != null && !possible.test(BlockState::isRandomlyTicking)) return false;
            if (flags < 0) blocks();
            return (flags & TICK_BLOCK) != 0;
        }
    }
    @Override public boolean isRandomlyTickingFluids() {
        synchronized (owner) {
            if (flags < 0 && possible != null && !possible.test(s -> s.getFluidState().isRandomlyTicking())) return false;
            if (flags < 0) blocks();
            return (flags & TICK_FLUID) != 0;
        }
    }
    @Override public void recalcBlockCounts() {
        if (owner == null) { super.recalcBlockCounts(); return; } // superclass constructor
        synchronized (owner) { blocks().recalcBlockCounts(); summarize(); }
    }
    @Override public PalettedContainer<BlockState> getStates() {
        synchronized (owner) {
            PalettedContainer<BlockState> states = blocks().getStates();
            pinned = true; owner.pin(this); frozen = null; reuse=null; possible=null;
            return states;
        }
    }
    @Override public PalettedContainerRO<Holder<Biome>> getBiomes() { synchronized (owner) { return cubeBiomes; } }
    @Override public Holder<Biome> getNoiseBiome(int x, int y, int z) { synchronized (owner) { return cubeBiomes.get(x,y,z); } }
    @Override public boolean maybeHas(Predicate<BlockState> predicate) {
        synchronized (owner) {
            if (possible != null && !possible.test(predicate)) return false;
            return blocks().maybeHas(predicate);
        }
    }
    @Override public void fillBiomesFromNoise(BiomeResolver resolver, int x, int y, int z) {
        synchronized (owner) {
            reuse=null; possible=null;
            if (decoded != null || frozen != null) {
                blocks().fillBiomesFromNoise(resolver,x,y,z);
                cubeBiomes = decoded.getBiomes(); frozen = null;
            } else {
                LevelChunkSection seed = new LevelChunkSection(new PalettedContainer<>(Blocks.AIR.defaultBlockState(), STATES), cubeBiomes);
                seed.fillBiomesFromNoise(resolver,x,y,z); cubeBiomes = seed.getBiomes();
            }
        }
    }
    @Override public void write(FriendlyByteBuf buffer) { synchronized (owner) { blocks().write(buffer); } }
    @Override public int getSerializedSize() { synchronized (owner) { return blocks().getSerializedSize(); } }
    @Override public void read(FriendlyByteBuf buffer) { synchronized (owner) { blocks().read(buffer); decoded.recalcBlockCounts(); cubeBiomes = decoded.getBiomes(); frozen = null; reuse=null; possible=null; summarize(); } }
    @Override public void readBiomes(FriendlyByteBuf buffer) { synchronized (owner) { blocks().readBiomes(buffer); cubeBiomes = decoded.getBiomes(); frozen = null; reuse=null; possible=null; } }
    @Override public LevelChunkSection copy() {
        synchronized (owner) {
            // Snapshot bytes are immutable. Later block/biome edits cannot change a queued save's view.
            CubeSection snapshot = new CubeSection(new CubeResidency(1), cubeBiomes.copy(), generate, possible);
            snapshot.reuse=reuse==null?null:reuse.copy();
            snapshot.frozen=decoded!=null ? encode() : frozen;
            snapshot.flags = flags;
            return snapshot;
        }
    }
}
