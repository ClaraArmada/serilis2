package net.github.claraworlddom.serilis.common.fluids;

import com.mojang.serialization.Codec;
import net.github.claraworlddom.serilis.common.world.geology.MagmaComposition;
import net.minecraft.util.StringRepresentable;

/**
 * {@link MagmaComposition} as a block and fluid state property and a codec value. Kept as a small mirror because the
 * geology enum stays free of Minecraft classes (world generation and the offline tools share it). Adding a
 * composition means adding it to both; nothing else is registered per composition.
 */
public enum MoltenComposition implements StringRepresentable {
    BASALTIC, ANDESITIC, DACITIC, RHYOLITIC;

    public static final Codec<MoltenComposition> CODEC = StringRepresentable.fromEnum(MoltenComposition::values);
    /** The composition of molten rock that carries no other information (new buckets, the creative tab). */
    public static final MoltenComposition DEFAULT = BASALTIC;

    static {
        if (values().length != MagmaComposition.values().length) throw new IllegalStateException("MoltenComposition must mirror MagmaComposition");
    }

    public MagmaComposition magma() {
        return MagmaComposition.values()[ordinal()];
    }

    public static MoltenComposition of(MagmaComposition composition) {
        return values()[composition.ordinal()];
    }

    @Override
    public String getSerializedName() {
        return magma().id();
    }
}
