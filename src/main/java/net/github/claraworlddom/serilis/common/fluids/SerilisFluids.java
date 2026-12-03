package net.github.claraworlddom.serilis.common.fluids;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.blocks.SerilisBlocks;
import net.github.claraworlddom.serilis.common.items.SerilisItems;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Molten rock: one fluid type and one source/flowing pair for every composition ({@code serilis:molten_rock}). The
 * composition and heat live in the fluid state (in the world) and in the {@code serilis:molten_rock} data component
 * (in buckets and fluid stacks); temperature, density and viscosity follow them.
 */
public final class SerilisFluids {
    public static final DeferredRegister<FluidType> FLUID_TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, Serilis.MODID);
    public static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, Serilis.MODID);

    public static final DeferredHolder<FluidType, FluidType> MOLTEN_ROCK_TYPE = FLUID_TYPES.register("molten_rock", () -> new MoltenRockType(
            FluidType.Properties.create()
                    .descriptionId("fluid_type." + Serilis.MODID + ".molten_rock")
                    .canSwim(false).canDrown(false).canExtinguish(false).canConvertToSource(false).supportsBoating(false)
                    .canHydrate(false).pathType(PathType.LAVA).adjacentPathType(null)
                    .lightLevel(15).density(2700).temperature(MoltenComposition.DEFAULT.magma().liquidus + 273)
                    .viscosity(6000).motionScale(0.0015)
                    .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL_LAVA)
                    .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY_LAVA)));

    private static BaseFlowingFluid.Properties properties;
    public static final DeferredHolder<Fluid, MoltenRockFluid.Source> MOLTEN_ROCK = FLUIDS.register("molten_rock", () -> new MoltenRockFluid.Source(properties()));
    public static final DeferredHolder<Fluid, MoltenRockFluid.Flowing> MOLTEN_ROCK_FLOWING = FLUIDS.register("molten_rock_flowing",
            () -> new MoltenRockFluid.Flowing(properties()));

    private static BaseFlowingFluid.Properties properties() {
        if (properties == null) {
            // flow step, slope finding and drop-off are read per composition from the ticking state (MoltenRockFluid)
            properties = new BaseFlowingFluid.Properties(MOLTEN_ROCK_TYPE, MOLTEN_ROCK, MOLTEN_ROCK_FLOWING)
                    .block(SerilisBlocks.MOLTEN_ROCK).bucket(SerilisItems.MOLTEN_ROCK_BUCKET).explosionResistance(100);
        }
        return properties;
    }

    /** Temperature (kelvin), density and viscosity follow the melt's composition and heat. */
    private static final class MoltenRockType extends FluidType {
        MoltenRockType(Properties properties) {
            super(properties);
        }

        private static MoltenContents contents(FluidState state) {
            return state.hasProperty(MoltenRockFluid.COMPOSITION) ? MoltenContents.of(state) : MoltenContents.DEFAULT;
        }

        private static MoltenContents contents(FluidStack stack) {
            MoltenContents c = stack.get(SerilisDataComponents.MOLTEN_ROCK.get());
            return c == null ? MoltenContents.DEFAULT : c;
        }

        private static int density(MoltenContents c) {
            return 2900 - 100 * c.composition().ordinal();
        }

        /** Silica-rich and cooler melt is far stiffer (game values, ordered like the real ones). */
        private static int viscosity(MoltenContents c) {
            MagmaComposition m = c.composition().magma();
            return (int) Math.round(6000 * (1 + 2 * c.composition().ordinal()) * m.coolingSlowdown(c.heat()));
        }

        @Override
        public int getTemperature(FluidState state, BlockAndLightGetter getter, BlockPos pos) {
            return contents(state).temperature() + 273;
        }

        @Override
        public int getTemperature(FluidStack stack) {
            return contents(stack).temperature() + 273;
        }

        @Override
        public int getDensity(FluidState state, BlockAndLightGetter getter, BlockPos pos) {
            return density(contents(state));
        }

        @Override
        public int getDensity(FluidStack stack) {
            return density(contents(stack));
        }

        @Override
        public int getViscosity(FluidState state, BlockAndLightGetter getter, BlockPos pos) {
            return viscosity(contents(state));
        }

        @Override
        public int getViscosity(FluidStack stack) {
            return viscosity(contents(stack));
        }

        @Override
        public int getLightLevel(FluidState state, BlockAndLightGetter getter, BlockPos pos) {
            return MagmaComposition.light(contents(state).heat());
        }
    }

    private SerilisFluids() {
    }

    public static void register(IEventBus bus) {
        FLUID_TYPES.register(bus);
        FLUIDS.register(bus);
        SerilisDataComponents.register(bus);
    }
}
