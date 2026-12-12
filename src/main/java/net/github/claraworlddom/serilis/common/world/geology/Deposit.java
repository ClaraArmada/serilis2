package net.github.claraworlddom.serilis.common.world.geology;

import java.util.Locale;

/**
 * What hot water and volcanic gas leave at the surface (hydrothermal deposits). Vents are not blocks: steam and hot
 * water come out wherever a vent's path reaches the surface (see {@code HydrothermalActivity}). Pure Java,
 * shared by world generation, blocks and the asset generator.
 */
public enum Deposit {
    /** Siliceous sinter (geyserite): white-grey opaline silica around hot springs and geysers. */
    SINTER("Siliceous Sinter", 0xd8d6cc),
    /** Travertine: banded calcium carbonate from cooler, carbonate-rich springs. */
    TRAVERTINE("Travertine", 0xe2d3b0),
    /** Native sulfur crystallised from fumarole gas. */
    SULFUR("Sulfur Crust", 0xe0c83a),
    /** Massive metal sulfides (pyrite, chalcopyrite, sphalerite) built by submarine vents. */
    SULFIDE("Massive Sulfide", 0x3a3530),
    /** Iron-oxidising microbial mat and ochre: the orange margins of hot springs. */
    OCHRE_MAT("Ochre Microbial Mat", 0xc8641e),
    /** Cooler green-brown microbial mat further from the vent. */
    ALGAL_MAT("Algal Mat", 0x6e7a32),
    /** Rock rotted to pale clay by acid steam (argillic alteration). */
    ALTERED_CLAY("Altered Clay", 0xcab9a0),
    // revision 7+
    /** Gossan: the rusty iron-oxide cap left where sulfide ore weathers at the surface; prospectors' first sign. */
    GOSSAN("Gossan", 0x9a4a22, "mineral/"),
    /** A living stromatolite: microbial mats trapping and binding sediment into laminated heads, mat on top. */
    STROMATOLITE("Stromatolite", 0x8f8a6a, "biogenic/"),
    /** A fossil (or sub-fossil) stromatolite: the laminated domes, columns and cones of ancient microbial reefs. */
    FOSSIL_STROMATOLITE("Fossil Stromatolite", 0xb8a88c, "biogenic/"),
    /** A polymetallic (manganese) nodule from the abyssal sea floor: manganese, nickel, copper and cobalt. */
    POLYMETALLIC_NODULE("Polymetallic Nodule", 0x3a302a, "seafloor/"),
    /** Clotted carbonate built by microbial communities. Append to keep existing material IDs stable. */
    THROMBOLITE("Thrombolite", 0x918761, "biogenic/");

    public final String title;
    /** Representative colour, for maps and previews. */
    public final int colour;

    /** The block id's folder ({@code hydrothermal/}, {@code mineral/}, {@code biogenic/}, {@code seafloor/}). */
    public final String folder;

    Deposit(String title, int colour) {
        this(title, colour, "hydrothermal/");
    }

    Deposit(String title, int colour, String folder) {
        this.title = title;
        this.colour = colour;
        this.folder = folder;
    }

    /** Block id path: folder and name. */
    public String path() {
        return folder + id();
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
