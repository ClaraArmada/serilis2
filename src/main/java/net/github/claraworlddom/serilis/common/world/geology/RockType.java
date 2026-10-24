package net.github.claraworlddom.serilis.common.world.geology;

import java.util.Locale;

/**
 * Every rock in the world. Pure Java: shared by world generation (which decides where each rock goes) and the
 * build-time asset generator (which draws its textures from its petrology), so the two can never disagree.
 * <p>
 * The order is part of saved data only through block ids, which come from {@link #id()}, so new rocks can be added
 * anywhere.
 */
public enum RockType {
    // sedimentary
    LIMESTONE(Category.SEDIMENTARY, true, SandType.WHITE, SoilParent.CHALKY),
    CHALK(Category.SEDIMENTARY, true, SandType.WHITE, SoilParent.CHALKY),
    DOLOMITE(Category.SEDIMENTARY, true, SandType.WHITE, SoilParent.CHALKY),
    SANDSTONE(Category.SEDIMENTARY, true, SandType.YELLOW, SoilParent.SANDY),
    SHALE(Category.SEDIMENTARY, true, SandType.GREY, SoilParent.CLAYEY),
    CLAYSTONE(Category.SEDIMENTARY, true, SandType.RED, SoilParent.CLAYEY),
    CHERT(Category.SEDIMENTARY, false, SandType.BROWN, SoilParent.SILTY),
    CONGLOMERATE(Category.SEDIMENTARY, false, SandType.BROWN, SoilParent.SANDY),
    ROCK_SALT(Category.SEDIMENTARY, false, SandType.WHITE, SoilParent.SANDY),
    COAL(Category.SEDIMENTARY, true, SandType.BLACK, SoilParent.LOAMY),
    // metamorphic
    SLATE(Category.METAMORPHIC, true, SandType.GREY, SoilParent.CLAYEY),
    PHYLLITE(Category.METAMORPHIC, true, SandType.GREY, SoilParent.SILTY),
    SCHIST(Category.METAMORPHIC, true, SandType.BROWN, SoilParent.LOAMY),
    GNEISS(Category.METAMORPHIC, true, SandType.BROWN, SoilParent.LOAMY),
    MARBLE(Category.METAMORPHIC, false, SandType.WHITE, SoilParent.CHALKY),
    QUARTZITE(Category.METAMORPHIC, false, SandType.WHITE, SoilParent.SANDY),
    // igneous intrusive
    GRANITE(Category.INTRUSIVE, false, SandType.PINK, SoilParent.SANDY),
    DIORITE(Category.INTRUSIVE, false, SandType.GREY, SoilParent.LOAMY),
    GABBRO(Category.INTRUSIVE, false, SandType.GREEN, SoilParent.VOLCANIC),
    // igneous extrusive
    BASALT(Category.EXTRUSIVE, false, SandType.BLACK, SoilParent.VOLCANIC),
    ANDESITE(Category.EXTRUSIVE, false, SandType.GREY, SoilParent.VOLCANIC),
    DACITE(Category.EXTRUSIVE, false, SandType.BROWN, SoilParent.VOLCANIC),
    RHYOLITE(Category.EXTRUSIVE, true, SandType.PINK, SoilParent.SANDY);

    public enum Category {
        SEDIMENTARY, METAMORPHIC, INTRUSIVE, EXTRUSIVE
    }

    /** What a rock weathers into, which decides the soil that forms on it. */
    public enum SoilParent {
        /** quartz-rich: sandy soils */
        SANDY,
        /** fine-grained, clay minerals: clayey soils */
        CLAYEY,
        /** fine but not clay-rich: silty soils */
        SILTY,
        /** mixed minerals: loams */
        LOAMY,
        /** carbonates: chalky soil */
        CHALKY,
        /** fresh volcanic rock: volcanic soil, red clay when deeply weathered in the tropics */
        VOLCANIC
    }

    private static final RockType[] VALUES = values();

    private final Category category;
    private final boolean layered;
    private final SandType sand;
    private final SoilParent soil;

    RockType(Category category, boolean layered, SandType sand, SoilParent soil) {
        this.category = category;
        this.layered = layered;
        this.sand = sand;
        this.soil = soil;
    }

    public static RockType byIndex(int index) {
        return VALUES[index];
    }

    /** Lower-case name, used for block ids, textures and translations. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Category category() {
        return category;
    }

    /** Bedded or foliated: the layering shows on the sides, so the top looks different. */
    public boolean layered() {
        return layered;
    }

    /** The sand this rock breaks down into on beaches and in deserts. */
    public SandType sand() {
        return sand;
    }

    public SoilParent soil() {
        return soil;
    }

    /**
     * This rock after metamorphism of the given grade (0 = none, 1 = low: slate, 2 = medium: phyllite, marble,
     * quartzite, 3 = high: schist and gneiss).
     */
    public RockType metamorphosed(int grade) {
        if (grade <= 0) return this;
        return switch (this) {
            case SHALE, CLAYSTONE -> grade == 1 ? SLATE : grade == 2 ? PHYLLITE : SCHIST;
            case SLATE -> grade == 1 ? SLATE : grade == 2 ? PHYLLITE : SCHIST;
            case PHYLLITE -> grade >= 3 ? SCHIST : PHYLLITE;
            case LIMESTONE, CHALK, DOLOMITE -> grade == 1 ? this : MARBLE;
            case SANDSTONE, CHERT -> grade == 1 ? this : QUARTZITE;
            case CONGLOMERATE -> grade == 1 ? this : grade == 2 ? QUARTZITE : GNEISS;
            case COAL -> grade == 1 ? this : SCHIST; // coal seams are squeezed out at high grade
            case ROCK_SALT -> grade == 1 ? this : MARBLE;
            case GRANITE, RHYOLITE, DACITE -> grade >= 3 ? GNEISS : this;
            case BASALT, ANDESITE, GABBRO, DIORITE -> grade >= 3 ? SCHIST : this; // greenschist
            default -> this;
        };
    }
}
