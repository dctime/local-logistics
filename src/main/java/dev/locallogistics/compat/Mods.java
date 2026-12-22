package dev.locallogistics.compat;

import net.minecraftforge.fml.ModList;

/** Which of the mods we work with are there. */
public final class Mods {
    public static final boolean MEKANISM = ModList.get() != null && ModList.get().isLoaded("mekanism");
    public static final boolean ARS = ModList.get() != null && ModList.get().isLoaded("ars_nouveau");
    public static final boolean JEI = ModList.get() != null && ModList.get().isLoaded("jei");

    private Mods() {}
}
