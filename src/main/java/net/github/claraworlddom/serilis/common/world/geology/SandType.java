package net.github.claraworlddom.serilis.common.world.geology;

import java.util.Locale;

/**
 * Sand colours, each the weathering product of a family of rocks (see {@link RockType#sand()}). Yellow and red are the
 * original {@code soil/sand} and {@code soil/red_sand} blocks; the rest are {@code soil/<colour>_sand}.
 */
public enum SandType {
    YELLOW("sand"), RED("red_sand"), WHITE("white_sand"), BROWN("brown_sand"), BLACK("black_sand"), PINK("pink_sand"),
    GREEN("green_sand"), GREY("grey_sand");

    private static final SandType[] VALUES = values();

    private final String id;

    SandType(String id) {
        this.id = id;
    }

    public static SandType byIndex(int index) {
        return VALUES[index];
    }

    /** Block id under {@code soil/}. */
    public String id() {
        return id;
    }

    public String colour() {
        return name().toLowerCase(Locale.ROOT);
    }
}
