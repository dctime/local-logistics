package dev.locallogistics.logic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import dev.locallogistics.port.ByteBufCodecs;
import dev.locallogistics.port.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The blocks that one bound place is made of. */
public final class Selection {
    public enum Kind implements StringRepresentable {
        /** One block. */
        SINGLE,
        /** Blocks of the same kind that touch each other. */
        CONNECTED,
        /** One place picked in the air. */
        REMOTE,
        /** Everything between two corners. */
        AREA,
        /** Another icosahedron. */
        LINK;

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        public static final StreamCodec<ByteBuf, Kind> STREAM_CODEC = ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], Kind::ordinal);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final int MAX_CONNECTED = 4096;

    public static final Codec<Selection> CODEC = RecordCodecBuilder.create(i -> i.group(
            Kind.CODEC.fieldOf("kind").forGetter(Selection::kind),
            BlockPos.CODEC.fieldOf("a").forGetter(Selection::a),
            BlockPos.CODEC.optionalFieldOf("b", BlockPos.ZERO).forGetter(Selection::b),
            BlockPos.CODEC.listOf().optionalFieldOf("blocks", List.of()).forGetter(Selection::blocks)
    ).apply(i, Selection::new));

    public static final StreamCodec<ByteBuf, Selection> STREAM_CODEC = StreamCodec.composite(
            Kind.STREAM_CODEC, Selection::kind,
            dev.locallogistics.port.Codecs.BLOCK_POS, Selection::a,
            dev.locallogistics.port.Codecs.BLOCK_POS, Selection::b,
            dev.locallogistics.port.Codecs.BLOCK_POS.apply(ByteBufCodecs.list(MAX_CONNECTED)), Selection::blocks,
            Selection::new);

    private final Kind kind;
    private final BlockPos a;
    private final BlockPos b;
    private final List<BlockPos> blocks;
    private final AABB box;
    private Set<BlockPos> set;

    private Selection(Kind kind, BlockPos a, BlockPos b, List<BlockPos> blocks) {
        this.kind = kind;
        this.a = a.immutable();
        this.b = kind == Kind.AREA ? b.immutable() : this.a;
        this.blocks = kind == Kind.CONNECTED ? List.copyOf(blocks.isEmpty() ? List.of(this.a) : blocks) : List.of();
        if (kind == Kind.CONNECTED) {
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos pos : this.blocks) {
                minX = Math.min(minX, pos.getX());
                minY = Math.min(minY, pos.getY());
                minZ = Math.min(minZ, pos.getZ());
                maxX = Math.max(maxX, pos.getX());
                maxY = Math.max(maxY, pos.getY());
                maxZ = Math.max(maxZ, pos.getZ());
            }
            box = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
        } else {
            box = dev.locallogistics.J17.encapsulating(this.a, this.b);
        }
    }

    public static Selection single(BlockPos pos) {
        return new Selection(Kind.SINGLE, pos, pos, List.of());
    }

    public static Selection remote(BlockPos pos) {
        return new Selection(Kind.REMOTE, pos, pos, List.of());
    }

    public static Selection link(BlockPos pos) {
        return new Selection(Kind.LINK, pos, pos, List.of());
    }

    public static Selection area(BlockPos from, BlockPos to) {
        return new Selection(Kind.AREA, dev.locallogistics.J17.min(from, to), dev.locallogistics.J17.max(from, to), List.of());
    }

    public static Selection connected(List<BlockPos> blocks) {
        List<BlockPos> sorted = blocks.stream().map(BlockPos::immutable).sorted(Comparator.comparingLong(BlockPos::asLong)).toList();
        return new Selection(Kind.CONNECTED, blocks.get(0), blocks.get(0), sorted);
    }

    public Kind kind() {
        return kind;
    }

    public BlockPos a() {
        return a;
    }

    public BlockPos b() {
        return b;
    }

    public List<BlockPos> blocks() {
        return blocks;
    }

    public AABB box() {
        return box;
    }

    public Vec3 center() {
        return box.getCenter();
    }

    public int size() {
        return switch (kind) {
            case CONNECTED -> blocks.size();
            case AREA -> (b.getX() - a.getX() + 1) * (b.getY() - a.getY() + 1) * (b.getZ() - a.getZ() + 1);
            default -> 1;
        };
    }

    /**
     * Every block of the selection. Inside an area the position is reused between calls,
     * so whoever keeps one has to make it immutable first.
     */
    public void forEach(Consumer<BlockPos> action) {
        switch (kind) {
            case CONNECTED -> blocks.forEach(action);
            case AREA -> BlockPos.betweenClosed(a, b).forEach(action);
            default -> action.accept(a);
        }
    }

    public boolean contains(BlockPos pos) {
        return switch (kind) {
            case CONNECTED -> {
                if (set == null) {
                    set = new HashSet<>(blocks);
                }
                yield set.contains(pos);
            }
            case AREA -> pos.getX() >= a.getX() && pos.getX() <= b.getX() && pos.getY() >= a.getY() && pos.getY() <= b.getY()
                    && pos.getZ() >= a.getZ() && pos.getZ() <= b.getZ();
            default -> pos.equals(a);
        };
    }

    /** Whether the whole selection is no farther than range from the hub along any axis. */
    public boolean inRange(BlockPos hub, int range) {
        return box.minX >= hub.getX() - range && box.maxX <= hub.getX() + range + 1
                && box.minY >= hub.getY() - range && box.maxY <= hub.getY() + range + 1
                && box.minZ >= hub.getZ() - range && box.maxZ <= hub.getZ() + range + 1;
    }

    public boolean sameAs(Selection other) {
        return other.kind == kind && other.a.equals(a) && other.b.equals(b) && other.blocks.equals(blocks);
    }
}
