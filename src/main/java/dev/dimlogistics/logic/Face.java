package dev.dimlogistics.logic;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/**
 * Where things go in and out of a bound place: the six sides of its blocks, the blocks themselves as part of the world,
 * the items lying on the ground there, and the single face of another icosahedron.
 */
public enum Face implements StringRepresentable {
    DOWN("down", Direction.DOWN),
    UP("up", Direction.UP),
    NORTH("north", Direction.NORTH),
    SOUTH("south", Direction.SOUTH),
    WEST("west", Direction.WEST),
    EAST("east", Direction.EAST),
    WORLD("world", null),
    DROPS("drops", null),
    LINK("link", null);

    public static final Codec<Face> CODEC = StringRepresentable.fromEnum(Face::values);
    public static final StreamCodec<ByteBuf, Face> STREAM_CODEC = ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], Face::ordinal);
    /** The faces of a bound block, in the order the screen shows them. */
    public static final Face[] BLOCK_FACES = {UP, NORTH, WEST, SOUTH, EAST, DOWN, WORLD, DROPS};

    private final String name;
    @Nullable
    public final Direction direction;

    Face(String name, @Nullable Direction direction) {
        this.name = name;
        this.direction = direction;
    }

    public static Face of(Direction direction) {
        return values()[direction.get3DDataValue()];
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public String translationKey() {
        return "face.dimensional_logistics." + name;
    }
}
