package dev.dimlogistics.logic;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** How a shift right-click with the icosahedron binds things. */
public enum SelectMode implements StringRepresentable {
    /** The block that was clicked. */
    SINGLE,
    /** The clicked block and all blocks of the same kind that touch it. */
    CONNECTED,
    /** A single place at some distance in front, also in the air. */
    REMOTE,
    /** A box between two corners. */
    AREA;

    public static final Codec<SelectMode> CODEC = StringRepresentable.fromEnum(SelectMode::values);
    public static final StreamCodec<ByteBuf, SelectMode> STREAM_CODEC = ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], SelectMode::ordinal);

    public SelectMode cycle(int steps) {
        return values()[Math.floorMod(ordinal() + steps, values().length)];
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public String translationKey() {
        return "mode.dimensional_logistics." + getSerializedName();
    }
}
