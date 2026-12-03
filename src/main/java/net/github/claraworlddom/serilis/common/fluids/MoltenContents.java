package net.github.claraworlddom.serilis.common.fluids;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.material.FluidState;

/**
 * What a container of molten rock holds (the {@code serilis:molten_rock} data component): its composition and heat
 * step. A bucket picks it up from the melt it scoops and gives it back to the melt it places.
 */
public record MoltenContents(MoltenComposition composition, int heat) {
    public static final MoltenContents DEFAULT = new MoltenContents(MoltenComposition.DEFAULT, MagmaComposition.HEAT_STEPS - 1);

    public static final Codec<MoltenContents> CODEC = RecordCodecBuilder.create(i -> i.group(
            MoltenComposition.CODEC.fieldOf("composition").forGetter(MoltenContents::composition),
            Codec.intRange(0, MagmaComposition.HEAT_STEPS - 1).optionalFieldOf("heat", MagmaComposition.HEAT_STEPS - 1).forGetter(MoltenContents::heat)
    ).apply(i, MoltenContents::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, MoltenContents> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, c -> c.composition().ordinal(),
            ByteBufCodecs.VAR_INT, MoltenContents::heat,
            (composition, heat) -> new MoltenContents(MoltenComposition.values()[Math.clamp(composition, 0, MoltenComposition.values().length - 1)],
                    Math.clamp(heat, 0, MagmaComposition.HEAT_STEPS - 1)));

    public MoltenContents {
        heat = Math.clamp(heat, 0, MagmaComposition.HEAT_STEPS - 1);
    }

    public static MoltenContents of(FluidState state) {
        return new MoltenContents(state.getValue(MoltenRockFluid.COMPOSITION), state.getValue(MoltenRockFluid.HEAT));
    }

    public int temperature() {
        return composition.magma().temperature(heat);
    }
}
