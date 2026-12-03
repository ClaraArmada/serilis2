package net.github.claraworlddom.serilis.client;

import com.mojang.serialization.MapCodec;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.fluids.MoltenContents;
import net.github.claraworlddom.serilis.common.fluids.MoltenRockBucketItem;
import net.github.claraworlddom.serilis.common.fluids.MoltenRockFluid;
import net.github.claraworlddom.serilis.common.fluids.SerilisFluids;
import net.minecraft.client.Camera;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.fluid.FluidTintSource;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * Molten rock rendering: one procedural still/flowing texture pair (made by the asset generator in shades of grey:
 * glowing melt between darker crust) tinted with the incandescent colour of each state's composition and heat; a
 * short fog of the melt's colour when the camera is inside it; and buckets tinted with the melt they hold.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class MoltenRockClient {
    private MoltenRockClient() {
    }

    /** RGB of some melt. */
    public static int colour(MoltenContents contents) {
        return contents.composition().magma().colour(contents.heat());
    }

    /** ARGB tint of a molten rock state: its composition's colour at its heat step. */
    public static int tint(FluidState state) {
        if (!(state.getType() instanceof MoltenRockFluid)) return 0xFFFFFFFF;
        return 0xFF000000 | colour(MoltenContents.of(state));
    }

    @SubscribeEvent
    public static void registerFluidModels(RegisterFluidModelsEvent event) {
        FluidTintSource tint = MoltenRockClient::tint;
        event.register(new FluidModel.Unbaked(new Material(Identifier.fromNamespaceAndPath(Serilis.MODID, "block/molten_rock_still")),
                        new Material(Identifier.fromNamespaceAndPath(Serilis.MODID, "block/molten_rock_flow")), null, tint),
                SerilisFluids.MOLTEN_ROCK, SerilisFluids.MOLTEN_ROCK_FLOWING);
    }

    @SubscribeEvent
    public static void registerClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerFluidType(new IClientFluidTypeExtensions() {
            @Override
            public void modifyFogColor(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount,
                                       Vector4f fluidFogColor) {
                FluidState state = level.getFluidState(BlockPos.containing(camera.position()));
                int colour = state.getType() instanceof MoltenRockFluid ? colour(MoltenContents.of(state)) : colour(MoltenContents.DEFAULT);
                fluidFogColor.set((colour >> 16 & 255) / 255F, (colour >> 8 & 255) / 255F, (colour & 255) / 255F, 1F);
            }

            @Override
            public void modifyFogRender(Camera camera, net.minecraft.client.renderer.fog.environment.@Nullable FogEnvironment environment,
                                        float renderDistance, float partialTick, FogData fogData) {
                fogData.environmentalStart = 0;
                fogData.environmentalEnd = 1.5F;
            }
        }, SerilisFluids.MOLTEN_ROCK_TYPE.get());
    }

    @SubscribeEvent
    public static void registerItemTints(RegisterColorHandlersEvent.ItemTintSources event) {
        event.register(Identifier.fromNamespaceAndPath(Serilis.MODID, "molten_rock"), BucketTint.MAP_CODEC);
    }

    /** Item tint {@code serilis:molten_rock}: the colour of the melt a bucket holds. */
    public record BucketTint() implements ItemTintSource {
        public static final MapCodec<BucketTint> MAP_CODEC = MapCodec.unit(new BucketTint());

        @Override
        public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
            return 0xFF000000 | colour(MoltenRockBucketItem.contents(stack));
        }

        @Override
        public MapCodec<BucketTint> type() {
            return MAP_CODEC;
        }
    }
}
