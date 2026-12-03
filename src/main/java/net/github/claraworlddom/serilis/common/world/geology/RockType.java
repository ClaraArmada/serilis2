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
    RHYOLITE(Category.EXTRUSIVE, true, SandType.PINK, SoilParent.SANDY),
    // ore-bearing rocks, appended to preserve packed runtime indices of the existing families
    PORPHYRY_COPPER(Category.INTRUSIVE, false, SandType.GREEN, SoilParent.SANDY),
    BANDED_IRON(Category.SEDIMENTARY, true, SandType.RED, SoilParent.CLAYEY),
    ANTHRACITE(Category.METAMORPHIC, true, SandType.BLACK, SoilParent.LOAMY),
    GRAPHITE(Category.METAMORPHIC, true, SandType.BLACK, SoilParent.SILTY),
    AMPHIBOLITE(Category.METAMORPHIC, true, SandType.GREEN, SoilParent.VOLCANIC),
    // ore-bearing rocks of generator revision 7+ (the packed loose-rock and boulder ids hold 32 rock types)
    /** Kimberlite: the blue-green, brecciated rock of the pipes that bring diamonds up from the mantle. */
    KIMBERLITE(Category.INTRUSIVE, false, SandType.GREEN, SoilParent.VOLCANIC),
    /** Pegmatite: giant-crystal granite of dikes and pods around intrusions; gems and rare metals. */
    PEGMATITE(Category.INTRUSIVE, false, SandType.PINK, SoilParent.SANDY),
    /** Skarn: garnet-pyroxene rock where an intrusion met carbonate; iron, copper and tungsten. */
    SKARN(Category.METAMORPHIC, false, SandType.GREEN, SoilParent.LOAMY),
    /** Massive sulfide: lenses of pyrite and copper-zinc sulfides from ancient sea-floor vents. */
    MASSIVE_SULFIDE(Category.METAMORPHIC, false, SandType.BLACK, SoilParent.CLAYEY);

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

    public boolean soluble() {
        return this == LIMESTONE || this == CHALK || this == DOLOMITE || this == MARBLE || this == ROCK_SALT;
    }

    /** Qualitative intact-rock resistance for generation-time differential weathering, not measured strength. */
    public double erosionResistance() {
        return switch (this) {
            case COAL, ANTHRACITE, GRAPHITE, CLAYSTONE, SHALE, ROCK_SALT -> 0.2;
            case KIMBERLITE -> 0.3;
            case MASSIVE_SULFIDE -> 0.5;
            case CHALK -> 0.35;
            case SLATE, PHYLLITE, SCHIST, CONGLOMERATE -> 0.6;
            case LIMESTONE, DOLOMITE, MARBLE, SANDSTONE, BANDED_IRON -> 0.75;
            default -> 0.9;
        };
    }

    /** A rare extra drop besides the cobblestone (gem-bearing rocks), or null. */
    public String bonusProduct() {
        return switch (this) {
            case KIMBERLITE -> "minecraft:diamond";
            case PEGMATITE -> "minecraft:emerald";
            default -> null;
        };
    }

    /** Vanilla mining product where the rock is an ore body; other rocks keep their cobblestone drops. */
    public String miningProduct() {
        return switch (this) {
            case COAL, ANTHRACITE -> "minecraft:coal";
            case PORPHYRY_COPPER -> "minecraft:raw_copper";
            case BANDED_IRON, SKARN -> "minecraft:raw_iron";
            case MASSIVE_SULFIDE -> "minecraft:raw_copper";
            default -> null;
        };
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
            case COAL -> grade == 1 ? this : grade == 2 ? ANTHRACITE : GRAPHITE;
            case ANTHRACITE -> grade >= 3 ? GRAPHITE : this;
            case ROCK_SALT -> this; // halite flows/recrystallises; it does not become a carbonate
            case GRANITE, RHYOLITE, DACITE -> grade >= 3 ? GNEISS : this;
            case BASALT, ANDESITE, GABBRO, DIORITE -> grade >= 3 ? AMPHIBOLITE : this;
            default -> this;
        };
    }
}
