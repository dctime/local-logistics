package dev.dimlogistics.logic;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** Who gets things when several places want them. */
public enum Sharing implements StringRepresentable {
    /** The receiver closest to where things come from first; the next one only gets what does not fit. */
    NEAREST,
    /** The same for everyone; what one cannot take goes to the others. */
    EVEN,
    /** The same for everyone, even if that means waiting until a full one has room again. */
    STRICT;

    public static final Codec<Sharing> CODEC = StringRepresentable.fromEnum(Sharing::values);
    public static final StreamCodec<ByteBuf, Sharing> STREAM_CODEC = ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], Sharing::ordinal);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public String translationKey() {
        return "sharing.dimensional_logistics." + getSerializedName();
    }
}
