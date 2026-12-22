package dev.locallogistics.port;

import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

/** Items, fluids and energy, named as NeoForge names them. */
public final class Capabilities {
    private Capabilities() {}

    public static final class ItemHandler {
        public static final BlockCapability<IItemHandler, Direction> BLOCK = BlockCapability.of(ForgeCapabilities.ITEM_HANDLER);
    }

    public static final class FluidHandler {
        public static final BlockCapability<IFluidHandler, Direction> BLOCK = BlockCapability.of(ForgeCapabilities.FLUID_HANDLER).orBlocks(CauldronFluids::at);
    }

    public static final class EnergyStorage {
        public static final BlockCapability<IEnergyStorage, Direction> BLOCK = BlockCapability.of(ForgeCapabilities.ENERGY);
    }
}
