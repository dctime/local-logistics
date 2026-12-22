package dev.locallogistics.logic;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * What a network moves, without an amount: an item stack of one, a fluid stack of one, a chemical,
 * or one of the markers for energy and source.
 */
public final class Keys {
    public static final Object ENERGY = new Marker("energy");
    public static final Object SOURCE = new Marker("source");

    private Keys() {}

    private record Marker(String name) {}

    /** A chemical by its name; the stack itself is only touched by the Mekanism compat code. */
    public record Chemical(ResourceLocation id, Object stack) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Chemical chemical && chemical.id.equals(id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }
    }

    public static Resource resource(Object key) {
        if (key instanceof ItemStack) {
            return Resource.ITEM;
        } else if (key instanceof FluidStack) {
            return Resource.FLUID;
        } else if (key instanceof Chemical) {
            return Resource.CHEMICAL;
        }
        return key == SOURCE ? Resource.SOURCE : Resource.ENERGY;
    }

    /** A name that tells keys apart, for taking turns and for counting what flows. */
    public static String id(Object key) {
        if (key instanceof ItemStack stack) {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            return stack.getComponentsPatch().isEmpty() ? id : id + "#" + stack.getComponentsPatch().hashCode();
        } else if (key instanceof FluidStack fluid) {
            String id = BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString();
            return fluid.getComponentsPatch().isEmpty() ? id : id + "#" + fluid.getComponentsPatch().hashCode();
        } else if (key instanceof Chemical chemical) {
            return chemical.id().toString();
        }
        return key == SOURCE ? "source" : "energy";
    }

    /** The same id as above, without what tells stacks with different data apart. */
    public static String baseId(Object key) {
        String id = id(key);
        int hash = id.indexOf('#');
        return hash < 0 ? id : id.substring(0, hash);
    }
}
