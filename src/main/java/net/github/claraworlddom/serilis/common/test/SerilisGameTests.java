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
            "deferred_cube_storage", "wide_section_coordinates", "cube_packet_coordinates", "procedural_cube_storage",
            "vent_steam_follows_permeable_path", "molten_bucket_keeps_contents", "organisms_die_out_of_place", "organism_tick_cost",
            "detritus_falls_and_stacks", "heat_field_cost", "observation_station_keeps_detail", "molten_rock_cools_by_its_surroundings",
            "water_chemistry_producers_and_detritus", "wind_shelter_in_world");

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
        FUNCTIONS.register("vent_steam_follows_permeable_path", () -> SerilisGameTests::ventSteamFollowsPermeablePath);
        FUNCTIONS.register("molten_bucket_keeps_contents", () -> SerilisGameTests::moltenBucketKeepsContents);
        FUNCTIONS.register("organisms_die_out_of_place", () -> SerilisGameTests::organismsDieOutOfPlace);
        FUNCTIONS.register("organism_tick_cost", () -> SerilisGameTests::organismTickCost);
        FUNCTIONS.register("detritus_falls_and_stacks", () -> SerilisGameTests::detritusFallsAndStacks);
        FUNCTIONS.register("heat_field_cost", () -> SerilisGameTests::heatFieldCost);
        FUNCTIONS.register("observation_station_keeps_detail", () -> SerilisGameTests::observationStation);
        FUNCTIONS.register("molten_rock_cools_by_its_surroundings", () -> SerilisGameTests::moltenRockCools);
        FUNCTIONS.register("water_chemistry_producers_and_detritus", () -> SerilisGameTests::waterChemistry);
        FUNCTIONS.register("wind_shelter_in_world", () -> SerilisGameTests::windShelterInWorld);
    }

    private SerilisGameTests() {
    }

    public static void register(IEventBus modBus) {
        FUNCTIONS.register(modBus);
        modBus.addListener(SerilisGameTests::registerTests);
        LifeGameTests.register(modBus);
        KindsGameTests.register(modBus);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("default"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (String test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(test));
            event.registerTest(id(test), new FunctionGameTestInstance(function,
                    new TestData<>(environment, id("test_empty"), 200, 0, true)));
        }
    }

    /**
     * Wind shelter on real blocks: no wind inside a roofed hut from any direction; cached exposures are reused and a
     * block change invalidates them. Logs the cost of an uncached exposure.
     */
    private static void windShelterInWorld(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 1; x <= 7; x++) for (int z = 1; z <= 7; z++) {
            helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
            for (int y = 2; y <= 4; y++) {
                boolean wall = x == 1 || x == 7 || z == 1 || z == 7;
                helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE : Blocks.AIR);
            }
        }
        BlockPos inside = helper.absolutePos(new BlockPos(4, 2, 4));
        double[][] winds = {{8, 0}, {0, -8}, {6, 6}, {-3, 7}};
        for (double[] w : winds) {
            float e = net.github.claraworlddom.serilis.common.world.wind.WindExposure.exposure(level, inside, w[0], w[1]);
            helper.assertTrue(e == 0, "wind inside the hut: " + e + " for " + w[0] + "," + w[1]);
        }
        // cached: a second look is a hit; a block change nearby invalidates it (the test may sit underground, so the
        // value itself can stay 0: count the recomputations)
        var cache = ((net.github.claraworlddom.serilis.common.world.wind.WindExposure.Holder) level).serilis$windShelter();
        long misses = cache.misses();
        net.github.claraworlddom.serilis.common.world.wind.WindExposure.exposure(level, inside, 8, 0);
        helper.assertTrue(cache.misses() == misses, "a repeated exposure was recomputed");
        helper.setBlock(new BlockPos(4, 5, 4), Blocks.AIR);
        net.github.claraworlddom.serilis.common.world.wind.WindExposure.exposure(level, inside, 8, 0);
        helper.assertTrue(cache.misses() == misses + 1, "a block change didn't invalidate the cached exposure");
        var air = new net.github.claraworlddom.serilis.common.world.wind.WindExposure.LevelAir(level);
        int n = 4000;
        long start = 0;
        float sink = 0;
        for (int i = 0; i < n; i++) {
            if (i == n / 2) start = System.nanoTime(); // the first half warms up
            // the air in the hut and over its walls, wind from all round
            sink += net.github.claraworlddom.serilis.common.world.wind.WindShelter.exposure(air, inside.getX() + i % 5 - 2,
                    inside.getY() + i / 5 % 5, inside.getZ() + i / 25 % 5 - 2, Math.cos(i * 0.7), Math.sin(i * 0.7));
        }
        Serilis.LOGGER.info("Wind shelter cost: {} us per uncached exposure ({} samples, sum {})",
                String.format(java.util.Locale.ROOT, "%.1f", (System.nanoTime() - start) / 1000.0 / (n / 2)), n / 2, sink);
        // a cached lookup (what an entity or a particle pays most ticks)
        int hits = 50000;
        start = System.nanoTime();
        for (int i = 0; i < hits; i++) sink += net.github.claraworlddom.serilis.common.world.wind.WindExposure.exposure(level, inside, 8, 0);
        Serilis.LOGGER.info("Wind exposure cached lookup: {} ns ({})", (System.nanoTime() - start) / hits, sink);
        helper.succeed();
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
        // the biosphere setting survives saving and resizing; old saves are alive
        var barren = deep.withBiosphere(true);
        var barrenData = SLChunkGenerator.CODEC.codec().encodeStart(ops, barren).getOrThrow();
        helper.assertTrue(SLChunkGenerator.CODEC.codec().parse(ops, barrenData).getOrThrow().barren(), "barren biosphere lost on save/reload");
        helper.assertTrue(barren.withShape(new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,65536,2)).barren(), "resizing lost the biosphere");
        helper.assertTrue(SLChunkGenerator.CODEC.codec().parse(ops, barrenData).getOrThrow().period()
                == net.github.claraworlddom.serilis.common.world.tectonic.Period.TONIAN, "barren must be the Tonian");
        // periods: each survives saving; old saves read "biosphere" (alive: Cenozoic, barren: Tonian); none: Cenozoic
        for (var period : net.github.claraworlddom.serilis.common.world.tectonic.Period.values()) {
            var data = SLChunkGenerator.CODEC.codec().encodeStart(ops, deep.withPeriod(period)).getOrThrow();
            helper.assertTrue(SLChunkGenerator.CODEC.codec().parse(ops, data).getOrThrow().period() == period, period + " lost on save/reload");
            helper.assertTrue(deep.withPeriod(period).withShape(new WorldShape(WorldShape.Projection.EQUIRECTANGULAR,65536,2)).period() == period,
                    "resizing lost the period");
        }
        barrenData.getAsJsonObject().remove("period");
        helper.assertTrue(SLChunkGenerator.CODEC.codec().parse(ops, barrenData).getOrThrow().period()
                == net.github.claraworlddom.serilis.common.world.tectonic.Period.TONIAN, "an old barren save must be the Tonian");
        barrenData.getAsJsonObject().remove("biosphere");
        helper.assertTrue(SLChunkGenerator.CODEC.codec().parse(ops, barrenData).getOrThrow().period()
                == net.github.claraworlddom.serilis.common.world.tectonic.Period.CENOZOIC, "a save without either setting must be the Cenozoic");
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
                case BANDED_IRON, SKARN -> Items.RAW_IRON;
                case MASSIVE_SULFIDE -> Items.RAW_COPPER;
                default -> blocks.cobblestone().get();
            };
            if (rock.bonusProduct() == null) expectDrop(helper, level, pos, blocks.stone().get(), pickaxe, product, 1, 1);
            else {
                // gem-bearing rocks: one cobblestone, now and then a gem as well
                List<ItemStack> drops = Block.getDrops(blocks.stone().get().defaultBlockState(), level, pos, null, null, pickaxe);
                int cobble = drops.stream().filter(s -> s.is(product.asItem())).mapToInt(ItemStack::getCount).sum();
                helper.assertTrue(cobble == 1 && drops.stream().allMatch(s -> s.is(product.asItem())
                        || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(rock.bonusProduct())), rock + " dropped " + drops);
            }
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
    /**
     * A vent's steam climbs its rubble throat and comes out at the top; capped with stone it goes sideways through
     * soil and comes out beside the cap; with that soil replaced by stone it is shut in.
     */
    private static void ventSteamFollowsPermeablePath(GameTestHelper helper) {
        for (int x = 1; x <= 7; x++) for (int z = 1; z <= 7; z++) for (int y = 1; y <= 4; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int y = 2; y <= 4; y++) helper.setBlock(new BlockPos(4, y, 4), Blocks.GRAVEL);
        BlockPos source = helper.absolutePos(new BlockPos(4, 1, 4));
        var site = new net.github.claraworlddom.serilis.common.world.tectonic.TerrainSections.VentSite(source.getX(), source.getZ(), source.getY(),
                net.github.claraworlddom.serilis.common.world.tectonic.VentKind.FUMAROLE, 1);
        ServerLevel level = helper.getLevel();
        var open = net.github.claraworlddom.serilis.common.world.HydrothermalActivity.trace(level, site, 0);
        helper.assertTrue(open.exit() == net.github.claraworlddom.serilis.common.world.HydrothermalActivity.Exit.AIR
                && open.pos().equals(helper.absolutePos(new BlockPos(4, 5, 4))), "open throat came out at " + open);
        helper.setBlock(new BlockPos(4, 5, 4), Blocks.STONE);
        helper.setBlock(new BlockPos(5, 4, 4), Blocks.DIRT);
        var diverted = net.github.claraworlddom.serilis.common.world.HydrothermalActivity.trace(level, site, 0);
        helper.assertTrue(diverted.exit() == net.github.claraworlddom.serilis.common.world.HydrothermalActivity.Exit.AIR
                && diverted.pos().equals(helper.absolutePos(new BlockPos(5, 5, 4))), "capped throat came out at " + diverted);
        helper.setBlock(new BlockPos(5, 4, 4), Blocks.STONE);
        var shut = net.github.claraworlddom.serilis.common.world.HydrothermalActivity.trace(level, site, 0);
        helper.assertTrue(shut.exit() == net.github.claraworlddom.serilis.common.world.HydrothermalActivity.Exit.BLOCKED, "sealed throat came out at " + shut);
        helper.succeed();
    }

    /**
     * Organisms die where they can't live: sea lettuce and a sponge left on dry stone in the open die within a few
     * dozen random ticks. A floating mat can't stand where there is no water under it.
     */
    private static void organismsDieOutOfPlace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 1; x <= 7; x++) for (int z = 1; z <= 7; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var lettuce = net.github.claraworlddom.serilis.common.world.geology.Organism.SEA_LETTUCE;
        var sponge = net.github.claraworlddom.serilis.common.world.geology.Organism.SEA_SPONGE;
        BlockPos a = helper.absolutePos(new BlockPos(2, 2, 2)), b = helper.absolutePos(new BlockPos(5, 2, 5));
        level.setBlock(a, SerilisBlocks.ORGANISMS.get(lettuce).get().defaultBlockState(), 3);
        level.setBlock(b, SerilisBlocks.ORGANISMS.get(sponge).get().defaultBlockState(), 3);
        net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(7);
        for (int k = 0; k < 60; k++) {
            if (level.getBlockState(a).is(SerilisBlocks.ORGANISMS.get(lettuce).get()))
                net.github.claraworlddom.serilis.common.world.BiotaActivity.tick(level, a, level.getBlockState(a), lettuce, random);
            if (level.getBlockState(b).is(SerilisBlocks.ORGANISMS.get(sponge).get()))
                net.github.claraworlddom.serilis.common.world.BiotaActivity.tick(level, b, level.getBlockState(b), sponge, random);
        }
        // (since 3 December 2026 these two are retired: they rot into detritus wherever they are, dry land included)
        helper.assertTrue(!level.getBlockState(a).is(SerilisBlocks.ORGANISMS.get(lettuce).get()) && !level.getBlockState(b).is(SerilisBlocks.ORGANISMS.get(sponge).get()),
                "sea life survived on dry land");
        var mat = SerilisBlocks.ORGANISMS.get(net.github.claraworlddom.serilis.common.world.geology.Organism.SARGASSUM).get().defaultBlockState();
        helper.assertTrue(!mat.canSurvive(level, helper.absolutePos(new BlockPos(3, 2, 3))), "a floating mat stands on stone");
        helper.succeed();
    }

    /**
     * Tick cost of organisms in the real world at 10, 100 and 1000: a 9x7x9 pool with seaweed on its floor (food),
     * organisms ticked against the real blocks, plus one player's snapshot encoding. Logged; fails only if 1000
     * organisms cost more than 5 ms a tick.
     */
    private static void organismTickCost(GameTestHelper helper) {
        for (int x = 0; x < 11; x++) for (int z = 0; z < 11; z++) for (int y = 1; y <= 9; y++) {
            boolean wall = x == 0 || z == 0 || x == 10 || z == 10 || y == 1;
            helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE : Blocks.WATER);
        }
        var lettuce = SerilisBlocks.ORGANISMS.get(net.github.claraworlddom.serilis.common.world.geology.Organism.SEA_LETTUCE).get().defaultBlockState()
                .setValue(net.github.claraworlddom.serilis.common.blocks.OrganismBlock.WATERLOGGED, true);
        for (int x = 1; x < 10; x += 2) for (int z = 1; z < 10; z += 2) helper.setBlock(new BlockPos(x, 2, z), lettuce);
        BlockPos min = helper.absolutePos(new BlockPos(1, 2, 1)), max = helper.absolutePos(new BlockPos(9, 8, 9));
        StringBuilder report = new StringBuilder("organism tick cost in the world:");
        double thousand = 0;
        for (int n : new int[]{10, 100, 1000}) {
            double[] r = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.measure(helper.getLevel(), min, max, n, 400);
            report.append(String.format(java.util.Locale.ROOT, " | %d: %.4f ms/tick mean, %.3f ms worst, snapshot %.4f ms, %d alive",
                    n, r[0], r[1], r[2], (int) r[3]));
            if (n == 1000) thousand = r[0];
        }
        // jointed bodies (the five-part worm), full physics and the simplified model
        double fullThousand = 0;
        for (int mode = 0; mode < 3; mode++) {
            Boolean detail = mode < 2;
            net.github.claraworlddom.serilis.common.organisms.BodyPhysics.partCollisions = mode == 0;
            report.append(mode == 0 ? " || worms (5 parts), full physics with part collisions:" : mode == 1 ? " || worms, full physics, centre-only collision:"
                    : " || worms, simplified:");
            for (int n : new int[]{10, 100, 1000}) {
                double[] r = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.measure(helper.getLevel(), min, max, n, 400, "worm", detail);
                report.append(String.format(java.util.Locale.ROOT, " | %d: %.4f ms/tick mean, %.3f ms worst, snapshot %.4f ms, %d alive",
                        n, r[0], r[1], r[2], (int) r[3]));
                if (n == 1000 && mode == 0) fullThousand = r[0];
            }
        }
        net.github.claraworlddom.serilis.common.organisms.BodyPhysics.partCollisions = true;
        // broadcast spawners: blobs releasing eggs and sperm, gametes drifting and fusing against real blocks
        report.append(" || sexual blobs (gametes in the water):");
        for (int n : new int[]{10, 100, 1000}) {
            double[] r = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.measure(helper.getLevel(), min, max, n, 400, "blob", null, true);
            report.append(String.format(java.util.Locale.ROOT, " | %d: %.4f ms/tick mean, %.3f ms worst, %.0f gametes, %d alive", n, r[0], r[1], r[4], (int) r[3]));
        }
        org.slf4j.LoggerFactory.getLogger("serilis").info(report.toString());
        helper.assertTrue(thousand < 5 && fullThousand < 20, report.toString());
        helper.succeed();
    }

    /** A bucket scooping molten rock keeps its composition and heat and places the same melt again. */
    private static void moltenBucketKeepsContents(GameTestHelper helper) {
        var block = SerilisBlocks.MOLTEN_ROCK.get();
        var contents = new net.github.claraworlddom.serilis.common.fluids.MoltenContents(
                net.github.claraworlddom.serilis.common.fluids.MoltenComposition.RHYOLITIC, 2);
        BlockPos from = helper.absolutePos(new BlockPos(2, 2, 2)), to = helper.absolutePos(new BlockPos(6, 2, 6));
        ServerLevel level = helper.getLevel();
        level.setBlock(from, block.state(contents), 2);
        ItemStack bucket = block.pickupBlock(null, level, from, level.getBlockState(from));
        var held = net.github.claraworlddom.serilis.common.fluids.MoltenRockBucketItem.contents(bucket);
        helper.assertTrue(held.equals(contents), "bucket holds " + held);
        boolean placed = ((net.github.claraworlddom.serilis.common.fluids.MoltenRockBucketItem) bucket.getItem()).emptyContents(null, level, to, null, bucket);
        var state = level.getBlockState(to);
        helper.assertTrue(placed && state.is(block) && state.getValue(net.github.claraworlddom.serilis.common.fluids.MoltenRockBlock.COMPOSITION)
                == contents.composition() && state.getValue(net.github.claraworlddom.serilis.common.fluids.MoltenRockBlock.HEAT) == 2, "placed " + state);
        helper.succeed();
    }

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

    /** Unsupported detritus drops (no entity), tops up the pile it lands on and stacks what doesn't fit, mould and all. */
    private static void detritusFallsAndStacks(GameTestHelper helper) {
        var detritus = SerilisBlocks.DETRITUS.get();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 2, 2), detritus.defaultBlockState().setValue(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.LAYERS, 6));
        helper.setBlock(new BlockPos(2, 5, 2), Blocks.DIRT);
        helper.setBlock(new BlockPos(2, 6, 2), detritus.defaultBlockState().setValue(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.LAYERS, 5)
                .setValue(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.MOULDY, true));
        helper.runAfterDelay(3, () -> {
            helper.setBlock(new BlockPos(2, 5, 2), Blocks.AIR);
            helper.succeedWhen(() -> {
                net.minecraft.world.level.block.state.BlockState bottom = helper.getBlockState(new BlockPos(2, 2, 2)), top = helper.getBlockState(new BlockPos(2, 3, 2));
                helper.assertTrue(bottom.is(detritus) && bottom.getValue(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.LAYERS) >= 7,
                        "the pile below wasn't topped up: " + bottom);
                helper.assertTrue(bottom.getValue(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.MOULDY), "mould didn't come along");
                helper.assertTrue(top.is(detritus) && top.getValue(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.LAYERS) >= 2, "the rest didn't stack: " + top);
                helper.assertTrue(helper.getBlockState(new BlockPos(2, 6, 2)).isAir(), "the pile didn't fall");
            });
        });
    }

    /**
     * The temperature test: a slab of conductors (14 x 3 x 14) between a wall of heaters and a wall of coolers. Heat
     * should flow in from both sides, the field should settle (fewer and fewer conductors awake), and its cost is logged.
     */
    /**
     * An observation station keeps organisms around it simulated individually with full physics, with no player near
     * (a test server has none, so without it they would be gathered into their region's counts), and reports its cost.
     */
    private static void observationStation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 1; x <= 12; x++) for (int z = 1; z <= 12; z++) {
            helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 7; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        }
        BlockPos station = helper.absolutePos(new BlockPos(0, 1, 0));
        // a fixed 15 °C (the test world's biome, or a neighbouring test's heat, could otherwise cook or chill the founders)
        net.minecraft.world.level.levelgen.structure.BoundingBox box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(
                helper.absolutePos(BlockPos.ZERO), helper.absolutePos(new BlockPos(13, 9, 13)));
        net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.override(level, box, 15, 15);
        level.setBlock(station, SerilisBlocks.OBSERVATION_STATION.get().defaultBlockState(), 3);
        var world = net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld.of(level);
        var stations = world.stations();
        BlockPos centre = helper.absolutePos(new BlockPos(6, 4, 6));
        var p = world.population();
        // what this test leaves in the level's shared state (the station, its founders, the override) goes even if it fails
        Runnable cleanUp = () -> {
            if (stations.all().containsKey(station)) level.setBlock(station, Blocks.STONE.defaultBlockState(), 3);
            p.kill(centre.getX(), centre.getY(), centre.getZ(), 16);
            net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.clearOverride(level, box);
        };
        long first = p.nextId();
        try {
            helper.assertTrue(stations.all().containsKey(station) && stations.active(station), "the station should register and be active");
            helper.assertTrue(stations.covers(centre.getX(), centre.getZ()), "its radius covers the pool");
            for (int k = 0; k < 200; k++) {
                p.spawn(centre.getX() - 4 + (k * 7.31) % 8, centre.getY() - 1 + (k % 4), centre.getZ() - 4 + (k * 3.7) % 8, k / 200.0);
            }
        } catch (RuntimeException e) {
            cleanUp.run();
            throw e;
        }
        helper.runAfterDelay(120, () -> {
            try {
                int ours = 0;
                for (int i = 0; i < p.count(); i++) if (!p.dead(i) && p.id(i) >= first) ours++;
                double[] load = stations.load(station);
                String report = String.format(java.util.Locale.ROOT, "observation station (radius %d): %d of 200 organisms still individuals after 120 ticks; "
                        + "%d inside at the last count, %.3f ms/tick share of the organism simulation", stations.all().get(station), ours, (int) load[0], load[1] / 1e6);
                org.slf4j.LoggerFactory.getLogger("serilis").info(report);
                helper.assertTrue(ours > 150, "the station should keep them individual: " + report);
                helper.assertTrue(load[0] > 0 && load[1] > 0, "and account for them: " + report);
                level.setBlock(station, Blocks.STONE.defaultBlockState(), 3);
                helper.assertTrue(!stations.all().containsKey(station), "removing the block removes the station");
            } finally {
                cleanUp.run();
            }
            helper.succeed();
        });
    }

    /**
     * Molten rock in the shared heat field: basaltic melt walled in by water is quenched into pillow basalt within
     * seconds; the same melt open to air (on stone) is still molten, cooling slowly, and warms the conductor touching it.
     */
    private static void moltenRockCools(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var melt = SerilisBlocks.MOLTEN_ROCK.get().state(new net.github.claraworlddom.serilis.common.fluids.MoltenContents(
                net.github.claraworlddom.serilis.common.fluids.MoltenComposition.BASALTIC, 3));
        for (int x = 0; x < 12; x++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        // in water: a pool around one melt block
        for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) for (int y = 2; y <= 4; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        BlockPos wet = new BlockPos(2, 3, 2), dry = new BlockPos(6, 2, 3), touching = new BlockPos(9, 2, 3), conductor = new BlockPos(10, 2, 3);
        helper.setBlock(wet, melt);
        // in air: one melt block on stone, walled by stone (so it doesn't flow), open above
        for (int[] d : new int[][]{{-1, 0}, {1, 0}, {0, 1}, {0, -1}}) helper.setBlock(dry.offset(d[0], 0, d[1]), Blocks.STONE);
        helper.setBlock(dry, melt);
        // another, with a conductor (a metal block) on one side: it heats it (and is chilled by it)
        for (int[] d : new int[][]{{-1, 0}, {0, 1}, {0, -1}}) helper.setBlock(touching.offset(d[0], 0, d[1]), Blocks.STONE);
        helper.setBlock(conductor, SerilisBlocks.CONDUCTOR_DEBUG.get());
        helper.setBlock(touching, melt);
        var field = net.github.claraworlddom.serilis.common.world.HeatField.of(level);
        double startDry = field.temperatureAt(helper.absolutePos(dry)), startConductor = field.temperatureAt(helper.absolutePos(conductor));
        helper.runAfterDelay(180, () -> {
            var wetState = helper.getBlockState(wet);
            helper.assertTrue(wetState.is(SerilisBlocks.PILLOW_BASALT.get()), "melt in water should be quenched to pillow basalt, found " + wetState);
            var dryState = helper.getBlockState(dry);
            double t = field.temperatureAt(helper.absolutePos(dry)), warm = field.temperatureAt(helper.absolutePos(conductor));
            String report = String.format(java.util.Locale.ROOT, "molten rock: in air %.2f -> %.2f °C after 180 ticks (still %s); conductor beside melt %.2f -> %.2f °C (the melt it touched: %s)",
                    startDry, t, dryState.getBlock().getName().getString(), startConductor, warm, helper.getBlockState(touching).getBlock().getName().getString());
            org.slf4j.LoggerFactory.getLogger("serilis").info(report);
            helper.assertTrue(dryState.getBlock() instanceof net.github.claraworlddom.serilis.common.fluids.MoltenRockBlock, "melt in air cools slowly: " + report);
            helper.assertTrue(t < startDry, "but it does cool: " + report);
            helper.assertTrue(warm > startConductor + 1, "and heats what it touches: " + report);
            helper.succeed();
        });
    }

    /**
     * Three walled pools, each within one 4-block water cell: one floored with living stromatolites in the open, one with
     * mouldy detritus in the open, one with detritus under a stone lid. Run forward 8 days: the stromatolites
     * supersaturate their pool, the detritus draws its pool down, and the covered one goes anoxic.
     */
    private static void waterChemistry(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        // pools aligned to the field's cells
        int ax = Math.floorDiv(origin.getX() + 4, 4) * 4, ay = Math.floorDiv(origin.getY() + 5, 4) * 4, az = Math.floorDiv(origin.getZ() + 4, 4) * 4;
        var stromatolite = SerilisBlocks.DEPOSITS.get(net.github.claraworlddom.serilis.common.world.geology.Deposit.STROMATOLITE).get().defaultBlockState();
        var detritus = SerilisBlocks.DETRITUS.get().defaultBlockState().setValue(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.LAYERS, 8)
                .setValue(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.MOULDY, true)
                .setValue(net.github.claraworlddom.serilis.common.blocks.DetritusBlock.WATERLOGGED, true);
        // interiors {x0, x1, z0, z1} (the second and third pools 3 blocks wide, sharing a wall inside their cell)
        int[][] boxes = {{ax, ax + 3, az, az + 3}, {ax + 5, ax + 7, az, az + 3}, {ax, ax + 3, az + 5, az + 7}};
        BlockPos lit = new BlockPos(ax, ay, az), rotting = new BlockPos(ax + 5, ay, az), covered = new BlockPos(ax, ay, az + 5);
        for (int p = 0; p < 3; p++) {
            int[] box = boxes[p];
            for (int x = box[0] - 1; x <= box[1] + 1; x++) for (int z = box[2] - 1; z <= box[3] + 1; z++) for (int y = ay - 1; y <= ay + 4; y++) {
                boolean inside = x >= box[0] && x <= box[1] && z >= box[2] && z <= box[3];
                BlockPos at = new BlockPos(x, y, z);
                if (inside && y >= ay && y <= ay + 3) level.setBlock(at, p == 0 || y > ay ? Blocks.WATER.defaultBlockState() : detritus, 3);
                else if (inside && y == ay - 1 && p == 0) level.setBlock(at, stromatolite, 3);
                else if (y < ay + 4 || p == 2) level.setBlock(at, Blocks.STONE.defaultBlockState(), 3);
                else if (!inside) level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        helper.runAfterDelay(20, () -> {
            var field = net.github.claraworlddom.serilis.common.world.WaterChemistry.of(level);
            var solver = field.solver();
            long[] keys = new long[3];
            long census = System.nanoTime();
            BlockPos[] pools = {lit, rotting, covered};
            for (int k = 0; k < 3; k++) {
                keys[k] = net.github.claraworlddom.serilis.common.world.WaterSolver.cellOf(pools[k].getX(), pools[k].getY(), pools[k].getZ());
                helper.assertTrue(solver.materialise(keys[k]) >= 0, "pool " + k + " joins the field");
            }
            census = (System.nanoTime() - census) / 3;
            // a warm census (what the round robin pays per cell)
            var scratch = new net.github.claraworlddom.serilis.common.world.WaterSolver.Census();
            for (int k = 0; k < 50; k++) {
                scratch.clear();
                field.census(keys[k % 3], scratch);
            }
            long warm = System.nanoTime();
            for (int k = 0; k < 300; k++) {
                scratch.clear();
                field.census(keys[k % 3], scratch);
            }
            warm = (System.nanoTime() - warm) / 300;
            float block = net.github.claraworlddom.serilis.common.world.WaterChemistry.blockProduction(level, lit.below());
            long run = System.nanoTime();
            // (only this test's pools: the field is the level's, and other tests' water must not run 8 days ahead)
            solver.advance(8 * (long) net.github.claraworlddom.serilis.common.world.WaterSolver.DAY,
                    net.github.claraworlddom.serilis.common.world.WaterSolver.cellsWithin(ax - 1, ay - 1, az - 1, ax + 8, ay + 4, az + 8));
            run = System.nanoTime() - run;
            double a = solver.oxygen(keys[0]), b = solver.oxygen(keys[1]), c = solver.oxygen(keys[2]);
            double production = solver.production(keys[0]) * net.github.claraworlddom.serilis.common.world.WaterSolver.DAY;
            var loaded = net.github.claraworlddom.serilis.common.world.WaterChemistry.roundTrip(field).solver();
            String report = String.format(java.util.Locale.ROOT,
                    "water chemistry after 8 days: stromatolite pool %.0f%% of saturation (%.2f mg/L; producers %.1f g O2 a day, one stromatolite %.3f g a day), "
                            + "rotting pool %.0f%%, covered rotting pool %.0f%%; a cell's census %.1f us cold, %.1f us warm; 8 days of the field (%d cells) in %.1f ms",
                    100 * a, solver.oxygenMgL(keys[0]), production, block * net.github.claraworlddom.serilis.common.world.WaterSolver.DAY, 100 * b, 100 * c,
                    census / 1e3, warm / 1e3, solver.size(), run / 1e6);
            org.slf4j.LoggerFactory.getLogger("serilis").info(report);
            helper.assertTrue(block > 0 && production > 0, "a lit stromatolite under water produces oxygen: " + report);
            helper.assertTrue(a > 1.05, "the stromatolites supersaturate their pool: " + report);
            helper.assertTrue(b < 0.95 && b < a - 0.1, "rotting detritus draws its pool down: " + report);
            helper.assertTrue(c < 0.2, "under a lid, with nothing to make oxygen, it goes anoxic: " + report);
            helper.assertTrue(Math.abs(loaded.oxygenMgL(keys[0]) - solver.oxygenMgL(keys[0])) < 1e-3 && loaded.size() == solver.size(), "the field survives saving: " + report);
            // carbonate chemistry (3 December 2026): photosynthesis raises the pH, rotting without air lowers it
            double[] litState = new double[net.github.claraworlddom.serilis.common.world.Carbonate.STATE], darkState = litState.clone();
            helper.assertTrue(net.github.claraworlddom.serilis.common.world.WaterChemistry.carbonate(level, lit, litState)
                    && net.github.claraworlddom.serilis.common.world.WaterChemistry.carbonate(level, covered, darkState), "the pools' carbonate is known");
            double[] litSources = solver.carbonSources(keys[0]);
            double[] litBudget = solver.carbonBudget(keys[0]), litCensus = solver.describe(keys[0]);
            double day = net.github.claraworlddom.serilis.common.world.WaterSolver.DAY;
            String carbon = String.format(java.util.Locale.ROOT, "stromatolite pool pH %.2f (Ω calcite %.2f, aragonite %.2f; DIC %.0f, alkalinity %.0f; %.0f carbonate floor blocks, %.2f lit calcifiers, "
                            + "vents %.0f, %.1f °C, %.0f m; DIC a day: air %+.1f, life %+.1f, carbonate %+.1f, vents %+.1f), covered rotting pool pH %.2f (Ω calcite %.2f)",
                    litState[0], litState[1], litState[2], solver.dic(keys[0]), solver.alkalinity(keys[0]), litSources[2], litSources[3], litSources[0], litCensus[8], litSources[4],
                    litBudget[0] * day, litBudget[1] * day, litBudget[2] * day, litBudget[3] * day, darkState[0], darkState[1]);
            org.slf4j.LoggerFactory.getLogger("serilis").info(carbon);
            helper.assertTrue(litState[0] > darkState[0] + 0.3, "photosynthesis raises the pH, rotting lowers it: " + carbon);
            helper.assertTrue(litSources[2] >= 12 && litSources[3] > 0, "the census counts the stromatolite floor: " + carbon);
            helper.assertTrue(Math.abs(loaded.dic(keys[2]) - solver.dic(keys[2])) < 0.01, "carbon survives saving: " + carbon);
            helper.assertTrue(net.github.claraworlddom.serilis.common.world.WaterChemistry.report(level, lit).stream().anyMatch(l -> l.startsWith("Carbonate: pH")),
                    "the probe shows the carbonate");
            helper.succeed();
        });
    }

    private static void heatFieldCost(GameTestHelper helper) {
        var conductor = SerilisBlocks.CONDUCTOR_DEBUG.get().defaultBlockState();
        for (int x = 1; x <= 14; x++) for (int y = 2; y <= 4; y++) for (int z = 1; z <= 14; z++) helper.setBlock(new BlockPos(x, y, z), conductor);
        for (int y = 2; y <= 4; y++) for (int z = 1; z <= 14; z++) {
            helper.setBlock(new BlockPos(0, y, z), SerilisBlocks.HEATER_DEBUG.get());
            helper.setBlock(new BlockPos(15, y, z), SerilisBlocks.COOLER_DEBUG.get());
        }
        net.github.claraworlddom.serilis.common.world.HeatField field = net.github.claraworlddom.serilis.common.world.HeatField.of(helper.getLevel());
        long[] spent = {0, 0, 0, 0};
        int[] awake = {0, 0};
        helper.onEachTick(() -> {
            spent[0] += field.spentNanos();
            spent[1] = Math.max(spent[1], field.spentNanos());
            spent[2] += field.updated();
            spent[3] += field.changed();
            awake[0]++;
            if (awake[0] == 40) awake[1] = field.active();
        });
        helper.runAfterDelay(180, () -> {
            int hot = helper.getBlockState(new BlockPos(1, 3, 7)).getValue(net.github.claraworlddom.serilis.common.blocks.HeatBlock.STEP);
            int cold = helper.getBlockState(new BlockPos(14, 3, 7)).getValue(net.github.claraworlddom.serilis.common.blocks.HeatBlock.STEP);
            int middle = helper.getBlockState(new BlockPos(7, 3, 7)).getValue(net.github.claraworlddom.serilis.common.blocks.HeatBlock.STEP);
            String report = String.format(java.util.Locale.ROOT,
                    "heat field (588 conductors, 180 ticks): %.4f ms/tick mean, %.3f ms worst; %.0f conductors updated and %.1f block states changed per tick; "
                            + "%d awake at tick 40, %d at the end; colour steps: next to the heaters %d, middle %d, next to the coolers %d",
                    spent[0] / 1e6 / awake[0], spent[1] / 1e6, spent[2] / (double) awake[0], spent[3] / (double) awake[0], awake[1], field.active(), hot, middle, cold);
            org.slf4j.LoggerFactory.getLogger("serilis").info(report);
            helper.assertTrue(hot >= 11 && cold <= 4 && hot > middle && middle > cold, "heat should flow in from both sides: " + report);
            helper.succeed();
        });
    }
}
