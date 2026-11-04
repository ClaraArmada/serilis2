package net.github.claraworlddom.serilis.common.test;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.FallingShapeBlock;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.world.geology.RockType;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Consumer;
import net.github.claraworlddom.serilis.common.world.cubic.CubeChunkStorage;
import net.github.claraworlddom.serilis.common.world.cubic.CubeResidency;
import net.github.claraworlddom.serilis.common.world.cubic.CubeSection;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.LevelHeightAccessor;
import java.nio.file.Files;
import java.io.IOException;

/**
 * In-game tests (run with {@code ./gradlew runGameTestServer}): what the rock blocks drop, that every cobblestone smelts
 * back into stone, that loose blocks collapse, that loose rocks and boulders fall (into water, waterlogged), and
 * that full world-size generator settings survive codec round trips. Terrain functions are covered by unit tests.
 */
public final class SerilisGameTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, Serilis.MODID);

    private static final List<String> TESTS = List.of("rock_drops", "cobblestone_smelts_to_stone", "loose_pillar_collapses",
            "rocks_fall", "world_size_round_trip", "cube_storage_round_trip", "vertical_scheduled_ticks", "cube_residency",
            "deferred_cube_storage", "wide_section_coordinates", "cube_packet_coordinates", "procedural_cube_storage");

    static {
        FUNCTIONS.register("rock_drops", () -> SerilisGameTests::rockDrops);
        FUNCTIONS.register("cobblestone_smelts_to_stone", () -> SerilisGameTests::cobblestoneSmelts);
        FUNCTIONS.register("loose_pillar_collapses", () -> SerilisGameTests::loosePillarCollapses);
        FUNCTIONS.register("rocks_fall", () -> SerilisGameTests::rocksFall);
        FUNCTIONS.register("world_size_round_trip", () -> SerilisGameTests::worldSizeRoundTrip);
        FUNCTIONS.register("cube_storage_round_trip", () -> SerilisGameTests::cubeStorageRoundTrip);
        FUNCTIONS.register("vertical_scheduled_ticks", () -> SerilisGameTests::verticalScheduledTicks);
        FUNCTIONS.register("cube_residency", () -> SerilisGameTests::cubeResidency);
        FUNCTIONS.register("deferred_cube_storage", () -> SerilisGameTests::deferredCubeStorage);
        FUNCTIONS.register("wide_section_coordinates", () -> SerilisGameTests::wideSectionCoordinates);
        FUNCTIONS.register("cube_packet_coordinates", () -> SerilisGameTests::cubePacketCoordinates);
        FUNCTIONS.register("procedural_cube_storage", () -> SerilisGameTests::proceduralCubeStorage);
    }

    private SerilisGameTests() {
    }

    public static void register(IEventBus modBus) {
        FUNCTIONS.register(modBus);
        modBus.addListener(SerilisGameTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("default"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (String test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(test));
            event.registerTest(id(test), new FunctionGameTestInstance(function,
                    new TestData<>(environment, id("test_empty"), 200, 0, true)));
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Serilis.MODID, path);
    }

    private static void cubeResidency(GameTestHelper helper) {
        var factory = helper.getLevel().palettedContainerFactory();
        var owner = new CubeResidency(1);
        var generated = new java.util.concurrent.atomic.AtomicInteger();
        java.util.function.Supplier<CubeSection> create = () -> new CubeSection(owner, factory.createForBiomes(), biomes -> {
            generated.incrementAndGet();
            LevelChunkSection section = new LevelChunkSection(factory.createForBlockStates(), biomes);
            section.setBlockState(1,2,3,Blocks.STONE.defaultBlockState());
            section.setBlockState(4,5,6,Blocks.WATER.defaultBlockState());
            return section;
        }, predicate -> predicate.test(Blocks.STONE.defaultBlockState()) || predicate.test(Blocks.WATER.defaultBlockState()));
        CubeSection first = create.get(), second = create.get();
        helper.assertTrue(generated.get() == 0, "cube generated without an access");
        helper.assertTrue(first.getBlockState(1,2,3).is(Blocks.STONE), "deferred cube returned air");
        first.setBlockState(1,2,3,Blocks.DIAMOND_BLOCK.defaultBlockState());
        LevelChunkSection snapshot = first.copy();
        first.setBlockState(1,2,3,Blocks.GOLD_BLOCK.defaultBlockState());
        second.getBlockState(1,2,3);
        helper.assertTrue(!first.resident() && owner.stats().decoded() == 1, "cold cube did not leave the resident set");
        helper.assertTrue(first.getBlockState(1,2,3).is(Blocks.GOLD_BLOCK), "edit lost during eviction");
        helper.assertTrue(first.hasFluid() && first.getFluidState(4,5,6).isSource(), "fluid state lost during eviction");
        helper.assertTrue(snapshot.getBlockState(1,2,3).is(Blocks.DIAMOND_BLOCK), "queued save changed after edit");
        helper.assertTrue(generated.get() == 2, "restoring an edited cube regenerated its terrain");
        first.acquire();
        second.getBlockState(1,2,3);
        helper.assertTrue(first.resident(), "leased palette was evicted");
        first.release();
        second.getBlockState(1,2,3);
        var exposed = second.getStates();
        first.getBlockState(1,2,3);
        helper.assertTrue(second.getStates() == exposed, "escaped mutable palette became stale");
        helper.succeed();
    }

    private static CompoundTag sectionFixture(GameTestHelper helper,int sy) {
        var factory=helper.getLevel().palettedContainerFactory();
        LevelChunkSection section=new LevelChunkSection(factory);
        section.setBlockState(1,2,3,Blocks.DIAMOND_BLOCK.defaultBlockState());
        CompoundTag tag=new CompoundTag(); tag.putInt("Y",sy);
        tag.put("block_states",factory.blockStatesContainerCodec().encodeStart(NbtOps.INSTANCE,section.getStates()).getOrThrow());
        tag.put("biomes",factory.biomeContainerCodec().encodeStart(NbtOps.INSTANCE,section.getBiomes()).getOrThrow());
        return tag;
    }

    private static CompoundTag columnFixture(CompoundTag section) {
        CompoundTag tag=NbtUtils.addCurrentDataVersion(new CompoundTag());
        tag.putString("Status","minecraft:full"); tag.putInt("xPos",7); tag.putInt("zPos",-11);
        ListTag sections=new ListTag(); sections.add(section); tag.put("sections",sections); return tag;
    }

    private static void wideSectionCoordinates(GameTestHelper helper) {
        for(int sy:new int[]{-100000,-129,-128,127,128,100000}) {
            var section=sectionFixture(helper,sy);
            if(sy>=-128 && sy<=127)section.putByte("Y",(byte)sy); // legacy saves
            var parsed=SerializableChunkData.parse(LevelHeightAccessor.create(sy*16,16),helper.getLevel().palettedContainerFactory(),columnFixture(section));
            helper.assertTrue(parsed!=null && parsed.sectionData().getFirst().y()==sy,"section Y narrowed during parse: "+sy);
            helper.assertTrue(parsed.write().getListOrEmpty("sections").getCompound(0).orElseThrow().getIntOr("Y",0)==sy,
                    "section Y narrowed during save: "+sy);
        }
        helper.succeed();
    }

    private static void cubePacketCoordinates(GameTestHelper helper) {
        var p=new net.github.claraworlddom.serilis.common.network.CubeSectionPayload(id("test"),-2000000,100000,2000000,false,
                new byte[]{1,2,3},new byte[2048],new byte[0]);
        var buffer=io.netty.buffer.Unpooled.buffer();
        try {
            var codec=net.github.claraworlddom.serilis.common.network.CubeSectionPayload.STREAM_CODEC;
            codec.encode(buffer,p); var restored=codec.decode(buffer);
            helper.assertTrue(restored.x()==p.x() && restored.y()==p.y() && restored.z()==p.z() && java.util.Arrays.equals(p.blocks(),restored.blocks()),
                    "cube packet coordinates or payload narrowed");
        } finally {buffer.release();}
        helper.succeed();
    }

    private static void deferredCubeStorage(GameTestHelper helper) {
        boolean previous=net.github.claraworlddom.serilis.common.SerilisConfig.cubicDiskStorage();
        try(var store=new CubeChunkStorage(Files.createTempDirectory("serilis-deferred-cubes-"))) {
            var input=columnFixture(sectionFixture(helper,-7));
            var manifest=store.encode(input);
            var legacy=manifest.copy(); legacy.putInt("SerilisCubeFormat",1);
            var oldSections=new ListTag();
            for(var section:manifest.getListOrEmpty("sections").compoundStream().toList()) {
                var ref=section.getCompoundOrEmpty("SerilisCubeRecord").copy(); ref.putInt("Y",section.getIntOr("Y",0)); oldSections.add(ref);
            }
            legacy.put("sections",oldSections);
            helper.assertTrue(store.decode(legacy).equals(input),"version 1 cube manifests no longer load");
            var metadata=store.defer(manifest);
            var parsed=SerializableChunkData.parse(LevelHeightAccessor.create(-112,16),helper.getLevel().palettedContainerFactory(),metadata);
            var cube=(CubeSection)parsed.sectionData().getFirst().chunkSection();
            helper.assertTrue(!cube.resident(),"reload eagerly decoded the cube");
            byte[] newLight=new byte[2048]; java.util.Arrays.fill(newLight,(byte)0x77);
            var data=parsed.sectionData().getFirst();
            parsed.sectionData().set(0,new SerializableChunkData.SectionData(data.y(),cube,data.blockLight(),new net.minecraft.world.level.chunk.DataLayer(newLight)));
            net.github.claraworlddom.serilis.common.SerilisConfig.CUBIC_DISK_STORAGE.set(true);
            var saved=parsed.write();
            helper.assertTrue(!cube.resident(),"saving an unchanged cube decoded its blocks");
            var reused=store.encode(saved);
            var oldRef=manifest.getListOrEmpty("sections").getCompound(0).orElseThrow().getCompoundOrEmpty("SerilisCubeRecord");
            var newRef=reused.getListOrEmpty("sections").getCompound(0).orElseThrow().getCompoundOrEmpty("SerilisCubeRecord");
            helper.assertTrue(oldRef.getLongOr("offset",-1)==newRef.getLongOr("offset",-2)
                    && oldRef.getIntOr("length",-1)==newRef.getIntOr("length",-2)
                    && oldRef.getIntOr("crc",0)==newRef.getIntOr("crc",1),"unchanged cube appended a new disk record");
            helper.assertTrue(java.util.Arrays.equals(newLight,store.decode(reused).getListOrEmpty("sections").getCompound(0).orElseThrow().getByteArray("SkyLight").orElseThrow()),
                    "reused cube overwrote changed light metadata with an old record");
            helper.assertTrue(cube.getBlockState(1,2,3).is(Blocks.DIAMOND_BLOCK),"deferred cube lost persisted blocks");
            cube.setBlockState(1,2,3,Blocks.GOLD_BLOCK.defaultBlockState());
            var edited=store.encode(parsed.write());
            var restored=SerializableChunkData.parse(LevelHeightAccessor.create(-112,16),helper.getLevel().palettedContainerFactory(),store.decode(edited));
            helper.assertTrue(restored.sectionData().getFirst().chunkSection().getBlockState(1,2,3).is(Blocks.GOLD_BLOCK),"edited deferred cube did not persist");
            helper.succeed();
        } catch(IOException e){throw new java.io.UncheckedIOException(e);}
        finally {net.github.claraworlddom.serilis.common.SerilisConfig.CUBIC_DISK_STORAGE.set(previous);}
    }

    private static void proceduralCubeStorage(GameTestHelper helper) {
        var factory=helper.getLevel().palettedContainerFactory();
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        var fingerprint=new java.util.concurrent.atomic.AtomicReference<>("fixture-revision-1");
        var source=new CubeChunkStorage.ProceduralSource() {
            public String fingerprint(){return fingerprint.get();}
            public net.minecraft.world.level.chunk.PalettedContainerFactory factory(){return factory;}
            public java.util.Set<net.minecraft.world.level.block.state.BlockState> palette(net.github.claraworlddom.serilis.common.world.cubic.CubeRegionStore.Position pos) {
                return java.util.Set.of(Blocks.AIR.defaultBlockState(),Blocks.DIAMOND_BLOCK.defaultBlockState());
            }
            public LevelChunkSection generate(net.github.claraworlddom.serilis.common.world.cubic.CubeRegionStore.Position pos,
                    net.minecraft.world.level.chunk.PalettedContainerRO<Holder<net.minecraft.world.level.biome.Biome>> biomes) {
                calls.incrementAndGet(); var section=new LevelChunkSection(factory.createForBlockStates(),biomes);
                section.setBlockState(1,2,3,Blocks.DIAMOND_BLOCK.defaultBlockState()); return section;
            }
        };
        boolean previous=net.github.claraworlddom.serilis.common.SerilisConfig.cubicDiskStorage();
        try(var store=new CubeChunkStorage(Files.createTempDirectory("serilis-procedural-cubes-"),new CubeResidency(1),source)) {
            var pos=new net.github.claraworlddom.serilis.common.world.cubic.CubeRegionStore.Position(7,-7,-11);
            var cube=new CubeSection(store.residency(),factory.createForBiomes(),b->source.generate(pos,b),p->p.test(Blocks.DIAMOND_BLOCK.defaultBlockState()));
            cube.reuseRecord(store.proceduralRecord(pos));
            var parsed=SerializableChunkData.parse(LevelHeightAccessor.create(-112,16),factory,columnFixture(sectionFixture(helper,-7)));
            parsed.sectionData().set(0,new SerializableChunkData.SectionData(-7,cube,null,null));
            net.github.claraworlddom.serilis.common.SerilisConfig.CUBIC_DISK_STORAGE.set(true);
            var saved=store.encode(parsed.write());
            helper.assertTrue(calls.get()==0 && saved.getIntOr("SerilisCubeFormat",0)==3,"saving untouched terrain generated its cube");
            var restored=SerializableChunkData.parse(LevelHeightAccessor.create(-112,16),factory,store.defer(saved));
            var restoredCube=(CubeSection)restored.sectionData().getFirst().chunkSection();
            helper.assertTrue(!restoredCube.isRandomlyTicking() && calls.get()==0,"metadata queries regenerated a saved procedural cube");
            helper.assertTrue(!restoredCube.maybeHas(s->s.hasDynamicLightEmission() || s.getLightEmission(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,BlockPos.ZERO)!=0)
                    && calls.get()==0,"relighting scanned an unlit procedural cube's blocks");
            helper.assertTrue(restoredCube.getBlockState(1,2,3).is(Blocks.DIAMOND_BLOCK) && calls.get()==1,"procedural cube did not reconstruct its blocks");
            restoredCube.setBlockState(1,2,3,Blocks.GOLD_BLOCK.defaultBlockState());
            var edited=store.encode(restored.write());
            var editedBlocks=SerializableChunkData.parse(LevelHeightAccessor.create(-112,16),factory,store.decode(edited));
            helper.assertTrue(editedBlocks.sectionData().getFirst().chunkSection().getBlockState(1,2,3).is(Blocks.GOLD_BLOCK),"edited procedural cube regenerated over its edit");
            fingerprint.set("different-settings"); boolean rejected=false;
            try{store.defer(saved);}catch(IllegalStateException expected){rejected=true;}
            helper.assertTrue(rejected,"changed generator silently reinterpreted saved terrain");
            helper.succeed();
        }catch(IOException e){throw new java.io.UncheckedIOException(e);}
        finally{net.github.claraworlddom.serilis.common.SerilisConfig.CUBIC_DISK_STORAGE.set(previous);}
    }

    // ---------------------------------------------------------------- tests

    private static void worldSizeRoundTrip(GameTestHelper helper) {
        var biomes = helper.getLevel().getChunkSource().getGenerator().getBiomeSource();
        var ops = RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess());
        for (var projection : WorldShape.Projection.values()) {
            WorldShape shape = new WorldShape(projection, 40_000_000, 2);
            SLChunkGenerator source = new SLChunkGenerator(biomes, 63, -1024, 3056, 4, 1, shape);
            var data = SLChunkGenerator.CODEC.codec().encodeStart(ops, source).getOrThrow();
            SLChunkGenerator restored = SLChunkGenerator.CODEC.codec().parse(ops, data).getOrThrow();
            helper.assertTrue(restored.shape().equals(shape), "world-size codec changed map dimensions/projection");
            helper.assertTrue(restored.generationRevision() == 1, "generator revision lost on save/reload");
            helper.assertTrue(restored.getGenDepth() == 3056 && restored.getMinY() == -1024 && restored.verticalScale() == 4,
                    "changing circumference changed vertical settings");
            data.getAsJsonObject().remove("generator_revision");
            helper.assertTrue(SLChunkGenerator.CODEC.codec().parse(ops, data).getOrThrow().generationRevision() == 0,
                    "old saves must retain legacy mountain widths");
        }
        var deep=new SLChunkGenerator(biomes,63,-2032,4064,4,1,new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,32768,2),2);
        var resized=deep.withShape(new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,65536,2));
        helper.assertTrue(resized.generationRevision()==2 && resized.getMinY()==-2032 && resized.getGenDepth()==4064,
                "circumference customization lost the deeper preset revision or bounds");
        helper.succeed();
    }

    private static void verticalScheduledTicks(GameTestHelper helper) {
        var empty = new net.minecraft.world.level.chunk.LevelChunk(helper.getLevel(),new net.minecraft.world.level.ChunkPos(1000,1000));
        var randomTicks = (net.github.claraworlddom.serilis.common.world.RandomTickSections)empty;
        helper.assertTrue(!randomTicks.serilis$anyRandomTicking(1),"first inert-chunk check overflowed its timestamp sentinel");
        empty.getSection(0).setBlockState(0,0,0,Blocks.OAK_SAPLING.defaultBlockState(),false);
        helper.assertTrue(!randomTicks.serilis$anyRandomTicking(2) && randomTicks.serilis$anyRandomTicking(21),"random-tick cache did not refresh after a block changed");
        var ticks = new net.minecraft.world.ticks.LevelTicks<Block>(key -> true);
        var container = new net.minecraft.world.ticks.LevelChunkTicks<Block>();
        ticks.addContainer(new net.minecraft.world.level.ChunkPos(0,0), container);
        var active = new java.util.concurrent.atomic.AtomicBoolean();
        ((net.github.claraworlddom.serilis.common.world.cubic.VerticalTicks)ticks).serilis$setActivity(pos -> active.get(), () -> 100);
        var pos = new BlockPos(1,1,1);
        ticks.schedule(new net.minecraft.world.ticks.ScheduledTick<>(Blocks.STONE,pos,100,net.minecraft.world.ticks.TickPriority.HIGH,17));
        int[] ran = {0}; ticks.tick(100,10,(p,b) -> ran[0]++);
        helper.assertTrue(ran[0]==0 && ticks.hasScheduledTick(pos,Blocks.STONE),"inactive scheduled tick was lost or executed");
        var deferred=container.peek();
        helper.assertTrue(deferred!=null && deferred.triggerTick()==120 && deferred.priority()==net.minecraft.world.ticks.TickPriority.HIGH
                && deferred.subTickOrder()==17,"deferral changed priority/order metadata");
        active.set(true); ticks.tick(120,10,(p,b) -> ran[0]++);
        helper.assertTrue(ran[0]==1 && !ticks.hasScheduledTick(pos,Blocks.STONE),"resumed tick did not execute exactly once");
        helper.succeed();
    }

    private static void cubeStorageRoundTrip(GameTestHelper helper) {
        try {
            var folder = Files.createTempDirectory("serilis-cube-fixture-");
            CompoundTag column = new CompoundTag(); column.putInt("xPos", -17); column.putInt("zPos", 32);
            column.putString("Status", "minecraft:full"); column.putLong("LastUpdate", 1234);
            ListTag sections = new ListTag();
            for (int y : new int[]{-64,0,126}) {
                CompoundTag section = new CompoundTag(); section.putInt("Y", y);
                CompoundTag blocks = new CompoundTag(); blocks.putString("fixture", "rock at " + y);
                section.put("block_states", blocks); section.putByteArray("SkyLight", new byte[]{0,15,7});
                section.put("biomes", new CompoundTag()); sections.add(section);
            }
            column.put("sections", sections);
            CompoundTag first, second;
            CompoundTag changed = column.copy(); changed.getListOrEmpty("sections").getCompound(1).orElseThrow().putString("edit", "kept");
            try (var store = new CubeChunkStorage(folder)) {
                first = store.encode(column); second = store.encode(changed);
                helper.assertTrue(store.decode(first).equals(column), "earlier cube manifest was overwritten");
                helper.assertTrue(store.decode(column).equals(column), "vanilla column was not preserved");
            }
            try (var store = new CubeChunkStorage(folder)) {
                helper.assertTrue(store.decode(first).equals(column), "cubes changed after reopen");
                helper.assertTrue(store.decode(second).equals(changed), "edited cube or light/biome metadata lost");
            }
            helper.succeed();
        } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    /** Ore rocks yield their mining product; other stone yields cobblestone. Silk touch preserves the source block. */
    private static void rockDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE), shovel = new ItemStack(Items.IRON_SHOVEL);
        ItemStack silkPickaxe = new ItemStack(Items.IRON_PICKAXE);
        silkPickaxe.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
        for (RockType rock : RockType.values()) {
            SerilisBlocks.RockBlocks blocks = SerilisBlocks.ROCKS.get(rock);
            ItemLike product = switch (rock) {
                case COAL, ANTHRACITE -> Items.COAL;
                case PORPHYRY_COPPER -> Items.RAW_COPPER;
                case BANDED_IRON -> Items.RAW_IRON;
                default -> blocks.cobblestone().get();
            };
            expectDrop(helper, level, pos, blocks.stone().get(), pickaxe, product, 1, 1);
            expectDrop(helper, level, pos, blocks.stone().get(), silkPickaxe, blocks.stone().get(), 1, 1);
            expectDrop(helper, level, pos, blocks.cobblestone().get(), pickaxe, blocks.cobblestone().get(), 1, 1);
            expectDrop(helper, level, pos, blocks.gravel().get(), shovel, blocks.gravel().get(), 1, 1);
            expectDrop(helper, level, pos, blocks.boulder().get(), pickaxe, blocks.loose().get(), 2, 4);
        }
        helper.succeed();
    }

    private static void expectDrop(GameTestHelper helper, ServerLevel level, BlockPos pos, Block block, ItemStack tool, ItemLike expected, int min, int max) {
        List<ItemStack> drops = Block.getDrops(block.defaultBlockState(), level, pos, null, null, tool);
        int count = drops.stream().filter(stack -> stack.is(expected.asItem())).mapToInt(ItemStack::getCount).sum();
        boolean onlyExpected = drops.stream().allMatch(stack -> stack.is(expected.asItem()));
        helper.assertTrue(onlyExpected && count >= min && count <= max,
                block.getName().getString() + " with " + tool.getHoverName().getString() + " dropped " + drops + ", expected " + min + "-" + max + " " + expected.asItem());
    }

    private static void cobblestoneSmelts(GameTestHelper helper) {
        for (RockType rock : RockType.values()) {
            ResourceKey<Recipe<?>> key = ResourceKey.create(Registries.RECIPE, id(rock.id() + "_from_cobblestone"));
            helper.assertTrue(helper.getLevel().getServer().getRecipeManager().byKey(key).isPresent(), "missing recipe " + key.identifier());
        }
        helper.succeed();
    }

    /** A five-high sand pillar on a floor collapses to at most three high (a two-block drop holds 10% of the time), with no sand lost. */
    private static void loosePillarCollapses(GameTestHelper helper) {
        Block sand = SerilisBlocks.SAND.get();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        for (int y = 2; y <= 6; y++) helper.setBlock(new BlockPos(4, y, 4), sand);
        helper.succeedWhen(() -> {
            int total = 0, highest = 0;
            for (int x = 0; x < 9; x++) {
                for (int z = 0; z < 9; z++) {
                    for (int y = 2; y <= 8; y++) {
                        if (helper.getBlockState(new BlockPos(x, y, z)).is(sand)) {
                            total++;
                            highest = Math.max(highest, y);
                        }
                    }
                }
            }
            helper.assertTrue(total == 5, "sand blocks after the collapse: " + total);
            helper.assertTrue(highest <= 4, "sand still stands " + (highest - 1) + " high");
        });
    }

    /** A loose rock and a boulder fall when their support goes; a rock dropped into water lands waterlogged. */
    private static void rocksFall(GameTestHelper helper) {
        SerilisBlocks.RockBlocks granite = SerilisBlocks.ROCKS.get(RockType.GRANITE);
        Block rock = granite.loose().get(), boulder = granite.boulder().get();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.DIRT);
        helper.setBlock(new BlockPos(2, 3, 2), rock);
        helper.setBlock(new BlockPos(5, 2, 5), Blocks.DIRT);
        helper.setBlock(new BlockPos(5, 3, 5), boulder);
        // a one-block pool walled in, with a rock held over it
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) helper.setBlock(new BlockPos(7 + dx, 2, 7 + dz), Blocks.STONE);
        helper.setBlock(new BlockPos(7, 2, 7), Blocks.WATER);
        helper.setBlock(new BlockPos(7, 4, 7), Blocks.DIRT);
        helper.setBlock(new BlockPos(7, 5, 7), rock);
        helper.runAfterDelay(5, () -> {
            helper.setBlock(new BlockPos(2, 2, 2), Blocks.AIR);
            helper.setBlock(new BlockPos(5, 2, 5), Blocks.AIR);
            helper.setBlock(new BlockPos(7, 4, 7), Blocks.AIR);
            helper.succeedWhen(() -> {
                helper.assertBlockPresent(rock, new BlockPos(2, 2, 2));
                helper.assertBlockPresent(boulder, new BlockPos(5, 2, 5));
                helper.assertBlockPresent(rock, new BlockPos(7, 2, 7));
                helper.assertTrue(helper.getBlockState(new BlockPos(7, 2, 7)).getValue(FallingShapeBlock.WATERLOGGED), "the rock in the pool isn't waterlogged");
            });
        });
    }
}
