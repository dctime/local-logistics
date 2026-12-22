package dev.locallogistics.port;

import com.mojang.serialization.Codec;
import javax.annotation.Nullable;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * A piece of data kept on an item, as data components are on 1.20.5 and later;
 * on 1.20.1 it is a key in the item's tag, written with the same codec.
 */
public final class ItemData<T> {
    private final String key;
    private final Codec<T> codec;

    public ItemData(String key, Codec<T> codec) {
        this.key = key;
        this.codec = codec;
    }

    public String key() {
        return key;
    }

    @Nullable
    public T get(ItemStack stack) {
        if (!stack.hasTag() || !stack.getTag().contains(key)) {
            return null;
        }
        return codec.parse(NbtOps.INSTANCE, stack.getTag().get(key)).result().orElse(null);
    }

    public T getOrDefault(ItemStack stack, T fallback) {
        T value = get(stack);
        return value == null ? fallback : value;
    }

    public boolean has(ItemStack stack) {
        return stack.hasTag() && stack.getTag().contains(key);
    }

    public void set(ItemStack stack, @Nullable T value) {
        if (value == null) {
            remove(stack);
            return;
        }
        Tag encoded = codec.encodeStart(NbtOps.INSTANCE, value).result().orElse(null);
        if (encoded != null) {
            stack.getOrCreateTag().put(key, encoded);
        }
    }

    /** True when there was something to remove. */
    public boolean remove(ItemStack stack) {
        if (!has(stack)) {
            return false;
        }
        stack.getTag().remove(key);
        if (stack.getTag().isEmpty()) {
            stack.setTag(null);
        }
        return true;
    }
}
