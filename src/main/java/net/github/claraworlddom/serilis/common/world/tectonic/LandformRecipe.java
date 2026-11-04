package net.github.claraworlddom.serilis.common.world.tectonic;

/** Small province-level recipes. Blended weights avoid hard biome-shaped relief boundaries. Active mountain belts
 * retain their own relief, while these recipes distinguish basin hills, bedded uplands and older basement terrain. */
enum LandformRecipe {
    MIXED(220, 1), CLASTIC_BASIN(360, 0.7), BEDDED_UPLAND(290, 0.9), WORN_SHIELD(520, 1.15);
    final double wavelength, amplitude;
    LandformRecipe(double wavelength, double amplitude) { this.wavelength = wavelength; this.amplitude = amplitude; }
    static LandformRecipe forProvince(Geology.Province province) {
        if (province.shield()) return WORN_SHIELD;
        return switch (province.sequence()) {
            case MARINE -> BEDDED_UPLAND;
            case CLASTIC -> CLASTIC_BASIN;
            default -> MIXED;
        };
    }
}
