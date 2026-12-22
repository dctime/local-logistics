package dev.dimlogistics.logic;

import dev.dimlogistics.compat.Mods;

/** The kinds of things a network moves. Each is moved on its own; amounts are counted in its own unit. */
public enum Resource {
    ITEM(0xFF7FD4FF, 1),
    FLUID(0xFF4A7DFF, 1000),
    ENERGY(0xFFFF5050, 20000),
    CHEMICAL(0xFF7DFFB0, 1000),
    SOURCE(0xFFD070FF, 1000);

    /** Color of the lines in the world and on the screen. */
    public final int color;
    /** How much of it counts as much as one item when lines get their width. */
    public final long scale;

    Resource(int color, long scale) {
        this.color = color;
        this.scale = scale;
    }

    /** Chemicals and source need their mods. */
    public boolean available() {
        return switch (this) {
            case CHEMICAL -> Mods.MEKANISM;
            case SOURCE -> Mods.ARS;
            default -> true;
        };
    }

    public String unitKey() {
        return "unit.dimensional_logistics." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
